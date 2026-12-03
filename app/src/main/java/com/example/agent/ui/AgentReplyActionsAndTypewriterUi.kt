package com.example.agent.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.widget.Toast
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.ThumbDown
import androidx.compose.material.icons.outlined.ThumbUp
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.ThumbDown
import androidx.compose.material.icons.rounded.ThumbUp
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.agent.model.AgentMessage
import java.util.Locale

// ============================================================================
// Part B — 6. Reply Plain-Text Extraction (Copy / Share / Read Aloud)
// ============================================================================

/**
 * Extracts clean reply prose from an assistant [AgentMessage] for Copy, Share, and Read Aloud.
 * Never includes internal block labels/types, and never duplicates `summaryText` when paragraph/text
 * blocks already carry the body.
 */
fun extractPlainReplyText(message: AgentMessage): String {
    val structured = message.structuredResponse
    if (structured == null) {
        return message.content.trim()
    }
    val parts = mutableListOf<String>()
    val includeSummary = shouldRenderVisibleSummaryText(structured)
    if (includeSummary && structured.summaryText.isNotBlank()) {
        parts += structured.summaryText.trim()
    }
    structured.blocks.forEach { block ->
        when (block.type.trim().lowercase(Locale.US)) {
            "heading" -> {
                val h = block.effectiveHeadingText.trim()
                if (h.isNotBlank()) parts += h
                block.subtitle?.trim()?.takeIf { it.isNotBlank() }?.let { parts += it }
                block.body?.trim()?.takeIf { it.isNotBlank() }?.let { parts += it }
            }
            "paragraph", "text", "markdown", "citation", "citations" -> {
                val body = block.effectiveParagraphText.trim()
                if (body.isNotBlank()) parts += body
            }
            "list", "checklist" -> {
                val itemsText = block.listItems.mapNotNull { item ->
                    val line = listOfNotNull(
                        item.text.trim().takeIf { it.isNotBlank() },
                        item.detail?.trim()?.takeIf { it.isNotBlank() }
                    ).joinToString(" — ")
                    line.takeIf { it.isNotBlank() }
                }
                if (itemsText.isNotEmpty()) {
                    parts += if (block.effectiveOrdered) {
                        itemsText.mapIndexed { idx, line -> "${idx + 1}. $line" }.joinToString("\n")
                    } else {
                        itemsText.joinToString("\n") { "• $it" }
                    }
                }
            }
            "copy_card", "copy" -> {
                block.effectiveCopy?.text?.trim()?.takeIf { it.isNotBlank() }?.let { parts += it }
            }
            "code" -> {
                val codeText = block.effectiveCodeBlock?.content?.trim()
                    ?: block.code?.trim()
                if (!codeText.isNullOrBlank()) parts += codeText
            }
            "document_reference", "doc_reference", "doc_ref", "file_reference" -> {
                block.effectiveDocumentReference?.effectiveTitle?.trim()?.takeIf { it.isNotBlank() }?.let { parts += it }
            }
            "callout", "warning", "error" -> {
                val text = listOfNotNull(
                    block.effectiveTitle?.trim()?.takeIf { it.isNotBlank() },
                    block.body?.trim()?.takeIf { it.isNotBlank() }
                        ?: block.text?.trim()?.takeIf { it.isNotBlank() }
                ).joinToString("\n")
                if (text.isNotBlank()) parts += text
            }
        }
    }
    val joined = parts.joinToString("\n\n").trim()
    return joined
        .ifBlank { structured.summaryText.trim() }
        .ifBlank { message.content.trim() }
}

// ============================================================================
// Part B — 7. Reduced-Motion Helper & Whole-Block Typewriter Reveal
// ============================================================================

/**
 * Checks Android's system "Remove animations" setting (`Settings.Global.ANIMATOR_DURATION_SCALE == 0f`).
 */
fun isSystemAnimationsDisabled(context: Context): Boolean {
    return runCatching {
        val scale = Settings.Global.getFloat(
            context.contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            1f
        )
        scale <= 0f
    }.getOrDefault(false)
}

