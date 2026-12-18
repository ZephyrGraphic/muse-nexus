package com.zephyrgraphic.musenexus.protocol

import com.zephyrgraphic.musenexus.data.local.ProviderType

/**
 * Pure-Kotlin multi-format Cookie Importer (ported from MAAM `accounts_proxy.rs`).
 * Supports:
 * 1. Netscape `cookies.txt` (e.g. Chrome extension "Get cookies.txt LOCALLY")
 * 2. JSON cookie arrays (`[{"name":"...","value":"...","domain":"..."}]`)
 * 3. Raw HTTP `Cookie:` header strings (`name1=val1; name2=val2`)
 *
 * Automatically filters imported cookies to allowed domains for the target provider
 * (`.muse.ai` + `.meta.com` for Muse, or the configured site host for Custom Sites).
 */
object CookieImporter {

    data class ImportedCookie(
        val domain: String,
        val path: String = "/",
        val name: String,
        val value: String,
        val secure: Boolean = true,
        val httpOnly: Boolean = false
    ) {
        fun targetUrl(): String {
            val cleanHost = domain.trim().trimStart('.')
            val scheme = if (secure) "https" else "http"
            return "$scheme://$cleanHost"
        }

        fun toSetCookieHeader(): String = buildString {
            append(name).append("=").append(value)
            append("; Domain=").append(domain.trim())
            append("; Path=").append(path.ifBlank { "/" })
            if (secure) append("; Secure")
            if (httpOnly) append("; HttpOnly")
        }
    }

    fun allowedDomainsFor(provider: ProviderType, siteUrl: String?): List<String> = when (provider) {
        ProviderType.MUSE -> listOf("muse.ai", "meta.com", "metaaivm.com")
        ProviderType.CUSTOM_SITE -> {
            val host = SiteAdapterPresets.extractHost(siteUrl)
            if (host.isBlank()) emptyList() else listOf(rootDomainOf(host), host).distinct()
        }
        ProviderType.OPENAI_API -> emptyList()
    }

    fun domainAllowed(cookieDomain: String, allowedSuffixes: List<String>): Boolean {
        if (allowedSuffixes.isEmpty()) return true
        val norm = cookieDomain.trim().trimStart('.').lowercase()
        if (norm.isEmpty()) return false
        return allowedSuffixes.any { suffix ->
            val s = suffix.trim().trimStart('.').lowercase()
            norm == s || norm.endsWith(".$s")
        }
    }

    fun parse(
        rawInput: String,
        defaultDomain: String = "muse.ai",
        allowedDomains: List<String> = listOf("muse.ai", "meta.com", "metaaivm.com")
    ): List<ImportedCookie> {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) return emptyList()

        // 1. JSON array or object with "cookies" array
        if (trimmed.startsWith("[") || trimmed.startsWith("{")) {
            val json = MiniJson.parseOrNull(trimmed)
            val arr = json?.asArr()?.items
                ?: json?.asObj()?.arr("cookies")?.items
            if (arr != null) {
                return arr.mapNotNull { item ->
                    val o = item.asObj() ?: return@mapNotNull null
                    val name = o.str("name")?.trim().orEmpty()
                    val value = o.str("value") ?: return@mapNotNull null
                    val domain = o.str("domain")?.trim().orEmpty().ifEmpty { defaultDomain }
                    if (name.isEmpty() || !domainAllowed(domain, allowedDomains)) return@mapNotNull null
                    ImportedCookie(
                        domain = domain,
                        path = o.str("path")?.ifBlank { "/" } ?: "/",
                        name = name,
                        value = value,
                        secure = o.bool("secure") ?: true,
                        httpOnly = o.bool("httpOnly") ?: false
                    )
                }
            }
        }

        // 2. Netscape cookies.txt format (lines with >= 6 tab-separated fields)
        val netscapeParsed = mutableListOf<ImportedCookie>()
        val lines = trimmed.replace("\r\n", "\n").split("\n")
        var sawNetscapeRow = false
        for (line in lines) {
            val l = line.trim()
            if (l.isEmpty()) continue
            val isHttpOnlyPrefixed = l.startsWith("#HttpOnly_", ignoreCase = true)
            if (l.startsWith("#") && !isHttpOnlyPrefixed) continue
            val cleanLine = if (isHttpOnlyPrefixed) l.substring("#HttpOnly_".length) else l
            val cols = cleanLine.split('\t')
            if (cols.size >= 7) {
                sawNetscapeRow = true
                val domain = cols[0].trim()
                val path = cols[2].trim().ifEmpty { "/" }
                val secure = cols[3].trim().equals("TRUE", ignoreCase = true)
                val name = cols[5].trim()
                val value = cols[6]
                if (name.isNotEmpty() && domainAllowed(domain, allowedDomains)) {
                    netscapeParsed.add(
                        ImportedCookie(
                            domain = domain,
                            path = path,
                            name = name,
                            value = value,
                            secure = secure,
                            httpOnly = isHttpOnlyPrefixed
                        )
                    )
                }
            }
        }
        if (sawNetscapeRow) return netscapeParsed

        // 3. Raw HTTP Cookie header (optional "Cookie:" prefix)
        val headerBody = trimmed
            .removePrefix("Cookie:")
            .removePrefix("cookie:")
            .trim()
        val fallbackHost = defaultDomain.trim().trimStart('.').ifEmpty { "muse.ai" }
        return headerBody.split(";")
            .mapNotNull { pair ->
                val eq = pair.indexOf('=')
                if (eq <= 0) return@mapNotNull null
                val name = pair.substring(0, eq).trim()
                val value = pair.substring(eq + 1).trim()
                if (name.isEmpty()) return@mapNotNull null
                ImportedCookie(
                    domain = ".$fallbackHost",
                    path = "/",
                    name = name,
                    value = value,
                    secure = true
                )
            }
    }

    private fun rootDomainOf(host: String): String {
        val parts = host.split('.').filter { it.isNotBlank() }
        return if (parts.size >= 2) "${parts[parts.size - 2]}.${parts[parts.size - 1]}" else host
    }
}
