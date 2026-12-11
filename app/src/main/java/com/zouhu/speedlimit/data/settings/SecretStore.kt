package com.zouhu.speedlimit.data.settings

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKeys
import android.security.keystore.KeyPermanentlyInvalidatedException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.security.GeneralSecurityException
import java.security.InvalidKeyException
import java.security.KeyStore
import java.security.UnrecoverableKeyException
import javax.crypto.AEADBadTagException
import javax.crypto.BadPaddingException

/**
 * Conservative recovery classifier for EncryptedSharedPreferences / Android Keystore failures.
 *
 * Transient Keystore IPC or early-boot HAL errors must NOT wipe the user's saved keys; only
 * confirmed permanent cryptographic/keyset corruption warrants resetting `velora_secrets` and
 * the Keystore master key.
 */
internal object SecretRecoveryPolicy {
    fun isPermanentCorruption(error: Throwable): Boolean {
        var cur: Throwable? = error
        val visited = HashSet<Throwable>()
        while (cur != null && visited.add(cur)) {
            when (cur) {
                is AEADBadTagException,
                is BadPaddingException,
                is InvalidKeyException,
                is UnrecoverableKeyException,
                is KeyPermanentlyInvalidatedException,
                -> return true
                is GeneralSecurityException -> {
                    val msg = cur.message.orEmpty().lowercase()
                    if (msg.contains("decryption failed") ||
                        msg.contains("bad tag") ||
                        msg.contains("keyset") ||
                        msg.contains("invalidated") ||
                        msg.contains("verification failed")
                    ) {
                        return true
                    }
                }
            }
            cur = cur.cause
        }
        return false
    }

    /**
     * Merge persisted disk values into in-memory config when recovering from an earlier
     * transient init/read failure, so untouched disk secrets are never overwritten with blanks.
     */
    fun mergeDiskIntoInMemory(inMemory: SecretConfig, disk: SecretConfig): SecretConfig =
        SecretConfig(
            serverAk = inMemory.serverAk.ifBlank { disk.serverAk },
            serverSk = inMemory.serverSk.ifBlank { disk.serverSk },
            mimoKey = inMemory.mimoKey.ifBlank { disk.mimoKey },
            mapAk = inMemory.mapAk.ifBlank { disk.mapAk },
        )
}

/**
 * Secrets that must never be committed, logged or placed in an unencrypted
 * preferences file:
 *
 *  - [serverAk]: Baidu server AK for Horizon WebSocket, HTTP cruise and lamp APIs.
 *  - [serverSk]: optional Baidu server SK. Current endpoints authenticate with AK
 *    only; the value is stored for a future signed-request flow.
 *  - [mimoKey]: Xiaomi MiMo TTS bearer token.
 *  - [mapAk]: Android application AK used by map/navi/search. Overrides the
 *    manifest/BuildConfig fallback after an app restart.
 *
 * Storage is EncryptedSharedPreferences backed by an Android Keystore master key.
 * If the keystore is unavailable or corrupted (e.g. after device transfer), we clear
 * the broken key/file and retry once before falling back to app-private preferences.
 */
class SecretStore private constructor(context: Context) {
    private val appContext: Context = context.applicationContext
    private val ioLock = Any()
    private var prefs: SharedPreferences? = null
    private var hydratedFromDisk: Boolean = false
    @Volatile
    private var lastStorageError: String? = null

    private val _state = MutableStateFlow(read())
    val state: StateFlow<SecretConfig> = _state.asStateFlow()

    fun current(): SecretConfig = _state.value

