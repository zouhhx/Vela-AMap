package com.zouhu.speedlimit.data.tts

import okhttp3.Call
import okhttp3.Connection
import okhttp3.EventListener
import okhttp3.Handshake
import okhttp3.Protocol
import okhttp3.Response
import java.io.IOException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Proxy

/** Per-call timing snapshot attached as an OkHttp `Request` tag (CE-022). */
internal data class TtsHttpTimingMetrics(
    val dnsMs: Long? = null,
    val tcpMs: Long? = null,
    val tlsMs: Long? = null,
    val ttfbMs: Long? = null,
    val bodyMs: Long? = null,
    val totalMs: Long? = null,
    val reused: Boolean = false,
    val connects: Int = 0,
    val reqId: String = "",
) {
    fun formatTrace(status: Int? = null, errorName: String? = null): String {
        val sb = StringBuilder("http")
        if (status != null) sb.append(" status=").append(status)
        if (!errorName.isNullOrBlank()) sb.append(" err=").append(errorName)
        sb.append(" total=").append(totalMs?.let { "${it}ms" } ?: "-")
        sb.append(" dns=").append(dnsMs ?: "-")
        sb.append(" tcp=").append(tcpMs ?: "-")
        sb.append(" tls=").append(tlsMs ?: "-")
        sb.append(" ttfb=").append(ttfbMs ?: "-")
        sb.append(" body=").append(bodyMs ?: "-")
        sb.append(" reused=").append(reused)
        sb.append(" connects=").append(connects)
        if (reqId.isNotEmpty()) sb.append(" reqId=").append(reqId)
        return sb.toString()
    }
}

/** Mutable per-call holder stored on the OkHttp Request tag so [TtsPlayer] can read metrics cleanly. */
internal class TtsHttpTimingTag {
    @Volatile
    var metrics: TtsHttpTimingMetrics = TtsHttpTimingMetrics()
}

/**
 * Redacted OkHttp [EventListener] measuring DNS / TCP / TLS / TTFB / body stages, connection reuse,
 * connect attempt count, and sanitized upstream request ID without logging keys, URLs, or payloads.
 */
internal class TtsHttpTimingListener(
    private val tag: TtsHttpTimingTag?,
    private val clockMs: () -> Long = { System.nanoTime() / 1_000_000L },
) : EventListener() {
    private var callStartMs: Long = -1L
    private var dnsStartMs: Long = -1L
    private var dnsMs: Long? = null
    private var connectStartMs: Long = -1L
    private var tcpStartMs: Long = -1L
    private var tcpMs: Long? = null
    private var tlsStartMs: Long = -1L
    private var tlsMs: Long? = null
    private var requestEndMs: Long = -1L
    private var responseHeadersStartMs: Long = -1L
    private var ttfbMs: Long? = null
    private var responseBodyStartMs: Long = -1L
    private var bodyMs: Long? = null
    private var totalMs: Long? = null
    private var reused: Boolean = false
    private var connects: Int = 0
    private var reqId: String = ""

    private fun publish() {
        tag?.metrics = TtsHttpTimingMetrics(
            dnsMs = dnsMs,
            tcpMs = tcpMs,
            tlsMs = tlsMs,
            ttfbMs = ttfbMs,
            bodyMs = bodyMs,
            totalMs = totalMs,
            reused = reused,
            connects = connects,
            reqId = reqId,
        )
    }

    private fun delta(startMs: Long, endMs: Long): Long? =
        if (startMs >= 0L) (endMs - startMs).coerceAtLeast(0L) else null

    override fun callStart(call: Call) {
        callStartMs = clockMs()
        publish()
    }

    override fun dnsStart(call: Call, domainName: String) {
        dnsStartMs = clockMs()
    }

    override fun dnsEnd(call: Call, domainName: String, inetAddressList: List<InetAddress>) {
        dnsMs = delta(dnsStartMs, clockMs())
        publish()
    }

    override fun connectStart(call: Call, inetSocketAddress: InetSocketAddress, proxy: Proxy) {
        val now = clockMs()
        connectStartMs = now
        tcpStartMs = now
        connects++
        publish()
    }

    override fun secureConnectStart(call: Call) {
        val now = clockMs()
        if (tcpStartMs >= 0L) {
            tcpMs = delta(tcpStartMs, now)
        }
        tlsStartMs = now
    }

    override fun secureConnectEnd(call: Call, handshake: Handshake?) {
        tlsMs = delta(tlsStartMs, clockMs())
        publish()
    }

    override fun connectEnd(
        call: Call,
        inetSocketAddress: InetSocketAddress,
        proxy: Proxy,
        protocol: Protocol?,
    ) {
        val now = clockMs()
        if (tcpMs == null && connectStartMs >= 0L) {
            tcpMs = delta(connectStartMs, now)
        }
        publish()
    }

    override fun connectionAcquired(call: Call, connection: Connection) {
        if (connects == 0) {
            reused = true
            publish()
        }
    }

    override fun requestHeadersEnd(call: Call, request: okhttp3.Request) {
        requestEndMs = clockMs()
    }

    override fun requestBodyEnd(call: Call, byteCount: Long) {
        requestEndMs = clockMs()
    }

    override fun responseHeadersStart(call: Call) {
        val now = clockMs()
        responseHeadersStartMs = now
        val origin = if (requestEndMs >= 0L) requestEndMs else callStartMs
        ttfbMs = delta(origin, now)
        publish()
    }

    override fun responseHeadersEnd(call: Call, response: Response) {
        val rawId = response.header("x-request-id")
            ?: response.header("x-mimo-request-id")
            ?: response.header("request-id")
            ?: response.header("x-trace-id")
            ?: ""
        reqId = sanitizeReqId(rawId)
        publish()
    }

    override fun responseBodyStart(call: Call) {
        responseBodyStartMs = clockMs()
    }

    override fun responseBodyEnd(call: Call, byteCount: Long) {
        val now = clockMs()
        val start = if (responseBodyStartMs >= 0L) responseBodyStartMs else responseHeadersStartMs
        bodyMs = delta(start, now)
        publish()
    }

    override fun callEnd(call: Call) {
        totalMs = delta(callStartMs, clockMs())
        publish()
    }

    override fun callFailed(call: Call, ioe: IOException) {
        totalMs = delta(callStartMs, clockMs())
        publish()
    }

    companion object {
        private val SAFE_REQ_ID_CHAR = Regex("[^A-Za-z0-9._-]")

        internal fun sanitizeReqId(raw: String): String =
            raw.trim().replace(SAFE_REQ_ID_CHAR, "").take(48)
    }
}
