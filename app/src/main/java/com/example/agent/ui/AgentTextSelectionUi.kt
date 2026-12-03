package com.example.agent.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.text.selection.TextSelectionColors
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.rounded.CheckCircleOutline
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.ClipboardManager as ComposeClipboardManager
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalTextToolbar
import androidx.compose.ui.platform.TextToolbar
import androidx.compose.ui.platform.TextToolbarStatus
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Callback invoked when the user highlights text inside an AI response and taps "Ask Dex Agent".
 */
internal val LocalAgentAskDexWithSelection = compositionLocalOf<((String) -> Unit)?> { null }

/**
 * Callback invoked when text is copied (either from a user message long-press menu or AI text selection)
 * so the screen can display visual confirmation feedback.
 */
internal val LocalAgentClipboardFeedback = compositionLocalOf<((String) -> Unit)?> { null }

/**
 * Intercepting [ComposeClipboardManager] used inside [AgentSelectableResponseContainer] so that:
 * - Tapping "Copy" in the selection toolbar copies the exact highlighted substring to the device clipboard
 *   and triggers visual confirmation.
 * - Tapping "Ask Dex Agent" invokes Compose's internal selection `onCopyRequested` callback while
 *   intercepting the resulting [AnnotatedString] so we extract the exact highlighted range across
 *   paragraphs, headings, bullets, and code blocks without clobbering the user's system clipboard.
 */
internal class AgentInterceptingClipboardManager(
    private val context: Context,
    private val delegate: ComposeClipboardManager
) : ComposeClipboardManager {
    var interceptNextForAskDex: Boolean = false
    var lastCapturedText: String? = null

    override fun setText(annotatedString: AnnotatedString) {
        val raw = annotatedString.text
        lastCapturedText = raw
        if (interceptNextForAskDex) {
            interceptNextForAskDex = false
            return
        }
        delegate.setText(annotatedString)
        runCatching {
            val sys = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            sys?.setPrimaryClip(ClipData.newPlainText("Selected text", raw))
        }
    }

    override fun getText(): AnnotatedString? = delegate.getText()

    override fun hasText(): Boolean = delegate.hasText()
}

/**
 * Custom [TextToolbar] that bridges Jetpack Compose's [SelectionContainer] to an in-app
 * contextual selection bar containing "Copy" and "Ask Dex Agent".
 */
internal class AgentResponseSelectionTextToolbar : TextToolbar {
    var isVisible by mutableStateOf(false)
        private set

    var anchorRect: Rect = Rect.Zero
        private set

    var onCopyRequestedCallback: (() -> Unit)? = null
        private set

    var onSelectAllRequestedCallback: (() -> Unit)? = null
        private set

    var fallbackSelectedText: String? = null
        private set

    override val status: TextToolbarStatus
        get() = if (isVisible) TextToolbarStatus.Shown else TextToolbarStatus.Hidden

    override fun showMenu(
        rect: Rect,
        onCopyRequested: (() -> Unit)?,
        onPasteRequested: (() -> Unit)?,
        onCutRequested: (() -> Unit)?,
        onSelectAllRequested: (() -> Unit)?
    ) {
        anchorRect = rect
        onCopyRequestedCallback = onCopyRequested
        onSelectAllRequestedCallback = onSelectAllRequested
        val shouldShow = onCopyRequested != null || onSelectAllRequested != null || !fallbackSelectedText.isNullOrBlank()
        if (isVisible != shouldShow) {
            isVisible = shouldShow
        }
    }

    fun showWithSelectedExcerpt(selectedText: String) {
        fallbackSelectedText = selectedText
        isVisible = true
    }

    override fun hide() {
        onCopyRequestedCallback = null
        onSelectAllRequestedCallback = null
        fallbackSelectedText = null
        if (isVisible) {
            isVisible = false
        }
    }
}

/**
 * Wraps AI-generated response text/blocks in a native [SelectionContainer] with custom DexCalc
 * selection handles and a contextual action menu providing:
 * - **Copy**: Copies only the highlighted text portion to the clipboard.
 * - **Ask Dex Agent**: Passes the highlighted text into the chat composer as contextual content and focuses the input.
 */
