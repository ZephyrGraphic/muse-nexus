package com.zephyrgraphic.musenexus.protocol

import java.math.BigInteger
import java.security.SecureRandom

/**
 * Pure-Kotlin RFC 7748 X25519 (Curve25519 Elliptic-Curve Diffie-Hellman).
 * Works on all Android API 26+ and JVM targets with zero external crypto deps.
 */
object X25519 {

    private val P: BigInteger = BigInteger.ONE.shiftLeft(255).subtract(BigInteger.valueOf(19))
    private val P_MINUS_2: BigInteger = P.subtract(BigInteger.TWO)
    private val A24: BigInteger = BigInteger.valueOf(121665)
    private val BASEPOINT: ByteArray = ByteArray(32).apply { this[0] = 9 }

    data class KeyPair(val privateKey: ByteArray, val publicKey: ByteArray)

    fun generateKeyPair(random: SecureRandom = SecureRandom()): KeyPair {
        val priv = ByteArray(32)
        random.nextBytes(priv)
        priv[0] = (priv[0].toInt() and 248).toByte()
        priv[31] = ((priv[31].toInt() and 127) or 64).toByte()
        val pub = publicFromPrivate(priv)
        return KeyPair(priv, pub)
    }

    fun publicFromPrivate(privateKey: ByteArray): ByteArray =
        scalarMult(privateKey, BASEPOINT)

    /** RFC 7748 X25519(k, u): returns 32-byte little-endian shared secret. */
    fun scalarMult(scalar: ByteArray, uCoord: ByteArray): ByteArray {
        require(scalar.size == 32) { "X25519 scalar must be 32 bytes" }
        require(uCoord.size == 32) { "X25519 u-coordinate must be 32 bytes" }

        val kBytes = scalar.copyOf()
        kBytes[0] = (kBytes[0].toInt() and 248).toByte()
        kBytes[31] = ((kBytes[31].toInt() and 127) or 64).toByte()
        val k = decodeLittleEndian(kBytes)

        val uBytes = uCoord.copyOf()
        uBytes[31] = (uBytes[31].toInt() and 127).toByte()
        val x1 = decodeLittleEndian(uBytes).mod(P)

        var x2 = BigInteger.ONE
        var z2 = BigInteger.ZERO
        var x3 = x1
        var z3 = BigInteger.ONE
        var swap = false

        for (t in 254 downTo 0) {
            val kt = k.testBit(t)
            if (swap xor kt) {
                val tx = x2; x2 = x3; x3 = tx
                val tz = z2; z2 = z3; z3 = tz
            }
            swap = kt

            val a = x2.add(z2).mod(P)
            val aa = a.multiply(a).mod(P)
            val b = x2.subtract(z2).mod(P)
            val bb = b.multiply(b).mod(P)
            val e = aa.subtract(bb).mod(P)
            val c = x3.add(z3).mod(P)
            val d = x3.subtract(z3).mod(P)
            val da = d.multiply(a).mod(P)
            val cb = c.multiply(b).mod(P)

            val daPlusCb = da.add(cb).mod(P)
            val daMinusCb = da.subtract(cb).mod(P)

            x3 = daPlusCb.multiply(daPlusCb).mod(P)
            z3 = x1.multiply(daMinusCb.multiply(daMinusCb).mod(P)).mod(P)
            x2 = aa.multiply(bb).mod(P)
            z2 = e.multiply(aa.add(A24.multiply(e).mod(P)).mod(P)).mod(P)
        }

        if (swap) {
            val tx = x2; x2 = x3; x3 = tx
            val tz = z2; z2 = z3; z3 = tz
        }

        val result = x2.multiply(z2.modPow(P_MINUS_2, P)).mod(P)
        return encodeLittleEndian32(result)
    }

    private fun decodeLittleEndian(le: ByteArray): BigInteger {
        val be = ByteArray(le.size)
        for (i in le.indices) {
            be[le.size - 1 - i] = le[i]
        }
        return BigInteger(1, be)
    }

    private fun encodeLittleEndian32(v: BigInteger): ByteArray {
        val be = v.toByteArray()
        val out = ByteArray(32)
        val start = if (be.size > 32 && be[0].toInt() == 0) 1 else 0
        val count = minOf(32, be.size - start)
        for (i in 0 until count) {
            out[i] = be[be.size - 1 - i]
        }
        return out
    }
}
