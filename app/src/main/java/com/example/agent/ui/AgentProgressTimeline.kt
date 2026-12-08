package com.example.agent.ui

import android.animation.ValueAnimator
import android.content.Context
import android.provider.Settings
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.agent.coordinator.AgentActivityFormatter
import com.example.agent.model.AgentEvent
import com.example.agent.model.AgentRunStatus

/**
 * Live contextual activity indicator (`"Thinking…"` -> real contextual progress with slowly
 * pulsing sparkle icon and subtle horizontal shimmer) and collapsible completed summary
 * (`"Thought for Ns ›"` with green checkmarks).
 *
 * Note: Cancellation is handled by the square Stop button in the floating composer; no separate
 * `"Cancel"` text action is rendered inside the thinking row.
 */
@Composable
fun AgentProgressTimeline(
    events: List<AgentEvent>,
    status: AgentRunStatus,
    elapsedSeconds: Int? = null,
    completedStepsOverride: List<String> = emptyList(),
    streamingAssistantText: String = "",
    summaryKey: String = "active_timeline",
    @Suppress("UNUSED_PARAMETER") onCancelRun: () -> Unit = {},
    animationsDisabledOverride: Boolean? = null,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val reducedMotion = animationsDisabledOverride ?: remember(context) { isReducedMotionEnabled(context) }

    val stepTitles = remember(events, completedStepsOverride) {
        if (completedStepsOverride.isNotEmpty()) {
            completedStepsOverride
        } else {
            AgentActivityFormatter.buildCompletedSteps(events)
        }
    }

    val isRunning = !status.isTerminal &&
        status != AgentRunStatus.IDLE &&
        status != AgentRunStatus.AWAITING_APPROVAL

    when {
        isRunning -> {
            val activeLabel = remember(events, status, streamingAssistantText) {
                AgentActivityFormatter.formatActiveLabel(
                    events = events,
                    status = status,
                    streamingAssistantText = streamingAssistantText
                )
            }
            val activeDetail = remember(events, status) { AgentActivityFormatter.formatActiveDetail(events) }
            ActiveThinkingRow(
                activeLabel = activeLabel,
                activeDetail = activeDetail,
                liveSteps = stepTitles,
                reducedMotion = reducedMotion,
                modifier = modifier
            )
        }

        status == AgentRunStatus.CANCELLED -> {
            Row(
                modifier = modifier
                    .fillMaxWidth()
                    .heightIn(min = 40.dp)
                    .padding(vertical = 4.dp)
                    .testTag("agent_cancelled_status"),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Cancelled",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    color = AgentColors.Muted
                )
            }
        }

        status == AgentRunStatus.COMPLETED && (stepTitles.isNotEmpty() || elapsedSeconds != null) -> {
            CompletedThoughtSummaryRow(
                summaryKey = summaryKey,
                elapsedSeconds = elapsedSeconds,
                stepTitles = stepTitles,
                reducedMotion = reducedMotion,
                modifier = modifier
            )
        }
    }
}

@Composable
private fun ActiveThinkingRow(
    activeLabel: String,
    activeDetail: String? = null,
    liveSteps: List<String> = emptyList(),
    reducedMotion: Boolean,
    modifier: Modifier = Modifier
) {
    var textWidthPx by remember { mutableFloatStateOf(240f) }
    var stepsExpanded by remember { mutableStateOf(false) }

    val infiniteTransition = if (!reducedMotion) {
        rememberInfiniteTransition(label = "agent_activity_transition")
    } else {
        null
    }

    val sparkleScale = if (infiniteTransition != null) {
        val animatedScale by infiniteTransition.animateFloat(
            initialValue = 0.86f,
            targetValue = 1.12f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1050, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "sparkle_pulse_scale"
        )
        animatedScale
    } else {
        1f
    }

    val shimmerBrush = if (infiniteTransition != null) {
        val progress by infiniteTransition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1400, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "shimmer_sweep"
        )
        val bandWidth = (textWidthPx * 0.45f).coerceAtLeast(110f)
        val startX = -bandWidth + (textWidthPx + bandWidth * 2f) * progress
        Brush.linearGradient(
            colors = listOf(
                AgentColors.Muted,
                AgentColors.Text,
                AgentColors.Muted
            ),
            start = Offset(startX, 0f),
            end = Offset(startX + bandWidth, 0f)
        )
    } else {
        null
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag("agent_progress_timeline")
    ) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 40.dp)
            .padding(vertical = 2.dp)
            .clickable(
                enabled = liveSteps.isNotEmpty(),
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) { stepsExpanded = !stepsExpanded }
            .testTag("agent_live_thinking_toggle"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Start
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 36.dp)
        ) {
            AgentSparkleGlyph(
                modifier = Modifier
                    .size(16.dp)
                    .graphicsLayer {
                        scaleX = sparkleScale
                        scaleY = sparkleScale
                    }
                    .testTag("agent_thinking_sparkle"),
                color = AgentColors.Muted
            )

            AnimatedContent(
                targetState = activeLabel,
                transitionSpec = {
                    if (reducedMotion) {
                        EnterTransition.None togetherWith ExitTransition.None
                    } else {
                        (fadeIn(tween(180)) + slideInHorizontally(tween(180)) { it / 14 })
                            .togetherWith(
                                fadeOut(tween(140)) + slideOutHorizontally(tween(140)) { -it / 14 }
                            )
                            .using(SizeTransform(clip = false))
                    }
                },
                label = "active_activity_label",
                modifier = Modifier.weight(1f, fill = false)
            ) { labelText ->
                val activityTextStyle = if (shimmerBrush != null) {
                    TextStyle(
                        brush = shimmerBrush,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Medium
                    )
                } else {
                    TextStyle(
                        color = AgentColors.SubtleText,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
                Text(
                    text = labelText,
                    style = activityTextStyle,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .onSizeChanged { size ->
                            if (size.width > 0) {
                                textWidthPx = size.width.toFloat()
                            }
                        }
                        .testTag("agent_active_activity_label")
                )
            }
            if (liveSteps.isNotEmpty()) {
                AgentStrokeGlyph(
                    type = AgentGlyphType.CHEVRON_RIGHT,
                    modifier = Modifier
                        .size(14.dp)
                        .rotate(if (stepsExpanded) 90f else 0f),
                    color = AgentColors.Muted,
                    strokeWidthDp = 2.dp
                )
            }
        }
    }
    if (!activeDetail.isNullOrBlank() && !stepsExpanded) {
        Text(
            text = activeDetail,
            fontSize = 13.sp,
            lineHeight = 18.sp,
            color = AgentColors.Muted,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .padding(start = 26.dp, bottom = 8.dp)
                .testTag("agent_active_activity_detail")
        )
    }
    AnimatedVisibility(
        visible = stepsExpanded && liveSteps.isNotEmpty(),
        enter = if (reducedMotion) EnterTransition.None else expandVertically() + fadeIn(),
        exit = if (reducedMotion) ExitTransition.None else shrinkVertically() + fadeOut()
    ) {
        ThinkingStepList(
            steps = liveSteps,
            inProgressLast = true,
            modifier = Modifier.padding(start = 2.dp, top = 2.dp, bottom = 10.dp)
        )
    }
    }
}