@Composable
fun AgentSelectableResponseContainer(
    messageId: String = "response",
    fallbackFullText: String = "",
    onAskDexAgent: ((String) -> Unit)? = LocalAgentAskDexWithSelection.current,
    onCopiedFeedback: ((String) -> Unit)? = LocalAgentClipboardFeedback.current,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val baseClipboard = LocalClipboardManager.current
    val interceptingClipboard = remember(context, baseClipboard) {
        AgentInterceptingClipboardManager(context, baseClipboard)
    }
    val selectionToolbar = remember(messageId) {
        AgentResponseSelectionTextToolbar()
    }
    val selectionColors = remember {
        TextSelectionColors(
            handleColor = Color(0xFF22E07A),
            backgroundColor = Color(0xFF22E07A).copy(alpha = 0.25f)
        )
    }

    CompositionLocalProvider(
        LocalClipboardManager provides interceptingClipboard,
        LocalTextToolbar provides selectionToolbar,
        LocalTextSelectionColors provides selectionColors
    ) {
        Box(
            modifier = modifier
                .fillMaxWidth()
                .semantics {
                    customActions = listOf(
                        CustomAccessibilityAction("Select response text") {
                            selectionToolbar.showWithSelectedExcerpt(fallbackFullText)
                            true
                        }
                    )
                }
                .testTag("agent_selectable_response_$messageId")
        ) {
            SelectionContainer(
                modifier = Modifier.fillMaxWidth()
            ) {
                content()
            }

            if (selectionToolbar.isVisible) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                ) {
                    AgentTextSelectionActionMenu(
                        messageId = messageId,
                        onCopySelected = {
                            interceptingClipboard.interceptNextForAskDex = false
                            interceptingClipboard.lastCapturedText = null
                            selectionToolbar.onCopyRequestedCallback?.invoke()
                            val copied = interceptingClipboard.lastCapturedText?.takeIf { it.isNotBlank() }
                                ?: selectionToolbar.fallbackSelectedText?.takeIf { it.isNotBlank() }
                                ?: fallbackFullText
                            if (copied.isNotBlank() && interceptingClipboard.lastCapturedText.isNullOrBlank()) {
                                copyPlainTextToDeviceClipboard(context, "Selected text", copied)
                            }
                            selectionToolbar.hide()
                            onCopiedFeedback?.invoke("Copied selected text")
                        },
                        onAskDexSelected = {
                            interceptingClipboard.interceptNextForAskDex = true
                            interceptingClipboard.lastCapturedText = null
                            selectionToolbar.onCopyRequestedCallback?.invoke()
                            interceptingClipboard.interceptNextForAskDex = false
                            val selectedExcerpt = interceptingClipboard.lastCapturedText
                                ?.trim()
                                ?.takeIf { it.isNotBlank() }
                                ?: selectionToolbar.fallbackSelectedText?.trim()?.takeIf { it.isNotBlank() }
                                ?: fallbackFullText.trim()
                            selectionToolbar.hide()
                            if (selectedExcerpt.isNotBlank()) {
                                onAskDexAgent?.invoke(selectedExcerpt)
                            }
                        },
                        onDismiss = { selectionToolbar.hide() }
                    )
                }
            }
        }
    }
}

/**
 * Compact contextual menu displayed when text is highlighted inside an AI response:
 * - **Copy**
 * - **Ask Dex Agent**
 */
@Composable
internal fun AgentTextSelectionActionMenu(
    messageId: String = "response",
    onCopySelected: () -> Unit,
    onAskDexSelected: () -> Unit,
    onDismiss: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .padding(bottom = 8.dp)
            .shadow(8.dp, RoundedCornerShape(20.dp))
            .clip(RoundedCornerShape(20.dp))
            .background(AgentColors.Surface2)
            .border(1.dp, AgentColors.Surface3, RoundedCornerShape(20.dp))
            .padding(horizontal = 6.dp, vertical = 4.dp)
            .testTag("agent_text_selection_menu"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        // 1. Copy selected excerpt
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(14.dp))
                .clickable(role = Role.Button, onClick = onCopySelected)
                .padding(horizontal = 10.dp, vertical = 6.dp)
                .testTag("agent_text_selection_copy"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.ContentCopy,
                contentDescription = null,
                tint = AgentColors.Text,
                modifier = Modifier.size(15.dp)
            )
            Text(
                text = "Copy",
                fontFamily = AgentInterFontFamily,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = AgentColors.Text
            )
        }

        Box(
            modifier = Modifier
                .width(1.dp)
                .height(16.dp)
                .background(AgentColors.Surface3)
        )

        // 2. Ask Dex Agent with selected excerpt
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(14.dp))
                .clickable(role = Role.Button, onClick = onAskDexSelected)
                .padding(horizontal = 10.dp, vertical = 6.dp)
                .testTag("agent_text_selection_ask_dex"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            AgentSparkleGlyph(
                modifier = Modifier.size(14.dp),
                color = AgentColors.Positive
            )
            Text(
                text = "Ask Dex Agent",
                fontFamily = AgentInterFontFamily,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = AgentColors.Positive
            )
        }

        if (onDismiss != null) {
            Box(
                modifier = Modifier
                    .size(24.dp)
                    .clip(CircleShape)
                    .clickable(role = Role.Button, onClick = onDismiss)
                    .testTag("agent_text_selection_dismiss_$messageId"),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = "Dismiss",
                    tint = AgentColors.Muted,
                    modifier = Modifier.size(13.dp)
                )
            }
        }
    }
}

