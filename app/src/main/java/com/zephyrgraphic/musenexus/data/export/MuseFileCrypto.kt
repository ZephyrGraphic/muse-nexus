package com.zephyrgraphic.musenexus.data.export

import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Encrypted `.muse` backup format (AF-06): account METADATA only
 * (displayName + email — the same payload as the plain JSON export;
 * cookies/sessions are never exported, encrypted or not).
 *
 * Format: MAGIC(10) | salt(16) | iv(12) | AES-256-GCM ciphertext+tag.
 * Key: PBKDF2WithHmacSHA256, 120_000 iterations, from the user's passphrase.
 * A passphrase-based design (instead of a device Keystore key) keeps the
 * backup portable: it can be restored on another device with the passphrase.
 */
object MuseFileCrypto {

    private val MAGIC = "MUSENEXUS1".toByteArray(Charsets.US_ASCII)
    private const val SALT_BYTES = 16
    private const val IV_BYTES = 12
    private const val ITERATIONS = 120_000
    private const val KEY_BITS = 256
    private const val GCM_TAG_BITS = 128

    class InvalidFileException(message: String) : Exception(message)
    class WrongPassphraseException(message: String) : Exception(message)

    fun encrypt(plaintext: String, passphrase: String): ByteArray {
        require(passphrase.length >= 6) { "Kata sandi minimal 6 karakter" }
        val random = SecureRandom()
        val salt = ByteArray(SALT_BYTES).also { random.nextBytes(it) }
        val iv = ByteArray(IV_BYTES).also { random.nextBytes(it) }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, deriveKey(passphrase, salt), GCMParameterSpec(GCM_TAG_BITS, iv))
        val body = cipher.doFinal(plaintext.toByteArray(Charsets.UTF_8))
        return MAGIC + salt + iv + body
    }

    fun decrypt(fileBytes: ByteArray, passphrase: String): String {
        if (fileBytes.size <= MAGIC.size + SALT_BYTES + IV_BYTES) {
            throw InvalidFileException("File .muse tidak valid (terlalu pendek)")
        }
        val magic = fileBytes.copyOfRange(0, MAGIC.size)
        if (!magic.contentEquals(MAGIC)) {
            throw InvalidFileException("File ini bukan backup .muse Muse Nexus")
        }
        val salt = fileBytes.copyOfRange(MAGIC.size, MAGIC.size + SALT_BYTES)
        val iv = fileBytes.copyOfRange(MAGIC.size + SALT_BYTES, MAGIC.size + SALT_BYTES + IV_BYTES)
        val body = fileBytes.copyOfRange(MAGIC.size + SALT_BYTES + IV_BYTES, fileBytes.size)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, deriveKey(passphrase, salt), GCMParameterSpec(GCM_TAG_BITS, iv))
        return try {
            String(cipher.doFinal(body), Charsets.UTF_8)
        } catch (e: Exception) {
            throw WrongPassphraseException("Kata sandi salah atau file rusak")
        }
    }

    fun isMuseFile(fileBytes: ByteArray): Boolean =
        fileBytes.size > MAGIC.size &&
            fileBytes.copyOfRange(0, MAGIC.size).contentEquals(MAGIC)

    private fun deriveKey(passphrase: String, salt: ByteArray): SecretKeySpec {
        val spec = PBEKeySpec(passphrase.toCharArray(), salt, ITERATIONS, KEY_BITS)
        val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        return SecretKeySpec(factory.generateSecret(spec).encoded, "AES")
    }
}
