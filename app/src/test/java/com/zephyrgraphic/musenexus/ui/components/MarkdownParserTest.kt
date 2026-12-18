package com.zephyrgraphic.musenexus.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MarkdownParserTest {

    @Test
    fun parsesHeadingsListsParagraphsAndFencedCodeBlocks() {
        val sample = """
            # Ringkasan Arsitektur

            Ini paragraf pembuka dengan **tebal** dan `kode`.

            - Poin pertama
            - Poin kedua
            1. Langkah satu

            ```kotlin
            fun halo() = println("Hi")
            ```
        """.trimIndent()

        val blocks = MarkdownParser.parse(sample)
        assertEquals(6, blocks.size)
        assertEquals(MarkdownBlock.Heading(1, "Ringkasan Arsitektur"), blocks[0])
        assertEquals(MarkdownBlock.Paragraph("Ini paragraf pembuka dengan **tebal** dan `kode`."), blocks[1])
        assertEquals(MarkdownBlock.BulletItem("•", "Poin pertama"), blocks[2])
        assertEquals(MarkdownBlock.BulletItem("•", "Poin kedua"), blocks[3])
        assertEquals(MarkdownBlock.BulletItem("1.", "Langkah satu"), blocks[4])
        assertEquals(MarkdownBlock.CodeBlock("kotlin", "fun halo() = println(\"Hi\")"), blocks[5])
    }

    @Test
    fun handlesUnclosedCodeFenceAndBlankInputSafely() {
        assertTrue(MarkdownParser.parse("   \n ").isEmpty())
        val blocks = MarkdownParser.parse("```json\n{\"ok\":true}")
        assertEquals(1, blocks.size)
        assertEquals(MarkdownBlock.CodeBlock("json", "{\"ok\":true}"), blocks[0])
    }
}
