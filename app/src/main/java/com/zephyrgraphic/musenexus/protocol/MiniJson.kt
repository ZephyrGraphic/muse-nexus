package com.zephyrgraphic.musenexus.protocol

import com.zephyrgraphic.musenexus.ui.groupchat.PromptInjector

/**
 * Pure-Kotlin JSON DOM parser & serializer (zero org.json dependency) so all
 * Muse protocol, OpenAI SSE, Cookie JSON, and Commander dispatch parsers run
 * cleanly in local JVM unit tests as well as Android runtime.
 */
sealed class JsonVal {
    data class Obj(val map: Map<String, JsonVal>) : JsonVal() {
        operator fun get(key: String): JsonVal? = map[key]
        fun str(key: String): String? = (map[key] as? Str)?.value
        fun num(key: String): Double? = (map[key] as? Num)?.value
        fun long(key: String): Long? = (map[key] as? Num)?.value?.toLong()
        fun bool(key: String): Boolean? = (map[key] as? Bool)?.value
        fun obj(key: String): Obj? = map[key] as? Obj
        fun arr(key: String): Arr? = map[key] as? Arr
    }
    data class Arr(val items: List<JsonVal>) : JsonVal()
    data class Str(val value: String) : JsonVal()
    data class Num(val value: Double) : JsonVal()
    data class Bool(val value: Boolean) : JsonVal()
    data object Null : JsonVal()

    fun asObj(): Obj? = this as? Obj
    fun asArr(): Arr? = this as? Arr
    fun asStr(): String? = (this as? Str)?.value
    fun asNum(): Double? = (this as? Num)?.value
    fun asBool(): Boolean? = (this as? Bool)?.value

    fun toJsonString(): String = when (this) {
        is Obj -> map.entries.joinToString(",", "{", "}") { (k, v) ->
            "${PromptInjector.quoteJson(k)}:${v.toJsonString()}"
        }
        is Arr -> items.joinToString(",", "[", "]") { it.toJsonString() }
        is Str -> PromptInjector.quoteJson(value)
        is Num -> {
            val l = value.toLong()
            if (value == l.toDouble()) l.toString() else value.toString()
        }
        is Bool -> if (value) "true" else "false"
        Null -> "null"
    }
}

object MiniJson {

    fun obj(vararg pairs: Pair<String, Any?>): JsonVal.Obj {
        val m = linkedMapOf<String, JsonVal>()
        for ((k, v) in pairs) {
            m[k] = wrap(v)
        }
        return JsonVal.Obj(m)
    }

    fun arr(vararg items: Any?): JsonVal.Arr = JsonVal.Arr(items.map { wrap(it) })

    fun wrap(v: Any?): JsonVal = when (v) {
        null -> JsonVal.Null
        is JsonVal -> v
        is String -> JsonVal.Str(v)
        is Boolean -> JsonVal.Bool(v)
        is Number -> JsonVal.Num(v.toDouble())
        is List<*> -> JsonVal.Arr(v.map { wrap(it) })
        is Map<*, *> -> JsonVal.Obj(v.entries.associate { it.key.toString() to wrap(it.value) })
        else -> JsonVal.Str(v.toString())
    }

    fun parseOrNull(raw: String?): JsonVal? {
        if (raw.isNullOrBlank()) return null
        return runCatching { Parser(raw).parseRoot() }.getOrNull()
    }

    private class Parser(private val s: String) {
        private var pos = 0
        private val len = s.length

        fun parseRoot(): JsonVal {
            skipWs()
            val v = parseValue()
            skipWs()
            if (pos != len) throw IllegalArgumentException("Trailing chars at $pos")
            return v
        }

        private fun skipWs() {
            while (pos < len && s[pos].isWhitespace()) pos++
        }

