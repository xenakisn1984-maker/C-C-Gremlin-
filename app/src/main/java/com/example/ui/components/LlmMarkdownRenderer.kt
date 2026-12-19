package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Functions
import androidx.compose.material.icons.filled.Image
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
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
import java.util.Locale

sealed class MarkdownBlock {
    data class Heading(val level: Int, val text: String) : MarkdownBlock()
    data class Paragraph(val text: String) : MarkdownBlock()
    data class CodeBlock(val language: String, val code: String) : MarkdownBlock()
    data class TableBlock(val headers: List<String>, val rows: List<List<String>>) : MarkdownBlock()
    data class MathBlock(val expression: String) : MarkdownBlock()
    data class BlockQuote(val text: String) : MarkdownBlock()
    data class BulletList(val items: List<Pair<String, String>>) : MarkdownBlock() // marker to text
    data object Divider : MarkdownBlock()
}

object LlmMarkdownParser {

    /**
     * Parses LocalMind-style LLM markdown responses into structured blocks:
     * - Fenced code blocks (` ```lang ... ``` `)
     * - LaTeX display math blocks (`$$ ... $$` or `\[ ... \]`)
     * - Markdown tables (`| Col 1 | Col 2 |`)
     * - Headings (`#`, `##`, `###`, `####`)
     * - Blockquotes (`> quote`)
     * - Bullet & numbered lists (`-`, `*`, `1.`)
     * - Horizontal dividers (`---`, `***`)
     * - Rich inline paragraphs (`**bold**`, `*italic*`, `` `code` ``, `~~strike~~`, `$math$`, `[label](url)`)
     */
    fun parseBlocks(rawMarkdown: String): List<MarkdownBlock> {
        if (rawMarkdown.isBlank()) return emptyList()
        val lines = rawMarkdown.replace("\r\n", "\n").split("\n")
        val blocks = mutableListOf<MarkdownBlock>()
        var i = 0

        val paragraphBuffer = mutableListOf<String>()
        fun flushParagraph() {
            if (paragraphBuffer.isNotEmpty()) {
                val joined = paragraphBuffer.joinToString("\n").trim()
                if (joined.isNotEmpty()) {
                    blocks.add(MarkdownBlock.Paragraph(joined))
                }
                paragraphBuffer.clear()
            }
        }

        while (i < lines.size) {
            val line = lines[i]
            val trimmed = line.trim()

            // 1. Fenced Code Block (```lang)
            if (trimmed.startsWith("```")) {
                flushParagraph()
                val lang = trimmed.removePrefix("```").trim().lowercase(Locale.US)
                val codeLines = mutableListOf<String>()
                i++
                while (i < lines.size && !lines[i].trim().startsWith("```")) {
                    codeLines.add(lines[i])
                    i++
                }
                if (i < lines.size && lines[i].trim().startsWith("```")) {
                    i++ // consume closing ```
                }
                blocks.add(
                    MarkdownBlock.CodeBlock(
                        language = lang.ifBlank { "text" },
                        code = codeLines.joinToString("\n").trimEnd()
                    )
                )
                continue
            }

            // 2. LaTeX Display Math Block ($$ ... $$ or \[ ... \])
            if (trimmed.startsWith("$$") || trimmed.startsWith("\\[")) {
                flushParagraph()
                val closeToken = if (trimmed.startsWith("$$")) "$$" else "\\]"
                val openToken = if (trimmed.startsWith("$$")) "$$" else "\\["
                if (trimmed.length > openToken.length && trimmed.endsWith(closeToken) && trimmed != openToken) {
                    val expr = trimmed.removePrefix(openToken).removeSuffix(closeToken).trim()
                    blocks.add(MarkdownBlock.MathBlock(expr))
                    i++
                    continue
                }
                val mathLines = mutableListOf<String>()
                val firstRemainder = trimmed.removePrefix(openToken).trim()
                if (firstRemainder.isNotEmpty()) mathLines.add(firstRemainder)
                i++
                while (i < lines.size && !lines[i].trim().endsWith(closeToken)) {
                    mathLines.add(lines[i])
                    i++
                }
                if (i < lines.size) {
                    val lastLine = lines[i].trim().removeSuffix(closeToken).trim()
                    if (lastLine.isNotEmpty()) mathLines.add(lastLine)
                    i++
                }
                blocks.add(MarkdownBlock.MathBlock(mathLines.joinToString("\n").trim()))
                continue
            }

            // 3. Blank line flushes current paragraph
            if (trimmed.isEmpty()) {
                flushParagraph()
                i++
                continue
            }

            // 4. Horizontal Rule (--- or ***)
            if (trimmed.matches(Regex("^([-*_])\\1{2,}$"))) {
                flushParagraph()
                blocks.add(MarkdownBlock.Divider)
                i++
                continue
            }

            // 5. Heading (# .. ####)
            val headingMatch = Regex("^(#{1,4})\\s+(.+)$").find(trimmed)
            if (headingMatch != null) {
                flushParagraph()
                val level = headingMatch.groupValues[1].length
                val title = headingMatch.groupValues[2].trim()
                blocks.add(MarkdownBlock.Heading(level, title))
                i++
                continue
            }

            // 6. Markdown Table (| col1 | col2 |)
            if (trimmed.startsWith("|") && trimmed.endsWith("|") && trimmed.count { it == '|' } >= 2) {
                flushParagraph()
                val tableLines = mutableListOf<String>()
                while (i < lines.size) {
                    val tLine = lines[i].trim()
                    if (tLine.startsWith("|") && tLine.contains("|")) {
                        tableLines.add(tLine)
                        i++
                    } else {
                        break
                    }
                }
                if (tableLines.size >= 2) {
                    fun parseCells(rowStr: String): List<String> =
                        rowStr.trim('|').split("|").map { it.trim() }

                    val headers = parseCells(tableLines.first())
                    val dataRows = tableLines.drop(1)
                        .filterNot { row -> row.replace("|", "").replace("-", "").replace(":", "").isBlank() }
                        .map { parseCells(it) }
                    blocks.add(MarkdownBlock.TableBlock(headers = headers, rows = dataRows))
                    continue
                } else {
                    paragraphBuffer.addAll(tableLines)
                    continue
                }
            }

            // 7. Blockquote (> ...)
            if (trimmed.startsWith(">")) {
                flushParagraph()
                val quoteLines = mutableListOf<String>()
                while (i < lines.size && lines[i].trim().startsWith(">")) {
                    quoteLines.add(lines[i].trim().removePrefix(">").trimStart())
                    i++
                }
                blocks.add(MarkdownBlock.BlockQuote(quoteLines.joinToString("\n")))
                continue
            }

            // 8. Bullet or Numbered List (-, *, •, 1.)
            val listMatch = Regex("^(\\d+\\.|[-*•])\\s+(.+)$").find(trimmed)
            if (listMatch != null) {
                flushParagraph()
                val items = mutableListOf<Pair<String, String>>()
                while (i < lines.size) {
                    val lTrimmed = lines[i].trim()
                    val m = Regex("^(\\d+\\.|[-*•])\\s+(.+)$").find(lTrimmed)
                    if (m != null) {
                        val marker = m.groupValues[1]
                        val displayMarker = if (marker == "-" || marker == "*") "•" else marker
                        items.add(displayMarker to m.groupValues[2])
                        i++
                    } else {
                        break
                    }
                }
                blocks.add(MarkdownBlock.BulletList(items))
                continue
            }

            paragraphBuffer.add(line)
            i++
        }

        flushParagraph()
        return blocks
    }
}

