package com.zephyrgraphic.musenexus.protocol

import java.io.ByteArrayOutputStream

/**
 * Self-contained Protobuf wire encoder/decoder matching `PbWriter` & `pb_decode`
 * in `protocol_muse.rs` for Muse.ai Hatch Noise framing.
 */
class PbWriter {
    private val out = ByteArrayOutputStream()

    private fun varint(value: Long) {
        var v = value
        while ((v and 0x7FL.inv()) != 0L) {
            out.write(((v and 0x7FL) or 0x80L).toInt())
            v = v ushr 7
        }
        out.write((v and 0x7FL).toInt())
    }

    private fun tag(field: Int, wireType: Int) {
        varint(((field shl 3) or wireType).toLong())
    }

    fun uint(field: Int, value: Long): PbWriter {
        tag(field, 0)
        varint(value)
        return this
    }

    fun bool(field: Int, value: Boolean): PbWriter = uint(field, if (value) 1L else 0L)

    fun bytes(field: Int, value: ByteArray): PbWriter {
        tag(field, 2)
        varint(value.size.toLong())
        out.write(value)
        return this
    }

    fun string(field: Int, value: String): PbWriter = bytes(field, value.toByteArray(Charsets.UTF_8))

    fun finish(): ByteArray = out.toByteArray()
}

data class PbField(
    val field: Int,
    val intVal: Long? = null,
    val bytesVal: ByteArray? = null
)

object PbDecoder {

    fun decode(buf: ByteArray): List<PbField> {
        val out = mutableListOf<PbField>()
        var pos = 0

        fun readVarint(): Long {
            var res = 0L
            var shift = 0
            while (true) {
                if (pos >= buf.size) throw IllegalArgumentException("pb: truncated varint")
                val b = buf[pos++].toInt() and 0xFF
                res = res or ((b and 0x7F).toLong() shl shift)
                if ((b and 0x80) == 0) return res
                shift += 7
                if (shift > 63) throw IllegalArgumentException("pb: varint overflow")
            }
        }

        while (pos < buf.size) {
            val key = readVarint().toInt()
            val field = key ushr 3
            val wire = key and 7
            if (field == 0) throw IllegalArgumentException("pb: field 0")
            when (wire) {
                0 -> out.add(PbField(field = field, intVal = readVarint()))
                2 -> {
                    val len = readVarint().toInt()
                    if (len < 0 || pos + len > buf.size) throw IllegalArgumentException("pb: truncated bytes")
                    out.add(PbField(field = field, bytesVal = buf.copyOfRange(pos, pos + len)))
                    pos += len
                }
                1 -> pos = minOf(pos + 8, buf.size)
                5 -> pos = minOf(pos + 4, buf.size)
                else -> throw IllegalArgumentException("pb: unsupported wire $wire")
            }
        }
        return out
    }

    fun get(fields: List<PbField>, fieldNumber: Int): PbField? =
        fields.firstOrNull { it.field == fieldNumber }
}