    fun update(transform: (SecretConfig) -> SecretConfig) {
        synchronized(ioLock) {
            if (!hydratedFromDisk) {
                hydrateLocked()
            }
            var next = transform(_state.value)
            if (prefs == null || !hydratedFromDisk) {
                // Disk store is still transiently unavailable; keep the in-memory update
                // for this session without overwriting or wiping the encrypted file.
                _state.value = next
                return
            }
            val saved = runCatching { writeLocked(next) }
            if (saved.isFailure) {
                val err = saved.exceptionOrNull()!!
                lastStorageError = err.javaClass.simpleName
                Log.w(TAG, "secret write failed (${err.javaClass.simpleName}); retrying without wipe")
                val retried = runCatching {
                    prefs = openEncrypted(appContext)
                    writeLocked(next)
                }
                if (retried.isFailure) {
                    val retryErr = retried.exceptionOrNull()!!
                    if (SecretRecoveryPolicy.isPermanentCorruption(retryErr)) {
                        Log.e(TAG, "secret storage corrupted (${retryErr.javaClass.simpleName}); resetting store")
                        prefs = recoverOrFallback(appContext)
                        hydratedFromDisk = true
                        runCatching { writeLocked(next) }
                            .onFailure { Log.e(TAG, "secret write failed after reset: ${it.javaClass.simpleName}") }
                    } else {
                        Log.e(TAG, "secret write transient failure (${retryErr.javaClass.simpleName}); preserving disk store")
                    }
                }
            }
            _state.value = next
        }
    }

    private fun hydrateLocked() {
        val target = prefs ?: createPreferences(appContext).also { prefs = it } ?: return
        val loaded = runCatching { readLocked(target) }
        if (loaded.isSuccess) {
            hydratedFromDisk = true
            _state.value = SecretRecoveryPolicy.mergeDiskIntoInMemory(_state.value, loaded.getOrThrow())
            return
        }
        val err = loaded.exceptionOrNull()!!
        lastStorageError = err.javaClass.simpleName
        val retried = runCatching {
            val reopened = openEncrypted(appContext)
            prefs = reopened
            readLocked(reopened)
        }
        if (retried.isSuccess) {
            hydratedFromDisk = true
            _state.value = SecretRecoveryPolicy.mergeDiskIntoInMemory(_state.value, retried.getOrThrow())
            return
        }
        val retryErr = retried.exceptionOrNull()!!
        if (SecretRecoveryPolicy.isPermanentCorruption(retryErr)) {
            Log.e(TAG, "secret storage corrupted during hydrate (${retryErr.javaClass.simpleName}); resetting store")
            prefs = recoverOrFallback(appContext)
            hydratedFromDisk = true
        } else {
            Log.e(TAG, "secret hydrate transient failure (${retryErr.javaClass.simpleName}); preserving disk store")
        }
    }

    private fun writeLocked(next: SecretConfig) {
        val target = prefs ?: throw IllegalStateException("secret preferences unavailable")
        target.edit()
            .putString(KEY_SERVER_AK, next.serverAk)
            .putString(KEY_SERVER_SK, next.serverSk)
            .putString(KEY_MIMO_KEY, next.mimoKey)
            .putString(KEY_MAP_AK, next.mapAk)
            .apply()
    }

    private fun read(): SecretConfig = synchronized(ioLock) {
        val target = prefs ?: createPreferences(appContext).also { prefs = it }
        if (target == null) {
            return@synchronized SecretConfig()
        }
        val first = runCatching { readLocked(target) }
        if (first.isSuccess) {
            hydratedFromDisk = true
            return@synchronized first.getOrThrow()
        }
        val firstErr = first.exceptionOrNull()!!
        lastStorageError = firstErr.javaClass.simpleName
        Log.w(TAG, "secret read failed (${firstErr.javaClass.simpleName}); retrying without wipe")
        val retry = runCatching {
            val reopened = openEncrypted(appContext)
            prefs = reopened
            readLocked(reopened)
        }
        if (retry.isSuccess) {
            hydratedFromDisk = true
            return@synchronized retry.getOrThrow()
        }
        val retryErr = retry.exceptionOrNull()!!
        if (SecretRecoveryPolicy.isPermanentCorruption(retryErr)) {
            Log.e(TAG, "secret storage permanently corrupted (${retryErr.javaClass.simpleName}); resetting store")
            val recovered = recoverOrFallback(appContext)
            prefs = recovered
            hydratedFromDisk = true
            runCatching { readLocked(recovered) }.getOrElse { SecretConfig() }
        } else {
            // Preserve the encrypted file & Keystore master key untouched so a transient
            // Keystore/IPC hiccup never permanently destroys the user's saved keys.
            Log.e(TAG, "secret read transient failure (${retryErr.javaClass.simpleName}); preserving disk store")
            SecretConfig()
        }
    }