/**
 * Renders a plain assistant paragraph with Inter `17.sp` / `27.sp` (~1.6x line height).
 * When [animateReveal] is true and system animations are enabled, smoothly reveals the whole
 * paragraph block at ~3 characters every 10ms, settling to the exact full text and invoking
 * [onRevealTick] so the conversation list can stay gently anchored to the bottom ONLY when the
 * user is already near the bottom.
 */
@Composable
fun AgentTypewriterParagraphText(
    fullText: String,
    textColor: Color,
    boldColor: Color,
    animateReveal: Boolean,
    revealKey: String,
    onRevealTick: (() -> Unit)? = null,
    animationsDisabledOverride: Boolean? = null,
    parseMarkdown: (String, Color) -> AnnotatedString,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val animationsDisabled = animationsDisabledOverride ?: remember(context) {
        isSystemAnimationsDisabled(context)
    }
    val shouldAnimate = animateReveal && !animationsDisabled && fullText.length > 3

    val progressAnim = remember(revealKey, fullText, shouldAnimate) {
        Animatable(if (shouldAnimate) 0f else fullText.length.toFloat())
    }

    LaunchedEffect(revealKey, fullText, shouldAnimate) {
        if (!shouldAnimate) {
            progressAnim.snapTo(fullText.length.toFloat())
            return@LaunchedEffect
        }
        val durationMs = (((fullText.length + 2) / 3) * 10).coerceIn(16, 4500)
        var lastTickChars = 0
        progressAnim.animateTo(
            targetValue = fullText.length.toFloat(),
            animationSpec = tween(durationMillis = durationMs, easing = LinearEasing)
        ) {
            val current = value.toInt()
            if (current - lastTickChars >= 18) {
                lastTickChars = current
                onRevealTick?.invoke()
            }
        }
        onRevealTick?.invoke()
    }

    val revealedChars = progressAnim.value.toInt().coerceIn(0, fullText.length)
    val visibleText = if (revealedChars >= fullText.length) {
        fullText
    } else {
        fullText.substring(0, revealedChars)
    }

    Text(
        text = parseMarkdown(visibleText, boldColor),
        fontFamily = AgentInterFontFamily,
        fontSize = 17.sp,
        lineHeight = 27.sp,
        color = textColor,
        modifier = modifier.fillMaxWidth()
    )
}

// ============================================================================
// Part B — 8. Real Android TextToSpeech Controller (Read Aloud)
// ============================================================================

interface AgentReadAloudDriver {
    fun speak(utteranceId: String, text: String, onFinished: () -> Unit, onError: (String) -> Unit)
    fun stop()
    fun shutdown()
}

class AndroidTextToSpeechDriver(private val context: Context) : AgentReadAloudDriver {
    private var tts: TextToSpeech? = null
    @Volatile
    private var isReady: Boolean = false
    private var pendingSpeak: Triple<String, String, () -> Unit>? = null
    private var activeFinishCallback: (() -> Unit)? = null

    private fun ensureInitialized(onInitFailure: (String) -> Unit) {
        if (tts != null) return
        val engine = TextToSpeech(context.applicationContext) { status ->
            if (status == TextToSpeech.SUCCESS) {
                isReady = true
                runCatching { tts?.language = Locale.getDefault() }
                val pending = pendingSpeak
                pendingSpeak = null
                if (pending != null) {
                    activeFinishCallback = pending.third
                    tts?.speak(pending.second, TextToSpeech.QUEUE_FLUSH, null, pending.first)
                }
            } else {
                isReady = false
                pendingSpeak = null
                onInitFailure("Read aloud is unavailable on this device.")
            }
        }
        engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) = Unit
            override fun onDone(utteranceId: String?) {
                activeFinishCallback?.invoke()
            }
            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) {
                activeFinishCallback?.invoke()
            }
            override fun onError(utteranceId: String?, errorCode: Int) {
                activeFinishCallback?.invoke()
            }
        })
        tts = engine
    }

    override fun speak(
        utteranceId: String,
        text: String,
        onFinished: () -> Unit,
        onError: (String) -> Unit
    ) {
        if (text.isBlank()) {
            onFinished()
            return
        }
        runCatching {
            if (tts == null) {
                pendingSpeak = Triple(utteranceId, text, onFinished)
                ensureInitialized(onError)
            } else if (!isReady) {
                pendingSpeak = Triple(utteranceId, text, onFinished)
            } else {
                activeFinishCallback = onFinished
                tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, utteranceId)
            }
        }.onFailure {
            onError("Read aloud is unavailable on this device.")
        }
    }

    override fun stop() {
        pendingSpeak = null
        activeFinishCallback = null
        runCatching { tts?.stop() }
    }

    override fun shutdown() {
        pendingSpeak = null
        activeFinishCallback = null
        runCatching {
            tts?.stop()
            tts?.shutdown()
        }
        tts = null
        isReady = false
    }
}

