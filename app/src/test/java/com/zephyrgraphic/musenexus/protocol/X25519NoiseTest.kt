package com.zephyrgraphic.musenexus.protocol

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class X25519NoiseTest {

    private fun hex(s: String): ByteArray {
        val clean = s.replace(" ", "").lowercase()
        return ByteArray(clean.length / 2) { i ->
            clean.substring(i * 2, i * 2 + 2).toInt(16).toByte()
        }
    }

    @Test
    fun rfc7748Section61TestVectorsMatchExactly() {
        // Official RFC 7748 Section 6.1 Vector 1
        val scalar1 = hex("a546e36bf0527c9d3b16154b82465edd62144c0ac1fc5a18506a2244ba449ac4")
        val u1 = hex("e6db6867583030db3594c1a424b15f7c726624ec26b3353b10a903a6d0ab1c4c")
        val expected1 = hex("c3da55379de9c6908e94ea4df28d084f32eccf03491c71f754b4075577a28552")
        assertArrayEquals(expected1, X25519.scalarMult(scalar1, u1))

        // Official RFC 7748 Section 6.1 Vector 2
        val scalar2 = hex("4b66e9d4d1b4673c5ad22691957d6af5c11b6421e0ea01d42ca4169e7918ba0d")
        val u2 = hex("e5210f12786811d3f4b7959d0538ae2c31dbe7106fc03c3efc4cd549c715a493")
        val expected2 = hex("95cbde9476e8907d7aade45cb4b873f88b595a68799fa152e6f8f7647aac7957")
        assertArrayEquals(expected2, X25519.scalarMult(scalar2, u2))

        // Official RFC 7748 Section 6.1 Alice <-> Bob Diffie-Hellman key exchange
        val alicePriv = hex("77076d0a7318a57d3c16c17251b26645df4c2f87ebc0992ab177fba51db92c2a")
        val alicePubExpected = hex("8520f0098930a754748b7ddcb43ef75a0dbf3a0d26381af4eba4a98eaa9b4e6a")
        val bobPriv = hex("5dab087e624a8a4b79e17f8b83800ee66f3bb1292618b6fd1c2f8b27ff88e0eb")
        val bobPubExpected = hex("de9edb7d7b7dc1b4d35b61c2ece435373f8343c85b78674dadfc7e146f882b4f")
        val sharedExpected = hex("4a5d9d5ba4ce2de1728e3bf480350f25e07e21c947d19e3376f09b3c1e161742")

        assertArrayEquals(alicePubExpected, X25519.publicFromPrivate(alicePriv))
        assertArrayEquals(bobPubExpected, X25519.publicFromPrivate(bobPriv))
        assertArrayEquals(sharedExpected, X25519.scalarMult(alicePriv, bobPubExpected))
        assertArrayEquals(sharedExpected, X25519.scalarMult(bobPriv, alicePubExpected))
    }

    @Test
    fun noiseXXHandshakeAndBidirectionalTransportRoundTrip() {
        val initiator = NoiseXX.InitiatorHandshake()
        val responder = NoiseXX.ResponderHandshake()

        val msg1 = initiator.writeMessage1()
        assertEquals(32, msg1.size)
        val p1 = responder.readMessage1(msg1)
        assertEquals(0, p1.size)

        val serverPayload = "hatch-ok".toByteArray()
        val msg2 = responder.writeMessage2(serverPayload)
        val p2 = initiator.readMessage2(msg2)
        assertArrayEquals(serverPayload, p2)

        val (msg3, initTransport) = initiator.writeMessage3AndSplit()
        val (p3, respTransport) = responder.readMessage3AndSplit(msg3)
        assertEquals(0, p3.size)

        // Multi-nonce bidirectional encrypted frames
        for (nonce in 0L..5L) {
            val clientPlain = "hello muse frame $nonce".toByteArray()
            val ct = initTransport.encrypt(nonce, clientPlain)
            assertArrayEquals(clientPlain, respTransport.decrypt(nonce, ct))

            val serverPlain = "delta chunk $nonce".toByteArray()
            val sct = respTransport.encrypt(nonce, serverPlain)
            assertArrayEquals(serverPlain, initTransport.decrypt(nonce, sct))
        }

        // Tampered ciphertext must fail authentication
        val ct = initTransport.encrypt(99L, "secret".toByteArray())
        ct[ct.lastIndex] = (ct[ct.lastIndex].toInt() xor 0xFF).toByte()
        var failed = false
        try {
            respTransport.decrypt(99L, ct)
        } catch (_: Exception) {
            failed = true
        }
        assertTrue("Tampered GCM frame must throw", failed)
    }

    @Test
    fun noiseXXMismatchedPrologueFailsHandshake() {
        val init = NoiseXX.InitiatorHandshake(prologue = "alpha".toByteArray())
        val resp = NoiseXX.ResponderHandshake(prologue = "beta".toByteArray())

        val m1 = init.writeMessage1()
        resp.readMessage1(m1)
        val m2 = resp.writeMessage2("hi".toByteArray())

        var threw = false
        try {
            init.readMessage2(m2)
        } catch (_: Exception) {
            threw = true
        }
        assertTrue("Mismatched prologue must fail Noise Msg2 decryption", threw)
    }
}
