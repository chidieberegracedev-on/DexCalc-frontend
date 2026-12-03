package com.example.agent.ui

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * `table` block: plain grid lines that blend with the chat background (no card), text wraps
 * inside fixed per-column widths so every row lines up, and wide tables scroll sideways with a
 * soft fade on the edge that still has more content.
 */
@Composable
fun AgentTableBlock(
    blockId: String,
    title: String?,
    badgeText: String? = null,
    headers: List<String>,
    rows: List<List<String>>,
    caption: String? = null
) {
    val colCount = maxOf(headers.size, rows.maxOfOrNull { it.size } ?: 0)
    if (colCount == 0) return

    val scrollState = rememberScrollState()
    val baseWidths = remember(headers, rows, colCount) { agentTableColumnWidths(headers, rows, colCount) }
    val lineColor = AgentColors.BorderStrong.copy(alpha = 0.7f)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("agent_block_table_$blockId")
    ) {
        if (!title.isNullOrBlank() || !badgeText.isNullOrBlank()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = title.orEmpty(),
                    fontFamily = AgentInterFontFamily,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    color = AgentColors.Muted,
                    modifier = Modifier.weight(1f)
                )
                if (!badgeText.isNullOrBlank()) {
                    AgentPillBadge(text = badgeText)
                }
            }
        }

        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            // A narrow table is stretched to the full width so it does not look lopsided.
            val naturalWidth = baseWidths.fold(0.dp) { acc, w -> acc + w }
            val stretch = if (naturalWidth < maxWidth && naturalWidth > 0.dp) maxWidth / naturalWidth else 1f
            val widths = baseWidths.map { it * stretch }
            val totalWidth = widths.fold(0.dp) { acc, w -> acc + w }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalEdgeFade(scrollState)
                    .horizontalScroll(scrollState)
                    .testTag("agent_table_scroll_$blockId")
            ) {
                TableLine(color = lineColor, width = totalWidth)
                if (headers.isNotEmpty()) {
                    TableRow(
                        cells = headers,
                        widths = widths,
                        isHeader = true,
                        lineColor = lineColor
                    )
                    TableLine(color = lineColor, width = totalWidth)
                }
                rows.forEach { row ->
                    TableRow(
                        cells = row,
                        widths = widths,
                        isHeader = false,
                        lineColor = lineColor
                    )
                    TableLine(color = lineColor, width = totalWidth)
                }
            }
        }

        if (!caption.isNullOrBlank()) {
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = caption,
                fontFamily = AgentInterFontFamily,
                fontSize = 12.sp,
                lineHeight = 17.sp,
                color = AgentColors.Muted
            )
        }
    }
}

@Composable
private fun TableLine(color: Color, width: Dp) {
    Spacer(
        modifier = Modifier
            .width(width)
            .height(1.dp)
            .drawBehind { drawRect(color = color) }
    )
}

@Composable
private fun TableRow(
    cells: List<String>,
    widths: List<Dp>,
    isHeader: Boolean,
    lineColor: Color
) {
    Row(modifier = Modifier.height(IntrinsicSize.Min)) {
        widths.forEachIndexed { colIndex, cellWidth ->
            val text = cells.getOrNull(colIndex).orEmpty()
            val isPositive = !isHeader && text.trim().startsWith("+")
            Column(
                modifier = Modifier
                    .width(cellWidth)
                    .fillMaxHeight()
                    .drawBehind {
                        val x = size.width - 0.5.dp.toPx()
                        drawLine(color = lineColor, start = Offset(x, 0f), end = Offset(x, size.height), strokeWidth = 1.dp.toPx())
                        if (colIndex == 0) {
                            drawLine(color = lineColor, start = Offset(0f, 0f), end = Offset(0f, size.height), strokeWidth = 1.dp.toPx())
                        }
                    }
                    .padding(horizontal = 12.dp, vertical = 10.dp)
            ) {
                Text(
                    text = text,
                    fontFamily = AgentInterFontFamily,
                    fontSize = if (isHeader) 13.sp else 14.sp,
                    lineHeight = 20.sp,
                    fontWeight = if (isHeader) FontWeight.SemiBold else FontWeight.Normal,
                    color = when {
                        isPositive -> AgentColors.Positive
                        isHeader -> AgentColors.Text
                        else -> AgentColors.BodyText
                    }
                )
            }
        }
    }
}

/** Column widths from the longest text in each column: about 7.4dp per character, clamped. */
internal fun agentTableColumnWidths(headers: List<String>, rows: List<List<String>>, colCount: Int): List<Dp> =
    (0 until colCount).map { col ->
        val longest = maxOf(
            headers.getOrNull(col)?.length ?: 0,
            rows.maxOfOrNull { it.getOrNull(col)?.length ?: 0 } ?: 0
        )
        (longest * 7.4f + 28f).coerceIn(88f, 220f).dp
    }

internal fun Modifier.horizontalEdgeFade(scrollState: ScrollState, fade: Dp = 28.dp): Modifier =
    this
        .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
        .drawWithContent {
            drawContent()
            val fadePx = fade.toPx()
            if (scrollState.value > 0) {
                drawRect(
                    brush = Brush.horizontalGradient(
                        colors = listOf(Color.Transparent, Color.Black),
                        startX = 0f,
                        endX = fadePx
                    ),
                    size = Size(fadePx, size.height),
                    blendMode = BlendMode.DstIn
                )
            }
            if (scrollState.value < scrollState.maxValue) {
                drawRect(
                    brush = Brush.horizontalGradient(
                        colors = listOf(Color.Black, Color.Transparent),
                        startX = size.width - fadePx,
                        endX = size.width
                    ),
                    topLeft = Offset(size.width - fadePx, 0f),
                    size = Size(fadePx, size.height),
                    blendMode = BlendMode.DstIn
                )
            }
        }
