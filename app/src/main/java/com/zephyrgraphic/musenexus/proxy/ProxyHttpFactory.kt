package com.zephyrgraphic.musenexus.proxy

import okhttp3.Credentials
import okhttp3.OkHttpClient
import java.net.Authenticator
import java.net.InetSocketAddress
import java.net.PasswordAuthentication
import java.net.Proxy
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Per-request / per-account OkHttpClient factory with true per-account proxy
 * isolation (HTTP, HTTPS, and SOCKS5 with optional credentials).
 *
 * Unlike AndroidX WebView ProxyController (which is app-wide), OkHttp binds
 * its Proxy instance directly to each client — allowing native Muse protocol
 * and OpenAI API calls to run concurrently across different proxies safely.
 */
@Singleton
class ProxyHttpFactory @Inject constructor() {

    private val baseClient: OkHttpClient = OkHttpClient.Builder()
        .followRedirects(true)
        .followSslRedirects(true)
        .retryOnConnectionFailure(true)
        .pingInterval(25, TimeUnit.SECONDS)
        .build()

    fun buildClient(
        proxy: ResolvedProxy?,
        connectTimeoutSec: Long = 15L,
        readTimeoutSec: Long = 45L,
        writeTimeoutSec: Long = 20L
    ): OkHttpClient {
        val builder = baseClient.newBuilder()
            .connectTimeout(connectTimeoutSec, TimeUnit.SECONDS)
            .readTimeout(readTimeoutSec, TimeUnit.SECONDS)
            .writeTimeout(writeTimeoutSec, TimeUnit.SECONDS)

        if (proxy != null) {
            val proxyType = if (proxy.scheme == "socks5") Proxy.Type.SOCKS else Proxy.Type.HTTP
            val addr = InetSocketAddress(proxy.host, proxy.port)
            builder.proxy(Proxy(proxyType, addr))

            val user = proxy.username
            if (!user.isNullOrEmpty()) {
                val pass = proxy.password.orEmpty()
                if (proxyType == Proxy.Type.HTTP) {
                    builder.proxyAuthenticator { _, response ->
                        if (response.request.header("Proxy-Authorization") != null) {
                            null
                        } else {
                            response.request.newBuilder()
                                .header("Proxy-Authorization", Credentials.basic(user, pass))
                                .build()
                        }
                    }
                } else {
                    SocksCredentialRegistry.register(proxy.host, proxy.port, user, pass)
                }
            }
        }
        return builder.build()
    }

    private object SocksCredentialRegistry {
        private val installed = AtomicBoolean(false)
        private val byHostPort = ConcurrentHashMap<String, PasswordAuthentication>()
        @Volatile
        private var latestFallback: PasswordAuthentication? = null

        fun register(host: String, port: Int, username: String, password: String) {
            val auth = PasswordAuthentication(username, password.toCharArray())
            byHostPort["${host.lowercase()}:$port"] = auth
            latestFallback = auth
            if (installed.compareAndSet(false, true)) {
                Authenticator.setDefault(object : Authenticator() {
                    override fun getPasswordAuthentication(): PasswordAuthentication? {
                        val reqHost = requestingHost?.lowercase().orEmpty()
                        val key = "$reqHost:$requestingPort"
                        return byHostPort[key]
                            ?: byHostPort.entries.firstOrNull { it.key.endsWith(":$requestingPort") }?.value
                            ?: latestFallback
                    }
                })
            }
        }
    }
}
