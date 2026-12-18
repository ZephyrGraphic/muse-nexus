package com.zephyrgraphic.musenexus.ui.components

/**
 * Pure-Kotlin Markdown block parser (JVM unit-tested) for Group Chat bubbles (v2.1).
 * Handles fenced code blocks (```lang), headings (# / ## / ###), bullet/numbered
 * lists, and paragraphs cleanly without heavy external dependencies.
 */
sealed interface MarkdownBlock {
    data class Heading(val level: Int, val text: String) : MarkdownBlock
    data class Paragraph(val text: String) : MarkdownBlock
    data class BulletItem(val marker: String, val text: String) : MarkdownBlock
    data class CodeBlock(val language: String?, val code: String) : MarkdownBlock
}

object MarkdownParser {

    fun parse(raw: String): List<MarkdownBlock> {
        if (raw.isBlank()) return emptyList()
        val lines = raw.replace("\r\n", "\n").split("\n")
        val blocks = mutableListOf<MarkdownBlock>()
        val paraBuf = mutableListOf<String>()

        fun flushParagraph() {
            if (paraBuf.isNotEmpty()) {
                blocks.add(MarkdownBlock.Paragraph(paraBuf.joinToString("\n").trim()))
                paraBuf.clear()
            }
        }

        var i = 0
        while (i < lines.size) {
            val line = lines[i]
            val trimmed = line.trimStart()

            // Fenced code block ```lang
            if (trimmed.startsWith("```")) {
                flushParagraph()
                val lang = trimmed.removePrefix("```").trim().ifEmpty { null }
                val codeLines = mutableListOf<String>()
                i++
                while (i < lines.size && !lines[i].trimStart().startsWith("```")) {
                    codeLines.add(lines[i])
                    i++
                }
                if (i < lines.size) i++ // consume closing ```
                blocks.add(MarkdownBlock.CodeBlock(lang, codeLines.joinToString("\n")))
                continue
            }

            // Blank line separates paragraphs
            if (trimmed.isEmpty()) {
                flushParagraph()
                i++
                continue
            }

            // Headings # / ## / ###
            val headingMatch = matchHeading(trimmed)
            if (headingMatch != null) {
                flushParagraph()
                blocks.add(headingMatch)
                i++
                continue
            }

            // Unordered bullets (- / * / •) or numbered list (1. )
            val bulletMatch = matchBullet(trimmed)
            if (bulletMatch != null) {
                flushParagraph()
                blocks.add(bulletMatch)
                i++
                continue
            }

            paraBuf.add(line)
            i++
        }
        flushParagraph()
        return blocks
    }

    private fun matchHeading(trimmed: String): MarkdownBlock.Heading? {
        var hashes = 0
        while (hashes < trimmed.length && hashes < 4 && trimmed[hashes] == '#') hashes++
        if (hashes in 1..3 && hashes < trimmed.length && trimmed[hashes] == ' ') {
            val content = trimmed.substring(hashes + 1).trim()
            if (content.isNotEmpty()) return MarkdownBlock.Heading(hashes, content)
        }
        return null
    }

    private fun matchBullet(trimmed: String): MarkdownBlock.BulletItem? {
        if ((trimmed.startsWith("- ") || trimmed.startsWith("* ")) && trimmed.length > 2) {
            return MarkdownBlock.BulletItem("•", trimmed.substring(2).trim())
        }
        val dotIdx = trimmed.indexOf(". ")
        if (dotIdx in 1..3) {
            val prefix = trimmed.substring(0, dotIdx)
            if (prefix.all { it.isDigit() }) {
                return MarkdownBlock.BulletItem("$prefix.", trimmed.substring(dotIdx + 2).trim())
            }
        }
        return null
    }
}
