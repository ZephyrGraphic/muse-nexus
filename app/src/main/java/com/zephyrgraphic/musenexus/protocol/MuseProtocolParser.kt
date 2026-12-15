package com.zephyrgraphic.musenexus.protocol

import java.net.URI
import kotlin.math.roundToInt

sealed interface ProtocolOutcome<out T> {
    data class Ok<T>(val value: T) : ProtocolOutcome<T>
    data class NeedsAuth(val reason: String) : ProtocolOutcome<Nothing>
    data class FallbackWebView(val reason: String) : ProtocolOutcome<Nothing>
}

data class MuseAccountStatus(
    val quotaText: String?,
    val remainingPercent: Int?,
    val resetText: String?,
    val extraQuotaText: String?
)

data class MuseGatewayCreds(
    val vmId: String,
    val gatewayUrl: String,
    val authToken: String,
    val notaryToken: String?
)

/**
 * Pure-Kotlin parsers & URL resolvers for Muse.ai native protocol (zero OkHttp/Android deps).
 */
object MuseProtocolParser {
    const val MUSE_ORIGIN = "https://muse.ai"
    const val DEFAULT_MUSE_NOISE_WS = "wss://hatch.metaaivm.com/v1/noise"
    const val DEFAULT_MUSE_SUB_ACTION_ID = "40e0249eeae158685b6a8d0c3b203f53dd4f2c7d63"

    fun resolveNoiseWsUrl(gatewayUrl: String): String {
        val trimmed = gatewayUrl.trim()
        if (trimmed.isEmpty()) return DEFAULT_MUSE_NOISE_WS
        val normalized = when {
            trimmed.startsWith("wss://") || trimmed.startsWith("ws://") -> trimmed
            trimmed.startsWith("https://") -> "wss://${trimmed.removePrefix("https://")}"
            trimmed.startsWith("http://") -> "ws://${trimmed.removePrefix("http://")}"
            '.' in trimmed -> "wss://$trimmed"
            else -> return DEFAULT_MUSE_NOISE_WS
        }
        val uri = runCatching { URI(normalized) }.getOrNull() ?: return DEFAULT_MUSE_NOISE_WS
        val host = uri.host?.lowercase() ?: return DEFAULT_MUSE_NOISE_WS
        val isPublicGateway = host == "hatch.metaaivm.com" ||
            host.endsWith(".metaaivm.com") ||
            host.endsWith(".muse.ai") ||
            host.endsWith(".meta.ai")
        if (!isPublicGateway) return DEFAULT_MUSE_NOISE_WS
        val scheme = if (uri.scheme.equals("ws", ignoreCase = true)) "ws" else "wss"
        val portSuffix = if (uri.port > 0) ":${uri.port}" else ""
        val path = uri.path?.trimEnd('/').orEmpty()
        val finalPath = if (path.endsWith("/v1/noise")) path else "/v1/noise"
        return "$scheme://$host$portSuffix$finalPath"
    }

    fun formatResetCountdown(rawTs: Double, nowEpochSec: Long = System.currentTimeMillis() / 1000L): String? {
        if (rawTs <= 1_000_000_000.0 || !rawTs.isFinite()) return null
        val targetSecs = if (rawTs > 100_000_000_000.0) (rawTs / 1000.0).toLong() else rawTs.toLong()
        val diff = targetSecs - nowEpochSec
        if (diff <= 60L) return "Segera reset"
        val mins = (diff + 59L) / 60L
        if (mins < 60L) return "Reset ~$mins mnt lagi"
        val hours = mins / 60L
        if (hours < 24L) return "Reset ~$hours jam lagi"
        val days = (hours + 11L) / 24L
        return "Reset ~$days hari lagi"
    }

    fun extractSubActionIdFromScript(js: String): String? {
        val pos = js.indexOf("fetchSubscriptionAction")
        if (pos < 0) return null
        val start = (pos - 220).coerceAtLeast(0)
        val slice = js.substring(start, pos)
        val refIdx = slice.lastIndexOf("createServerReference").coerceAtLeast(0)
        val parts = slice.substring(refIdx).split('"').reversed()
        return parts.firstOrNull { part ->
            part.length in 32..64 && part.all { c -> c in '0'..'9' || c in 'a'..'f' || c in 'A'..'F' }
        }
    }