        private fun parseValue(): JsonVal {
            skipWs()
            if (pos >= len) throw IllegalArgumentException("Unexpected EOF")
            return when (s[pos]) {
                '{' -> parseObj()
                '[' -> parseArr()
                '"' -> JsonVal.Str(parseStr())
                't' -> expect("true", JsonVal.Bool(true))
                'f' -> expect("false", JsonVal.Bool(false))
                'n' -> expect("null", JsonVal.Null)
                else -> parseNum()
            }
        }

        private fun expect(lit: String, value: JsonVal): JsonVal {
            if (s.regionMatches(pos, lit, 0, lit.length)) {
                pos += lit.length
                return value
            }
            throw IllegalArgumentException("Expected $lit at $pos")
        }

        private fun parseObj(): JsonVal.Obj {
            pos++ // '{'
            val map = linkedMapOf<String, JsonVal>()
            skipWs()
            if (pos < len && s[pos] == '}') {
                pos++
                return JsonVal.Obj(map)
            }
            while (true) {
                skipWs()
                if (pos >= len || s[pos] != '"') throw IllegalArgumentException("Expected key at $pos")
                val key = parseStr()
                skipWs()
                if (pos >= len || s[pos] != ':') throw IllegalArgumentException("Expected ':' at $pos")
                pos++
                val value = parseValue()
                map[key] = value
                skipWs()
                if (pos >= len) throw IllegalArgumentException("Unterminated object")
                when (s[pos]) {
                    ',' -> pos++
                    '}' -> { pos++; return JsonVal.Obj(map) }
                    else -> throw IllegalArgumentException("Expected ',' or '}' at $pos")
                }
            }
        }

        private fun parseArr(): JsonVal.Arr {
            pos++ // '['
            val list = mutableListOf<JsonVal>()
            skipWs()
            if (pos < len && s[pos] == ']') {
                pos++
                return JsonVal.Arr(list)
            }
            while (true) {
                list.add(parseValue())
                skipWs()
                if (pos >= len) throw IllegalArgumentException("Unterminated array")
                when (s[pos]) {
                    ',' -> pos++
                    ']' -> { pos++; return JsonVal.Arr(list) }
                    else -> throw IllegalArgumentException("Expected ',' or ']' at $pos")
                }
            }
        }

        private fun parseStr(): String {
            pos++ // '"'
            val sb = StringBuilder()
            while (pos < len) {
                val c = s[pos++]
                if (c == '"') return sb.toString()
                if (c == '\\') {
                    if (pos >= len) throw IllegalArgumentException("Truncated escape")
                    when (val esc = s[pos++]) {
                        '"' -> sb.append('"')
                        '\\' -> sb.append('\\')
                        '/' -> sb.append('/')
                        'b' -> sb.append('\b')
                        'f' -> sb.append('\u000C')
                        'n' -> sb.append('\n')
                        'r' -> sb.append('\r')
                        't' -> sb.append('\t')
                        'u' -> {
                            if (pos + 4 > len) throw IllegalArgumentException("Truncated unicode")
                            val code = s.substring(pos, pos + 4).toInt(16)
                            sb.append(code.toChar())
                            pos += 4
                        }
                        else -> sb.append(esc)
                    }
                } else {
                    sb.append(c)
                }
            }
            throw IllegalArgumentException("Unterminated string")
        }

        private fun parseNum(): JsonVal.Num {
            val start = pos
            if (pos < len && s[pos] == '-') pos++
            while (pos < len && s[pos].isDigit()) pos++
            if (pos < len && s[pos] == '.') {
                pos++
                while (pos < len && s[pos].isDigit()) pos++
            }
            if (pos < len && (s[pos] == 'e' || s[pos] == 'E')) {
                pos++
                if (pos < len && (s[pos] == '+' || s[pos] == '-')) pos++
                while (pos < len && s[pos].isDigit()) pos++
            }
            val token = s.substring(start, pos)
            val d = token.toDoubleOrNull() ?: throw IllegalArgumentException("Bad number: $token")
            return JsonVal.Num(d)
        }
    }
}
