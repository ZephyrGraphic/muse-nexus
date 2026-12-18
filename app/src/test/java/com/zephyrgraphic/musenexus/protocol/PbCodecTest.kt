package com.zephyrgraphic.musenexus.protocol

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PbCodecTest {

    @Test
    fun encodeAndDecodeNestedMuseServiceRequest() {
        val body = """{"delta_stream":true}""".toByteArray()
        val app = PbWriter()
            .string(1, "POST")
            .string(2, "/chat/subscribe")
            .bytes(4, body)
            .bool(5, true)
            .finish()

        val serviceFrame = PbWriter()
            .uint(1, 42L)
            .bytes(2, app)
            .finish()

        val decodedSf = PbDecoder.decode(serviceFrame)
        assertEquals(42L, PbDecoder.get(decodedSf, 1)?.intVal)
        val innerBytes = PbDecoder.get(decodedSf, 2)?.bytesVal!!

        val decodedApp = PbDecoder.decode(innerBytes)
        assertEquals("POST", PbDecoder.get(decodedApp, 1)?.bytesVal?.decodeToString())
        assertEquals("/chat/subscribe", PbDecoder.get(decodedApp, 2)?.bytesVal?.decodeToString())
        assertArrayEquals(body, PbDecoder.get(decodedApp, 4)?.bytesVal!!)
        assertEquals(1L, PbDecoder.get(decodedApp, 5)?.intVal)
    }

    @Test
    fun rejectsTruncatedBytesField() {
        // field 1, wire type 2 (length-delimited), claims 10 bytes but has only 2
        val malformed = byteArrayOf(0x0A, 0x0A, 0x41, 0x42)
        var threw = false
        try {
            PbDecoder.decode(malformed)
        } catch (_: IllegalArgumentException) {
            threw = true
        }
        assertTrue(threw)
    }
}
