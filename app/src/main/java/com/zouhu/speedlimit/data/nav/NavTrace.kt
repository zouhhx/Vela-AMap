package com.zouhu.speedlimit.data.nav

import android.content.Context
import android.os.Build
import android.os.Process
import android.util.Log
import com.zouhu.speedlimit.BuildConfig
import com.zouhu.speedlimit.data.settings.SecretRedaction
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors

/**
 * Size-bounded file trace for navigation, cruise services, and crash diagnostics.
 * Enabled in both debug and release builds with strict rotation (2 MB x 2 trace, 512 KB x 2 crash)
 * and credential redaction so road issues can always be diagnosed without unbounded disk growth.
 */
internal object NavTrace {
    private const val TRACE_FILE_NAME = "nav-trace.log"
    private const val CRASH_FILE_NAME = "crash.log"
    internal const val MAX_TRACE_BYTES = 2L * 1024 * 1024
    internal const val MAX_CRASH_BYTES = 512L * 1024

    private val lock = Any()
    private val fileIoLock = Any()
    private val clock = SimpleDateFormat("MM-dd HH:mm:ss.SSS", Locale.US)
    private val writeExecutor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "VeloraNavTraceIO").apply { isDaemon = true }
    }

    @Volatile
    private var dir: File? = null

    @Volatile
    private var file: File? = null

    /** Last [arm] reason; surfaced in the diagnostic report so we know the handler survived. */
    @Volatile
    var armedReason: String = "none"
        private set

    fun diagDir(context: Context): File =
        dir ?: synchronized(lock) {
            dir ?: (context.getExternalFilesDir("diag") ?: File(context.filesDir, "diag")).also {
                runCatching { it.mkdirs() }
                dir = it
            }
        }

    fun init(context: Context) {
        if (file == null) {
            synchronized(lock) {
                if (file == null) {
                    val d = diagDir(context)
                    file = File(d, TRACE_FILE_NAME)
                    log(
                        "APP",
                        "version=${BuildConfig.VERSION_NAME}(${BuildConfig.VERSION_CODE}) " +
                            "build=${BuildConfig.BUILD_TYPE} " +
                            "device=${Build.MANUFACTURER} ${Build.MODEL} android=${Build.VERSION.RELEASE} " +
                            "sdk=${Build.VERSION.SDK_INT}",
                    )
                }
            }
        }
        arm("init")
    }

    /**
     * Re-install our uncaught handler on top of whatever is currently default.
     * Idempotent and cheap when ours is already in place.
     */
    fun arm(reason: String) {
        val current = Thread.getDefaultUncaughtExceptionHandler()
        if (current is CrashHandler) {
            armedReason = reason
            return
        }
        Thread.setDefaultUncaughtExceptionHandler(CrashHandler(current))
        armedReason = reason
        log("ARM", "reason=$reason previous=${current?.javaClass?.name ?: "none"}")
    }

    fun log(tag: String, message: String) {
        val redacted = SecretRedaction.redact(message)
        val line = synchronized(lock) {
            "${clock.format(Date())} [$tag] $redacted"
        }
        Log.i("VeloraNavTrace", line)
        val target = file ?: return
        runCatching {
            writeExecutor.execute {
                runCatching {
                    synchronized(fileIoLock) {
                        appendWithRotation(target, line + "\n", MAX_TRACE_BYTES)
                    }
                }
            }
        }
    }

    fun readTraceTail(context: Context, maxChars: Int = 200_000): String {
        val d = diagDir(context)
        return SecretRedaction.redact(readRotatedTail(File(d, TRACE_FILE_NAME), maxChars)).trimEnd()
    }

    fun readCrashTail(context: Context, maxChars: Int = 100_000): String {
        val d = diagDir(context)
        return SecretRedaction.redact(readRotatedTail(File(d, CRASH_FILE_NAME), maxChars)).trimEnd()
    }

    /**
     * Clears persisted trace, crash, and legacy diagnostic files synchronously on the IO lock.
     * Call from a background dispatcher.
     */
    fun clearPersistedLogs(context: Context) {
        val d = diagDir(context)
        runCatching { writeExecutor.submit {}.get() }
        synchronized(fileIoLock) {
            listOf(
                TRACE_FILE_NAME,
                "$TRACE_FILE_NAME.1",
                CRASH_FILE_NAME,
                "$CRASH_FILE_NAME.1",
                "amap-diag.log",
                "amap-diag.log.1",
            ).forEach { name ->
                runCatching { File(d, name).delete() }
            }
            d.listFiles()?.forEach { candidate ->
                val n = candidate.name
                if (n.startsWith("velora-diag-") || n.startsWith("nav-diag-")) {
                    runCatching { candidate.delete() }
                }
            }
        }
    }

    /** Legacy convenience helper kept for callers without a Context. */
    fun clearDebugLogs() {
        val d = dir ?: return
        runCatching {
            writeExecutor.execute {
                synchronized(fileIoLock) {
                    listOf(
                        TRACE_FILE_NAME,
                        "$TRACE_FILE_NAME.1",
                        CRASH_FILE_NAME,
                        "$CRASH_FILE_NAME.1",
                    ).forEach { name ->
                        runCatching { File(d, name).delete() }
                    }
                }
            }
        }
    }

    internal fun appendWithRotation(target: File, content: String, maxBytes: Long) {
        if (target.exists() && target.length() >= maxBytes) {
            val rotated = File(target.parentFile, "${target.name}.1")
            runCatching { rotated.delete() }
            runCatching { target.renameTo(rotated) }
        }
        target.parentFile?.mkdirs()
        target.appendText(content)
    }

    internal fun readRotatedTail(current: File, maxChars: Int): String = synchronized(fileIoLock) {
        val previous = File(current.parentFile, "${current.name}.1")
        val curText = if (current.exists()) runCatching { current.readText() }.getOrDefault("") else ""
        if (curText.length >= maxChars || !previous.exists()) {
            return@synchronized curText.takeLast(maxChars)
        }
        val need = maxChars - curText.length
        val prevText = runCatching { previous.readText().takeLast(need) }.getOrDefault("")
        (prevText + curText).takeLast(maxChars)
    }

    /** Durable write: a native kill or `System.exit` right after must not lose the stack. */
    private fun writeCrash(thread: Thread, throwable: Throwable) {
        val stamp = synchronized(lock) { clock.format(Date()) }
        val crashSummary = SecretRedaction.redact(
            "thread=${thread.name} armedAt=$armedReason ${throwable.javaClass.name}: ${throwable.message}",
        )
        val crashLine = "$stamp [CRASH] $crashSummary"
        Log.i("VeloraNavTrace", crashLine)
        val d = dir ?: return
        val block = buildString {
            appendLine("==== $stamp thread=${thread.name} armedAt=$armedReason")
            appendLine(SecretRedaction.redact(throwable.stackTraceToString()))
            appendLine()
        }
        synchronized(fileIoLock) {
            runCatching {
                file?.let { appendWithRotation(it, crashLine + "\n", MAX_TRACE_BYTES) }
            }
            runCatching {
                val crashFile = File(d, CRASH_FILE_NAME)
                if (crashFile.exists() && crashFile.length() >= MAX_CRASH_BYTES) {
                    val rotated = File(d, "$CRASH_FILE_NAME.1")
                    runCatching { rotated.delete() }
                    runCatching { crashFile.renameTo(rotated) }
                }
                FileOutputStream(crashFile, true).use { out ->
                    out.write(block.toByteArray())
                    out.flush()
                    out.fd.sync()
                }
            }.onFailure { Log.w("VeloraNavTrace", "crash write failed: ${it.message}") }
        }
    }

    private class CrashHandler(
        private val previous: Thread.UncaughtExceptionHandler?,
    ) : Thread.UncaughtExceptionHandler {
        override fun uncaughtException(thread: Thread, throwable: Throwable) {
            runCatching { writeCrash(thread, throwable) }
            val prev = previous
            if (prev != null) {
                prev.uncaughtException(thread, throwable)
            } else {
                Process.killProcess(Process.myPid())
            }
        }
    }
}
