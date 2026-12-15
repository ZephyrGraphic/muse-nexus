package com.zephyrgraphic.musenexus.proxy

import com.zephyrgraphic.musenexus.data.local.AccountEntity
import com.zephyrgraphic.musenexus.data.local.ProxyPoolEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

class ProxyPoolResolverTest {

    @Test
    fun expandsPortRangesAndTemplates() {
        val nodes = ProxyPoolResolver.expandNodeTemplates(
            """
            # comment line
            http://127.0.0.1:17891-17895
            socks5://u-{account}-{session}:p@proxy.local:1080
            """.trimIndent()
        )
        assertEquals(6, nodes.size)
        assertEquals("http://127.0.0.1:17891", nodes[0])
        assertEquals("http://127.0.0.1:17895", nodes[4])

        val applied = ProxyPoolResolver.applyTemplate(
            template = nodes[5],
            accountSlug = "acc01",
            sessionSalt = "salt99",
            randToken = "abcd1234"
        )
        val parsed = ProxyPoolResolver.parseProxyUrl(applied)
        assertNotNull(parsed)
        assertEquals("socks5", parsed!!.scheme)
        assertEquals("u-acc01-salt99", parsed.username)
        assertEquals("p", parsed.password)
        assertEquals("proxy.local", parsed.host)
        assertEquals(1080, parsed.port)
    }

    @Test
    fun resolvesAccountPrecedenceAndDynamicRotation() {
        val pool = ProxyPoolEntity(
            id = "p1",
            name = "Clash",
            nodesText = "http://127.0.0.1:17891-17895",
            dynamicRotation = true
        )
        val pools = mapOf(pool.id to pool)

        val accWithOverride = AccountEntity(
            id = "a1",
            displayName = "Muse 1",
            profileId = "p_a1",
            proxyPoolId = "p1",
            proxyUrlOverride = "socks5://override:secret@1.2.3.4:9050",
            proxyHost = "legacy.host",
            proxyPort = 8080
        )
        val resolvedOverride = ProxyPoolResolver.resolveForAccount(accWithOverride, pools)
        assertEquals("socks5", resolvedOverride?.scheme)
        assertEquals("1.2.3.4", resolvedOverride?.host)
        assertEquals(9050, resolvedOverride?.port)

        val accWithPool = AccountEntity(
            id = "a2",
            displayName = "Muse 2",
            profileId = "p_a2",
            proxyPoolId = "p1",
            proxySessionSalt = "saltA"
        )
        val first = ProxyPoolResolver.resolveForAccount(accWithPool, pools)
        assertNotNull(first)
        assertEquals("127.0.0.1", first!!.host)
        assertEquals(true, first.port in 17891..17895)

        // Rotating session salt with dynamic pool updates selection across distinct salts
        val distinctPorts = (1..20).mapNotNull { i ->
            ProxyPoolResolver.resolveForAccount(accWithPool.copy(proxySessionSalt = "salt_$i"), pools)?.port
        }.toSet()
        assertNotEquals(1, distinctPorts.size)
    }
}