@Composable
fun LlmMarkdownContent(
    markdown: String,
    textColor: Color,
    isUserBubble: Boolean = false,
    onCopyCode: (String) -> Unit = {},
    onSendCodeToPrompt: ((String) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val blocks = remember(markdown) {
        LlmMarkdownParser.parseBlocks(markdown)
    }

    val inlineCodeBg = if (isUserBubble) {
        MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.14f)
    } else {
        MaterialTheme.colorScheme.surfaceContainerHighest
    }
    val inlineCodeFg = if (isUserBubble) {
        MaterialTheme.colorScheme.onPrimaryContainer
    } else {
        MaterialTheme.colorScheme.primary
    }
    val linkColor = MaterialTheme.colorScheme.secondary

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        blocks.forEach { block ->
            when (block) {
                is MarkdownBlock.Heading -> {
                    val style = when (block.level) {
                        1 -> MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold)
                        2 -> MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                        3 -> MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold)
                        else -> MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold)
                    }
                    Text(
                        text = buildInlineAnnotatedString(block.text, inlineCodeBg, inlineCodeFg, linkColor),
                        style = style,
                        color = textColor,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                }

                is MarkdownBlock.Paragraph -> {
                    Text(
                        text = buildInlineAnnotatedString(block.text, inlineCodeBg, inlineCodeFg, linkColor),
                        style = MaterialTheme.typography.bodyLarge.copy(lineHeight = 22.sp),
                        color = textColor
                    )
                }

                is MarkdownBlock.BulletList -> {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        block.items.forEach { (marker, itemText) ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.Top
                            ) {
                                Text(
                                    text = marker,
                                    style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Bold),
                                    color = if (isUserBubble) textColor else MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.width(24.dp)
                                )
                                Text(
                                    text = buildInlineAnnotatedString(itemText, inlineCodeBg, inlineCodeFg, linkColor),
                                    style = MaterialTheme.typography.bodyLarge.copy(lineHeight = 21.sp),
                                    color = textColor,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }

                is MarkdownBlock.BlockQuote -> {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(IntrinsicSize.Min)
                            .clip(RoundedCornerShape(8.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.55f))
                    ) {
                        Box(
                            modifier = Modifier
                                .width(4.dp)
                                .fillMaxHeight()
                                .background(MaterialTheme.colorScheme.secondary)
                        )
                        Text(
                            text = buildInlineAnnotatedString(block.text, inlineCodeBg, inlineCodeFg, linkColor),
                            style = MaterialTheme.typography.bodyMedium.copy(
                                fontStyle = FontStyle.Italic,
                                lineHeight = 20.sp
                            ),
                            color = textColor.copy(alpha = 0.9f),
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                        )
                    }
                }

                is MarkdownBlock.CodeBlock -> {
                    LocalMindCodeBlockCard(
                        language = block.language,
                        code = block.code,
                        onCopy = { onCopyCode(block.code) },
                        onUseAsPrompt = onSendCodeToPrompt?.let { cb -> { cb(block.code) } }
                    )
                }

                is MarkdownBlock.TableBlock -> {
                    LocalMindTableCard(
                        headers = block.headers,
                        rows = block.rows,
                        inlineCodeBg = inlineCodeBg,
                        inlineCodeFg = inlineCodeFg,
                        linkColor = linkColor
                    )
                }

                is MarkdownBlock.MathBlock -> {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.75f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.45f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Functions,
                                contentDescription = "Math formula",
                                tint = MaterialTheme.colorScheme.tertiary,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = formatLatexSymbols(block.expression),
                                style = MaterialTheme.typography.bodyMedium,
                                fontFamily = FontFamily.Monospace,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }

                is MarkdownBlock.Divider -> {
                    HorizontalDivider(
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                        modifier = Modifier.padding(vertical = 4.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun LocalMindCodeBlockCard(
    language: String,
    code: String,
    onCopy: () -> Unit,
    onUseAsPrompt: (() -> Unit)?
) {
    var copied by remember(code) { mutableStateOf(false) }
    val highlighted = remember(code, language) {
        highlightCodeSyntax(code)
    }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = Color(0xFF12151E),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // Code Header Bar (Language badge + Copy Code + Use as Prompt)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xFF1D2230))
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Code,
                        contentDescription = null,
                        tint = Color(0xFF7DCFFF),
                        modifier = Modifier.size(15.dp)
                    )
                    Text(
                        text = language.uppercase(Locale.US),
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFF7DCFFF)
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (onUseAsPrompt != null && (language == "prompt" || language == "text" || code.length < 600)) {
                        TextButton(
                            onClick = onUseAsPrompt,
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                            modifier = Modifier.height(28.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Image,
                                contentDescription = "Send block to Image Prompt",
                                tint = Color(0xFFBB9AF7),
                                modifier = Modifier.size(13.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "To Prompt",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color(0xFFBB9AF7)
                            )
                        }
                    }

                    TextButton(
                        onClick = {
                            copied = true
                            onCopy()
                        },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                        modifier = Modifier.height(28.dp)
                    ) {
                        Icon(
                            imageVector = if (copied) Icons.Filled.Check else Icons.Filled.ContentCopy,
                            contentDescription = "Copy code block",
                            tint = if (copied) Color(0xFF9ECE6A) else Color(0xFFC0CAF5),
                            modifier = Modifier.size(13.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = if (copied) "Copied" else "Copy",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (copied) Color(0xFF9ECE6A) else Color(0xFFC0CAF5)
                        )
                    }
                }
            }

            // Horizontally scrollable syntax-highlighted code viewport
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(12.dp)
            ) {
                Text(
                    text = highlighted,
                    style = MaterialTheme.typography.bodySmall.copy(
                        fontFamily = FontFamily.Monospace,
                        lineHeight = 19.sp
                    )
                )
            }
        }
    }
}