/**
 * Compact contextual menu displayed when a user long-presses their own chat bubble.
 * Contains three functional options:
 * A. **Copy** — copies the complete text of the selected message to the device clipboard.
 * B. **Edit** — populates the chat composer input with the exact text of the message without sending.
 * C. **Select Message** — activates message selection mode and selects this message.
 */
@Composable
internal fun AgentUserMessageContextMenu(
    messageId: String,
    onCopy: () -> Unit,
    onEdit: () -> Unit,
    onSelectMessage: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .padding(top = 6.dp)
            .shadow(10.dp, RoundedCornerShape(20.dp))
            .clip(RoundedCornerShape(20.dp))
            .background(AgentColors.Surface2)
            .border(1.dp, AgentColors.Surface3, RoundedCornerShape(20.dp))
            .padding(horizontal = 6.dp, vertical = 4.dp)
            .testTag("agent_user_message_menu_$messageId"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        // A. Copy
        UserBubbleMenuOption(
            label = "Copy",
            testTag = "agent_user_menu_copy",
            specificTestTag = "agent_user_menu_copy_$messageId",
            icon = {
                Icon(
                    imageVector = Icons.Rounded.ContentCopy,
                    contentDescription = null,
                    tint = AgentColors.Text,
                    modifier = Modifier.size(15.dp)
                )
            },
            onClick = {
                onCopy()
                onDismiss()
            }
        )

        Box(
            modifier = Modifier
                .width(1.dp)
                .height(16.dp)
                .background(AgentColors.Surface3)
        )

        // B. Edit
        UserBubbleMenuOption(
            label = "Edit",
            testTag = "agent_user_menu_edit",
            specificTestTag = "agent_user_menu_edit_$messageId",
            icon = {
                Icon(
                    imageVector = Icons.Outlined.Edit,
                    contentDescription = null,
                    tint = AgentColors.Text,
                    modifier = Modifier.size(15.dp)
                )
            },
            onClick = {
                onEdit()
                onDismiss()
            }
        )

        Box(
            modifier = Modifier
                .width(1.dp)
                .height(16.dp)
                .background(AgentColors.Surface3)
        )

        // C. Select Message
        UserBubbleMenuOption(
            label = "Select Message",
            testTag = "agent_user_menu_select",
            specificTestTag = "agent_user_menu_select_$messageId",
            icon = {
                Icon(
                    imageVector = Icons.Rounded.CheckCircleOutline,
                    contentDescription = null,
                    tint = AgentColors.Text,
                    modifier = Modifier.size(15.dp)
                )
            },
            onClick = {
                onSelectMessage()
                onDismiss()
            }
        )
    }
}

@Composable
private fun UserBubbleMenuOption(
    label: String,
    testTag: String,
    specificTestTag: String,
    icon: @Composable () -> Unit,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(14.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 7.dp)
            .testTag(testTag)
            .semantics { contentDescription = label },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Box(modifier = Modifier.testTag(specificTestTag)) {
            icon()
        }
        Text(
            text = label,
            fontFamily = AgentInterFontFamily,
            fontSize = 12.5.sp,
            fontWeight = FontWeight.SemiBold,
            color = AgentColors.Text
        )
    }
}

/**
 * Top bar overlay displayed when message multi-selection mode is active in the chat screen.
 * Supports bulk Copy, Share, Select All, and Exiting selection mode.
 */
