package com.mediwise.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mediwise.ui.theme.AppBorder
import com.mediwise.ui.theme.Brand
import com.mediwise.ui.theme.BrandTint
import com.mediwise.ui.theme.TextPrimary
import com.mediwise.ui.theme.TextSecondary
import com.mediwise.ui.theme.TextTertiary

private val CodeBg = Color(0xFF1E222A)
private val CodeHeaderBg = Color(0xFF282D37)
private val CodeText = Color(0xFFE6EDF3)
private val InlineCodeBg = Color(0xFFEAF0F6)
private val TableHeaderBg = Color(0xFFF1F5FA)

private sealed interface MdBlock {
    data class Heading(val level: Int, val text: String) : MdBlock
    data class Paragraph(val text: String) : MdBlock
    data class CodeBlock(val language: String, val code: String) : MdBlock
    data class Table(val headers: List<String>, val rows: List<List<String>>) : MdBlock
    data class BulletItem(val marker: String, val text: String) : MdBlock
    data class Quote(val text: String) : MdBlock
    data object Divider : MdBlock
}

/**
 * 轻量流式安全 Markdown 渲染器：支持标题、加粗/斜体/行内代码、列表、围栏代码块（可复制）、表格与引用。
 * 流式输出中尚未闭合的代码块也能正常显示，不会闪退或吞字。
 */
@Composable
fun MarkdownContent(
    markdown: String,
    modifier: Modifier = Modifier,
    textColor: Color = TextPrimary
) {
    val blocks = remember(markdown) { parseMarkdownBlocks(markdown) }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        blocks.forEach { block ->
            when (block) {
                is MdBlock.Heading -> {
                    val style = when (block.level) {
                        1 -> MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold)
                        2 -> MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                        else -> MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold)
                    }
                    Text(
                        text = parseInline(block.text),
                        style = style,
                        color = textColor,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                }

                is MdBlock.Paragraph -> {
                    Text(
                        text = parseInline(block.text),
                        style = MaterialTheme.typography.bodyLarge.copy(lineHeight = 24.sp),
                        color = textColor
                    )
                }

                is MdBlock.BulletItem -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.Top
                    ) {
                        Text(
                            text = block.marker,
                            style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
                            color = Brand,
                            modifier = Modifier.widthIn(min = 20.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = parseInline(block.text),
                            style = MaterialTheme.typography.bodyLarge.copy(lineHeight = 24.sp),
                            color = textColor,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                is MdBlock.Quote -> {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(IntrinsicSize.Min)
                            .clip(RoundedCornerShape(8.dp))
                            .background(BrandTint.copy(alpha = 0.5f))
                            .padding(end = 10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .width(3.dp)
                                .fillMaxHeight()
                                .background(Brand)
                        )
                        Text(
                            text = parseInline(block.text),
                            style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 22.sp),
                            color = TextSecondary,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                        )
                    }
                }

                is MdBlock.Divider -> {
                    HorizontalDivider(
                        color = AppBorder,
                        modifier = Modifier.padding(vertical = 4.dp)
                    )
                }

                is MdBlock.CodeBlock -> {
                    CodeBlockCard(language = block.language, code = block.code)
                }

                is MdBlock.Table -> {
                    MarkdownTableCard(headers = block.headers, rows = block.rows)
                }
            }
        }
    }
}

@Composable
private fun CodeBlockCard(language: String, code: String) {
    @Suppress("DEPRECATION")
    val clipboard = LocalClipboardManager.current

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(CodeBg)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(CodeHeaderBg)
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = language.ifBlank { "code" },
                style = MaterialTheme.typography.labelSmall,
                color = Color(0xFF9BA7B4),
                modifier = Modifier.weight(1f)
            )
            Text(
                text = "复制",
                style = MaterialTheme.typography.labelSmall,
                color = Color(0xFF8AB4F8),
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .clickable { clipboard.setText(AnnotatedString(code)) }
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            )
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(12.dp)
        ) {
            Text(
                text = code,
                color = CodeText,
                fontFamily = FontFamily.Monospace,
                fontSize = 13.sp,
                lineHeight = 19.sp
            )
        }
    }
}