/** Ordered thinking steps: a title and, when the server provided one, a short explanation underneath. */
@Composable
private fun ThinkingStepList(
    steps: List<String>,
    inProgressLast: Boolean,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag("agent_expanded_steps_list"),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        steps.forEachIndexed { index, step ->
            val (title, detail) = AgentActivityFormatter.splitStep(step)
            val isLiveStep = inProgressLast && index == steps.lastIndex
            Row(
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (isLiveStep) {
                    Box(
                        modifier = Modifier
                            .padding(top = 6.dp, start = 4.dp)
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(AgentColors.Muted)
                    )
                } else {
                    AgentStrokeGlyph(
                        type = AgentGlyphType.CHECK,
                        modifier = Modifier.padding(top = 2.dp).size(14.dp),
                        color = AgentColors.Positive,
                        strokeWidthDp = 2.2.dp
                    )
                }
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = title,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        color = AgentColors.SubtleText
                    )
                    if (!detail.isNullOrBlank()) {
                        Text(
                            text = detail,
                            fontSize = 12.sp,
                            lineHeight = 17.sp,
                            color = AgentColors.Muted
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CompletedThoughtSummaryRow(
    summaryKey: String,
    elapsedSeconds: Int?,
    stepTitles: List<String>,
    reducedMotion: Boolean,
    modifier: Modifier = Modifier
) {
    var expanded by remember(summaryKey) { mutableStateOf(false) }
    val chevronRotation by animateFloatAsState(
        targetValue = if (expanded) 90f else 0f,
        animationSpec = tween(durationMillis = if (reducedMotion) 0 else 180, easing = FastOutSlowInEasing),
        label = "thought_chevron"
    )
    val seconds = (elapsedSeconds ?: 1).coerceAtLeast(1)
    val hasExpandableSteps = stepTitles.isNotEmpty()

    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag("agent_progress_timeline")
    ) {
        Row(
            modifier = Modifier
                .defaultMinSize(minHeight = 40.dp)
                .clip(RoundedCornerShape(10.dp))
                .then(
                    if (hasExpandableSteps) {
                        Modifier
                            .testTag("agent_thought_summary_toggle")
                            .semantics(mergeDescendants = true) {
                                contentDescription = if (expanded) {
                                    "Thought for $seconds seconds, collapse activity steps"
                                } else {
                                    "Thought for $seconds seconds, expand activity steps"
                                }
                            }
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null
                            ) { expanded = !expanded }
                    } else {
                        Modifier
                    }
                )
                .padding(vertical = 8.dp, horizontal = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = "Thought for ${seconds}s",
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                color = AgentColors.Muted,
                modifier = Modifier.testTag("agent_thought_summary_label")
            )
            if (hasExpandableSteps) {
                AgentStrokeGlyph(
                    type = AgentGlyphType.CHEVRON_RIGHT,
                    modifier = Modifier
                        .size(14.dp)
                        .rotate(chevronRotation),
                    color = AgentColors.Muted,
                    strokeWidthDp = 2.dp
                )
            }
        }

        AnimatedVisibility(
            visible = expanded && hasExpandableSteps,
            enter = if (reducedMotion) EnterTransition.None else expandVertically() + fadeIn(),
            exit = if (reducedMotion) ExitTransition.None else shrinkVertically() + fadeOut()
        ) {
            ThinkingStepList(
                steps = stepTitles,
                inProgressLast = false,
                modifier = Modifier.padding(top = 2.dp, bottom = 10.dp)
            )
        }
    }
}

private fun isReducedMotionEnabled(context: Context): Boolean {
    val animatorsEnabled = runCatching { ValueAnimator.areAnimatorsEnabled() }.getOrDefault(true)
    val scale = runCatching {
        Settings.Global.getFloat(
            context.contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            1.0f
        )
    }.getOrDefault(1.0f)
    return !animatorsEnabled || scale == 0f
}
