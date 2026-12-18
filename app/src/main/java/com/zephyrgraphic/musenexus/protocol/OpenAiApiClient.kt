package com.zephyrgraphic.musenexus.protocol

import com.zephyrgraphic.musenexus.proxy.ProxyHttpFactory
import com.zephyrgraphic.musenexus.proxy.ResolvedProxy
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Native OpenAI-Compatible Chat Completions & Models client (v3.0).
 * Supports Gemini (OpenAI-compat), DeepSeek, OpenAI, OpenRouter, Ollama, and custom gateways
 * with true per-account proxy routing and real-time SSE streaming.
 */
@Singleton
class OpenAiApiClient @Inject constructor(
    private val httpFactory: ProxyHttpFactory
) {
    data class ChatMessage(
        val role: String, // system, user, assistant
        val content: String
    )

    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    suspend fun fetchModels(
        baseUrl: String,
        apiKey: String?,
        proxy: ResolvedProxy?
    ): Result<List<String>> = withContext(Dispatchers.IO) {
        val cleanBase = normalizeBaseUrl(baseUrl)
        if (cleanBase.isEmpty()) {
            return@withContext Result.failure(IllegalArgumentException("Base URL API belum diisi"))
        }
        runCatching {
            val client = httpFactory.buildClient(proxy, connectTimeoutSec = 15L, readTimeoutSec = 20L)
            val reqBuilder = Request.Builder()
                .url("$cleanBase/models")
                .header("Accept", "application/json")
                .get()
            if (!apiKey.isNullOrBlank()) {
                reqBuilder.header("Authorization", "Bearer ${apiKey.trim()}")
            }
            client.newCall(reqBuilder.build()).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    error("HTTP ${resp.code}: ${extractApiError(body)}")
                }
                val root = MiniJson.parseOrNull(body)
                val items = root?.asObj()?.arr("data")?.items
                    ?: root?.asArr()?.items
                    ?: emptyList()
                items.mapNotNull { it.asObj()?.str("id")?.trim()?.takeIf { id -> id.isNotEmpty() } }
                    .distinct()
                    .sorted()
            }
        }
    }

    suspend fun streamChatCompletion(
        baseUrl: String,
        apiKey: String?,
        model: String,
        systemPrompt: String?,
        history: List<ChatMessage>,
        proxy: ResolvedProxy?,
        onChunk: suspend (String) -> Unit = {}
    ): Result<String> = withContext(Dispatchers.IO) {
        val cleanBase = normalizeBaseUrl(baseUrl)
        if (cleanBase.isEmpty()) {
            return@withContext Result.failure(IllegalArgumentException("Base URL API belum diisi"))
        }
        val cleanModel = model.trim()
        if (cleanModel.isEmpty()) {
            return@withContext Result.failure(IllegalArgumentException("Model API belum dipilih"))
        }

        runCatching {
            val msgs = buildList {
                if (!systemPrompt.isNullOrBlank()) {
                    add(MiniJson.obj("role" to "system", "content" to systemPrompt.trim()))
                }
                for (m in history) {
                    add(MiniJson.obj("role" to m.role, "content" to m.content))
                }
            }
            val payload = MiniJson.obj(
                "model" to cleanModel,
                "messages" to JsonVal.Arr(msgs),
                "stream" to true
            ).toJsonString()

            val client = httpFactory.buildClient(
                proxy = proxy,
                connectTimeoutSec = 20L,
                readTimeoutSec = 120L,
                writeTimeoutSec = 30L
            )
            val reqBuilder = Request.Builder()
                .url("$cleanBase/chat/completions")
                .header("Accept", "text/event-stream, application/json")
                .header("Content-Type", "application/json")
                .post(payload.toRequestBody(jsonMediaType))
            if (!apiKey.isNullOrBlank()) {
                reqBuilder.header("Authorization", "Bearer ${apiKey.trim()}")
            }

            client.newCall(reqBuilder.build()).execute().use { resp ->
                if (!resp.isSuccessful) {
                    val errBody = resp.body?.string().orEmpty()
                    error("API HTTP ${resp.code}: ${extractApiError(errBody)}")
                }
                val contentType = resp.header("Content-Type").orEmpty().lowercase()
                val body = resp.body ?: error("Respons API kosong")

                // Non-streaming JSON fallback (some gateways ignore stream=true)
                if (contentType.contains("application/json") && !contentType.contains("event-stream")) {
                    val raw = body.string()
                    val text = extractNonStreamReply(raw)
                        ?: error("Format respons JSON API tidak dikenali")
                    onChunk(text)
                    return@use text
                }

                // Standard OpenAI SSE stream
                val source = body.source()
                val acc = StringBuilder()
                val rawFallback = StringBuilder()
                var lastEmitAt = 0L
                while (!source.exhausted()) {
                    currentCoroutineContext().ensureActive()
                    val line = source.readUtf8Line() ?: break
                    val trimmed = line.trim()
                    if (trimmed.isEmpty()) continue
                    if (trimmed.startsWith("data:")) {
                        val data = trimmed.removePrefix("data:").trim()
                        if (data == "[DONE]") break
                        val delta = extractSseDelta(data)
                        if (!delta.isNullOrEmpty()) {
                            acc.append(delta)
                            val now = System.currentTimeMillis()
                            if (now - lastEmitAt >= 65L) {
                                lastEmitAt = now
                                onChunk(acc.toString())
                            }
                        }
                    } else if (acc.isEmpty() && rawFallback.length < 32_768) {
                        rawFallback.append(trimmed)
                    }
                }
                val finalText = if (acc.isNotEmpty()) {
                    acc.toString()
                } else {
                    extractNonStreamReply(rawFallback.toString()).orEmpty()
                }
                if (finalText.isBlank()) {
                    error("Model mengembalikan balasan kosong")
                }
                onChunk(finalText)
                finalText
            }
        }
    }

    internal fun extractSseDelta(jsonLine: String): String? {
        val obj = MiniJson.parseOrNull(jsonLine)?.asObj() ?: return null
        val firstChoice = obj.arr("choices")?.items?.firstOrNull()?.asObj() ?: return null
        val delta = firstChoice.obj("delta")
        val content = delta?.str("content")
        if (!content.isNullOrEmpty()) return content
        return firstChoice.obj("message")?.str("content")
    }

    internal fun extractNonStreamReply(rawJson: String): String? {
        val obj = MiniJson.parseOrNull(rawJson)?.asObj() ?: return null
        val firstChoice = obj.arr("choices")?.items?.firstOrNull()?.asObj() ?: return null
        return firstChoice.obj("message")?.str("content")
            ?: firstChoice.str("text")
    }

    private fun extractApiError(raw: String): String {
        val obj = MiniJson.parseOrNull(raw)?.asObj()
        val nested = obj?.obj("error")?.str("message") ?: obj?.str("message") ?: obj?.str("detail")
        return (nested ?: raw.trim()).take(180).ifEmpty { "Unknown API error" }
    }

    private fun normalizeBaseUrl(raw: String): String =
        raw.trim().trimEnd('/').removeSuffix("/chat/completions")
}