    fun parseMuseSubscriptionRsc(
        body: String,
        nowEpochSec: Long = System.currentTimeMillis() / 1000L
    ): MuseAccountStatus? {
        for (line in body.lines()) {
            val trimmed = line.trim()
            val start = trimmed.indexOfFirst { it == '{' || it == '[' }
            if (start < 0) continue
            val parsed = MiniJson.parseOrNull(trimmed.substring(start)) ?: continue
            val status = findSubInJson(parsed, 0, nowEpochSec)
            if (status != null) return status
        }
        return null
    }

    private fun findSubInJson(node: JsonVal, depth: Int, nowEpochSec: Long): MuseAccountStatus? {
        if (depth > 4) return null
        if (node is JsonVal.Obj) {
            mapSubscriptionObj(node, nowEpochSec)?.let { return it }
            for (child in node.map.values) {
                findSubInJson(child, depth + 1, nowEpochSec)?.let { return it }
            }
        } else if (node is JsonVal.Arr) {
            for (child in node.items) {
                findSubInJson(child, depth + 1, nowEpochSec)?.let { return it }
            }
        }
        return null
    }

    private fun mapSubscriptionObj(node: JsonVal.Obj, nowEpochSec: Long): MuseAccountStatus? {
        val s = node.obj("subscription")?.takeIf { it.obj("usage") != null } ?: node
        val u = s.obj("usage") ?: return null
        val hasKeys = listOf("state", "percentUsed", "percent_used", "quotaStatus", "quota_status")
            .any { u.map.containsKey(it) }
        if (!hasKeys) return null

        val stateStr = u.str("state").orEmpty()
        val qStatus = (u.str("quotaStatus") ?: u.str("quota_status")).orEmpty()
        val rawPct = u.num("percentUsed") ?: u.num("percent_used")
        val usedPercent: Int? = if (stateStr != "UNLIMITED") {
            when {
                rawPct != null && rawPct.isFinite() -> rawPct.roundToInt().coerceIn(0, 100)
                qStatus == "DEPLETED" -> 100
                else -> null
            }
        } else {
            null
        }
        val remainingPercent = usedPercent?.let { (100 - it).coerceIn(0, 100) }

        val planValue = (s.str("usageRowValueLabel") ?: s.str("usage_row_value_label"))
            ?.trim()?.takeIf { it.isNotEmpty() }
            ?: when {
                stateStr == "UNLIMITED" -> "Unlimited"
                remainingPercent != null -> "Sisa $remainingPercent%"
                qStatus == "DEPLETED" -> "Kuota Habis"
                qStatus == "LOW" -> "Kuota Rendah"
                else -> "Kuota Aman"
            }

        val rawSubtitle = listOf("statusSubtitle", "status_subtitle", "usageRowFooter", "usage_row_footer")
            .firstNotNullOfOrNull { s.str(it)?.trim()?.takeIf { v -> v.isNotEmpty() } }
        val resetEpoch = u.num("resetsAt") ?: u.num("resets_at")
        val resetText = resetEpoch?.let { formatResetCountdown(it, nowEpochSec) } ?: rawSubtitle

        val topupLabel = (s.str("topupRowValueLabel") ?: s.str("topup_row_value_label"))
            ?.trim()?.takeIf { it.isNotEmpty() }
        val topupBal = s.num("topupBalance") ?: s.num("topup_balance")
        val topupTot = s.num("topupTotal") ?: s.num("topup_total")
        val extraQuotaText = when {
            topupLabel != null -> "Ekstra: $topupLabel"
            topupTot != null && topupTot > 0.0 && topupBal != null -> {
                val remExtra = ((topupBal / topupTot) * 100.0).roundToInt().coerceIn(0, 100)
                "Ekstra sisa $remExtra%"
            }
            else -> null
        }

        return MuseAccountStatus(
            quotaText = planValue,
            remainingPercent = remainingPercent,
            resetText = resetText,
            extraQuotaText = extraQuotaText
        )
    }
}
