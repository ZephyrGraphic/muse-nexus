package com.zephyrgraphic.musenexus

import com.zephyrgraphic.musenexus.data.export.MuseFileCrypto
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class MuseFileCryptoTest {

    private val payload = """{"version":1,"accounts":[{"displayName":"Utama","email":"a@b.co"}]}"""

    @Test
    fun roundTripRestoresPayload() {
        val encrypted = MuseFileCrypto.encrypt(payload, "sandiku-kuat")
        assertTrue(MuseFileCrypto.isMuseFile(encrypted))
        assertEquals(payload, MuseFileCrypto.decrypt(encrypted, "sandiku-kuat"))
    }

    @Test
    fun wrongPassphraseFails() {
        val encrypted = MuseFileCrypto.encrypt(payload, "sandiku-kuat")
        try {
            MuseFileCrypto.decrypt(encrypted, "sandi-lain")
            fail("decrypt with wrong passphrase must throw")
        } catch (expected: MuseFileCrypto.WrongPassphraseException) {
            // expected
        }
    }

    @Test
    fun tamperedCiphertextFails() {
        val encrypted = MuseFileCrypto.encrypt(payload, "sandiku-kuat")
        encrypted[encrypted.size - 1] = (encrypted[encrypted.size - 1] + 1).toByte()
        try {
            MuseFileCrypto.decrypt(encrypted, "sandiku-kuat")
            fail("tampered file must throw")
        } catch (expected: MuseFileCrypto.WrongPassphraseException) {
            // expected: GCM tag mismatch
        }
    }

    @Test
    fun nonMuseFileRejected() {
        assertFalse(MuseFileCrypto.isMuseFile("plain json".toByteArray()))
        try {
            MuseFileCrypto.decrypt("plain json bytes here".toByteArray(), "sandiku-kuat")
            fail("non-.muse file must throw")
        } catch (expected: MuseFileCrypto.InvalidFileException) {
            // expected
        }
    }

    @Test
    fun shortPassphraseRejected() {
        try {
            MuseFileCrypto.encrypt(payload, "abc")
            fail("short passphrase must throw")
        } catch (expected: IllegalArgumentException) {
            // expected
        }
    }
}
