package com.zephyrgraphic.musenexus.data.export

import com.zephyrgraphic.musenexus.data.local.AccountEntity
import com.zephyrgraphic.musenexus.ui.groupchat.PromptInjector

data class ExportedAccount(val displayName: String, val email: String?)

/**
 * F-09 export/import of the account list as JSON.
 *
 * SECURITY RULE (PRD F-09): the export contains display names and emails
 * ONLY - never cookies, sessions, or credentials (those never leave the
 * WebView profiles anyway). Importing creates fresh accounts with new
 * empty profiles; each account must log in again on the new device.
 */
object AccountConfigExporter {

    fun toJson(accounts: List<AccountEntity>): String {
        val items = accounts.joinToString(",\n") { account ->
            val emailPart = account.email?.let { ", \"email\": ${PromptInjector.quoteJson(it)}" } ?: ""
            "    {\"displayName\": ${PromptInjector.quoteJson(account.displayName)}$emailPart}"
        }
        return "{\n  \"app\": \"muse-nexus\",\n  \"version\": 1,\n  \"accounts\": [\n$items\n  ]\n}"
    }

    fun parseJson(json: String): List<ExportedAccount> {
        if (!json.contains("\"accounts\"")) return emptyList()
        val names = fieldValues(json, "displayName")
        val emails = fieldValues(json, "email")
        // Pair names with emails by order of appearance inside each object:
        // split into object chunks first so pairing stays correct.
        val chunks = json.split('{').drop(1)
        val result = mutableListOf<ExportedAccount>()
        for (chunk in chunks) {
            val name = fieldValues(chunk, "displayName").firstOrNull() ?: continue
            val email = fieldValues(chunk, "email").firstOrNull()
            result += ExportedAccount(name, email)
        }
        // Fallback if chunking found nothing but flat fields exist.
        if (result.isEmpty() && names.isNotEmpty()) {
            names.forEachIndexed { i, name -> result += ExportedAccount(name, emails.getOrNull(i)) }
        }
        return result.filter { it.displayName.isNotBlank() }
    }

    private val fieldRegexCache = mutableMapOf<String, Regex>()

    private fun fieldValues(text: String, field: String): List<String> {
        val regex = fieldRegexCache.getOrPut(field) {
            Regex("\"" + Regex.escape(field) + "\"\\s*:\\s*\"((?:[^\"\\\\]|\\\\.)*)\"")
        }
        return regex.findAll(text).map { unescape(it.groupValues[1]) }.toList()
    }

    private fun unescape(value: String): String {
        val sb = StringBuilder(value.length)
        var i = 0
        while (i < value.length) {
            val c = value[i]
            if (c.code == 92 && i + 1 < value.length) { // backslash
                when (value[i + 1]) {
                    'n' -> sb.append('\n')
                    'r' -> sb.append('\r')
                    't' -> sb.append('\t')
                    '"' -> sb.append('"')
                    '\\' -> sb.append('\\')
                    '/' -> sb.append('/')
                    else -> sb.append(value[i + 1])
                }
                i += 2
            } else {
                sb.append(c)
                i++
            }
        }
        return sb.toString()
    }
}
