package com.example.agent.ui

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.example.agent.model.AgentEvent
import com.example.agent.model.AgentEventType
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** What the agent is doing right now. Drives which animated icon replaces the generic sparkle. */
enum class AgentThinkingKind { REASONING, SEARCH, READ, WRITE, BUILD, CALCULATE, VERIFY }

/** Pure mapping from the newest meaningful progress event to an icon kind (unit-tested). */
fun thinkingKindFor(events: List<AgentEvent>): AgentThinkingKind {
    val latest = events.lastOrNull {
        it.parsedType != AgentEventType.UNKNOWN &&
            it.parsedType != AgentEventType.FAILED &&
            it.parsedType != AgentEventType.CANCELLED
    } ?: return AgentThinkingKind.REASONING
    val detail = latest.detail?.lowercase().orEmpty()
    return when (latest.parsedType) {
        AgentEventType.BUILD_FILE_STARTED, AgentEventType.BUILD_FILE_COMPLETED -> AgentThinkingKind.WRITE
        AgentEventType.BUILD_PLAN_STARTED, AgentEventType.BUILD_PLAN_COMPLETED -> AgentThinkingKind.BUILD
        AgentEventType.TOOL_STARTED, AgentEventType.TOOL_COMPLETED -> AgentThinkingKind.CALCULATE
        AgentEventType.SERVER_TOOL_STARTED, AgentEventType.SERVER_TOOL_COMPLETED,
        AgentEventType.SKILL_ACTIVATED, AgentEventType.SKILL_LOADED -> when {
            detail.contains("search") || detail.contains("checking which") -> AgentThinkingKind.SEARCH
            else -> AgentThinkingKind.READ
        }
        AgentEventType.BLOCK_COMPLETED, AgentEventType.COMPLETED -> AgentThinkingKind.VERIFY
        else -> AgentThinkingKind.REASONING
    }
}

/**
 * A small, tasteful animated mark for the live "thinking" row. Each kind has its own motion so the user can
 * see *what* is happening (searching, reading, writing, building, calculating, checking) at a glance.
 */
@Composable
fun AgentThinkingIcon(
    kind: AgentThinkingKind,
    color: Color,
    accent: Color,
    reducedMotion: Boolean,
    modifier: Modifier = Modifier
) {
    val transition = if (reducedMotion) null else rememberInfiniteTransition(label = "thinking_icon")
    val phase = if (transition != null) {
        val animated by transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(1600, easing = LinearEasing), RepeatMode.Restart),
            label = "thinking_icon_phase"
        )
        animated
    } else {
        0.35f
    }
    Crossfade(targetState = kind, label = "thinking_icon_kind", modifier = modifier) { current ->
        Canvas(modifier = Modifier.size20()) {
            val s = size.minDimension
            val stroke = Stroke(width = s * 0.1f, cap = StrokeCap.Round)
            val angle = (phase * 2f * PI).toFloat()
            when (current) {
                AgentThinkingKind.REASONING -> {
                    // Two translucent orbs circling each other.
                    val r = s * 0.3f
                    val orbit = s * 0.16f
                    val c = Offset(s / 2f, s / 2f)
                    drawCircle(color.copy(alpha = 0.55f), r, c + Offset(cos(angle) * orbit, sin(angle) * orbit))
                    drawCircle(accent.copy(alpha = 0.55f), r, c - Offset(cos(angle) * orbit, sin(angle) * orbit))
                }
                AgentThinkingKind.SEARCH -> {
                    // A lens sweeping in a small circle, with its handle.
                    val lens = s * 0.26f
                    val centre = Offset(s * 0.46f + cos(angle) * s * 0.08f, s * 0.46f + sin(angle) * s * 0.08f)
                    drawCircle(color, lens, centre, style = stroke)
                    val h = Offset(centre.x + lens * 0.72f, centre.y + lens * 0.72f)
                    drawLine(accent, h, Offset(s * 0.9f, s * 0.9f), strokeWidth = s * 0.12f, cap = StrokeCap.Round)
                }
                AgentThinkingKind.READ -> {
                    // Text lines with a highlight sweeping down.
                    val ys = listOf(0.26f, 0.5f, 0.74f)
                    ys.forEachIndexed { i, y ->
                        val active = ((phase * 3f).toInt() % 3) == i
                        drawLine(
                            if (active) accent else color.copy(alpha = 0.6f),
                            Offset(s * 0.16f, s * y), Offset(s * (if (i == 2) 0.6f else 0.84f), s * y),
                            strokeWidth = s * 0.11f, cap = StrokeCap.Round
                        )
                    }
                }
                AgentThinkingKind.WRITE -> {
                    // Lines typing out one after another.
                    listOf(0.26f, 0.5f, 0.74f).forEachIndexed { i, y ->
                        val local = ((phase * 3f) - i).coerceIn(0f, 1f)
                        val length = 0.2f + 0.64f * local
                        drawLine(
                            if (local in 0.01f..0.99f) accent else color.copy(alpha = 0.7f),
                            Offset(s * 0.16f, s * y), Offset(s * (0.16f + length * 0.84f), s * y),
                            strokeWidth = s * 0.11f, cap = StrokeCap.Round
                        )
                    }
                }
                AgentThinkingKind.BUILD -> {
                    // 2x2 blocks lighting up in turn.
                    val cell = s * 0.34f
                    val gap = s * 0.1f
                    val lit = (phase * 4f).toInt() % 4
                    for (i in 0 until 4) {
                        val x = s * 0.1f + (i % 2) * (cell + gap)
                        val y = s * 0.1f + (i / 2) * (cell + gap)
                        drawRect(if (i == lit) accent else color.copy(alpha = 0.5f), Offset(x, y), Size(cell, cell))
                    }
                }
                AgentThinkingKind.CALCULATE -> {
                    // 3x3 dots with a diagonal wave.
                    for (row in 0 until 3) for (col in 0 until 3) {
                        val wave = ((phase * 5f) - (row + col)).let { v -> 1f - (kotlin.math.abs(v % 5f - 1f)).coerceIn(0f, 1f) }
                        drawCircle(
                            color.copy(alpha = 0.35f + 0.65f * wave),
                            s * (0.07f + 0.03f * wave),
                            Offset(s * (0.2f + col * 0.3f), s * (0.2f + row * 0.3f))
                        )
                    }
                }
                AgentThinkingKind.VERIFY -> {
                    // A ring that fills while a tick appears.
                    drawArc(
                        color = color.copy(alpha = 0.4f), startAngle = 0f, sweepAngle = 360f, useCenter = false,
                        topLeft = Offset(s * 0.1f, s * 0.1f), size = Size(s * 0.8f, s * 0.8f), style = stroke
                    )
                    drawArc(
                        color = accent, startAngle = -90f, sweepAngle = 360f * phase, useCenter = false,
                        topLeft = Offset(s * 0.1f, s * 0.1f), size = Size(s * 0.8f, s * 0.8f), style = stroke
                    )
                }
            }
        }
    }
}

private fun Modifier.size20(): Modifier = this.then(Modifier.size(20.dp))
