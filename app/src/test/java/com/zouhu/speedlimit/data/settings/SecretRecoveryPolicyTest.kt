package com.zouhu.speedlimit.data.settings

import android.security.keystore.KeyPermanentlyInvalidatedException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.security.GeneralSecurityException
import java.security.InvalidKeyException
import java.security.KeyStoreException
import java.security.UnrecoverableKeyException
import javax.crypto.AEADBadTagException
import javax.crypto.BadPaddingException

/** H4: transient Keystore/IPC errors must never wipe saved keys; only confirmed corruption resets. */
class SecretRecoveryPolicyTest {

    @Test
    fun `permanent cryptographic exceptions trigger reset directly or via cause chain`() {
        val permanent = listOf(
            AEADBadTagException("mac mismatch"),
            BadPaddingException("bad padding"),
            InvalidKeyException("invalid key"),
            UnrecoverableKeyException("cannot recover key"),
            KeyPermanentlyInvalidatedException(),
            RuntimeException("wrapped", IllegalStateException("deeper", AEADBadTagException("tag"))),
        )

        for (error in permanent) {
            assertTrue(
                "expected permanent corruption for ${error.javaClass.simpleName}",
                SecretRecoveryPolicy.isPermanentCorruption(error),
            )
        }
    }

    @Test
    fun `general security exception with decryption or keyset message triggers reset`() {
        val permanentMessages = listOf(
            "decryption failed",
            "AEAD bad tag while reading prefs",
            "cannot read keyset from shared prefs",
            "master key invalidated after lockscreen reset",
            "ciphertext verification failed",
        )

        for (msg in permanentMessages) {
            assertTrue(
                "expected permanent corruption for message: $msg",
                SecretRecoveryPolicy.isPermanentCorruption(GeneralSecurityException(msg)),
            )
        }
    }

    @Test
    fun `transient keystore IPC and runtime errors preserve disk store`() {
        val transient = listOf(
            KeyStoreException("Keystore operation failed"),
            GeneralSecurityException("temporary HAL busy"),
            IllegalStateException("binder service unavailable"),
            IOException("timed out waiting for keystore"),
            RuntimeException("early boot keystore locked"),
        )

        for (error in transient) {
            assertFalse(
                "expected transient error for ${error.javaClass.simpleName}: ${error.message}",
                SecretRecoveryPolicy.isPermanentCorruption(error),
            )
        }
    }

    @Test
    fun `cyclic cause chain terminates safely as non-permanent`() {
        val a = RuntimeException("transient a")
        val b = RuntimeException("transient b", a)
        a.initCause(b)

        assertFalse(SecretRecoveryPolicy.isPermanentCorruption(a))
    }

    @Test
    fun `mergeDiskIntoInMemory preserves untouched disk keys while keeping in-memory edits`() {
        val disk = SecretConfig(
            serverAk = "DISK_SERVER_AK_1234",
            serverSk = "DISK_SERVER_SK_1234",
            mimoKey = "DISK_MIMO_KEY_1234",
            mapAk = "DISK_MAP_AK_1234",
        )
        val inMemory = SecretConfig(mimoKey = "NEW_MIMO_KEY_9999")

        val merged = SecretRecoveryPolicy.mergeDiskIntoInMemory(inMemory, disk)

        assertEquals("DISK_SERVER_AK_1234", merged.serverAk)
        assertEquals("DISK_SERVER_SK_1234", merged.serverSk)
        assertEquals("NEW_MIMO_KEY_9999", merged.mimoKey)
        assertEquals("DISK_MAP_AK_1234", merged.mapAk)
    }

    @Test
    fun `SecretConfig toString redacts all four secrets`() {
        val cfg = SecretConfig(
            serverAk = "ONEH10TestServerAk9999",
            serverSk = "SECRET_SERVER_SK_VALUE",
            mimoKey = "sk-testMimoSecret1234567890",
            mapAk = "5QQBtTestAndroidAk9999",
        )
        val text = cfg.toString()

        assertFalse(text.contains(cfg.serverAk))
        assertFalse(text.contains(cfg.serverSk))
        assertFalse(text.contains(cfg.mimoKey))
        assertFalse(text.contains(cfg.mapAk))
        assertTrue(text.contains("SecretConfig("))
    }
}