@Composable
private fun MarkdownTableCard(headers: List<String>, rows: List<List<String>>) {
    val colCount = maxOf(headers.size, rows.maxOfOrNull { it.size } ?: 0)
    if (colCount == 0) return

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .border(1.dp, AppBorder, RoundedCornerShape(10.dp))
            .background(Color.White)
            .horizontalScroll(rememberScrollState())
    ) {
        Column {
            // 表头
            Row(modifier = Modifier.background(TableHeaderBg)) {
                for (c in 0 until colCount) {
                    Text(
                        text = parseInline(headers.getOrNull(c).orEmpty()),
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = TextPrimary,
                        modifier = Modifier
                            .widthIn(min = 96.dp, max = 200.dp)
                            .padding(horizontal = 10.dp, vertical = 8.dp)
                    )
                }
            }
            HorizontalDivider(color = AppBorder)
            rows.forEachIndexed { idx, row ->
                Row {
                    for (c in 0 until colCount) {
                        Text(
                            text = parseInline(row.getOrNull(c).orEmpty()),
                            style = MaterialTheme.typography.bodySmall.copy(lineHeight = 18.sp),
                            color = TextPrimary,
                            modifier = Modifier
                                .widthIn(min = 96.dp, max = 200.dp)
                                .padding(horizontal = 10.dp, vertical = 8.dp)
                        )
                    }
                }
                if (idx < rows.lastIndex) {
                    HorizontalDivider(color = AppBorder.copy(alpha = 0.6f))
                }
            }
        }
    }
}

private fun parseMarkdownBlocks(raw: String): List<MdBlock> {
    val lines = raw.replace("\r\n", "\n").split('\n')
    val blocks = mutableListOf<MdBlock>()
    var i = 0

    while (i < lines.size) {
        val line = lines[i]
        val trimmed = line.trim()

        if (trimmed.isEmpty()) {
            i++
            continue
        }

        // 1. 围栏代码块 ```lang
        if (trimmed.startsWith("```")) {
            val lang = trimmed.removePrefix("```").trim()
            val codeBuf = StringBuilder()
            i++
            while (i < lines.size && !lines[i].trim().startsWith("```")) {
                if (codeBuf.isNotEmpty()) codeBuf.append('\n')
                codeBuf.append(lines[i])
                i++
            }
            if (i < lines.size && lines[i].trim().startsWith("```")) i++
            blocks += MdBlock.CodeBlock(lang, codeBuf.toString())
            continue
        }

        // 2. 分隔线 --- / ***
        if (trimmed.matches(Regex("^[-*_]{3,}$"))) {
            blocks += MdBlock.Divider
            i++
            continue
        }

        // 3. 标题 # / ## / ###（兼容 # 后漏写空格的情况）
        val headingMatch = Regex("^(#{1,6})\\s*(.+)$").find(trimmed)
        if (headingMatch != null) {
            val titleText = headingMatch.groupValues[2].trim().trimEnd('#').trim()
            if (titleText.isNotEmpty()) {
                blocks += MdBlock.Heading(
                    level = headingMatch.groupValues[1].length,
                    text = titleText
                )
                i++
                continue
            }
        }

        // 4. 表格：当前行含 | 且下一行是 |---| 分隔行
        if (trimmed.contains('|') && i + 1 < lines.size && isTableSeparator(lines[i + 1])) {
            val headers = splitTableRow(trimmed)
            i += 2
            val rows = mutableListOf<List<String>>()
            while (i < lines.size && lines[i].trim().contains('|') && lines[i].trim().isNotEmpty()) {
                rows += splitTableRow(lines[i].trim())
                i++
            }
            blocks += MdBlock.Table(headers, rows)
            continue
        }

        // 5. 引用 >
        if (trimmed.startsWith(">")) {
            val quoteBuf = StringBuilder()
            while (i < lines.size && lines[i].trim().startsWith(">")) {
                if (quoteBuf.isNotEmpty()) quoteBuf.append('\n')
                quoteBuf.append(lines[i].trim().removePrefix(">").trimStart())
                i++
            }
            blocks += MdBlock.Quote(quoteBuf.toString())
            continue
        }

        // 6. 无序 / 有序列表
        val unordered = Regex("^[-*•]\\s+(.+)$").find(trimmed)
        if (unordered != null) {
            blocks += MdBlock.BulletItem("•", unordered.groupValues[1])
            i++
            continue
        }
        val ordered = Regex("^(\\d+\\.)\\s+(.+)$").find(trimmed)
        if (ordered != null) {
            blocks += MdBlock.BulletItem(ordered.groupValues[1], ordered.groupValues[2])
            i++
            continue
        }

        // 7. 普通段落（合并连续普通行）
        val paraBuf = StringBuilder(line)
        i++
        while (i < lines.size) {
            val next = lines[i].trim()
            if (next.isEmpty() ||
                next.startsWith("```") ||
                next.startsWith("#") ||
                next.startsWith(">") ||
                next.matches(Regex("^[-*_]{3,}$")) ||
                next.matches(Regex("^[-*•]\\s+.+$")) ||
                next.matches(Regex("^\\d+\\.\\s+.+$")) ||
                (next.contains('|') && i + 1 < lines.size && isTableSeparator(lines[i + 1]))
            ) {
                break
            }
            paraBuf.append('\n').append(lines[i])
            i++
        }
        blocks += MdBlock.Paragraph(paraBuf.toString())
    }

    return blocks
}