    private fun readLocked(target: SharedPreferences): SecretConfig = SecretConfig(
        serverAk = target.getString(KEY_SERVER_AK, "").orEmpty(),
        serverSk = target.getString(KEY_SERVER_SK, "").orEmpty(),
        mimoKey = target.getString(KEY_MIMO_KEY, "").orEmpty(),
        mapAk = target.getString(KEY_MAP_AK, "").orEmpty(),
    )

    companion object {
        const val TAG = "VeloraSecrets"
        const val FILE = "velora_secrets"
        const val FALLBACK_FILE = "velora_secrets_private"
        const val KEY_SERVER_AK = "server_ak"
        const val KEY_SERVER_SK = "server_sk"
        const val KEY_MIMO_KEY = "mimo_key"
        const val KEY_MAP_AK = "map_ak"

        @Volatile
        private var instance: SecretStore? = null

        fun get(context: Context): SecretStore =
            instance ?: synchronized(this) {
                instance ?: SecretStore(context.applicationContext).also { instance = it }
            }

        private fun openEncrypted(context: Context): SharedPreferences {
            val masterKeyAlias = MasterKeys.getOrCreate(MasterKeys.AES256_GCM_SPEC)
            return EncryptedSharedPreferences.create(
                FILE,
                masterKeyAlias,
                context,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
            )
        }

        private fun resetEncryptedStore(context: Context) {
            runCatching { context.deleteSharedPreferences(FILE) }
            runCatching {
                val ks = KeyStore.getInstance("AndroidKeyStore")
                ks.load(null)
                ks.deleteEntry(MasterKeys.AES256_GCM_SPEC.keystoreAlias)
            }
        }

        private fun createPreferences(context: Context): SharedPreferences? {
            val first = runCatching { openEncrypted(context) }
            if (first.isSuccess) return first.getOrThrow()
            val firstError = first.exceptionOrNull()!!
            Log.w(TAG, "encrypted secret storage init failed (${firstError.javaClass.simpleName}); retrying once without wipe")
            val retry = runCatching { openEncrypted(context) }
            if (retry.isSuccess) return retry.getOrThrow()
            val retryError = retry.exceptionOrNull()!!
            return if (SecretRecoveryPolicy.isPermanentCorruption(retryError)) {
                Log.e(TAG, "encrypted secret storage corrupted (${retryError.javaClass.simpleName}); resetting store")
                recoverOrFallback(context)
            } else {
                Log.e(TAG, "encrypted secret storage transient init failure (${retryError.javaClass.simpleName}); preserving disk store")
                null
            }
        }

        private fun recoverOrFallback(context: Context): SharedPreferences {
            resetEncryptedStore(context)
            return runCatching { openEncrypted(context) }.getOrElse { retryError ->
                // A failed keystore should not make the whole app unusable. This file
                // is still app-private and excluded from cloud/D2D backup.
                Log.e(TAG, "encrypted secret storage unavailable: ${retryError.javaClass.simpleName}")
                context.getSharedPreferences(FALLBACK_FILE, Context.MODE_PRIVATE)
            }
        }
    }
}

data class SecretConfig(
    val serverAk: String = "",
    val serverSk: String = "",
    val mimoKey: String = "",
    val mapAk: String = "",
) {
    override fun toString(): String =
        "SecretConfig(serverAk=${SecretRedaction.mask(serverAk)}, " +
            "serverSk=${SecretRedaction.mask(serverSk)}, " +
            "mimoKey=${SecretRedaction.mask(mimoKey)}, " +
            "mapAk=${SecretRedaction.mask(mapAk)})"
}
