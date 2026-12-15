package com.zephyrgraphic.musenexus.protocol

import com.zephyrgraphic.musenexus.data.webview.CalibrationConfig

/**
 * Verified DOM site adapters (ported from `site_adapters.rs`) and quick provider
 * presets for OpenAI-Compatible APIs & Custom Isolated Sites (v3.0).
 */
object SiteAdapterPresets {

    data class ApiPreset(
        val id: String,
        val label: String,
        val baseUrl: String,
        val defaultModel: String
    )

    data class CustomSitePreset(
        val id: String,
        val label: String,
        val url: String
    )

    val API_PRESETS = listOf(
        ApiPreset("gemini", "Gemini (OpenAI-Compat)", "https://generativelanguage.googleapis.com/v1beta/openai", "gemini-2.5-flash"),
        ApiPreset("deepseek", "DeepSeek", "https://api.deepseek.com/v1", "deepseek-chat"),
        ApiPreset("openai", "OpenAI", "https://api.openai.com/v1", "gpt-4o-mini"),
        ApiPreset("openrouter", "OpenRouter", "https://openrouter.ai/api/v1", "openai/gpt-4o-mini"),
        ApiPreset("ollama", "Ollama Lokal", "http://127.0.0.1:11434/v1", "llama3.2")
    )

    val CUSTOM_SITE_PRESETS = listOf(
        CustomSitePreset("chatgpt", "ChatGPT", "https://chatgpt.com"),
        CustomSitePreset("claude", "Claude", "https://claude.ai"),
        CustomSitePreset("gemini_web", "Gemini Web", "https://gemini.google.com"),
        CustomSitePreset("grok", "Grok", "https://grok.com")
    )

    /** Returns host-specific verified selectors merged with user's base calibration. */
    fun resolveCalibrationForUrl(url: String?, base: CalibrationConfig): CalibrationConfig {
        val host = extractHost(url).lowercase()
        return when {
            host.endsWith("muse.ai") -> base.copy(
                inputSelector = base.inputSelector.ifBlank {
                    "textarea[placeholder*=\"message\" i], textarea[placeholder*=\"消息\"], textarea, [contenteditable=\"true\"]"
                },
                messageSelector = base.messageSelector.ifBlank {
                    "[data-message-author-role=\"assistant\"], [data-testid*=\"assistant\" i], [data-testid=\"message-list\"] article, article"
                }
            )
            host.endsWith("chatgpt.com") || host.endsWith("openai.com") -> base.copy(
                baseUrl = url ?: "https://chatgpt.com",
                inputSelector = "#prompt-textarea, textarea[data-id], div[contenteditable=\"true\"]",
                sendButtonSelector = "button[data-testid=\"send-button\"], button[aria-label*=\"Send\" i]",
                stopButtonSelector = "button[data-testid=\"stop-button\"], button[aria-label*=\"Stop\" i]",
                messageSelector = "[data-message-author-role=\"assistant\"], article[data-testid*=\"conversation-turn\"]"
            )
            host.endsWith("claude.ai") -> base.copy(
                baseUrl = url ?: "https://claude.ai",
                inputSelector = "div.ProseMirror[contenteditable=\"true\"], [contenteditable=\"true\"]",
                sendButtonSelector = "button[aria-label*=\"Send\" i], button[type=\"submit\"]",
                stopButtonSelector = "button[aria-label*=\"Stop\" i]",
                messageSelector = "[data-testid*=\"assistant\" i], .font-claude-message, [class*=\"prose\" i]"
            )
            host.endsWith("gemini.google.com") -> base.copy(
                baseUrl = url ?: "https://gemini.google.com",
                inputSelector = "rich-textarea .ql-editor, [contenteditable=\"true\"], textarea",
                sendButtonSelector = "button[aria-label*=\"Send\" i], button[aria-label*=\"Kirim\" i], button.send-button",
                stopButtonSelector = "button[aria-label*=\"Stop\" i]",
                messageSelector = "model-response .markdown, message-content, [class*=\"response-content\" i]"
            )
            host.endsWith("grok.com") || host.endsWith("x.com") -> base.copy(
                baseUrl = url ?: "https://grok.com",
                inputSelector = "textarea, [contenteditable=\"true\"]",
                sendButtonSelector = "button[aria-label*=\"Send\" i], button[type=\"submit\"]",
                stopButtonSelector = "button[aria-label*=\"Stop\" i]",
                messageSelector = "[data-testid*=\"message\" i], [class*=\"message\" i], article"
            )
            else -> base
        }
    }

    fun extractHost(url: String?): String {
        if (url.isNullOrBlank()) return ""
        val noScheme = url.trim().substringAfter("://", url.trim())
        return noScheme.substringBefore("/").substringBefore("?").substringBefore(":").lowercase()
    }
}