@Composable
private fun LocalMindTableCard(
    headers: List<String>,
    rows: List<List<String>>,
    inlineCodeBg: Color,
    inlineCodeFg: Color,
    linkColor: Color
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
        ) {
            // Header Row
            Row(
                modifier = Modifier
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                headers.forEach { header ->
                    Text(
                        text = buildInlineAnnotatedString(header, inlineCodeBg, inlineCodeFg, linkColor),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.width(120.dp)
                    )
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

            rows.forEachIndexed { idx, row ->
                Row(
                    modifier = Modifier
                        .background(
                            if (idx % 2 == 1) MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.45f)
                            else Color.Transparent
                        )
                        .padding(horizontal = 10.dp, vertical = 7.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    headers.indices.forEach { colIdx ->
                        val cell = row.getOrNull(colIdx).orEmpty()
                        Text(
                            text = buildInlineAnnotatedString(cell, inlineCodeBg, inlineCodeFg, linkColor),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.width(120.dp)
                        )
                    }
                }
                if (idx < rows.lastIndex) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f))
                }
            }
        }
    }
}

private fun highlightCodeSyntax(code: String): AnnotatedString = buildAnnotatedString {
    val keywordRegex = Regex(
        "\\b(fun|val|var|class|object|interface|return|if|else|when|for|while|import|package|def|async|await|const|let|function|true|false|null|None|True|False|from|try|catch|except|struct|enum)\\b"
    )
    val stringRegex = Regex("\"([^\"\\\\]|\\\\.)*\"|'([^'\\\\]|\\\\.)*'")
    val numberRegex = Regex("\\b\\d+(\\.\\d+)?\\b")

    val lines = code.split("\n")
    lines.forEachIndexed { lineIdx, line ->
        val trimmed = line.trimStart()
        if (trimmed.startsWith("//") || trimmed.startsWith("#")) {
            withStyle(SpanStyle(color = Color(0xFF737AA2), fontStyle = FontStyle.Italic)) {
                append(line)
            }
        } else {
            val baseStart = length
            append(line)
            // Apply base light-blue text
            addStyle(SpanStyle(color = Color(0xFFC0CAF5)), baseStart, baseStart + line.length)

            keywordRegex.findAll(line).forEach { m ->
                addStyle(
                    SpanStyle(color = Color(0xFFBB9AF7), fontWeight = FontWeight.SemiBold),
                    baseStart + m.range.first,
                    baseStart + m.range.last + 1
                )
            }
            numberRegex.findAll(line).forEach { m ->
                addStyle(
                    SpanStyle(color = Color(0xFFFF9E64)),
                    baseStart + m.range.first,
                    baseStart + m.range.last + 1
                )
            }
            stringRegex.findAll(line).forEach { m ->
                addStyle(
                    SpanStyle(color = Color(0xFF9ECE6A)),
                    baseStart + m.range.first,
                    baseStart + m.range.last + 1
                )
            }
        }
        if (lineIdx < lines.lastIndex) append("\n")
    }
}

