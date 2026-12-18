package com.zephyrgraphic.musenexus.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zephyrgraphic.musenexus.ui.theme.CodeBlockBackground
import com.zephyrgraphic.musenexus.ui.theme.CodeBlockBorder
import kotlinx.coroutines.delay

/**
 * Rich Markdown + fenced Code-Block renderer with 1-tap copy for Group Chat bubbles (v2.1).
 */
@Composable
fun MarkdownMessageText(
    text: String,
    modifier: Modifier = Modifier
) {
    val blocks = remember(text) { MarkdownParser.parse(text) }
    val inlineCodeBg = MaterialTheme.colorScheme.surfaceContainerHighest
    val inlineCodeFg = MaterialTheme.colorScheme.primary

    if (blocks.isEmpty()) {
        Text(text = text, style = MaterialTheme.typography.bodyMedium, modifier = modifier)
        return
    }

    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        blocks.forEach { block ->
            when (block) {
                is MarkdownBlock.Heading -> {
                    val style = when (block.level) {
                        1 -> MaterialTheme.typography.titleMedium
                        2 -> MaterialTheme.typography.titleSmall
                        else -> MaterialTheme.typography.labelLarge
                    }
                    Text(
                        text = buildInlineAnnotated(block.text, inlineCodeBg, inlineCodeFg),
                        style = style,
                        fontWeight = FontWeight.Bold
                    )
                }

                is MarkdownBlock.Paragraph -> {
                    Text(
                        text = buildInlineAnnotated(block.text, inlineCodeBg, inlineCodeFg),
                        style = MaterialTheme.typography.bodyMedium
                    )
                }

                is MarkdownBlock.BulletItem -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.Top
                    ) {
                        Text(
                            text = block.marker,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(end = 6.dp)
                        )
                        Text(
                            text = buildInlineAnnotated(block.text, inlineCodeBg, inlineCodeFg),
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                is MarkdownBlock.CodeBlock -> {
                    CodeBlockCard(language = block.language, code = block.code)
                }
            }
        }
    }
}

@Composable
private fun CodeBlockCard(language: String?, code: String) {
    val clipboard = LocalClipboardManager.current
    var copied by remember(code) { mutableStateOf(false) }

    LaunchedEffect(copied) {
        if (copied) {
            delay(1_800L)
            copied = false
        }
    }

    Surface(
        shape = RoundedCornerShape(10.dp),
        color = CodeBlockBackground,
        border = BorderStroke(1.dp, CodeBlockBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = (language ?: "code").uppercase(),
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = FontFamily.Monospace,
                    color = Color(0xFF9AA4B8),
                    modifier = Modifier.weight(1f)
                )
                TextButton(
                    onClick = {
                        clipboard.setText(AnnotatedString(code))
                        copied = true
                    },
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                ) {
                    Icon(
                        imageVector = if (copied) Icons.Filled.Check else Icons.Filled.ContentCopy,
                        contentDescription = "Salin kode",
                        modifier = Modifier.size(14.dp),
                        tint = if (copied) Color(0xFF22C55E) else Color(0xFFCBD5E1)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = if (copied) "Tersalin" else "Salin",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (copied) Color(0xFF22C55E) else Color(0xFFCBD5E1)
                    )
                }
            }
            HorizontalDivider(color = CodeBlockBorder)
            Text(
                text = code,
                fontFamily = FontFamily.Monospace,
                fontSize = 12.sp,
                lineHeight = 17.sp,
                color = Color(0xFFE2E8F0),
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(10.dp)
            )
        }
    }
}

private fun buildInlineAnnotated(
    input: String,
    codeBg: Color,
    codeFg: Color
): AnnotatedString = buildAnnotatedString {
    var i = 0
    val n = input.length
    while (i < n) {
        when {
            input.startsWith("**", i) -> {
                val end = input.indexOf("**", i + 2)
                if (end > i + 2) {
                    pushStyle(SpanStyle(fontWeight = FontWeight.Bold))
                    append(input.substring(i + 2, end))
                    pop()
                    i = end + 2
                } else {
                    append(input[i++])
                }
            }
            input[i] == '`' -> {
                val end = input.indexOf('`', i + 1)
                if (end > i + 1) {
                    pushStyle(
                        SpanStyle(
                            fontFamily = FontFamily.Monospace,
                            background = codeBg,
                            color = codeFg
                        )
                    )
                    append(" ${input.substring(i + 1, end)} ")
                    pop()
                    i = end + 1
                } else {
                    append(input[i++])
                }
            }
            input[i] == '*' && !input.startsWith("**", i) -> {
                val end = input.indexOf('*', i + 1)
                if (end > i + 1 && !input.substring(i + 1, end).contains('\n')) {
                    pushStyle(SpanStyle(fontStyle = FontStyle.Italic))
                    append(input.substring(i + 1, end))
                    pop()
                    i = end + 1
                } else {
                    append(input[i++])
                }
            }
            else -> append(input[i++])
        }
    }
}
