package com.zephyrgraphic.musenexus.proxy

import com.zephyrgraphic.musenexus.data.local.ProxyPoolEntity
import com.zephyrgraphic.musenexus.protocol.MiniJson
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.Request
import javax.inject.Inject
import javax.inject.Singleton

data class ProxyTestResult(
    val proxyLabel: String,
    val success: Boolean,
    val latencyMs: Long? = null,
    val exitIp: String? = null,
    val error: String? = null
)

data class PoolTestReport(
    val totalNodes: Int,
    val testedNodes: Int,
    val passedNodes: Int,
    val bestLatencyMs: Long?,
    val sampleExitIp: String?,
    val summary: String,
    val details: List<ProxyTestResult>
)

/**
 * Live Router Proxy Pool tester (v3.0): measures real TCP/TLS latency and
 * detects exit IP through each expanded HTTP/HTTPS/SOCKS5 proxy node.
 */
@Singleton
class ProxyTester @Inject constructor(
    private val httpFactory: ProxyHttpFactory
) {
    private val probeUrls = listOf(
        "https://api.ipify.org?format=json",
        "https://httpbin.org/ip"
    )

    suspend fun testProxy(proxy: ResolvedProxy): ProxyTestResult = withContext(Dispatchers.IO) {
        val client = httpFactory.buildClient(
            proxy = proxy,
            connectTimeoutSec = 10L,
            readTimeoutSec = 12L,
            writeTimeoutSec = 10L
        )
        var lastError: String? = null
        for (probeUrl in probeUrls) {
            val startNs = System.nanoTime()
            val outcome = runCatching {
                val req = Request.Builder()
                    .url(probeUrl)
                    .header("Accept", "application/json")
                    .header("User-Agent", "MuseNexus/3.0")
                    .get()
                    .build()
                client.newCall(req).execute().use { resp ->
                    val elapsedMs = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(1L)
                    if (!resp.isSuccessful) {
                        error("HTTP ${resp.code}")
                    }
                    val body = resp.body?.string().orEmpty()
                    val json = MiniJson.parseOrNull(body)?.asObj()
                    val ip = json?.str("ip")
                        ?: json?.str("origin")?.substringBefore(",")?.trim()
                        ?: body.trim().take(48).ifEmpty { null }
                    ProxyTestResult(
                        proxyLabel = proxy.displayShort(),
                        success = true,
                        latencyMs = elapsedMs,
                        exitIp = ip
                    )
                }
            }
            if (outcome.isSuccess) return@withContext outcome.getOrThrow()
            lastError = outcome.exceptionOrNull()?.message ?: "Koneksi proxy gagal"
        }
        ProxyTestResult(
            proxyLabel = proxy.displayShort(),
            success = false,
            error = lastError ?: "Proxy tidak dapat dijangkau"
        )
    }

    suspend fun testSingleUrl(rawUrl: String): ProxyTestResult {
        val expanded = ProxyPoolResolver.applyTemplate(
            template = rawUrl.trim(),
            accountSlug = "probe",
            sessionSalt = ProxyPoolResolver.newSessionSalt()
        )
        val parsed = ProxyPoolResolver.parseProxyUrl(expanded)
            ?: return ProxyTestResult(
                proxyLabel = rawUrl.trim().ifEmpty { "(kosong)" },
                success = false,
                error = "Format proxy tidak valid (contoh: http://user:pass@host:port atau socks5://host:port)"
            )
        return testProxy(parsed)
    }

    suspend fun testPool(pool: ProxyPoolEntity, maxNodesToProbe: Int = 8): PoolTestReport = coroutineScope {
        val expandedLines = ProxyPoolResolver.expandNodeTemplates(pool.nodesText)
        if (expandedLines.isEmpty()) {
            return@coroutineScope PoolTestReport(
                totalNodes = 0,
                testedNodes = 0,
                passedNodes = 0,
                bestLatencyMs = null,
                sampleExitIp = null,
                summary = "Pool belum memiliki node proxy",
                details = emptyList()
            )
        }
        val toProbe = expandedLines.take(maxNodesToProbe)
        val results = toProbe.mapIndexed { idx, template ->
            async(Dispatchers.IO) {
                val resolvedUrl = ProxyPoolResolver.applyTemplate(
                    template = template,
                    accountSlug = "probe$idx",
                    sessionSalt = ProxyPoolResolver.newSessionSalt()
                )
                val parsed = ProxyPoolResolver.parseProxyUrl(resolvedUrl)
                if (parsed == null) {
                    ProxyTestResult(
                        proxyLabel = template.take(48),
                        success = false,
                        error = "Format URL tidak valid"
                    )
                } else {
                    testProxy(parsed)
                }
            }
        }.awaitAll()

        val passed = results.filter { it.success }
        val bestLatency = passed.mapNotNull { it.latencyMs }.minOrNull()
        val sampleIp = passed.firstNotNullOfOrNull { it.exitIp }
        val summary = buildString {
            append("${passed.size}/${results.size} aktif")
            if (expandedLines.size > results.size) {
                append(" (total ${expandedLines.size} node)")
            }
            if (bestLatency != null) append(" | ${bestLatency}ms")
            if (!sampleIp.isNullOrBlank()) append(" | IP $sampleIp")
        }
        PoolTestReport(
            totalNodes = expandedLines.size,
            testedNodes = results.size,
            passedNodes = passed.size,
            bestLatencyMs = bestLatency,
            sampleExitIp = sampleIp,
            summary = summary,
            details = results
        )
    }
}