@Composable
internal fun AgentMessageSelectionTopBar(
    selectedCount: Int,
    totalCount: Int,
    onCopySelected: () -> Unit,
    onShareSelected: () -> Unit,
    onSelectAllToggle: () -> Unit,
    onExitSelectionMode: () -> Unit,
    modifier: Modifier = Modifier
) {
    val allSelected = totalCount > 0 && selectedCount >= totalCount
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 10.dp)
            .clip(RoundedCornerShape(24.dp))
            .background(AgentColors.Surface1)
            .border(1.dp, AgentColors.Surface3, RoundedCornerShape(24.dp))
            .padding(horizontal = 12.dp, vertical = 8.dp)
            .testTag("agent_message_selection_bar"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(AgentColors.Surface2)
                    .clickable(role = Role.Button, onClick = onExitSelectionMode)
                    .testTag("agent_message_selection_close")
                    .semantics { contentDescription = "Cancel selection" },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = null,
                    tint = AgentColors.Text,
                    modifier = Modifier.size(16.dp)
                )
            }
            Text(
                text = "$selectedCount selected",
                fontFamily = AgentInterFontFamily,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = AgentColors.Text,
                modifier = Modifier.testTag("agent_message_selection_count")
            )
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            // Select all / Deselect all
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(14.dp))
                    .background(AgentColors.Surface2)
                    .clickable(role = Role.Button, onClick = onSelectAllToggle)
                    .padding(horizontal = 10.dp, vertical = 6.dp)
                    .testTag("agent_message_selection_select_all"),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = if (allSelected) "Deselect all" else "Select all",
                    fontFamily = AgentInterFontFamily,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    color = AgentColors.Text
                )
            }

            // Copy selected
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(AgentColors.Surface2)
                    .clickable(
                        enabled = selectedCount > 0,
                        role = Role.Button,
                        onClick = onCopySelected
                    )
                    .testTag("agent_message_selection_copy")
                    .semantics { contentDescription = "Copy selected messages" },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.ContentCopy,
                    contentDescription = null,
                    tint = if (selectedCount > 0) AgentColors.Text else AgentColors.Muted,
                    modifier = Modifier.size(16.dp)
                )
            }

            // Share selected
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(AgentColors.Surface2)
                    .clickable(
                        enabled = selectedCount > 0,
                        role = Role.Button,
                        onClick = onShareSelected
                    )
                    .testTag("agent_message_selection_share")
                    .semantics { contentDescription = "Share selected messages" },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Outlined.Share,
                    contentDescription = null,
                    tint = if (selectedCount > 0) AgentColors.Text else AgentColors.Muted,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}

/**
 * Three animated green dots rendered inside `agent_jump_to_latest_button` while the AI agent
 * is actively generating or streaming a response (`isRunActive == true`).
 * Shares the exact same circular button container and click handler as the downward arrow.
 */
@Composable
internal fun AgentGeneratingThreeDotsIndicator(
    dotColor: Color = AgentColors.Positive,
    animationsDisabledOverride: Boolean? = null,
    modifier: Modifier = Modifier
) {
    val animationsDisabled = animationsDisabledOverride == true
    val phases = if (!animationsDisabled) {
        val transition = rememberInfiniteTransition(label = "agent_generating_three_dots")
        val dot0Phase by transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 540, delayMillis = 0, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "dot_0"
        )
        val dot1Phase by transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 540, delayMillis = 150, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "dot_1"
        )
        val dot2Phase by transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 540, delayMillis = 300, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "dot_2"
        )
        listOf(dot0Phase, dot1Phase, dot2Phase)
    } else {
        listOf(1f, 0.7f, 0.4f)
    }

    Row(
        modifier = modifier.testTag("agent_jump_to_latest_generating_dots"),
        horizontalArrangement = Arrangement.spacedBy(3.5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        phases.forEachIndexed { index, phase ->
            val scale = 0.78f + (0.34f * phase)
            val alpha = 0.55f + (0.45f * phase)
            val offsetY = (2f - 4f * phase).dp
            Box(
                modifier = Modifier
                    .size(5.dp)
                    .offset(y = offsetY)
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                        this.alpha = alpha
                    }
                    .clip(CircleShape)
                    .background(dotColor)
                    .testTag("agent_jump_to_latest_dot_$index")
            )
        }
    }
}

/**
 * Contextual quote chip rendered inside the top of the chat composer when the user highlights
 * text in an AI response and chooses "Ask Dex Agent".
 */
@Composable
internal fun AgentComposerAskDexContextChip(
    excerpt: String,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp, vertical = 2.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(AgentColors.Surface2)
            .border(1.dp, AgentColors.Surface3, RoundedCornerShape(14.dp))
            .padding(horizontal = 10.dp, vertical = 7.dp)
            .testTag("agent_composer_ask_dex_context"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .width(3.dp)
                    .height(22.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(AgentColors.Positive)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Asking Dex Agent about",
                    fontFamily = AgentInterFontFamily,
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = AgentColors.Positive
                )
                Text(
                    text = excerpt,
                    fontFamily = AgentInterFontFamily,
                    fontSize = 12.sp,
                    color = AgentColors.SubtleText,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.testTag("agent_composer_ask_dex_excerpt")
                )
            }
        }
        Spacer(modifier = Modifier.width(8.dp))
        Box(
            modifier = Modifier
                .size(24.dp)
                .clip(CircleShape)
                .background(AgentColors.Surface3)
                .clickable(role = Role.Button, onClick = onDismiss)
                .testTag("agent_composer_ask_dex_dismiss")
                .semantics { contentDescription = "Remove context quote" },
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Rounded.Close,
                contentDescription = null,
                tint = AgentColors.Text,
                modifier = Modifier.size(13.dp)
            )
        }
    }
}

internal fun copyPlainTextToDeviceClipboard(
    context: Context,
    label: String,
    text: String
) {
    if (text.isBlank()) return
    runCatching {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        clipboard?.setPrimaryClip(ClipData.newPlainText(label, text))
    }
}