fun buildInlineAnnotatedString(
    rawText: String,
    inlineCodeBg: Color,
    inlineCodeFg: Color,
    linkColor: Color
): AnnotatedString = buildAnnotatedString {
    val tokenPattern = Regex(
        "(`[^`]+`)|(\\*\\*[^*]+\\*\\*)|(__[^_]+__)|(~~[^~]+~~)|(\\[[^\\]]+]\\([^)]+\\))|(\\*[^*\\n]+\\*)|(\\$[^$\\n]+\\$)"
    )
    var cursor = 0
    val formattedText = formatLatexSymbols(rawText)

    for (match in tokenPattern.findAll(formattedText)) {
        if (match.range.first > cursor) {
            append(formattedText.substring(cursor, match.range.first))
        }
        val token = match.value
        when {
            token.startsWith("`") && token.endsWith("`") && token.length >= 2 -> {
                withStyle(
                    SpanStyle(
                        fontFamily = FontFamily.Monospace,
                        background = inlineCodeBg,
                        color = inlineCodeFg,
                        fontWeight = FontWeight.Medium
                    )
                ) {
                    append(" " + token.substring(1, token.length - 1) + " ")
                }
            }
            (token.startsWith("**") && token.endsWith("**")) ||
                (token.startsWith("__") && token.endsWith("__")) -> {
                withStyle(SpanStyle(fontWeight = FontWeight.Bold)) {
                    append(token.substring(2, token.length - 2))
                }
            }
            token.startsWith("~~") && token.endsWith("~~") -> {
                withStyle(SpanStyle(textDecoration = TextDecoration.LineThrough)) {
                    append(token.substring(2, token.length - 2))
                }
            }
            token.startsWith("[") && token.contains("](") && token.endsWith(")") -> {
                val label = token.substringAfter("[").substringBefore("](")
                withStyle(
                    SpanStyle(
                        color = linkColor,
                        textDecoration = TextDecoration.Underline,
                        fontWeight = FontWeight.Medium
                    )
                ) {
                    append(label)
                }
            }
            token.startsWith("*") && token.endsWith("*") && token.length >= 2 -> {
                withStyle(SpanStyle(fontStyle = FontStyle.Italic)) {
                    append(token.substring(1, token.length - 1))
                }
            }
            token.startsWith("$") && token.endsWith("$") && token.length >= 2 -> {
                withStyle(
                    SpanStyle(
                        fontFamily = FontFamily.Monospace,
                        color = linkColor,
                        fontStyle = FontStyle.Italic
                    )
                ) {
                    append(token.substring(1, token.length - 1))
                }
            }
            else -> append(token)
        }
        cursor = match.range.last + 1
    }
    if (cursor < formattedText.length) {
        append(formattedText.substring(cursor))
    }
}

private fun formatLatexSymbols(input: String): String {
    if (!input.contains("\\")) return input
    return input
        .replace("\\times", "×")
        .replace("\\div", "÷")
        .replace("\\approx", "≈")
        .replace("\\neq", "≠")
        .replace("\\leq", "≤")
        .replace("\\geq", "≥")
        .replace("\\rightarrow", "→")
        .replace("\\Rightarrow", "⇒")
        .replace("\\alpha", "α")
        .replace("\\beta", "β")
        .replace("\\gamma", "γ")
        .replace("\\delta", "δ")
        .replace("\\theta", "θ")
        .replace("\\lambda", "λ")
        .replace("\\pi", "π")
        .replace("\\sigma", "σ")
        .replace("\\omega", "ω")
        .replace("\\infty", "∞")
}