@Stable
class AgentTtsController(
    private val driver: AgentReadAloudDriver
) {
    var speakingMessageId by mutableStateOf<String?>(null)
        private set

    fun toggleSpeak(
        messageId: String,
        text: String,
        onError: (String) -> Unit = {}
    ) {
        if (speakingMessageId == messageId) {
            stop()
            return
        }
        stop()
        if (text.isBlank()) return
        speakingMessageId = messageId
        driver.speak(
            utteranceId = messageId,
            text = text,
            onFinished = {
                if (speakingMessageId == messageId) {
                    speakingMessageId = null
                }
            },
            onError = { err ->
                if (speakingMessageId == messageId) {
                    speakingMessageId = null
                }
                onError(err)
            }
        )
    }

    fun stop() {
        speakingMessageId = null
        driver.stop()
    }

    fun shutdown() {
        speakingMessageId = null
        driver.shutdown()
    }
}

@Composable
fun rememberAgentTtsController(
    driverOverride: AgentReadAloudDriver? = null
): AgentTtsController {
    val context = LocalContext.current
    val driver = remember(driverOverride, context) {
        driverOverride ?: AndroidTextToSpeechDriver(context)
    }
    val controller = remember(driver) { AgentTtsController(driver) }
    DisposableEffect(controller) {
        onDispose {
            controller.shutdown()
        }
    }
    return controller
}

// ============================================================================
// Part B — 9. Six Real Actions Beneath Every Completed Assistant Reply
// ============================================================================

/**
 * Six muted icon buttons in exact Part B order beneath every completed assistant reply:
 * 1. Copy (reply text only -> Clipboard + "Copied" toast)
 * 2. Share (Android native Share sheet via Intent.ACTION_SEND)
 * 3. Read aloud (real Android TextToSpeech; green while speaking; tap again stops)
 * 4. Good response (green/filled when active; mutually exclusive with Bad; tap again clears)
 * 5. Bad response (filled when active; mutually exclusive with Good; tap again clears)
 * 6. Retry (regenerates this assistant message on the backend)
 */
