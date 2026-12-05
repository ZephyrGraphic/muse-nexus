package com.zephyrgraphic.musenexus

import com.zephyrgraphic.musenexus.data.webview.ProxyInput
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ProxyInputTest {

    @Test
    fun validHostAndPort() {
        val r = ProxyInput.parse(" 103.152.1.20 ", "8080")
        assertTrue(r is ProxyInput.Result.Valid)
        val v = r as ProxyInput.Result.Valid
        assertEquals("103.152.1.20", v.host)
        assertEquals(8080, v.port)
    }

    @Test
    fun hostnameAllowed() {
        val r = ProxyInput.parse("proxy.example.com", "3128")
        assertTrue(r is ProxyInput.Result.Valid)
    }

    @Test
    fun rejectsSchemeAndSpaces() {
        assertTrue(ProxyInput.parse("http://1.2.3.4", "80") is ProxyInput.Result.Invalid)
        assertTrue(ProxyInput.parse("1.2. 3.4", "80") is ProxyInput.Result.Invalid)
        assertTrue(ProxyInput.parse("", "80") is ProxyInput.Result.Invalid)
    }

    @Test
    fun rejectsBadPorts() {
        assertTrue(ProxyInput.parse("1.2.3.4", "0") is ProxyInput.Result.Invalid)
        assertTrue(ProxyInput.parse("1.2.3.4", "65536") is ProxyInput.Result.Invalid)
        assertTrue(ProxyInput.parse("1.2.3.4", "abc") is ProxyInput.Result.Invalid)
    }
}
