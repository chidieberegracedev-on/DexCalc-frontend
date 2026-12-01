package com.example.agent.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.agent.model.AgentDiagramData
import com.example.agent.model.AgentDiagramEdge
import com.example.agent.model.AgentDiagramNode

// ============================================================================
// Clean inline flow diagram: boxes stacked top to bottom, centred, with arrows.
// Replaces the tiny scaled canvas for ordinary diagrams (up to 10 nodes, no swimlanes).
// ============================================================================

private fun isFeedbackEdge(edge: AgentDiagramEdge): Boolean =
    edge.effectiveType.equals("feedback", ignoreCase = true)

/**
 * Splits nodes into rows (layers) by walking the edges from the start. Nodes in the same layer
 * sit side by side. Feedback edges are ignored so loops do not break the order. Nodes that are
 * only reachable through a cycle are placed one per layer after the others, in their given order.
 */
internal fun computeDiagramLayers(
    nodes: List<AgentDiagramNode>,
    edges: List<AgentDiagramEdge>
): List<List<AgentDiagramNode>> {
    if (nodes.isEmpty()) return emptyList()
    val ids = nodes.map { it.id }.toSet()
    val forward = edges.filter { it.from in ids && it.to in ids && it.from != it.to && !isFeedbackEdge(it) }
    val level = HashMap<String, Int>()
    val indegree = HashMap<String, Int>()
    nodes.forEach { indegree[it.id] = 0 }
    forward.forEach { indegree[it.to] = (indegree[it.to] ?: 0) + 1 }
    val queue = ArrayDeque<String>()
    nodes.forEach { node ->
        if ((indegree[node.id] ?: 0) == 0) {
            level[node.id] = 0
            queue.addLast(node.id)
        }
    }
    while (queue.isNotEmpty()) {
        val current = queue.removeFirst()
        forward.filter { it.from == current }.forEach { edge ->
            level[edge.to] = maxOf(level[edge.to] ?: 0, (level[current] ?: 0) + 1)
            indegree[edge.to] = (indegree[edge.to] ?: 1) - 1
            if (indegree[edge.to] == 0) queue.addLast(edge.to)
        }
    }
    var nextLevel = (level.values.maxOrNull() ?: -1) + 1
    nodes.forEach { node ->
        if (node.id !in level) {
            level[node.id] = nextLevel
            nextLevel += 1
        }
    }
    return nodes.groupBy { level[it.id] ?: 0 }.toSortedMap().values.toList()
}

private val FlowPalette = listOf(
    Color(0xFF9A9AA2), // neutral grey
    Color(0xFF4C8DFF), // blue
    Color(0xFF8B6CF0), // purple
    Color(0xFF2FC58B), // green
    Color(0xFFE7A93B)  // amber
)

internal fun diagramAccentFor(node: AgentDiagramNode, layerIndex: Int): Color {
    when (node.status?.trim()?.lowercase().orEmpty()) {
        "failed", "error" -> return Color(0xFFE5484D)
        "warning" -> return Color(0xFFE7A93B)
        "completed" -> return Color(0xFF2FC58B)
    }
    return when (node.category?.trim()?.lowercase().orEmpty()) {
        "input", "person" -> FlowPalette[0]
        "process", "system" -> FlowPalette[1]
        "tool", "event" -> FlowPalette[2]
        "data", "output" -> FlowPalette[3]
        "decision" -> FlowPalette[4]
        else -> FlowPalette[layerIndex % FlowPalette.size]
    }
}

@Composable
internal fun AgentDiagramFlowStack(
    blockId: String,
    diagram: AgentDiagramData,
    selectedNodeId: String?,
    onSelectNode: (String) -> Unit
) {
    val layers = remember(diagram) { computeDiagramLayers(diagram.nodes, diagram.edges) }
    val nodeIds = remember(diagram) { diagram.nodes.map { it.id }.toSet() }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .testTag("agent_diagram_flow_$blockId"),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        layers.forEachIndexed { layerIndex, layer ->
            val rows = layer.chunked(2)
            rows.forEachIndexed { rowIndex, rowNodes ->
                val hasConnector = layerIndex > 0 || rowIndex > 0
                Row(
                    modifier = Modifier
                        .widthIn(max = if (layer.size == 1) 260.dp else 340.dp)
                        .fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    rowNodes.forEach { node ->
                        val incomingLabel = diagram.edges.firstOrNull {
                            it.to == node.id && it.from in nodeIds && !isFeedbackEdge(it)
                        }?.label
                        Column(
                            modifier = Modifier.weight(1f),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            if (hasConnector) {
                                FlowConnector(label = incomingLabel)
                            }
                            FlowNodeBox(
                                blockId = blockId,
                                node = node,
                                accent = diagramAccentFor(node, layerIndex),
                                selected = node.id == selectedNodeId,
                                onClick = { onSelectNode(node.id) }
                            )
                        }
                    }
                    if (rowNodes.size == 1 && layer.size > 1) {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@Composable
private fun FlowConnector(label: String?) {
    val lineColor = AgentColors.Muted.copy(alpha = 0.7f)
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        if (!label.isNullOrBlank()) {
            Text(
                text = label,
                fontFamily = AgentInterFontFamily,
                fontSize = 11.sp,
                lineHeight = 14.sp,
                color = AgentColors.Muted,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 4.dp)
            )
        }
        Canvas(
            modifier = Modifier
                .width(14.dp)
                .height(24.dp)
        ) {
            val cx = size.width / 2f
            val stroke = 1.5.dp.toPx()
            val bottom = size.height - 1.dp.toPx()
            val head = 4.5.dp.toPx()
            drawLine(color = lineColor, start = Offset(cx, 0f), end = Offset(cx, bottom), strokeWidth = stroke, cap = StrokeCap.Round)
            drawLine(color = lineColor, start = Offset(cx - head, bottom - head), end = Offset(cx, bottom), strokeWidth = stroke, cap = StrokeCap.Round)
            drawLine(color = lineColor, start = Offset(cx + head, bottom - head), end = Offset(cx, bottom), strokeWidth = stroke, cap = StrokeCap.Round)
        }
    }
}

@Composable
private fun FlowNodeBox(
    blockId: String,
    node: AgentDiagramNode,
    accent: Color,
    selected: Boolean,
    onClick: () -> Unit
) {
    val shape = RoundedCornerShape(14.dp)
    val isDark = AgentColors.IsDark
    val titleColor = lerp(accent, if (isDark) Color.White else Color.Black, 0.4f)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(accent.copy(alpha = if (isDark) 0.16f else 0.12f))
            .border(
                width = if (selected) 1.5.dp else 1.dp,
                color = accent.copy(alpha = if (selected) 0.95f else 0.5f),
                shape = shape
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp)
            .testTag("agent_diagram_node_${blockId}_${node.id}"),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = node.effectiveLabel,
            fontFamily = AgentInterFontFamily,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            color = titleColor,
            textAlign = TextAlign.Center
        )
        val description = node.effectiveDescription
        if (!description.isNullOrBlank()) {
            Text(
                text = description,
                fontFamily = AgentInterFontFamily,
                fontSize = 12.sp,
                lineHeight = 16.sp,
                color = titleColor.copy(alpha = 0.8f),
                textAlign = TextAlign.Center,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 2.dp)
            )
        }
    }
}
