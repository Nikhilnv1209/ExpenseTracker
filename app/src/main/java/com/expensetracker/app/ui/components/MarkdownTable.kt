package com.expensetracker.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.expensetracker.app.ui.theme.AppTheme

enum class TableAlign { LEFT, CENTER, RIGHT }

sealed class MarkdownBlock {
    data class Text(val content: String) : MarkdownBlock()
    data class Table(
        val headers: List<String>,
        val rows: List<List<String>>,
        val alignments: List<TableAlign>,
    ) : MarkdownBlock()
}

fun splitMarkdownByTables(markdown: String): List<MarkdownBlock> {
    val blocks = mutableListOf<MarkdownBlock>()
    val lines = markdown.lines()
    var i = 0
    val textBuffer = StringBuilder()

    while (i < lines.size) {
        val line = lines[i]
        val nextLine = lines.getOrNull(i + 1)

        if (isTableLine(line) && nextLine != null && isSeparatorLine(nextLine)) {
            if (textBuffer.isNotBlank()) {
                blocks.add(MarkdownBlock.Text(textBuffer.toString().trimEnd()))
                textBuffer.clear()
            }
            val headers = parseTableRow(line)
            val alignments = parseAlignments(nextLine, headers.size)
            val rows = mutableListOf<List<String>>()
            i += 2
            while (i < lines.size && isTableLine(lines[i])) {
                val row = parseTableRow(lines[i])
                if (row.isNotEmpty()) rows.add(row)
                i++
            }
            blocks.add(MarkdownBlock.Table(headers, rows, alignments))
        } else {
            if (textBuffer.isNotEmpty()) textBuffer.append('\n')
            textBuffer.append(line)
            i++
        }
    }

    if (textBuffer.isNotBlank()) {
        blocks.add(MarkdownBlock.Text(textBuffer.toString().trimEnd()))
    }

    return blocks
}

private fun isTableLine(line: String): Boolean {
    val trimmed = line.trim()
    if (!trimmed.startsWith("|")) return false
    return trimmed.count { it == '|' } >= 2
}

private fun isSeparatorLine(line: String): Boolean {
    val trimmed = line.trim()
    if (!trimmed.startsWith("|")) return false
    val cells = trimmed.removePrefix("|").removeSuffix("|").split("|").map { it.trim() }
    return cells.isNotEmpty() && cells.all { cell ->
        val c = cell.replace(":", "")
        c.isNotEmpty() && c.all { it == '-' }
    }
}

private fun parseTableRow(line: String): List<String> {
    val trimmed = line.trim()
    return trimmed
        .removePrefix("|")
        .removeSuffix("|")
        .split("|")
        .map { it.trim() }
}

private fun parseAlignments(separatorLine: String, columnCount: Int): List<TableAlign> {
    val cells = separatorLine.trim()
        .removePrefix("|")
        .removeSuffix("|")
        .split("|")
        .map { it.trim() }
    return (0 until columnCount).map { idx ->
        val cell = cells.getOrNull(idx) ?: ""
        when {
            cell.startsWith(":") && cell.endsWith(":") -> TableAlign.CENTER
            cell.endsWith(":") -> TableAlign.RIGHT
            else -> TableAlign.LEFT
        }
    }
}

private fun TableAlign.toTextAlign(): TextAlign = when (this) {
    TableAlign.LEFT -> TextAlign.Start
    TableAlign.CENTER -> TextAlign.Center
    TableAlign.RIGHT -> TextAlign.End
}
@Composable
fun MarkdownTable(
    headers: List<String>,
    rows: List<List<String>>,
    alignments: List<TableAlign>,
    modifier: Modifier = Modifier,
) {
    val colors = AppTheme.colors
    val columnCount = headers.size
    val headerStyle = TextStyle(
        fontSize = 12.5.sp,
        lineHeight = 17.sp,
        fontWeight = FontWeight.Medium,
        color = colors.textMuted,
    )
    val cellStyle = TextStyle(
        fontSize = 14.sp,
        lineHeight = 19.sp,
        color = colors.textPrimary.copy(alpha = 0.92f),
    )

    val showHeader = headers.firstOrNull()?.isNotBlank() == true && headers.any { it.isNotBlank() }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(colors.card.copy(alpha = 0.55f))
            .padding(vertical = 6.dp),
    ) {
        if (showHeader) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp),
            ) {
                headers.forEachIndexed { idx, cell ->
                    Text(
                        text = emphasis(cell, colors.textMuted),
                        style = headerStyle,
                        textAlign = alignments.getOrNull(idx)?.toTextAlign() ?: TextAlign.Start,
                        modifier = Modifier
                            .weight(1f)
                            .padding(horizontal = 8.dp, vertical = 8.dp),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        rows.forEach { row ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp),
            ) {
                (0 until columnCount).forEach { colIdx ->
                    Text(
                        text = emphasis(row.getOrNull(colIdx) ?: "", colors.textPrimary),
                        style = cellStyle,
                        textAlign = alignments.getOrNull(colIdx)?.toTextAlign() ?: TextAlign.Start,
                        modifier = Modifier
                            .weight(1f)
                            .padding(horizontal = 8.dp, vertical = 8.dp),
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

/** Renders inline **bold** spans without showing the asterisks. */
@Composable
private fun emphasis(text: String, baseColor: Color): androidx.compose.ui.text.AnnotatedString {
    val parts = text.split("**")
    return androidx.compose.ui.text.buildAnnotatedString {
        parts.forEachIndexed { index, part ->
            if (part.isEmpty()) return@forEachIndexed
            if (index % 2 == 1) {
                pushStyle(
                    androidx.compose.ui.text.SpanStyle(
                        fontWeight = FontWeight.SemiBold,
                        color = baseColor,
                    ),
                )
                append(part)
                pop()
            } else {
                append(part)
            }
        }
    }
}
