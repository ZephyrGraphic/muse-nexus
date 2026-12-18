package com.zephyrgraphic.musenexus.protocol

import com.zephyrgraphic.musenexus.proxy.ProxyHttpFactory
import com.zephyrgraphic.musenexus.proxy.ResolvedProxy
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import okio.ByteString.Companion.toByteString
import java.net.URLEncoder
import java.security.MessageDigest
import java.util.ArrayDeque
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicReference
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.random.Random

/**
 * Full native Kotlin + OkHttp port of MAAM's `protocol_muse.rs` (v3.0):
 * - Direct `POST https://muse.ai/api/auth/check`
 * - Real Quota % + Extra Quota + Reset Countdown sync via Next.js RSC Server Action
 * - Direct Hatch VM lease + token + `Noise_XX_25519_AESGCM_SHA256` encrypted WebSocket
 * - Protobuf stream framing for `/chat/subscribe`, `/chat/stream`, and `/approvals`
 * - Safe inline Auto-Approve guarded by [ApprovalSafetyPolicy]
 */
@Singleton
class MuseProtocolClient @Inject constructor(
    private val httpFactory: ProxyHttpFactory
) {
    private val jsonMedia = "application/json; charset=utf-8".toMediaType()
    private val textMedia = "text/plain; charset=utf-8".toMediaType()

    private data class CachedCreds(val creds: MuseGatewayCreds, val expiresAtMs: Long)
    private val credsCache = ConcurrentHashMap<String, CachedCreds>()
    private val subActionIdRef = AtomicReference<String?>(null)

    private fun museRequestBuilder(url: String, cookieHeader: String): Request.Builder =
        Request.Builder()
            .url(url)
            .header("Cookie", cookieHeader)
            .header("Origin", MuseProtocolParser.MUSE_ORIGIN)
            .header("Referer", "${MuseProtocolParser.MUSE_ORIGIN}/")
            .header("Accept", "application/json")
            .header("User-Agent", CHROME_UA)
            .header("sec-ch-ua", "\"Chromium\";v=\"136\", \"Google Chrome\";v=\"136\", \"Not.A/Brand\";v=\"99\"")
            .header("sec-ch-ua-mobile", "?0")
            .header("sec-ch-ua-platform", "\"Android\"")
            .header("sec-fetch-site", "same-origin")
            .header("sec-fetch-mode", "cors")
            .header("sec-fetch-dest", "empty")

    suspend fun authCheck(cookieHeader: String, proxy: ResolvedProxy?): ProtocolOutcome<Boolean> =
        withContext(Dispatchers.IO) {
            if (cookieHeader.isBlank()) {
                return@withContext ProtocolOutcome.NeedsAuth("Cookie Muse belum ada")
            }
            val client = httpFactory.buildClient(proxy, connectTimeoutSec = 15L, readTimeoutSec = 15L)
            val req = museRequestBuilder("${MuseProtocolParser.MUSE_ORIGIN}/api/auth/check", cookieHeader)
                .post("{}".toRequestBody(jsonMedia))
                .build()
            runCatching {
                client.newCall(req).execute().use { resp ->
                    val code = resp.code
                    val body = resp.body?.string().orEmpty()
                    if (code == 401 || code == 403) {
                        return@use ProtocolOutcome.NeedsAuth("Sesi Muse kedaluwarsa (HTTP $code)")
                    }
                    val obj = MiniJson.parseOrNull(body)?.asObj()
                    if (obj != null) {
                        if (obj.bool("ok") == true) {
                            ProtocolOutcome.Ok(true)
                        } else {
                            ProtocolOutcome.NeedsAuth("Sesi Muse belum login")
                        }
                    } else {
                        ProtocolOutcome.FallbackWebView("Respons auth/check tidak dikenali")
                    }
                }
            }.getOrElse { e ->
                ProtocolOutcome.FallbackWebView("Gagal cek auth Muse: ${e.message ?: "network error"}")
            }
        }

    suspend fun fetchAccountStatus(
        cookieHeader: String,
        proxy: ResolvedProxy?
    ): ProtocolOutcome<MuseAccountStatus> = withContext(Dispatchers.IO) {
        when (val auth = authCheck(cookieHeader, proxy)) {
            is ProtocolOutcome.NeedsAuth -> return@withContext auth
            is ProtocolOutcome.FallbackWebView -> return@withContext auth
            is ProtocolOutcome.Ok -> Unit
        }
        val client = httpFactory.buildClient(proxy, connectTimeoutSec = 15L, readTimeoutSec = 15L)
        val currentActionId = subActionIdRef.get() ?: MuseProtocolParser.DEFAULT_MUSE_SUB_ACTION_ID
        var status = postMuseSubAction(client, cookieHeader, currentActionId)
        if (status == null) {
            val freshId = discoverSubActionId(client, cookieHeader)
            if (freshId != null && freshId != currentActionId) {
                subActionIdRef.set(freshId)
                status = postMuseSubAction(client, cookieHeader, freshId)
            }
        }
        ProtocolOutcome.Ok(
            status ?: MuseAccountStatus(
                quotaText = null,
                remainingPercent = null,
                resetText = null,
                extraQuotaText = null
            )
        )
    }

    private fun postMuseSubAction(
        client: OkHttpClient,
        cookieHeader: String,
        actionId: String
    ): MuseAccountStatus? = runCatching {
        val req = museRequestBuilder("${MuseProtocolParser.MUSE_ORIGIN}/", cookieHeader)
            .header("Accept", "text/x-component")
            .header("Content-Type", "text/plain;charset=UTF-8")
            .header("next-action", actionId)
            .post("[{\"includeAgreement\":true}]".toRequestBody(textMedia))
            .build()
        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return@use null
            MuseProtocolParser.parseMuseSubscriptionRsc(resp.body?.string().orEmpty())
        }
    }.getOrNull()

    private fun discoverSubActionId(client: OkHttpClient, cookieHeader: String): String? = runCatching {
        val htmlReq = museRequestBuilder("${MuseProtocolParser.MUSE_ORIGIN}/", cookieHeader).get().build()
        val html = client.newCall(htmlReq).execute().use { if (it.isSuccessful) it.body?.string().orEmpty() else "" }
        if (html.isEmpty()) return@runCatching null
        val scriptPaths = linkedSetOf<String>()
        var idx = 0
        while (scriptPaths.size < 12) {
            val found = html.indexOf("/_next/static/", idx)
            if (found < 0) break
            val end = html.indexOfAny(charArrayOf('"', '\''), found)
            if (end < 0) break
            val path = html.substring(found, end)
            if (path.endsWith(".js")) scriptPaths.add(path)
            idx = end
        }
        for (path in scriptPaths) {
            val jsReq = museRequestBuilder("${MuseProtocolParser.MUSE_ORIGIN}$path", cookieHeader).get().build()
            val js = client.newCall(jsReq).execute().use { if (it.isSuccessful) it.body?.string().orEmpty() else "" }
            val id = MuseProtocolParser.extractSubActionIdFromScript(js)
            if (id != null) return@runCatching id
        }
        null
    }.getOrNull()

    suspend fun fetchGatewayCreds(
        cookieHeader: String,
        proxy: ResolvedProxy?,
        forceRefresh: Boolean = false
    ): ProtocolOutcome<MuseGatewayCreds> = withContext(Dispatchers.IO) {
        val cacheKey = sha256Hex("$cookieHeader|${proxy?.rawExpandedUrl.orEmpty()}")
        val now = System.currentTimeMillis()
        if (forceRefresh) {
            credsCache.remove(cacheKey)
        } else {
            val cached = credsCache[cacheKey]
            if (cached != null && now < cached.expiresAtMs) {
                return@withContext ProtocolOutcome.Ok(cached.creds)
            }
            credsCache.remove(cacheKey)
        }

        val client = httpFactory.buildClient(proxy, connectTimeoutSec = 15L, readTimeoutSec = 20L)
        val deadline = System.currentTimeMillis() + 50_000L
        var leasedVmId: String? = null
        var leasedVmName: String? = null
        var leasedGateway: String? = null
        var fatalStatus: String? = null
        var consecutiveNetErrs = 0

        wakeLoop@ for (round in 0 until 14) {
            if (System.currentTimeMillis() >= deadline - 2000L) break
            if (round % 3 == 0) {
                runCatching {
                    val wakeReq = museRequestBuilder("${MuseProtocolParser.MUSE_ORIGIN}/api/hatch/vm/wake", cookieHeader)
                        .post(MiniJson.obj("retry_count" to round).toJsonString().toRequestBody(jsonMedia))
                        .build()
                    client.newCall(wakeReq).execute().close()
                }
            }
            for (vmType in listOf("standard", "hatch_vm")) {
                if (System.currentTimeMillis() >= deadline - 2000L) break@wakeLoop
                val leaseReq = museRequestBuilder("${MuseProtocolParser.MUSE_ORIGIN}/api/hatch/lease-vm", cookieHeader)
                    .post(MiniJson.obj("vmType" to vmType).toJsonString().toRequestBody(jsonMedia))
                    .build()
                val res = runCatching {
                    client.newCall(leaseReq).execute().use { resp ->
                        resp.code to resp.body?.string().orEmpty()
                    }
                }
                if (res.isFailure) {
                    consecutiveNetErrs++
                    if (consecutiveNetErrs >= 3) break@wakeLoop
                    continue
                }
                consecutiveNetErrs = 0
                val (code, body) = res.getOrThrow()
                if (code == 401 || code == 403) {
                    return@withContext ProtocolOutcome.NeedsAuth("Sesi Muse kedaluwarsa (HTTP $code)")
                }
                if (code !in 200..299) continue
                val obj = MiniJson.parseOrNull(body)?.asObj() ?: continue
                val status = obj.str("status").orEmpty()
                val gw = obj.str("gatewayUrl").orEmpty()
                val vmName = obj.str("vmName").orEmpty()
                val vmId = obj.str("vmId")?.takeIf { it.isNotEmpty() } ?: vmName
                if (status == "assigned" && gw.isNotEmpty() && vmId.isNotEmpty()) {
                    leasedVmId = vmId
                    leasedVmName = vmName.ifEmpty { vmId }
                    leasedGateway = gw
                    break@wakeLoop
                }
                val lowStatus = status.trim().lowercase()
                if (lowStatus in setOf("error", "failed", "disconnected", "suspended", "banned", "denied", "disabled")) {
                    fatalStatus = status.trim()
                    break@wakeLoop
                }
            }
            if (round < 13) delay(1_600L)
        }

        val vmId = leasedVmId ?: return@withContext ProtocolOutcome.FallbackWebView(
            fatalStatus?.let { "Muse VM status $it -> fallback WebView" }
                ?: "Muse VM belum siap -> fallback WebView"
        )
        val vmName = leasedVmName ?: vmId
        val gatewayUrl = leasedGateway ?: MuseProtocolParser.DEFAULT_MUSE_NOISE_WS

        val tokReq = museRequestBuilder("${MuseProtocolParser.MUSE_ORIGIN}/api/hatch/token", cookieHeader)
            .post(MiniJson.obj("vmAddress" to gatewayUrl, "vmName" to vmName).toJsonString().toRequestBody(jsonMedia))
            .build()
        val tokJson = runCatching {
            client.newCall(tokReq).execute().use { resp ->
                if (resp.code == 401 || resp.code == 403) return@withContext ProtocolOutcome.NeedsAuth("Sesi Muse kedaluwarsa")
                if (!resp.isSuccessful) null else MiniJson.parseOrNull(resp.body?.string())?.asObj()
            }
        }.getOrNull() ?: return@withContext ProtocolOutcome.FallbackWebView("Gagal mengambil gateway token Muse")

        val authToken = tokJson.str("token")?.takeIf { it.isNotEmpty() }
            ?: return@withContext ProtocolOutcome.FallbackWebView("Gateway auth_token Muse kosong")

        var notaryToken = tokJson.str("notary_token")?.takeIf { it.isNotEmpty() }
        if (notaryToken == null) {
            runCatching {
                val nReq = museRequestBuilder("${MuseProtocolParser.MUSE_ORIGIN}/api/hatch/noise-notary-token", cookieHeader)
                    .post(MiniJson.obj("vmName" to vmName).toJsonString().toRequestBody(jsonMedia))
                    .build()
                client.newCall(nReq).execute().use { resp ->
                    val nv = MiniJson.parseOrNull(resp.body?.string())?.asObj()
                    notaryToken = (nv?.str("notaryToken") ?: nv?.str("notary_token"))?.takeIf { it.isNotEmpty() }
                }
            }
        }
        if (notaryToken?.startsWith("delegation.") == true) {
            return@withContext ProtocolOutcome.FallbackWebView("CVM confidential butuh attestasi WebView")
        }

        val creds = MuseGatewayCreds(vmId = vmId, gatewayUrl = gatewayUrl, authToken = authToken, notaryToken = notaryToken)
        if (credsCache.size > 64) credsCache.clear()
        credsCache[cacheKey] = CachedCreds(creds, System.currentTimeMillis() + CREDS_CACHE_TTL_MS)
        ProtocolOutcome.Ok(creds)
    }

    private sealed interface WsEvent {
        data object Opened : WsEvent
        data class Binary(val bytes: ByteArray) : WsEvent
        data class Closed(val reason: String) : WsEvent
        data class Failure(val error: String) : WsEvent
    }

    private sealed interface StreamEvent {
        data class Response(val streamId: Long, val status: Long, val body: ByteArray, val endBody: Boolean) : StreamEvent
        data class BodyChunk(val streamId: Long, val data: ByteArray, val endBody: Boolean) : StreamEvent
        data class Reset(val streamId: Long, val code: Long, val reason: String) : StreamEvent
    }

    private class NoiseSession(
        val ws: WebSocket,
        val events: Channel<WsEvent>,
        val transport: NoiseXX.TransportState
    ) {
        var sendNonce = 0L
        var recvNonce = 0L
        var nextStreamId = 2L
        val assemblies = HashMap<Long, MutableMap<Int, ByteArray>>()
        val subLineBuf = StringBuilder()
        val queuedSubLines = ArrayDeque<String>()

        fun allocStreamId(): Long = nextStreamId++

        fun sendRequest(streamId: Long, service: Long, verb: String, path: String, body: ByteArray): Boolean {
            val app = PbWriter()
                .string(1, verb)
                .string(2, path)
                .bytes(3, PbWriter().string(1, "Accept-Encoding").string(2, "identity").finish())
            if (verb != "GET" || body.isNotEmpty()) {
                app.bytes(3, PbWriter().string(1, "content-type").string(2, "application/json").finish())
            }
            if (body.isNotEmpty()) app.bytes(4, body)
            val appBytes = app.bool(5, true).finish()

            val serviceFrame = PbWriter().uint(1, streamId).bytes(2, appBytes).finish()
            val sr = PbWriter()
            if (service != 0L) sr.uint(1, service)
            val serviceReq = sr.bytes(2, serviceFrame).finish()

            val total = ((serviceReq.size + MAX_NOISE_CHUNK - 1) / MAX_NOISE_CHUNK).coerceAtLeast(1)
            val chunkId = Random.nextLong() and Long.MAX_VALUE
            for (i in 0 until total) {
                val start = i * MAX_NOISE_CHUNK
                val end = ((i + 1) * MAX_NOISE_CHUNK).coerceAtMost(serviceReq.size)
                val plain = PbWriter()
                    .uint(1, chunkId)
                    .uint(2, i.toLong())
                    .uint(3, total.toLong())
                    .bytes(4, serviceReq.copyOfRange(start, end))
                    .finish()
                val cipher = transport.encrypt(sendNonce++, plain)
                if (!ws.send(cipher.toByteString())) return false
            }
            return true
        }

        suspend fun readNextEvent(timeoutMs: Long): Result<StreamEvent?> {
            val deadline = System.currentTimeMillis() + timeoutMs
            while (true) {
                val rem = deadline - System.currentTimeMillis()
                if (rem <= 0L) return Result.success(null)
                val ev = withTimeoutOrNull(rem) { events.receive() } ?: return Result.success(null)
                when (ev) {
                    is WsEvent.Opened -> continue
                    is WsEvent.Closed -> return Result.failure(IllegalStateException("Noise WS closed: ${ev.reason}"))
                    is WsEvent.Failure -> return Result.failure(IllegalStateException("Noise WS error: ${ev.error}"))
                    is WsEvent.Binary -> {
                        val plain = runCatching { transport.decrypt(recvNonce++, ev.bytes) }
                            .getOrElse { return Result.failure(it) }
                        val nf = runCatching { PbDecoder.decode(plain) }.getOrNull() ?: continue
                        val chunkId = PbDecoder.get(nf, 1)?.intVal ?: 0L
                        val idx = (PbDecoder.get(nf, 2)?.intVal ?: 0L).toInt()
                        val total = (PbDecoder.get(nf, 3)?.intVal ?: 1L).toInt()
                        val part = PbDecoder.get(nf, 4)?.bytesVal ?: ByteArray(0)

                        val whole = if (total <= 1) {
                            part
                        } else {
                            val map = assemblies.getOrPut(chunkId) { HashMap() }
                            map[idx] = part
                            if (map.size < total) continue
                            val totalLen = (0 until total).sumOf { map[it]?.size ?: 0 }
                            val joined = ByteArray(totalLen)
                            var offset = 0
                            for (i in 0 until total) {
                                val slice = map[i] ?: continue
                                slice.copyInto(joined, offset)
                                offset += slice.size
                            }
                            assemblies.remove(chunkId)
                            joined
                        }

                        val sr = runCatching { PbDecoder.decode(whole) }.getOrNull() ?: continue
                        val sfBytes = PbDecoder.get(sr, 1)?.bytesVal ?: continue
                        val sf = runCatching { PbDecoder.decode(sfBytes) }.getOrNull() ?: continue
                        val streamId = PbDecoder.get(sf, 1)?.intVal ?: 0L

                        PbDecoder.get(sf, 3)?.bytesVal?.let { rBytes ->
                            val rf = runCatching { PbDecoder.decode(rBytes) }.getOrNull() ?: return@let
                            val status = PbDecoder.get(rf, 1)?.intVal ?: 200L
                            val body = PbDecoder.get(rf, 3)?.bytesVal ?: ByteArray(0)
                            val endBody = (PbDecoder.get(rf, 4)?.intVal ?: 0L) != 0L
                            return Result.success(StreamEvent.Response(streamId, status, body, endBody))
                        }
                        PbDecoder.get(sf, 4)?.bytesVal?.let { bcBytes ->
                            val bf = runCatching { PbDecoder.decode(bcBytes) }.getOrNull() ?: return@let
                            val data = PbDecoder.get(bf, 1)?.bytesVal ?: ByteArray(0)
                            val endBody = (PbDecoder.get(bf, 2)?.intVal ?: 0L) != 0L
                            return Result.success(StreamEvent.BodyChunk(streamId, data, endBody))
                        }
                        PbDecoder.get(sf, 5)?.bytesVal?.let { rstBytes ->
                            val rst = runCatching { PbDecoder.decode(rstBytes) }.getOrNull() ?: return@let
                            val code = PbDecoder.get(rst, 1)?.intVal ?: 0L
                            val reason = PbDecoder.get(rst, 2)?.bytesVal?.decodeToString().orEmpty()
                            return Result.success(StreamEvent.Reset(streamId, code, reason))
                        }
                    }
                }
            }
        }

        fun pushSubBytes(bytes: ByteArray) {
            if (bytes.isEmpty()) return
            subLineBuf.append(bytes.decodeToString())
            while (true) {
                val nl = subLineBuf.indexOf('\n')
                if (nl < 0) break
                val line = subLineBuf.substring(0, nl).trim()
                subLineBuf.delete(0, nl + 1)
                if (line.isNotEmpty()) queuedSubLines.addLast(line)
            }
            val rem = subLineBuf.toString().trim()
            if (rem.endsWith("}") && MiniJson.parseOrNull(rem) != null) {
                subLineBuf.setLength(0)
                queuedSubLines.addLast(rem)
            }
        }

        suspend fun unaryJson(service: Long, verb: String, path: String, body: ByteArray, timeoutMs: Long): Pair<Long, JsonVal?>? {
            val sid = allocStreamId()
            if (!sendRequest(sid, service, verb, path, body)) return null
            val out = java.io.ByteArrayOutputStream()
            var status = 200L
            val deadline = System.currentTimeMillis() + timeoutMs
            while (System.currentTimeMillis() < deadline) {
                val rem = (deadline - System.currentTimeMillis()).coerceAtLeast(100L)
                val ev = readNextEvent(rem).getOrNull() ?: return null
                when (ev) {
                    is StreamEvent.Response -> {
                        if (ev.streamId == sid) {
                            status = ev.status
                            out.write(ev.body)
                            if (ev.endBody) break
                        } else {
                            pushSubBytes(ev.body)
                        }
                    }
                    is StreamEvent.BodyChunk -> {
                        if (ev.streamId == sid) {
                            out.write(ev.data)
                            if (ev.endBody) break
                        } else {
                            pushSubBytes(ev.data)
                        }
                    }
                    is StreamEvent.Reset -> {
                        if (ev.streamId == sid) return null
                    }
                }
            }
            val bytes = out.toByteArray()
            val parsed = if (bytes.isEmpty()) null else MiniJson.parseOrNull(bytes.decodeToString())
            return status to parsed
        }
    }

    private suspend fun openNoiseSession(
        cookieHeader: String,
        proxy: ResolvedProxy?
    ): ProtocolOutcome<NoiseSession> {
        val wsClient = httpFactory.buildClient(proxy, connectTimeoutSec = 15L, readTimeoutSec = 0L, writeTimeoutSec = 20L)
        var lastErr: String? = null
        var openedWs: WebSocket? = null
        var openedChan: Channel<WsEvent>? = null

        for (attempt in 0 until 2) {
            if (attempt > 0) delay(700L)
            val creds = when (val c = fetchGatewayCreds(cookieHeader, proxy, forceRefresh = attempt > 0)) {
                is ProtocolOutcome.Ok -> c.value
                is ProtocolOutcome.NeedsAuth -> return c
                is ProtocolOutcome.FallbackWebView -> return c
            }
            val baseWs = if (attempt == 0) {
                MuseProtocolParser.resolveNoiseWsUrl(creds.gatewayUrl)
            } else {
                MuseProtocolParser.DEFAULT_MUSE_NOISE_WS
            }
            val query = buildList {
                add("vm_id=${urlEnc(creds.vmId)}")
                add("auth_token=${urlEnc(creds.authToken)}")
                creds.notaryToken?.let { add("notary_token=${urlEnc(it)}") }
                add("app_id=hatch-web")
                add("request_id=${UUID.randomUUID()}")
            }.joinToString("&")
            val fullWsUrl = "$baseWs?$query"

            val chan = Channel<WsEvent>(Channel.UNLIMITED)
            val wsReq = Request.Builder()
                .url(fullWsUrl)
                .header("Origin", MuseProtocolParser.MUSE_ORIGIN)
                .header("User-Agent", CHROME_UA)
                .build()
            val ws = wsClient.newWebSocket(wsReq, object : WebSocketListener() {
                override fun onOpen(webSocket: WebSocket, response: Response) {
                    chan.trySend(WsEvent.Opened)
                }
                override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
                    chan.trySend(WsEvent.Binary(bytes.toByteArray()))
                }
                override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                    chan.trySend(WsEvent.Closed("$code $reason"))
                }
                override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                    chan.trySend(WsEvent.Failure(t.message ?: "WS failure"))
                }
            })

            val first = withTimeoutOrNull(12_000L) { chan.receive() }
            if (first is WsEvent.Opened) {
                openedWs = ws
                openedChan = chan
                break
            } else {
                lastErr = when (first) {
                    is WsEvent.Failure -> first.error
                    is WsEvent.Closed -> first.reason
                    else -> "Timeout koneksi Noise WS"
                }
                ws.cancel()
                chan.close()
            }
        }

        val ws = openedWs ?: return ProtocolOutcome.FallbackWebView(lastErr ?: "Noise WS gagal terhubung")
        val chan = openedChan ?: return ProtocolOutcome.FallbackWebView(lastErr ?: "Noise WS gagal terhubung")

        val hs = NoiseXX.InitiatorHandshake()
        val msg1 = hs.writeMessage1()
        if (!ws.send(msg1.toByteString())) {
            ws.cancel(); chan.close()
            return ProtocolOutcome.FallbackWebView("Gagal kirim Noise Msg1")
        }

        val msg2Event = withTimeoutOrNull(15_000L) { chan.receive() }
        val msg2Bytes = (msg2Event as? WsEvent.Binary)?.bytes ?: run {
            ws.cancel(); chan.close()
            return ProtocolOutcome.FallbackWebView("Gagal baca Noise Msg2")
        }
        val payload2 = runCatching { hs.readMessage2(msg2Bytes) }.getOrElse {
            ws.cancel(); chan.close()
            return ProtocolOutcome.FallbackWebView("Dekripsi Noise Msg2 gagal: ${it.message}")
        }
        if (payload2.decodeToString().contains("confidential", ignoreCase = true)) {
            ws.cancel(); chan.close()
            return ProtocolOutcome.FallbackWebView("Muse CVM confidential butuh WebView")
        }

        val (msg3, transport) = runCatching { hs.writeMessage3AndSplit() }.getOrElse {
            ws.cancel(); chan.close()
            return ProtocolOutcome.FallbackWebView("Noise Msg3 gagal: ${it.message}")
        }
        if (!ws.send(msg3.toByteString())) {
            ws.cancel(); chan.close()
            return ProtocolOutcome.FallbackWebView("Gagal kirim Noise Msg3")
        }

        return ProtocolOutcome.Ok(NoiseSession(ws, chan, transport))
    }

    suspend fun sendAndStreamReply(
        cookieHeader: String,
        proxy: ResolvedProxy?,
        prompt: String,
        autoApproveEnabled: Boolean,
        onChunk: suspend (String) -> Unit = {},
        onStatus: suspend (String) -> Unit = {}
    ): ProtocolOutcome<String> = withContext(Dispatchers.IO) {
        if (cookieHeader.isBlank()) {
            return@withContext ProtocolOutcome.NeedsAuth("Cookie Muse kosong — silakan login atau import cookie")
        }
        onStatus("Menghubungkan jalur Noise Muse...")
        val session = when (val opened = openNoiseSession(cookieHeader, proxy)) {
            is ProtocolOutcome.Ok -> opened.value
            is ProtocolOutcome.NeedsAuth -> return@withContext opened
            is ProtocolOutcome.FallbackWebView -> return@withContext opened
        }

        try {
            val subBody = MiniJson.obj("delta_stream" to true).toJsonString().toByteArray(Charsets.UTF_8)
            if (!session.sendRequest(1L, SERVICE_DAEMON, "POST", "/chat/subscribe", subBody)) {
                return@withContext ProtocolOutcome.FallbackWebView("Gagal subscribe chat Muse")
            }
            // Brief subscribe ack read
            val ackDeadline = System.currentTimeMillis() + 1_500L
            while (System.currentTimeMillis() < ackDeadline) {
                val ev = session.readNextEvent(400L).getOrNull() ?: break
                when (ev) {
                    is StreamEvent.Response -> {
                        session.pushSubBytes(ev.body)
                        if (ev.streamId == 1L) break
                    }
                    is StreamEvent.BodyChunk -> session.pushSubBytes(ev.data)
                    is StreamEvent.Reset -> if (ev.streamId == 1L) break
                }
            }

            val nodeId = UUID.randomUUID().toString()
            val chatBody = MiniJson.obj(
                "items" to MiniJson.arr(MiniJson.obj("type" to "text", "text" to prompt)),
                "node_id" to nodeId,
                "capabilities" to MiniJson.arr("delta_stream")
            ).toJsonString().toByteArray(Charsets.UTF_8)

            val chatSid = session.allocStreamId()
            onStatus("Mengirim prompt ke Muse...")
            if (!session.sendRequest(chatSid, SERVICE_DAEMON, "POST", "/chat/stream", chatBody)) {
                return@withContext ProtocolOutcome.FallbackWebView("Gagal kirim /chat/stream")
            }

            val reply = StringBuilder()
            val handledApprovals = HashSet<String>()
            val overallDeadline = System.currentTimeMillis() + 150_000L
            var sawMessageDone = false
            var settleDeadlineMs: Long? = null
            var lastEmitMs = 0L

            while (System.currentTimeMillis() < overallDeadline) {
                // Drain parsed JSON lines from /chat/subscribe first
                while (session.queuedSubLines.isNotEmpty()) {
                    val line = session.queuedSubLines.removeFirst()
                    val obj = MiniJson.parseOrNull(line)?.asObj() ?: continue
                    val event = obj.str("event").orEmpty()
                    val streamLane = obj.str("stream_lane").orEmpty()
                    val payload = obj.obj("payload") ?: obj

                    if (streamLane.equals("subagent", ignoreCase = true)) continue

                    when (event) {
                        "delta.text_append" -> {
                            val text = payload.str("text").orEmpty()
                            if (text.isNotEmpty()) {
                                reply.append(text)
                                settleDeadlineMs = null
                                val now = System.currentTimeMillis()
                                if (now - lastEmitMs >= 70L) {
                                    lastEmitMs = now
                                    onChunk(reply.toString())
                                }
                            }
                        }
                        "delta.message_done", "message.done" -> {
                            sawMessageDone = true
                            val hasPending = payload.bool("is_background") == true ||
                                !payload.str("background_job_id").isNullOrEmpty()
                            if (!hasPending && reply.isNotBlank()) {
                                settleDeadlineMs = System.currentTimeMillis() + 2_000L
                            }
                        }
                        "message.created", "message.updated" -> {
                            val role = (payload.str("role") ?: payload.str("author_role")).orEmpty()
                            val content = payload.str("content") ?: payload.str("text")
                            if (role.equals("assistant", ignoreCase = true) && !content.isNullOrBlank() && reply.isEmpty()) {
                                reply.append(content)
                                onChunk(reply.toString())
                            }
                        }
                        "agent.status" -> {
                            val code = (payload.str("activity_code") ?: payload.str("status")).orEmpty().lowercase()
                            if (code.contains("approval") || code.contains("waiting_for_user")) {
                                handleApprovalsInline(session, handledApprovals, autoApproveEnabled, onStatus)
                            } else if (code in IDLE_ACTIVITY_CODES && reply.isNotBlank()) {
                                onChunk(reply.toString())
                                return@withContext ProtocolOutcome.Ok(reply.toString().trim())
                            }
                        }
                    }
                }

                val settleAt = settleDeadlineMs
                if (settleAt != null && System.currentTimeMillis() >= settleAt && reply.isNotBlank()) {
                    onChunk(reply.toString())
                    return@withContext ProtocolOutcome.Ok(reply.toString().trim())
                }

                val waitMs = if (settleAt != null) {
                    (settleAt - System.currentTimeMillis()).coerceIn(150L, 1_000L)
                } else {
                    1_500L
                }
                val nextRes = session.readNextEvent(waitMs)
                if (nextRes.isFailure) {
                    if (reply.isNotBlank()) {
                        onChunk(reply.toString())
                        return@withContext ProtocolOutcome.Ok(reply.toString().trim())
                    }
                    return@withContext ProtocolOutcome.FallbackWebView(
                        nextRes.exceptionOrNull()?.message ?: "Koneksi Noise terputus"
                    )
                }
                when (val ev = nextRes.getOrNull()) {
                    null -> {
                        if (sawMessageDone && reply.isNotBlank()) {
                            onChunk(reply.toString())
                            return@withContext ProtocolOutcome.Ok(reply.toString().trim())
                        }
                    }
                    is StreamEvent.Response -> {
                        if (ev.streamId == chatSid && ev.status !in 200L..299L) {
                            return@withContext ProtocolOutcome.FallbackWebView("Muse /chat/stream HTTP ${ev.status}")
                        }
                        session.pushSubBytes(ev.body)
                    }
                    is StreamEvent.BodyChunk -> session.pushSubBytes(ev.data)
                    is StreamEvent.Reset -> {
                        if (ev.streamId == chatSid && reply.isEmpty()) {
                            return@withContext ProtocolOutcome.FallbackWebView("Muse stream reset (${ev.code}): ${ev.reason}")
                        }
                    }
                }
            }

            if (reply.isNotBlank()) {
                onChunk(reply.toString())
                ProtocolOutcome.Ok(reply.toString().trim())
            } else {
                ProtocolOutcome.FallbackWebView("Timeout menunggu balasan native Muse")
            }
        } finally {
            runCatching { session.ws.close(1000, "done") }
            session.events.close()
        }
    }

    private suspend fun handleApprovalsInline(
        session: NoiseSession,
        handledIds: MutableSet<String>,
        autoApproveEnabled: Boolean,
        onStatus: suspend (String) -> Unit
    ) {
        val resp = session.unaryJson(SERVICE_SENTINEL, "GET", "/approvals", ByteArray(0), 6_000L) ?: return
        val (status, json) = resp
        if (status !in 200L..299L || json == null) return
        val obj = json.asObj()
        val arr = obj?.arr("pending_approvals")?.items
            ?: obj?.arr("pending")?.items
            ?: obj?.arr("approvals")?.items
            ?: obj?.arr("items")?.items
            ?: obj?.obj("data")?.arr("pending_approvals")?.items
            ?: json.asArr()?.items
            ?: return

        for (item in arr) {
            val row = item.asObj() ?: continue
            val st = row.str("status").orEmpty().lowercase()
            if (st.isNotEmpty() && st !in setOf("pending", "waiting", "awaiting_decision", "open")) continue
            val aid = (row.str("approval_id") ?: row.str("approvalId") ?: row.str("id"))?.trim().orEmpty()
            if (aid.isEmpty() || !handledIds.add(aid)) continue
            if ('/' in aid || '?' in aid || '#' in aid || ".." in aid) continue

            val disp = row.obj("display")
            val title = disp?.str("title") ?: disp?.str("heading") ?: row.str("title").orEmpty()
            val desc = disp?.str("summary") ?: disp?.str("description") ?: row.str("summary") ?: row.str("command").orEmpty()
            val summary = listOf(title, desc).filter { it.isNotBlank() }.joinToString(": ").ifEmpty { "Izin alat Muse" }
            val decisions = row.arr("decision_options")?.items?.mapNotNull {
                it.asObj()?.str("decision") ?: it.asObj()?.str("id") ?: it.asStr()
            }.orEmpty()

            val eval = ApprovalSafetyPolicy.evaluate(summary, row.str("command") ?: row.str("destination"), decisions)
            val wireDecision = if (autoApproveEnabled && eval.shouldAutoApprove) eval.wireDecision else "deny"
            onStatus(if (wireDecision == "deny") "Blokir izin sensitif: ${summary.take(40)}" else "Auto-approve aman: ${summary.take(40)}")

            val decideMap = linkedMapOf<String, Any?>(
                "approval_id" to aid,
                "decision" to wireDecision,
                "notification_channel" to "ui"
            )
            row.long("message_revision")?.let { decideMap["expected_message_revision"] = it }
            val bodyBytes = MiniJson.wrap(decideMap).toJsonString().toByteArray(Charsets.UTF_8)
            session.unaryJson(SERVICE_SENTINEL, "POST", "/approvals/$aid/decide", bodyBytes, 6_000L)
        }
    }

    private fun urlEnc(value: String): String = URLEncoder.encode(value, "UTF-8")

    private fun sha256Hex(raw: String): String =
        MessageDigest.getInstance("SHA-256").digest(raw.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }

    private companion object {
        const val SERVICE_DAEMON = 0L
        const val SERVICE_SENTINEL = 1L
        const val MAX_NOISE_CHUNK = 60_000
        const val CREDS_CACHE_TTL_MS = 240_000L
        const val CHROME_UA = "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/136.0.0.0 Mobile Safari/537.36"
        val IDLE_ACTIVITY_CODES = setOf("idle", "ready", "completed", "done", "finished")
    }
}
