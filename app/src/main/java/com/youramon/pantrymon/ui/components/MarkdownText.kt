package com.youramon.pantrymon.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import org.commonmark.ext.gfm.strikethrough.Strikethrough
import org.commonmark.ext.gfm.strikethrough.StrikethroughExtension
import org.commonmark.ext.gfm.tables.TableBlock
import org.commonmark.ext.gfm.tables.TableCell
import org.commonmark.ext.gfm.tables.TableRow
import org.commonmark.ext.gfm.tables.TablesExtension
import org.commonmark.node.BlockQuote
import org.commonmark.node.BulletList
import org.commonmark.node.Code
import org.commonmark.node.Emphasis
import org.commonmark.node.FencedCodeBlock
import org.commonmark.node.HardLineBreak
import org.commonmark.node.Heading
import org.commonmark.node.HtmlBlock
import org.commonmark.node.HtmlInline
import org.commonmark.node.IndentedCodeBlock
import org.commonmark.node.Link
import org.commonmark.node.ListBlock
import org.commonmark.node.Node
import org.commonmark.node.OrderedList
import org.commonmark.node.Paragraph
import org.commonmark.node.SoftLineBreak
import org.commonmark.node.StrongEmphasis
import org.commonmark.node.ThematicBreak
import org.commonmark.parser.Parser
import org.commonmark.node.Text as TextNode

private val markdownParser: Parser = Parser.builder()
    .extensions(listOf(TablesExtension.create(), StrikethroughExtension.create()))
    .build()

private fun Node.children(): List<Node> = generateSequence(firstChild) { it.next }.toList()

/** Renders a Markdown document (headings, lists, tables, code, quotes, links) in the current content color. */
@Composable
fun MarkdownText(markdown: String, modifier: Modifier = Modifier) {
    val document = remember(markdown) { markdownParser.parse(markdown) }
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        document.children().forEach { MarkdownBlock(it) }
    }
}

/** Inline formatting only, for text that is laid out by the caller (e.g. numbered cooking steps). */
@Composable
fun rememberInlineMarkdown(text: String, prefix: String = ""): AnnotatedString =
    remember(text, prefix) { AnnotatedString(prefix) + inlineMarkdown(text) }

/** The text as a reader would see it, for exports and the clipboard. */
fun markdownToPlainText(text: String): String = inlineMarkdown(text).text

internal fun inlineMarkdown(text: String): AnnotatedString = buildAnnotatedString {
    fun visit(node: Node) {
        when (node) {
            is Paragraph, is Heading -> {
                if (length > 0) append('\n')
                append(node.inlineContent())
            }
            is FencedCodeBlock, is IndentedCodeBlock, is HtmlBlock -> {
                if (length > 0) append('\n')
                append(node.literalText())
            }
            else -> node.children().forEach(::visit)
        }
    }
    visit(markdownParser.parse(text))
    // Text that consists of nothing but Markdown syntax (e.g. "---") must not silently disappear.
    if (length == 0) append(text.trim())
}

private fun Node.literalText(): String = when (this) {
    is FencedCodeBlock -> literal
    is IndentedCodeBlock -> literal
    is HtmlBlock -> literal
    else -> ""
}.trimEnd()

private fun Node.inlineContent(): AnnotatedString = buildAnnotatedString { appendInline(this@inlineContent) }

private fun AnnotatedString.Builder.appendInline(parent: Node) {
    for (node in parent.children()) {
        when (node) {
            is TextNode -> append(node.literal)
            is Code -> withStyle(SpanStyle(fontFamily = FontFamily.Monospace)) { append(node.literal) }
            is StrongEmphasis -> withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { appendInline(node) }
            is Emphasis -> withStyle(SpanStyle(fontStyle = FontStyle.Italic)) { appendInline(node) }
            is Strikethrough -> withStyle(SpanStyle(textDecoration = TextDecoration.LineThrough)) { appendInline(node) }
            // Models break lines on purpose, so a single line break is kept as one.
            is SoftLineBreak, is HardLineBreak -> append('\n')
            is HtmlInline -> append(if (node.literal.startsWith("<br", ignoreCase = true)) "\n" else node.literal)
            is Link -> if (node.destination.startsWith("http://") || node.destination.startsWith("https://")) {
                val style = TextLinkStyles(SpanStyle(textDecoration = TextDecoration.Underline))
                withLink(LinkAnnotation.Url(node.destination, style)) { appendInline(node) }
            } else {
                appendInline(node)
            }
            else -> appendInline(node)
        }
    }
}

@Composable
private fun MarkdownBlock(node: Node) {
    val body = MaterialTheme.typography.bodyLarge
    when (node) {
        is Heading -> Text(
            text = remember(node) { node.inlineContent() },
            style = when (node.level) {
                1 -> MaterialTheme.typography.titleLarge
                2 -> MaterialTheme.typography.titleMedium
                else -> MaterialTheme.typography.titleSmall
            },
            fontWeight = FontWeight.Bold
        )
        is Paragraph -> Text(text = remember(node) { node.inlineContent() }, style = body)
        is ListBlock -> MarkdownList(node, body)
        is TableBlock -> MarkdownTable(node)
        is BlockQuote -> Row(
            modifier = Modifier.height(IntrinsicSize.Min),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                Modifier
                    .width(3.dp)
                    .fillMaxHeight()
                    .background(LocalContentColor.current.copy(alpha = 0.4f))
            )
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                node.children().forEach { MarkdownBlock(it) }
            }
        }
        is FencedCodeBlock, is IndentedCodeBlock -> Text(
            text = node.literalText(),
            style = MaterialTheme.typography.bodyMedium,
            fontFamily = FontFamily.Monospace,
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .background(LocalContentColor.current.copy(alpha = 0.08f))
                .horizontalScroll(rememberScrollState())
                .padding(10.dp)
        )
        is HtmlBlock -> Text(text = node.literalText(), style = body)
        is ThematicBreak -> HorizontalDivider(color = LocalContentColor.current.copy(alpha = 0.3f))
        else -> node.children().forEach { MarkdownBlock(it) }
    }
}

@Composable
private fun MarkdownList(list: ListBlock, style: TextStyle) {
    val firstNumber = (list as? OrderedList)?.markerStartNumber ?: 1
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        list.children().forEachIndexed { index, item ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(text = if (list is BulletList) "•" else "${firstNumber + index}.", style = style)
                Column(
                    modifier = Modifier.weight(1f, fill = false),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    item.children().forEach { MarkdownBlock(it) }
                }
            }
        }
    }
}

@Composable
private fun MarkdownTable(table: TableBlock) {
    val rows = remember(table) {
        table.children().flatMap { section -> section.children() }.filterIsInstance<TableRow>()
            .map { row -> row.children().filterIsInstance<TableCell>() }
    }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        rows.forEachIndexed { index, cells ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                cells.forEach { cell ->
                    Text(
                        text = remember(cell) { cell.inlineContent() },
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = if (cell.isHeader) FontWeight.Bold else null,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
            if (index < rows.lastIndex) {
                HorizontalDivider(color = LocalContentColor.current.copy(alpha = 0.2f))
            }
        }
    }
}