@Composable
fun AgentAssistantActionRow(
    message: AgentMessage,
    isSpeaking: Boolean,
    isFeedbackEnabled: Boolean,
    isRegenerateEnabled: Boolean,
    showRetryButton: Boolean = true,
    onCopy: (String) -> Unit,
    onShare: (String) -> Unit,
    onToggleReadAloud: (String) -> Unit,
    onGoodResponse: () -> Unit,
    onBadResponse: () -> Unit,
    onRetryMessage: () -> Unit,
    modifier: Modifier = Modifier
) {
    val replyText = remember(message.id, message.content, message.structuredResponse) {
        extractPlainReplyText(message)
    }
    val rating = message.effectiveFeedbackRating
    val isGoodSelected = rating == "up"
    val isBadSelected = rating == "down"

    Row(
        modifier = modifier
            .fillMaxWidth(0.48f)
            .widthIn(max = 176.dp)
            .padding(top = 2.dp)
            .offset(x = (-4).dp)
            .testTag("agent_assistant_actions_${message.id}"),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        // 1. Copy
        AssistantActionIconButton(
            contentDesc = "Copy reply",
            testTag = "agent_action_copy_${message.id}",
            onClick = { onCopy(replyText) }
        ) {
            Icon(
                imageVector = Icons.Rounded.ContentCopy,
                contentDescription = null,
                tint = AgentColors.Muted,
                modifier = Modifier.size(17.dp)
            )
        }

        // 2. Share
        AssistantActionIconButton(
            contentDesc = "Share reply",
            testTag = "agent_action_share_${message.id}",
            onClick = { onShare(replyText) }
        ) {
            Icon(
                imageVector = Icons.Outlined.Share,
                contentDescription = null,
                tint = AgentColors.Muted,
                modifier = Modifier.size(17.dp)
            )
        }

        // 3. Read aloud (green + filled while speaking)
        AssistantActionIconButton(
            contentDesc = if (isSpeaking) "Stop reading aloud" else "Read aloud",
            stateDesc = if (isSpeaking) "speaking" else "idle",
            testTag = "agent_action_read_aloud_${message.id}",
            onClick = { onToggleReadAloud(replyText) }
        ) {
            Icon(
                imageVector = if (isSpeaking) {
                    Icons.AutoMirrored.Rounded.VolumeUp
                } else {
                    Icons.AutoMirrored.Outlined.VolumeUp
                },
                contentDescription = null,
                tint = if (isSpeaking) AgentColors.Positive else AgentColors.Muted,
                modifier = Modifier.size(18.dp)
            )
        }

        // 4. Good response (green + filled when selected)
        AssistantActionIconButton(
            contentDesc = "Good response",
            stateDesc = if (isGoodSelected) "selected" else "unselected",
            enabled = isFeedbackEnabled,
            testTag = "agent_action_good_${message.id}",
            onClick = onGoodResponse
        ) {
            Icon(
                imageVector = if (isGoodSelected) Icons.Rounded.ThumbUp else Icons.Outlined.ThumbUp,
                contentDescription = null,
                tint = if (isGoodSelected) AgentColors.Positive else AgentColors.Muted,
                modifier = Modifier.size(17.dp)
            )
        }

        // 5. Bad response (filled when selected)
        AssistantActionIconButton(
            contentDesc = "Bad response",
            stateDesc = if (isBadSelected) "selected" else "unselected",
            enabled = isFeedbackEnabled,
            testTag = "agent_action_bad_${message.id}",
            onClick = onBadResponse
        ) {
            Icon(
                imageVector = if (isBadSelected) Icons.Rounded.ThumbDown else Icons.Outlined.ThumbDown,
                contentDescription = null,
                tint = if (isBadSelected) AgentColors.Text else AgentColors.Muted,
                modifier = Modifier.size(17.dp)
            )
        }

        // 6. Retry / Regenerate — rendered ONLY on the newest visible assistant message when completed & persisted
        if (showRetryButton) {
            AssistantActionIconButton(
                contentDesc = "Retry response",
                enabled = isRegenerateEnabled,
                testTag = "agent_action_retry_${message.id}",
                onClick = onRetryMessage
            ) {
                Icon(
                    imageVector = Icons.Rounded.Refresh,
                    contentDescription = null,
                    tint = AgentColors.Muted,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
private fun AssistantActionIconButton(
    contentDesc: String,
    testTag: String,
    stateDesc: String? = null,
    enabled: Boolean = true,
    onClick: () -> Unit,
    content: @Composable BoxScope.() -> Unit
) {
    Box(
        modifier = Modifier
            .width(28.dp)
            .height(34.dp)
            .clip(CircleShape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .testTag(testTag)
            .semantics {
                contentDescription = contentDesc
                if (stateDesc != null) {
                    stateDescription = stateDesc
                }
            },
        contentAlignment = Alignment.Center,
        content = content
    )
}

internal fun copyReplyTextToClipboard(context: Context, text: String) {
    if (text.isBlank()) return
    runCatching {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        clipboard?.setPrimaryClip(ClipData.newPlainText("DexCalc AI reply", text))
        Toast.makeText(context, "Copied", Toast.LENGTH_SHORT).show()
    }
}

internal fun buildReplyShareIntent(text: String): Intent {
    val sendIntent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, text)
    }
    return Intent.createChooser(sendIntent, "Share reply").apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
}
