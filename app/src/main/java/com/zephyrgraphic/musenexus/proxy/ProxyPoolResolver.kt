package com.zephyrgraphic.musenexus.proxy

import com.zephyrgraphic.musenexus.data.local.AccountEntity
import com.zephyrgraphic.musenexus.data.local.ProxyPoolEntity
import java.util.UUID
import kotlin.random.Random

/**
 * Pure-Kotlin Router Proxy Pool parser & dynamic IP rotation resolver (v3.0).
 * Ported from MAAM proxy pool architecture:
 * - Parses HTTP / HTTPS / SOCKS5 nodes with optional `user:pass@host:port`.
 * - Expands port ranges like `http://127.0.0.1:17891-17895` into individual nodes.
 * - Resolves sticky & dynamic templates: `{account}`, `{session}`, `{rand}`.
 */
data class ResolvedProxy(
    val scheme: String, // http, https, socks5
    val host: String,
    val port: Int,
    val username: String? = null,
    val password: String? = null,
    val rawExpandedUrl: String
) {
    fun displayShort(): String = "$scheme://$host:$port"
}

object ProxyPoolResolver {

    /** Expands newline-separated proxy lines including port ranges like `:17891-17895`. */
    fun expandNodeTemplates(nodesText: String): List<String> {
        val out = mutableListOf<String>()
        for (rawLine in nodesText.lines()) {
            val line = rawLine.trim()
            if (line.isEmpty() || line.startsWith("#")) continue
            val normalized = if ("://" in line) line else "http://$line"
            val rangeMatch = Regex("^(.*:)(\\d{1,5})-(\\d{1,5})(/.*)?$").matchEntire(normalized)
            if (rangeMatch != null) {
                val prefix = rangeMatch.groupValues[1]
                val startPort = rangeMatch.groupValues[2].toIntOrNull()
                val endPort = rangeMatch.groupValues[3].toIntOrNull()
                val suffix = rangeMatch.groupValues[4]
                if (startPort != null && endPort != null && startPort in 1..65535 &&
                    endPort in startPort..65535 && (endPort - startPort) <= 100
                ) {
                    for (p in startPort..endPort) {
                        out.add("$prefix$p$suffix")
                    }
                    continue
                }
            }
            out.add(normalized)
        }
        return out
    }

    /** Applies `{account}`, `{session}`, `{rand}` placeholders to a proxy template URL. */
    fun applyTemplate(
        template: String,
        accountSlug: String,
        sessionSalt: String,
        randToken: String = randomHex8()
    ): String = template
        .replace("{account}", accountSlug)
        .replace("{session}", sessionSalt)
        .replace("{rand}", randToken)

    fun parseProxyUrl(rawUrl: String): ResolvedProxy? {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty()) return null
        val withScheme = if ("://" in trimmed) trimmed else "http://$trimmed"
        val scheme = withScheme.substringBefore("://").lowercase()
        if (scheme !in listOf("http", "https", "socks5", "socks")) return null
        val normScheme = if (scheme == "socks") "socks5" else scheme

        val authority = withScheme.substringAfter("://").substringBefore("/")
        val atIdx = authority.lastIndexOf('@')
        var user: String? = null
        var pass: String? = null
        val hostPort = if (atIdx >= 0) {
            val userInfo = authority.substring(0, atIdx)
            val colon = userInfo.indexOf(':')
            if (colon >= 0) {
                user = userInfo.substring(0, colon)
                pass = userInfo.substring(colon + 1)
            } else {
                user = userInfo
            }
            authority.substring(atIdx + 1)
        } else {
            authority
        }

        val lastColon = hostPort.lastIndexOf(':')
        if (lastColon <= 0 || lastColon == hostPort.lastIndex) return null
        val host = hostPort.substring(0, lastColon).trim().removePrefix("[").removeSuffix("]")
        val port = hostPort.substring(lastColon + 1).trim().toIntOrNull() ?: return null
        if (host.isEmpty() || port !in 1..65535) return null

        return ResolvedProxy(
            scheme = normScheme,
            host = host,
            port = port,
            username = user,
            password = pass,
            rawExpandedUrl = withScheme
        )
    }

    /** Resolves the effective proxy for [account], consulting direct override -> pool -> legacy host:port. */
    fun resolveForAccount(
        account: AccountEntity,
        poolsById: Map<String, ProxyPoolEntity>,
        randToken: String = randomHex8()
    ): ResolvedProxy? {
        val slug = sanitizeSlug(account.id.take(10))
        val salt = account.proxySessionSalt?.takeIf { it.isNotBlank() } ?: slug

        // 1. Explicit full proxy URL override
        val overrideRaw = account.proxyUrlOverride?.trim()
        if (!overrideRaw.isNullOrEmpty()) {
            val expanded = applyTemplate(overrideRaw, slug, salt, randToken)
            return parseProxyUrl(expanded)
        }

        // 2. Bound Router Proxy Pool
        val pool = account.proxyPoolId?.let { poolsById[it] }
        if (pool != null) {
            val nodes = expandNodeTemplates(pool.nodesText)
            if (nodes.isNotEmpty()) {
                val chosenTemplate = if (pool.dynamicRotation) {
                    val idx = ((account.id + ":" + salt).hashCode().mod(nodes.size) + nodes.size) % nodes.size
                    nodes[idx]
                } else {
                    val idx = (account.id.hashCode().mod(nodes.size) + nodes.size) % nodes.size
                    nodes[idx]
                }
                val expanded = applyTemplate(chosenTemplate, slug, salt, randToken)
                return parseProxyUrl(expanded)
            }
        }

        // 3. Legacy v1/v2 host + port
        val host = account.proxyHost?.trim()
        val port = account.proxyPort
        if (!host.isNullOrEmpty() && port != null && port in 1..65535) {
            return ResolvedProxy(
                scheme = "http",
                host = host,
                port = port,
                rawExpandedUrl = "http://$host:$port"
            )
        }
        return null
    }

    fun newSessionSalt(): String = UUID.randomUUID().toString().replace("-", "").take(10)

    private fun randomHex8(): String = "%08x".format(Random.nextInt())

    private fun sanitizeSlug(raw: String): String =
        raw.lowercase().replace(Regex("[^a-z0-9]"), "").ifEmpty { "acc" }
}
