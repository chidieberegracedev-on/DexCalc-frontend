package com.example.agent

import android.content.ClipboardManager
import android.content.Context
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performCustomAccessibilityActionWithLabel
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ApplicationProvider
import com.example.agent.auth.AgentAuthSessionState
import com.example.agent.coordinator.AgentCoordinatorState
import com.example.agent.model.AgentHealthResponse
import com.example.agent.model.AgentMessage
import com.example.agent.model.AgentRunStatus
import com.example.agent.model.AgentStructuredResponse
import com.example.agent.model.AgentUiBlock
import com.example.agent.ui.DexCalcAgentScreen
import com.example.ui.theme.DexCalcTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.math.abs

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w412dp-h915dp-xxhdpi")
class AgentChatUiRefinementsTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private val authenticatedUser = AgentAuthSessionState.AuthenticatedUser(
        userId = "user_refinements_1",
        email = "user@dexcalc.app",
        accessToken = "token_1",
        refreshToken = "refresh_1",
        expiresAtEpochMillis = Long.MAX_VALUE
    )

    // ------------------------------------------------------------------------
    // 1. User Message Long-Press Menu: Copy, Edit, and Select Message
    // ------------------------------------------------------------------------

    @Test
    fun test01_userMessageLongPressMenu_copyEditAndSelectMessage() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val userMessageText = "Calculate my 2026 corporate tax liability for $185,000 net revenue"
        var sentPromptCount = 0

        val chatState = AgentCoordinatorState(
            conversationId = "thread_long_press_1",
            status = AgentRunStatus.COMPLETED,
            messages = listOf(
                AgentMessage(
                    id = "u_msg_1",
                    serverMessageId = "u_msg_1",
                    role = "user",
                    content = userMessageText,
                    createdAt = 1_700_000_001_000L
                ),
                AgentMessage(
                    id = "a_msg_1",
                    serverMessageId = "a_msg_1",
                    role = "assistant",
                    content = "Here is the breakdown of your corporate tax estimate.",
                    createdAt = 1_700_000_002_000L
                )
            )
        )

        composeTestRule.setContent {
            DexCalcTheme(darkTheme = true) {
                DexCalcAgentScreen(
                    state = chatState,
                    sessionState = authenticatedUser,
                    backendHealth = AgentHealthResponse(ok = true, status = "ok"),
                    currentRoute = "ai_agent",
                    onBackClick = {},
                    onSendPrompt = { _, _ -> sentPromptCount++ },
                    onRetry = {},
                    onCancelRun = {},
                    onStartNewConversation = {},
                    onApproveRequest = { _, _ -> },
                    onExecuteToolRequest = {},
                    onNavigateTo = {},
                    animationsDisabledOverride = true
                )
            }
        }
        composeTestRule.waitForIdle()

        // Long-press the user message bubble -> opens contextual menu with Copy, Edit, Select Message
        composeTestRule.onNodeWithTag("agent_user_bubble_u_msg_1").performTouchInput {
            longClick()
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("agent_user_message_menu_u_msg_1").assertIsDisplayed()
        composeTestRule.onNodeWithTag("agent_user_menu_copy").assertIsDisplayed()
        composeTestRule.onNodeWithTag("agent_user_menu_edit").assertIsDisplayed()
        composeTestRule.onNodeWithTag("agent_user_menu_select").assertIsDisplayed()

        // A. Tap Copy -> copies exact message text to clipboard & shows visual confirmation toast pill
        composeTestRule.onNodeWithTag("agent_user_menu_copy").performClick()
        composeTestRule.waitForIdle()
        assertEquals(userMessageText, clipboard.primaryClip?.getItemAt(0)?.text?.toString())
        composeTestRule.onNodeWithTag("agent_clipboard_toast").assertIsDisplayed()

        // Re-open long-press menu and test B. Edit -> populates composer input without auto-sending
        composeTestRule.onNodeWithTag("agent_user_bubble_u_msg_1").performTouchInput {
            longClick()
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("agent_user_menu_edit").performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("agent_prompt_input")
            .assertTextContains(userMessageText)
        assertEquals("Edit must not automatically send the message", 0, sentPromptCount)

        // Re-open long-press menu and test C. Select Message -> activates message selection mode
        composeTestRule.onNodeWithTag("agent_user_bubble_u_msg_1").performTouchInput {
            longClick()
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("agent_user_menu_select").performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("agent_message_selection_bar").assertIsDisplayed()
        composeTestRule.onNodeWithTag("agent_message_selection_count")
            .assertTextContains("1 selected")
        composeTestRule.onNodeWithTag("agent_message_select_checkbox_u_msg_1").assertIsDisplayed()

        // Exit selection mode
        composeTestRule.onNodeWithTag("agent_message_selection_close").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onAllNodesWithTag("agent_message_selection_bar").assertCountEquals(0)
    }

    // ------------------------------------------------------------------------
    // 2. Compact Assistant Response Action Icons (<= 50% of screen width)
    // ------------------------------------------------------------------------

    @Test
    fun test02_compactAssistantResponseActionRow_occupiesAtMostHalfScreenWidthAndPreservesAllIcons() {
        val state = AgentCoordinatorState(
            conversationId = "thread_compact_actions",
            status = AgentRunStatus.COMPLETED,
            messages = listOf(
                AgentMessage(
                    id = "u_1",
                    serverMessageId = "u_1",
                    role = "user",
                    content = "Summarize my Q4 margin",
                    createdAt = 1_700_000_001_000L
                ),
                AgentMessage(
                    id = "asst_1",
                    serverMessageId = "asst_1",
                    role = "assistant",
                    content = "Your Q4 operating margin rose to 28.4%.",
                    createdAt = 1_700_000_002_000L
                )
            )
        )

        composeTestRule.setContent {
            DexCalcTheme(darkTheme = true) {
                DexCalcAgentScreen(
                    state = state,
                    sessionState = authenticatedUser,
                    backendHealth = AgentHealthResponse(ok = true, status = "ok"),
                    currentRoute = "ai_agent",
                    onBackClick = {},
                    onSendPrompt = { _, _ -> },
                    onRetry = {},
                    onCancelRun = {},
                    onStartNewConversation = {},
                    onApproveRequest = { _, _ -> },
                    onExecuteToolRequest = {},
                    onNavigateTo = {},
                    animationsDisabledOverride = true
                )
            }
        }
        composeTestRule.waitForIdle()

        val screenBounds = composeTestRule.onNodeWithTag("dexcalc_agent_screen")
            .fetchSemanticsNode().boundsInRoot
        val toolbarBounds = composeTestRule.onNodeWithTag("agent_assistant_actions_asst_1")
            .fetchSemanticsNode().boundsInRoot

        val screenWidth = screenBounds.width
        val toolbarWidth = toolbarBounds.width

        assertTrue(
            "Expected compact assistant action toolbar width ($toolbarWidth) to be <= 50% of screen width ($screenWidth)",
            toolbarWidth <= screenWidth * 0.50f
        )

        // All 6 action icons must still be displayed, have identical size, and have even spacing
        val actionTags = listOf(
            "agent_action_copy_asst_1",
            "agent_action_share_asst_1",
            "agent_action_read_aloud_asst_1",
            "agent_action_good_asst_1",
            "agent_action_bad_asst_1",
            "agent_action_retry_asst_1"
        )
        val buttonBounds = actionTags.map { tag ->
            composeTestRule.onNodeWithTag(tag).assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        }
        val firstWidth = buttonBounds.first().width
        buttonBounds.forEachIndexed { idx, rect ->
            assertTrue(
                "Expected button ${actionTags[idx]} width (${rect.width}) to match first button width ($firstWidth)",
                abs(rect.width - firstWidth) <= 1f
            )
        }
        val gaps = (0 until buttonBounds.lastIndex).map { i ->
            buttonBounds[i + 1].left - buttonBounds[i].right
        }
        val firstGap = gaps.first()
        gaps.forEachIndexed { idx, gap ->
            assertTrue(
                "Expected gap #$idx ($gap) to equal first gap ($firstGap)",
                abs(gap - firstGap) <= 1f
            )
        }
    }

    // ------------------------------------------------------------------------
    // 3 & 5. Centered Scroll-to-Bottom Button & Animated Three Green Dots During Generation
    // ------------------------------------------------------------------------

    @Test
    fun test03_floatingScrollToBottomButton_centeredHorizontally_andTogglesAnimatedDotsVsArrowInSameButton() {
        val messages = (1..20).map { index ->
            if (index % 2 == 1) {
                AgentMessage(
                    id = "u_$index",
                    serverMessageId = "u_$index",
                    role = "user",
                    content = "User prompt #$index about portfolio rebalancing.",
                    createdAt = 1_700_000_000_000L + index * 1000L
                )
            } else {
                AgentMessage(
                    id = "a_$index",
                    serverMessageId = "a_$index",
                    role = "assistant",
                    content = "Assistant response #$index with detailed compound projection lines and asset allocation guidance.",
                    createdAt = 1_700_000_000_000L + index * 1000L
                )
            }
        }

        val currentStatus = androidx.compose.runtime.mutableStateOf(AgentRunStatus.STREAMING_RESPONSE)

        composeTestRule.setContent {
            DexCalcTheme(darkTheme = true) {
                DexCalcAgentScreen(
                    state = AgentCoordinatorState(
                        conversationId = "thread_center_btn",
                        activeRunId = if (currentStatus.value == AgentRunStatus.STREAMING_RESPONSE) "run_active_1" else null,
                        status = currentStatus.value,
                        messages = messages,
                        streamingAssistantText = "Analyzing cashflow..."
                    ),
                    sessionState = authenticatedUser,
                    backendHealth = AgentHealthResponse(ok = true, status = "ok"),
                    currentRoute = "ai_agent",
                    onBackClick = {},
                    onSendPrompt = { _, _ -> },
                    onRetry = {},
                    onCancelRun = {},
                    onStartNewConversation = {},
                    onApproveRequest = { _, _ -> },
                    onExecuteToolRequest = {},
                    onNavigateTo = {},
                    animationsDisabledOverride = true
                )
            }
        }
        composeTestRule.waitForIdle()

        // While AI is actively generating (STREAMING_RESPONSE), the floating button must be visible,
        // horizontally centered, and display the 3 animated green dots inside the same button.
        val screenBounds = composeTestRule.onNodeWithTag("dexcalc_agent_screen")
            .fetchSemanticsNode().boundsInRoot
        val buttonBounds = composeTestRule.onNodeWithTag("agent_jump_to_latest_button")
            .fetchSemanticsNode().boundsInRoot

        val screenCenterX = screenBounds.center.x
        val buttonCenterX = buttonBounds.center.x
        assertTrue(
            "Expected floating scroll button center ($buttonCenterX) to be horizontally centered near screen center ($screenCenterX)",
            abs(buttonCenterX - screenCenterX) <= 8f
        )

        // Three green dots must be rendered inside agent_jump_to_latest_button while generating
        composeTestRule.onNodeWithTag("agent_jump_to_latest_generating_dots", useUnmergedTree = true)
            .assertIsDisplayed()
        composeTestRule.onNodeWithTag("agent_jump_to_latest_dot_0", useUnmergedTree = true)
            .assertIsDisplayed()
        composeTestRule.onNodeWithTag("agent_jump_to_latest_dot_1", useUnmergedTree = true)
            .assertIsDisplayed()
        composeTestRule.onNodeWithTag("agent_jump_to_latest_dot_2", useUnmergedTree = true)
            .assertIsDisplayed()

        // Scroll up, then transition run to COMPLETED -> same button restores downward arrow (dots removed)
        composeTestRule.onNodeWithTag("agent_conversation_list").performScrollToIndex(0)
        composeTestRule.waitForIdle()
        currentStatus.value = AgentRunStatus.COMPLETED
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("agent_jump_to_latest_button").assertIsDisplayed()
        composeTestRule.onAllNodesWithTag("agent_jump_to_latest_generating_dots", useUnmergedTree = true)
            .assertCountEquals(0)
    }

    // ------------------------------------------------------------------------
    // 4. AI Response Loading Position Around Middle of Visible Screen
    // ------------------------------------------------------------------------

    @Test
    fun test04_activeResponseLoadingArea_positionedAboveBottomEdgeTowardMiddleOfScreen() {
        val messages = (1..12).map { index ->
            if (index % 2 == 1) {
                AgentMessage(
                    id = "u_load_$index",
                    serverMessageId = "u_load_$index",
                    role = "user",
                    content = "Follow-up question #$index on tax deductions and monthly cashflow.",
                    createdAt = 1_700_000_000_000L + index * 1000L
                )
            } else {
                AgentMessage(
                    id = "a_load_$index",
                    serverMessageId = "a_load_$index",
                    role = "assistant",
                    content = "Detailed explanation #$index covering marginal rates, reliefs, and annual savings.",
                    createdAt = 1_700_000_000_000L + index * 1000L
                )
            }
        } + AgentMessage(
            id = "u_load_latest",
            role = "user",
            content = "Now project my next 5 years of reserve growth.",
            createdAt = 1_700_000_099_000L
        )

        composeTestRule.setContent {
            DexCalcTheme(darkTheme = true) {
                DexCalcAgentScreen(
                    state = AgentCoordinatorState(
                        conversationId = "thread_loading_pos",
                        activeRunId = "run_middle_1",
                        status = AgentRunStatus.PLANNING,
                        messages = messages
                    ),
                    sessionState = authenticatedUser,
                    backendHealth = AgentHealthResponse(ok = true, status = "ok"),
                    currentRoute = "ai_agent",
                    onBackClick = {},
                    onSendPrompt = { _, _ -> },
                    onRetry = {},
                    onCancelRun = {},
                    onStartNewConversation = {},
                    onApproveRequest = { _, _ -> },
                    onExecuteToolRequest = {},
                    onNavigateTo = {},
                    animationsDisabledOverride = true
                )
            }
        }
        composeTestRule.waitForIdle()

        val screenBounds = composeTestRule.onNodeWithTag("dexcalc_agent_screen")
            .fetchSemanticsNode().boundsInRoot
        val thinkingBounds = composeTestRule.onNodeWithTag("agent_live_thinking_container")
            .fetchSemanticsNode().boundsInRoot

        // The active thinking / loading container must sit comfortably in the middle zone of the screen
        // rather than pinned to the bottom edge (its bottom must be well above the lower 25% of the screen).
        assertTrue(
            "Expected active loading row bottom (${thinkingBounds.bottom}) to be positioned around the middle area of the screen (screen height = ${screenBounds.height})",
            thinkingBounds.bottom <= screenBounds.height * 0.72f
        )
    }

    // ------------------------------------------------------------------------
    // 6. Selectable Text Within AI Responses: Copy & Ask Dex Agent
    // ------------------------------------------------------------------------

    @OptIn(ExperimentalTestApi::class)
    @Test
    fun test05_selectableAiResponseText_copyAndAskDexAgent() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        var sentCount = 0

        val state = AgentCoordinatorState(
            conversationId = "thread_text_selection",
            status = AgentRunStatus.COMPLETED,
            messages = listOf(
                AgentMessage(
                    id = "u_sel_1",
                    serverMessageId = "u_sel_1",
                    role = "user",
                    content = "Explain progressive tax brackets",
                    createdAt = 1_700_000_001_000L
                ),
                AgentMessage(
                    id = "a_sel_1",
                    serverMessageId = "a_sel_1",
                    role = "assistant",
                    content = "Marginal tax rates apply only to income within each bracket.",
                    structuredResponse = AgentStructuredResponse(
                        summaryText = "Marginal tax rates apply only to income within each bracket.",
                        blocks = listOf(
                            AgentUiBlock(
                                id = "p_sel_1",
                                type = "paragraph",
                                text = "Marginal tax rates apply only to income within each bracket."
                            )
                        )
                    ),
                    createdAt = 1_700_000_002_000L
                )
            )
        )

        composeTestRule.setContent {
            DexCalcTheme(darkTheme = true) {
                DexCalcAgentScreen(
                    state = state,
                    sessionState = authenticatedUser,
                    backendHealth = AgentHealthResponse(ok = true, status = "ok"),
                    currentRoute = "ai_agent",
                    onBackClick = {},
                    onSendPrompt = { _, _ -> sentCount++ },
                    onRetry = {},
                    onCancelRun = {},
                    onStartNewConversation = {},
                    onApproveRequest = { _, _ -> },
                    onExecuteToolRequest = {},
                    onNavigateTo = {},
                    animationsDisabledOverride = true
                )
            }
        }
        composeTestRule.waitForIdle()

        // Trigger text selection on the AI response container
        composeTestRule.onNodeWithTag("agent_selectable_response_a_sel_1")
            .performCustomAccessibilityActionWithLabel("Select response text")
        composeTestRule.waitForIdle()

        // Contextual selection menu with Copy and Ask Dex Agent must appear
        composeTestRule.onNodeWithTag("agent_text_selection_menu").assertIsDisplayed()
        composeTestRule.onNodeWithTag("agent_text_selection_copy").assertIsDisplayed()
        composeTestRule.onNodeWithTag("agent_text_selection_ask_dex").assertIsDisplayed()

        // 1. Tap Copy -> copies the selected text portion to clipboard
        composeTestRule.onNodeWithTag("agent_text_selection_copy").performClick()
        composeTestRule.waitForIdle()
        val copiedPortion = clipboard.primaryClip?.getItemAt(0)?.text?.toString().orEmpty()
        assertTrue(
            "Expected selected portion to be copied to clipboard, got '$copiedPortion'",
            copiedPortion.isNotBlank() && "Marginal tax rates apply only to income within each bracket.".contains(copiedPortion)
        )

        // 2. Select again and tap Ask Dex Agent -> passes highlighted text into composer context without auto-sending
        composeTestRule.onNodeWithTag("agent_selectable_response_a_sel_1")
            .performCustomAccessibilityActionWithLabel("Select response text")
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("agent_text_selection_ask_dex").performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("agent_composer_ask_dex_context").assertIsDisplayed()
        composeTestRule.onNodeWithTag("agent_prompt_input")
            .assertTextContains(copiedPortion, substring = true)
        assertEquals("Ask Dex Agent must not auto-send", 0, sentCount)
    }
}