private fun isTableSeparator(line: String): Boolean {
    val t = line.trim()
    if (!t.contains('-')) return false
    return t.matches(Regex("^\\|?\\s*:?-{2,}:?\\s*(\\|\\s*:?-{2,}:?\\s*)*\\|?$"))
}

private fun splitTableRow(line: String): List<String> {
    return line.trim()
        .removePrefix("|")
        .removeSuffix("|")
        .split('|')
        .map { it.trim() }
}

/**
 * 解析行内 Markdown：**粗体**、`行内代码`、*斜体*、~~删除线~~、[链接](url)、反斜杠转义。
 * 流式输出时若末尾出现尚未闭合的 **，临时吞掉不裸露标点。
 */
private fun parseInline(text: String): AnnotatedString = buildAnnotatedString {
    var i = 0
    val n = text.length
    while (i < n) {
        // 反斜杠转义（如 \* \# \_）
        if (text[i] == '\\' && i + 1 < n && text[i + 1] in "*_`~#[]()\\-") {
            append(text[i + 1])
            i += 2
            continue
        }
        // [链接文字](url)
        if (text[i] == '[') {
            val closeBracket = text.indexOf(']', i + 1)
            if (closeBracket > i + 1 && closeBracket + 1 < n && text[closeBracket + 1] == '(') {
                val closeParen = text.indexOf(')', closeBracket + 2)
                if (closeParen > closeBracket + 2) {
                    val label = text.substring(i + 1, closeBracket)
                    withStyle(SpanStyle(color = Brand, textDecoration = TextDecoration.Underline)) {
                        append(label)
                    }
                    i = closeParen + 1
                    continue
                }
            }
        }
        // **bold**
        if (i + 1 < n && text[i] == '*' && text[i + 1] == '*') {
            val end = text.indexOf("**", i + 2)
            if (end > i + 2) {
                withStyle(SpanStyle(fontWeight = FontWeight.Bold)) {
                    append(text.substring(i + 2, end))
                }
                i = end + 2
                continue
            }
            // 流式尚未闭合的 **：不显示裸露星号
            i += 2
            continue
        }
        // ~~strikethrough~~
        if (i + 1 < n && text[i] == '~' && text[i + 1] == '~') {
            val end = text.indexOf("~~", i + 2)
            if (end > i + 2) {
                withStyle(SpanStyle(textDecoration = TextDecoration.LineThrough, color = TextTertiary)) {
                    append(text.substring(i + 2, end))
                }
                i = end + 2
                continue
            }
        }
        // `inline code`
        if (text[i] == '`') {
            val end = text.indexOf('`', i + 1)
            if (end > i + 1) {
                withStyle(
                    SpanStyle(
                        fontFamily = FontFamily.Monospace,
                        background = InlineCodeBg,
                        color = TextPrimary,
                        fontSize = 14.sp
                    )
                ) {
                    append(" ${text.substring(i + 1, end)} ")
                }
                i = end + 1
                continue
            }
        }
        // *italic*
        if (text[i] == '*') {
            val end = text.indexOf('*', i + 1)
            if (end > i + 1) {
                withStyle(SpanStyle(fontStyle = FontStyle.Italic)) {
                    append(text.substring(i + 1, end))
                }
                i = end + 1
                continue
            }
        }
        append(text[i])
        i++
    }
}
