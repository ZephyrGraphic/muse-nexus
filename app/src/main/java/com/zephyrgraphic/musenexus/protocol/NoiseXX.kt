package com.zephyrgraphic.musenexus.protocol

import java.nio.ByteBuffer
import java.security.MessageDigest
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Pure-Kotlin Noise Protocol Framework (Rev. 34) implementation for
 * `Noise_XX_25519_AESGCM_SHA256`, matching the exact Muse.ai Hatch gateway
 * transport in `protocol_muse.rs` (`snow::Builder::new("Noise_XX_25519_AESGCM_SHA256")`).
 *
 * AESGCM nonce per Noise Rev. 34 §4.1: 4 zero bytes + 8-byte BIG-ENDIAN nonce.
 */
object NoiseXX {

    const val PROTOCOL_NAME = "Noise_XX_25519_AESGCM_SHA256"

    private fun sha256(vararg parts: ByteArray): ByteArray {
        val md = MessageDigest.getInstance("SHA-256")
        for (p in parts) md.update(p)
        return md.digest()
    }

    private fun hmacSha256(key: ByteArray, vararg parts: ByteArray): ByteArray {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(key, "HmacSHA256"))
        for (p in parts) mac.update(p)
        return mac.doFinal()
    }

    private fun hkdf2(chainingKey: ByteArray, inputKeyMaterial: ByteArray): Pair<ByteArray, ByteArray> {
        val tempKey = hmacSha256(chainingKey, inputKeyMaterial)
        val out1 = hmacSha256(tempKey, byteArrayOf(0x01))
        val out2 = hmacSha256(tempKey, out1, byteArrayOf(0x02))
        return out1 to out2
    }

    private fun aesGcmNonce(n: Long): ByteArray =
        ByteBuffer.allocate(12).putInt(0).putLong(n).array()

    internal fun aesGcmEncrypt(key: ByteArray, nonce: Long, ad: ByteArray, plaintext: ByteArray): ByteArray {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, aesGcmNonce(nonce)))
        if (ad.isNotEmpty()) cipher.updateAAD(ad)
        return cipher.doFinal(plaintext)
    }

    internal fun aesGcmDecrypt(key: ByteArray, nonce: Long, ad: ByteArray, ciphertext: ByteArray): ByteArray {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, aesGcmNonce(nonce)))
        if (ad.isNotEmpty()) cipher.updateAAD(ad)
        return cipher.doFinal(ciphertext)
    }

    private class SymmetricState(prologue: ByteArray = ByteArray(0)) {
        var ck: ByteArray
        var h: ByteArray
        private var k: ByteArray? = null
        private var n: Long = 0L

        init {
            val nameBytes = PROTOCOL_NAME.toByteArray(Charsets.US_ASCII)
            h = if (nameBytes.size <= 32) {
                ByteArray(32).also { nameBytes.copyInto(it) }
            } else {
                sha256(nameBytes)
            }
            ck = h.copyOf()
            // Noise Rev. 34 §5.3: Initialize() always calls MixHash(prologue)
            mixHash(prologue)
        }

        fun mixHash(data: ByteArray) {
            h = sha256(h, data)
        }

        fun mixKey(ikm: ByteArray) {
            val (nextCk, tempK) = hkdf2(ck, ikm)
            ck = nextCk
            k = tempK
            n = 0L
        }

        fun encryptAndHash(plaintext: ByteArray): ByteArray {
            val key = k
            val out = if (key == null) {
                plaintext.copyOf()
            } else {
                val ct = aesGcmEncrypt(key, n, h, plaintext)
                n += 1L
                ct
            }
            mixHash(out)
            return out
        }

        fun decryptAndHash(ciphertext: ByteArray): ByteArray {
            val key = k
            val pt = if (key == null) {
                ciphertext.copyOf()
            } else {
                val res = aesGcmDecrypt(key, n, h, ciphertext)
                n += 1L
                res
            }
            mixHash(ciphertext)
            return pt
        }

        fun split(): Pair<ByteArray, ByteArray> = hkdf2(ck, ByteArray(0))
    }

    /** Stateless post-handshake Noise transport (explicit nonce per frame). */
    class TransportState(
        private val sendKey: ByteArray,
        private val recvKey: ByteArray
    ) {
        fun encrypt(nonce: Long, plaintext: ByteArray): ByteArray =
            aesGcmEncrypt(sendKey, nonce, ByteArray(0), plaintext)

        fun decrypt(nonce: Long, ciphertext: ByteArray): ByteArray =
            aesGcmDecrypt(recvKey, nonce, ByteArray(0), ciphertext)
    }

    /** Initiator side of `Noise_XX_25519_AESGCM_SHA256` (used by Muse client). */
    class InitiatorHandshake(
        private val staticKey: X25519.KeyPair = X25519.generateKeyPair(),
        private val ephemeralKey: X25519.KeyPair = X25519.generateKeyPair(),
        prologue: ByteArray = ByteArray(0)
    ) {
        private val sym = SymmetricState(prologue)
        private var remoteEphemeral: ByteArray? = null
        private var remoteStatic: ByteArray? = null

        /** Msg 1 (`-> e`): returns wire bytes to send over WebSocket. */
        fun writeMessage1(payload: ByteArray = ByteArray(0)): ByteArray {
            sym.mixHash(ephemeralKey.publicKey)
            val encPayload = sym.encryptAndHash(payload)
            return ephemeralKey.publicKey + encPayload
        }

        /** Msg 2 (`<- e, ee, s, es`): decrypts server response and returns handshake payload. */
        fun readMessage2(msg: ByteArray): ByteArray {
            require(msg.size >= 32 + 48) { "Noise Msg2 too short (${msg.size} bytes)" }
            val re = msg.copyOfRange(0, 32)
            remoteEphemeral = re
            sym.mixHash(re)
            sym.mixKey(X25519.scalarMult(ephemeralKey.privateKey, re))

            val encRs = msg.copyOfRange(32, 80)
            val rs = sym.decryptAndHash(encRs)
            require(rs.size == 32) { "Invalid remote static key length" }
            remoteStatic = rs
            sym.mixKey(X25519.scalarMult(ephemeralKey.privateKey, rs))

            val encPayload = msg.copyOfRange(80, msg.size)
            return sym.decryptAndHash(encPayload)
        }

        /** Msg 3 (`-> s, se`): returns wire bytes + finalized [TransportState]. */
        fun writeMessage3AndSplit(payload: ByteArray = ByteArray(0)): Pair<ByteArray, TransportState> {
            val re = checkNotNull(remoteEphemeral) { "Must read Msg2 before Msg3" }
            val encS = sym.encryptAndHash(staticKey.publicKey)
            sym.mixKey(X25519.scalarMult(staticKey.privateKey, re))
            val encPayload = sym.encryptAndHash(payload)
            val (k1, k2) = sym.split()
            return (encS + encPayload) to TransportState(sendKey = k1, recvKey = k2)
        }
    }

    /** Responder side of `Noise_XX_25519_AESGCM_SHA256` (used to self-test full handshake on JVM). */
    internal class ResponderHandshake(
        private val staticKey: X25519.KeyPair = X25519.generateKeyPair(),
        private val ephemeralKey: X25519.KeyPair = X25519.generateKeyPair(),
        prologue: ByteArray = ByteArray(0)
    ) {
        private val sym = SymmetricState(prologue)
        private var remoteEphemeral: ByteArray? = null

        fun readMessage1(msg: ByteArray): ByteArray {
            require(msg.size >= 32) { "Noise Msg1 too short" }
            val re = msg.copyOfRange(0, 32)
            remoteEphemeral = re
            sym.mixHash(re)
            return sym.decryptAndHash(msg.copyOfRange(32, msg.size))
        }

        fun writeMessage2(payload: ByteArray = ByteArray(0)): ByteArray {
            val re = checkNotNull(remoteEphemeral)
            sym.mixHash(ephemeralKey.publicKey)
            sym.mixKey(X25519.scalarMult(ephemeralKey.privateKey, re))
            val encS = sym.encryptAndHash(staticKey.publicKey)
            sym.mixKey(X25519.scalarMult(staticKey.privateKey, re))
            val encPayload = sym.encryptAndHash(payload)
            return ephemeralKey.publicKey + encS + encPayload
        }

        fun readMessage3AndSplit(msg: ByteArray): Pair<ByteArray, TransportState> {
            require(msg.size >= 48) { "Noise Msg3 too short" }
            val rs = sym.decryptAndHash(msg.copyOfRange(0, 48))
            sym.mixKey(X25519.scalarMult(ephemeralKey.privateKey, rs))
            val payload = sym.decryptAndHash(msg.copyOfRange(48, msg.size))
            val (k1, k2) = sym.split()
            // Responder sends on k2, receives on k1
            return payload to TransportState(sendKey = k2, recvKey = k1)
        }
    }
}
