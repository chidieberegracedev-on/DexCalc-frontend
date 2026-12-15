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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ExperimentalMaterial3Api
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
            val activeKind = remember(events) { thinkingKindFor(events) }
            ActiveThinkingRow(
                activeLabel = activeLabel,
                activeKind = activeKind,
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
    activeKind: AgentThinkingKind = AgentThinkingKind.REASONING,
    activeDetail: String? = null,
    liveSteps: List<String> = emptyList(),
    reducedMotion: Boolean,
    modifier: Modifier = Modifier
) {
    var textWidthPx by remember { mutableFloatStateOf(240f) }
    var showActivitySheet by remember { mutableStateOf(false) }

    val infiniteTransition = if (!reducedMotion) {
        rememberInfiniteTransition(label = "agent_activity_transition")
    } else {
        null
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
            .then(
                if (liveSteps.isNotEmpty()) {
                    Modifier.clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) { showActivitySheet = true }
                } else {
                    Modifier
                }
            )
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
            AgentThinkingIcon(
                kind = activeKind,
                color = AgentColors.Muted,
                accent = AgentColors.Text,
                reducedMotion = reducedMotion,
                modifier = Modifier.testTag("agent_thinking_sparkle")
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
                        .size(14.dp),
                    color = AgentColors.Muted,
                    strokeWidthDp = 2.dp
                )
            }
        }
    }
    if (!activeDetail.isNullOrBlank()) {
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
    if (showActivitySheet && liveSteps.isNotEmpty()) {
        AgentActivitySheet(steps = liveSteps, inProgressLast = true, onDismiss = { showActivitySheet = false })
    }
    }
}

/**
 * Slide-up "Summary" panel: the real, chronological activities of this task (what was searched, read or checked),
 * not model commentary. Live while a task runs, a record afterwards.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AgentActivitySheet(
    steps: List<String>,
    inProgressLast: Boolean,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = AgentColors.Surface1,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .testTag("agent_activity_sheet")
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .clickable(onClick = onDismiss)
                        .semantics { contentDescription = "Close summary" },
                    contentAlignment = Alignment.Center
                ) {
                    AgentStrokeGlyph(
                        type = AgentGlyphType.CLOSE,
                        modifier = Modifier.size(16.dp),
                        color = AgentColors.Text,
                        strokeWidthDp = 2.2.dp
                    )
                }
                Text(
                    text = "Summary",
                    fontSize = 17.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = AgentColors.Text,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    modifier = Modifier.weight(1f)
                )
                Spacer(modifier = Modifier.width(40.dp))
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 560.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 24.dp, vertical = 12.dp)
            ) {
                ThinkingStepList(steps = steps, inProgressLast = inProgressLast)
                Spacer(modifier = Modifier.height(24.dp))
            }
        }
    }
}

/**
 * Ordered thinking steps as a connected timeline: a rail links the steps, the live step is bright with its
 * explanation underneath, and finished steps are dimmed with a check.
 */
@Composable
private fun ThinkingStepList(
    steps: List<String>,
    inProgressLast: Boolean,
    modifier: Modifier = Modifier
) {
    val railColor = AgentColors.Surface2
    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag("agent_expanded_steps_list")
    ) {
        steps.forEachIndexed { index, step ->
            val (title, detail) = AgentActivityFormatter.splitStep(step)
            val isFailedStep = AgentActivityFormatter.isFailedStep(step)
            val isLiveStep = inProgressLast && index == steps.lastIndex && !isFailedStep
            val isLast = index == steps.lastIndex
            Row(
                modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .width(18.dp)
                        .fillMaxHeight()
                        .drawBehind {
                            if (!isLast) {
                                drawLine(
                                    color = railColor,
                                    start = Offset(size.width / 2f, 16.dp.toPx()),
                                    end = Offset(size.width / 2f, size.height),
                                    strokeWidth = 1.5.dp.toPx()
                                )
                            }
                        },
                    contentAlignment = Alignment.TopCenter
                ) {
                    if (isLiveStep) {
                        Box(
                            modifier = Modifier
                                .padding(top = 6.dp)
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(AgentColors.Text)
                        )
                    } else if (isFailedStep) {
                        AgentStrokeGlyph(
                            type = AgentGlyphType.CLOSE,
                            modifier = Modifier.padding(top = 4.dp).size(12.dp),
                            color = AgentColors.Error,
                            strokeWidthDp = 2.2.dp
                        )
                    } else {
                        AgentStrokeGlyph(
                            type = AgentGlyphType.CHECK,
                            modifier = Modifier.padding(top = 3.dp).size(14.dp),
                            color = AgentColors.Positive,
                            strokeWidthDp = 2.2.dp
                        )
                    }
                }
                Column(
                    modifier = Modifier.padding(bottom = if (isLast) 0.dp else 14.dp),
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Text(
                        text = title,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        color = if (isLiveStep) AgentColors.Text else AgentColors.Muted
                    )
                    if (!detail.isNullOrBlank()) {
                        Text(
                            text = detail,
                            fontSize = 13.sp,
                            lineHeight = 18.sp,
                            color = if (isLiveStep) AgentColors.SubtleText else AgentColors.Muted.copy(alpha = 0.75f)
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
    var showActivitySheet by remember(summaryKey) { mutableStateOf(false) }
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
                                contentDescription = "Thought for $seconds seconds, open activity summary"
                            }
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null
                            ) { showActivitySheet = true }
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
                        .size(14.dp),
                    color = AgentColors.Muted,
                    strokeWidthDp = 2.dp
                )
            }
        }

        if (showActivitySheet && hasExpandableSteps) {
            AgentActivitySheet(steps = stepTitles, inProgressLast = false, onDismiss = { showActivitySheet = false })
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
