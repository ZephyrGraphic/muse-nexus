package com.zephyrgraphic.musenexus.data.webview

import android.content.Context
import androidx.core.content.ContextCompat
import androidx.webkit.ProxyConfig
import androidx.webkit.ProxyController
import androidx.webkit.WebViewFeature
import com.zephyrgraphic.musenexus.data.local.AccountEntity
import com.zephyrgraphic.musenexus.proxy.ResolvedProxy
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

/** Pure proxy input validation (F-11), unit-tested. */
object ProxyInput {
    sealed interface Result {
        data class Valid(val host: String, val port: Int) : Result
        data class Invalid(val reason: String) : Result
    }

    fun parse(hostRaw: String, portRaw: String): Result {
        val host = hostRaw.trim()
        if (host.isEmpty()) return Result.Invalid("Host tidak boleh kosong")
        if (host.any { it.isWhitespace() }) return Result.Invalid("Host tidak boleh mengandung spasi")
        if (host.contains("://")) return Result.Invalid("Isi host saja, tanpa skema (http://)")
        val port = portRaw.trim().toIntOrNull() ?: return Result.Invalid("Port harus angka")
        if (port !in 1..65535) return Result.Invalid("Port harus 1–65535")
        return Result.Valid(host, port)
    }
}

/**
 * Applies an account's proxy through AndroidX ProxyController (F-11).
 *
 * Platform honesty: ProxyController overrides are APP-WIDE, not per-profile —
 * Android has no per-WebView proxy API. Muse Nexus therefore applies the
 * opened account's proxy before its WebView loads, and clears the override
 * for accounts without a proxy. While two accounts are never open at once
 * (single-WebView design), this matches the per-account intent.
 */
object ProxyApplier {

    fun isSupported(): Boolean = WebViewFeature.isFeatureSupported(WebViewFeature.PROXY_OVERRIDE)

    /** Applies (or clears) the proxy for [account]; resumes when the platform confirms. */
    suspend fun applyFor(context: Context, account: AccountEntity) {
        val host = account.proxyHost
        val port = account.proxyPort
        val legacy = if (!host.isNullOrBlank() && port != null && port in 1..65535) {
            ResolvedProxy("http", host.trim(), port, rawExpandedUrl = "http://${host.trim()}:$port")
        } else null
        applyResolved(context, legacy)
    }

    /** Applies a v3.0 [ResolvedProxy] (HTTP/HTTPS/SOCKS5) to WebView ProxyController. */
    suspend fun applyResolved(context: Context, resolved: ResolvedProxy?) {
        if (!isSupported()) return
        val controller = ProxyController.getInstance()
        val executor = ContextCompat.getMainExecutor(context)
        suspendCancellableCoroutine { cont ->
            val done = Runnable { if (cont.isActive) cont.resume(Unit) }
            if (resolved != null) {
                val rule = "${resolved.scheme}://${resolved.host}:${resolved.port}"
                val config = ProxyConfig.Builder()
                    .addProxyRule(rule)
                    .build()
                controller.setProxyOverride(config, executor, done)
            } else {
                controller.clearProxyOverride(executor, done)
            }
        }
    }
}
