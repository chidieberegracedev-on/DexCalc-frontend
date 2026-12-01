package com.example.agent

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import com.example.agent.auth.AgentAuthSessionState
import com.example.agent.coordinator.AgentCoordinatorState
import com.example.agent.model.AgentRunStatus
import com.example.agent.ui.DexCalcAgentScreen
import com.example.agent.ui.InlineSpeechCallbacks
import com.example.agent.ui.InlineSpeechSessionDriver
import com.example.agent.ui.InlineVoiceSessionController
import com.example.agent.ui.VoiceComposerMode
import com.example.agent.ui.appendTranscriptSegment
import com.example.ui.theme.DexCalcTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w412dp-h915dp-xxhdpi")
class AgentInlineVoiceComposerTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private class FakeInlineSpeechDriver(
        private val available: Boolean = true
    ) : InlineSpeechSessionDriver {
        var startCount = 0
        var stopCount = 0
        var cancelCount = 0
        var destroyCount = 0
        var activeCallbacks: InlineSpeechCallbacks? = null

        override fun isAvailable(): Boolean = available

        override fun startListening(callbacks: InlineSpeechCallbacks) {
            startCount++
            activeCallbacks = callbacks
            callbacks.onReadyForSpeech()
        }

        override fun stopListening() {
            stopCount++
        }

        override fun cancel() {
            cancelCount++
            activeCallbacks = null
        }

        override fun destroy() {
            destroyCount++
            activeCallbacks = null
        }

        fun emitPartial(text: String) {
            activeCallbacks?.onPartialResult(text)
        }

        fun emitFinal(text: String) {
            activeCallbacks?.onFinalResult(text)
        }

        fun emitRms(level: Float) {
            activeCallbacks?.onRmsChanged(level)
        }

        fun emitError(code: Int, message: String, recoverableSilence: Boolean = false) {
            activeCallbacks?.onError(code, message, recoverableSilence)
        }
    }

    @Test
    fun test01_emptyComposerHidesSendAndShowsSendConditionallyOnText() {
        val fakeDriver = FakeInlineSpeechDriver(available = true)

        composeTestRule.setContent {
            DexCalcTheme(darkTheme = true) {
                DexCalcAgentScreen(
                    state = AgentCoordinatorState(),
                    sessionState = AgentAuthSessionState.Unauthenticated,
                    backendHealth = null,
                    currentRoute = "ai_agent",
                    onBackClick = {},
                    onSendPrompt = { _, _ -> },
                    onRetry = {},
                    onCancelRun = {},
                    onStartNewConversation = {},
                    onApproveRequest = { _, _ -> },
                    onExecuteToolRequest = {},
                    onNavigateTo = {},
                    speechDriverOverride = fakeDriver,
                    hasRecordAudioPermissionOverride = true
                )
            }
        }
        composeTestRule.waitForIdle()

        // 1. Empty composer shows Plus and Microphone, with Send completely hidden
        composeTestRule.onNodeWithTag("agent_attach_button").assertIsDisplayed()
        composeTestRule.onNodeWithTag("agent_prompt_input").assertIsDisplayed()
        composeTestRule.onNodeWithTag("agent_mic_button").assertIsDisplayed()
        composeTestRule.onAllNodesWithTag("agent_send_button").assertCountEquals(0)

        // Verify accessible touch target sizes (~44-48dp)
        val plusBounds = composeTestRule.onNodeWithTag("agent_attach_button").getUnclippedBoundsInRoot()
        val micBounds = composeTestRule.onNodeWithTag("agent_mic_button").getUnclippedBoundsInRoot()
        assertTrue(plusBounds.width >= 44.dp && plusBounds.height >= 44.dp)
        assertTrue(micBounds.width >= 44.dp && micBounds.height >= 44.dp)

        // Whitespace-only input keeps Send hidden
        composeTestRule.onNodeWithTag("agent_prompt_input").performTextInput("   ")
        composeTestRule.waitForIdle()
        composeTestRule.onAllNodesWithTag("agent_send_button").assertCountEquals(0)

        // Typing valid single-line text reveals Send while keeping Plus and Mic visible
        composeTestRule.onNodeWithTag("agent_prompt_input").performTextReplacement("Hello")
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("agent_attach_button").assertIsDisplayed()
        composeTestRule.onNodeWithTag("agent_mic_button").assertIsDisplayed()
        composeTestRule.onNodeWithTag("agent_send_button").assertIsDisplayed()

        val plusAfter = composeTestRule.onNodeWithTag("agent_attach_button").getUnclippedBoundsInRoot()
        val micAfter = composeTestRule.onNodeWithTag("agent_mic_button").getUnclippedBoundsInRoot()
        val sendAfter = composeTestRule.onNodeWithTag("agent_send_button").getUnclippedBoundsInRoot()
        assertTrue(plusAfter.left < micAfter.left)
        assertTrue(micAfter.left < sendAfter.left)

        // Clearing text hides Send again and returns to Plus + Mic
        composeTestRule.onNodeWithTag("agent_prompt_input").performTextClearance()
        composeTestRule.waitForIdle()
        composeTestRule.onAllNodesWithTag("agent_send_button").assertCountEquals(0)
        composeTestRule.onNodeWithTag("agent_attach_button").assertIsDisplayed()
        composeTestRule.onNodeWithTag("agent_mic_button").assertIsDisplayed()
    }

    @Test
    fun test02_composerHeightRemainsStableOnSingleLineExpandsOnLongTextAndContractsCleanly() {
        val fakeDriver = FakeInlineSpeechDriver(available = true)

        composeTestRule.setContent {
            DexCalcTheme(darkTheme = true) {
                DexCalcAgentScreen(
                    state = AgentCoordinatorState(),
                    sessionState = AgentAuthSessionState.Unauthenticated,
                    backendHealth = null,
                    currentRoute = "ai_agent",
                    onBackClick = {},
                    onSendPrompt = { _, _ -> },
                    onRetry = {},
                    onCancelRun = {},
                    onStartNewConversation = {},
                    onApproveRequest = { _, _ -> },
                    onExecuteToolRequest = {},
                    onNavigateTo = {},
                    speechDriverOverride = fakeDriver,
                    hasRecordAudioPermissionOverride = true
                )
            }
        }
        composeTestRule.waitForIdle()

        val emptyBounds = composeTestRule.onNodeWithTag("agent_floating_composer").getUnclippedBoundsInRoot()
        val emptyHeight = emptyBounds.height

        // Short single-line text must NOT expand composer height
        composeTestRule.onNodeWithTag("agent_prompt_input").performTextInput("Short line")
        composeTestRule.waitForIdle()
        val shortBounds = composeTestRule.onNodeWithTag("agent_floating_composer").getUnclippedBoundsInRoot()
        val shortLineHeight = shortBounds.height
        assertEquals(emptyHeight.value, shortLineHeight.value, 2f)

        // Multiline text expands into stable stacked layout with Plus, Mic & Send aligned along bottom row
        val multilineText = "First line of my financial question\nSecond line with extra calculation details"
        composeTestRule.onNodeWithTag("agent_prompt_input").performTextReplacement(multilineText)
        composeTestRule.waitForIdle()
        composeTestRule.mainClock.advanceTimeBy(300L)
        composeTestRule.waitForIdle()

        val expandedBounds = composeTestRule.onNodeWithTag("agent_floating_composer").getUnclippedBoundsInRoot()
        val expandedHeight = expandedBounds.height
        val plusBounds = composeTestRule.onNodeWithTag("agent_attach_button").getUnclippedBoundsInRoot()
        val micBounds = composeTestRule.onNodeWithTag("agent_mic_button").getUnclippedBoundsInRoot()
        val sendBounds = composeTestRule.onNodeWithTag("agent_send_button").getUnclippedBoundsInRoot()
        val inputBounds = composeTestRule.onNodeWithTag("agent_prompt_input").getUnclippedBoundsInRoot()
        assertTrue(
            "Expected expandedHeight ($expandedHeight) > shortLineHeight ($shortLineHeight) + 20.dp " +
                "[empty=$emptyBounds, short=$shortBounds, expanded=$expandedBounds, input=$inputBounds, plus=$plusBounds]",
            expandedHeight > shortLineHeight + 20.dp
        )

        // Input sits above the bottom control row, and Plus/Mic/Send stay aligned horizontally at the bottom
        assertTrue(
            "Expected input bottom (${inputBounds.bottom}) <= plus top (${plusBounds.top})",
            inputBounds.bottom <= plusBounds.top + 4.dp
        )
        assertEquals(plusBounds.top.value, micBounds.top.value, 2f)
        assertEquals(micBounds.top.value, sendBounds.top.value, 2f)

        // Additional keystrokes on the same expanded multiline content do not bounce back to single-line
        composeTestRule.onNodeWithTag("agent_prompt_input")
            .performTextReplacement("First line of my financial question\nSecond line edited")
        composeTestRule.waitForIdle()
        composeTestRule.mainClock.advanceTimeBy(300L)
        composeTestRule.waitForIdle()
        val editedExpandedHeight = composeTestRule.onNodeWithTag("agent_floating_composer").getUnclippedBoundsInRoot().height
        assertTrue(editedExpandedHeight > shortLineHeight + 20.dp)

        // Deleting text contracts composer back to single-line height smoothly
        composeTestRule.onNodeWithTag("agent_prompt_input").performTextClearance()
        composeTestRule.waitForIdle()
        composeTestRule.mainClock.advanceTimeBy(300L)
        composeTestRule.waitForIdle()
        val contractedHeight = composeTestRule.onNodeWithTag("agent_floating_composer").getUnclippedBoundsInRoot().height
        assertEquals(emptyHeight.value, contractedHeight.value, 2f)
    }

    @Test
    fun test03_inlineRecordingConditionalSendStopResumeEditAndAppend() {
        val fakeDriver = FakeInlineSpeechDriver(available = true)
        val sentPrompts = mutableListOf<String>()

        composeTestRule.setContent {
            DexCalcTheme(darkTheme = true) {
                DexCalcAgentScreen(
                    state = AgentCoordinatorState(),
                    sessionState = AgentAuthSessionState.Unauthenticated,
                    backendHealth = null,
                    currentRoute = "ai_agent",
                    onBackClick = {},
                    onSendPrompt = { prompt, _ -> sentPrompts.add(prompt) },
                    onRetry = {},
                    onCancelRun = {},
                    onStartNewConversation = {},
                    onApproveRequest = { _, _ -> },
                    onExecuteToolRequest = {},
                    onNavigateTo = {},
                    speechDriverOverride = fakeDriver,
                    hasRecordAudioPermissionOverride = true
                )
            }
        }
        composeTestRule.waitForIdle()

        // Tap mic -> starts inline recording inside composer; Send is hidden before transcript arrives
        composeTestRule.onNodeWithTag("agent_mic_button").performClick()
        composeTestRule.waitForIdle()

        assertEquals(1, fakeDriver.startCount)
        composeTestRule.onNodeWithTag("agent_voice_controls_row").assertIsDisplayed()
        composeTestRule.onNodeWithTag("agent_voice_cancel_button").assertIsDisplayed()
        composeTestRule.onNodeWithTag("agent_voice_waveform").assertIsDisplayed()
        composeTestRule.onNodeWithTag("agent_voice_stop_button").assertIsDisplayed()
        composeTestRule.onAllNodesWithTag("agent_send_button").assertCountEquals(0)

        // Progressive interim transcript appears -> Send immediately becomes visible
        composeTestRule.runOnUiThread {
            fakeDriver.emitRms(0.75f)
            fakeDriver.emitPartial("I want to")
            fakeDriver.emitPartial("I want to calculate my business expenses.")
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("agent_voice_transcript_text")
            .assertTextContains("I want to calculate my business expenses.", substring = false)
        composeTestRule.onNodeWithTag("agent_send_button").assertIsDisplayed()

        // Tap Recording Stop -> stops capture, preserves editable transcript, shows Mic + Send, does NOT send
        composeTestRule.onNodeWithTag("agent_voice_stop_button").performClick()
        composeTestRule.waitForIdle()

        assertTrue(sentPrompts.isEmpty())
        composeTestRule.onAllNodesWithTag("agent_voice_waveform").assertCountEquals(0)
        composeTestRule.onNodeWithTag("agent_prompt_input")
            .assertIsDisplayed()
            .assertTextContains("I want to calculate my business expenses.")
        composeTestRule.onNodeWithTag("agent_mic_button").assertIsDisplayed()
        composeTestRule.onNodeWithTag("agent_send_button").assertIsDisplayed()

        // Manually edit recognized text before resuming
        composeTestRule.onNodeWithTag("agent_prompt_input")
            .performTextReplacement("I want to calculate my Q4 business expenses.")
        composeTestRule.waitForIdle()

        // Tap mic again -> resume recording and append new words
        composeTestRule.onNodeWithTag("agent_mic_button").performClick()
        composeTestRule.waitForIdle()
        assertEquals(2, fakeDriver.startCount)

        composeTestRule.runOnUiThread {
            fakeDriver.emitPartial("for October and November")
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("agent_voice_transcript_text")
            .assertTextContains("I want to calculate my Q4 business expenses. for October and November")

        // Tap Stop -> full merged text preserved
        composeTestRule.onNodeWithTag("agent_voice_stop_button").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("agent_prompt_input")
            .assertTextContains("I want to calculate my Q4 business expenses. for October and November")
        assertTrue(sentPrompts.isEmpty())
    }

    @Test
    fun test04_cancelRecordingDiscardsSessionTextPreservesPreExistingAndNeverSends() {
        val fakeDriver = FakeInlineSpeechDriver(available = true)
        val sentPrompts = mutableListOf<String>()

        composeTestRule.setContent {
            DexCalcTheme(darkTheme = true) {
                DexCalcAgentScreen(
                    state = AgentCoordinatorState(),
                    sessionState = AgentAuthSessionState.Unauthenticated,
                    backendHealth = null,
                    currentRoute = "ai_agent",
                    onBackClick = {},
                    onSendPrompt = { prompt, _ -> sentPrompts.add(prompt) },
                    onRetry = {},
                    onCancelRun = {},
                    onStartNewConversation = {},
                    onApproveRequest = { _, _ -> },
                    onExecuteToolRequest = {},
                    onNavigateTo = {},
                    speechDriverOverride = fakeDriver,
                    hasRecordAudioPermissionOverride = true
                )
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("agent_prompt_input").performTextInput("Existing draft")
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("agent_mic_button").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.runOnUiThread {
            fakeDriver.emitPartial("temporary spoken words to cancel")
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("agent_voice_cancel_button").performClick()
        composeTestRule.waitForIdle()

        assertTrue(sentPrompts.isEmpty())
        assertTrue(fakeDriver.cancelCount >= 1)
        composeTestRule.onAllNodesWithTag("agent_voice_waveform").assertCountEquals(0)
        composeTestRule.onNodeWithTag("agent_prompt_input")
            .assertIsDisplayed()
            .assertTextContains("Existing draft", substring = false)
    }

    @Test
    fun test05_sendDuringActiveRecordingSubmitsOnceAndHidesSendAfterClearing() {
        val fakeDriver = FakeInlineSpeechDriver(available = true)
        val sentPrompts = mutableListOf<String>()

        composeTestRule.setContent {
            DexCalcTheme(darkTheme = true) {
                DexCalcAgentScreen(
                    state = AgentCoordinatorState(),
                    sessionState = AgentAuthSessionState.Unauthenticated,
                    backendHealth = null,
                    currentRoute = "ai_agent",
                    onBackClick = {},
                    onSendPrompt = { prompt, _ -> sentPrompts.add(prompt) },
                    onRetry = {},
                    onCancelRun = {},
                    onStartNewConversation = {},
                    onApproveRequest = { _, _ -> },
                    onExecuteToolRequest = {},
                    onNavigateTo = {},
                    speechDriverOverride = fakeDriver,
                    hasRecordAudioPermissionOverride = true
                )
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("agent_mic_button").performClick()
        composeTestRule.waitForIdle()
        val capturedCallbacks = fakeDriver.activeCallbacks
        composeTestRule.runOnUiThread {
            fakeDriver.emitPartial("Estimate my quarterly tax on 18000")
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("agent_send_button").performClick()
        composeTestRule.waitForIdle()

        composeTestRule.runOnUiThread {
            capturedCallbacks?.onFinalResult("Estimate my quarterly tax on 18000")
        }
        composeTestRule.waitForIdle()

        assertEquals(listOf("Estimate my quarterly tax on 18000"), sentPrompts)
        composeTestRule.onAllNodesWithTag("agent_voice_waveform").assertCountEquals(0)
        composeTestRule.onAllNodesWithTag("agent_send_button").assertCountEquals(0)
        composeTestRule.onNodeWithTag("agent_mic_button").assertIsDisplayed()
    }

    @Test
    fun test06_aiGenerationStopButtonIsProportionalHidesMicAndInterruptsRun() {
        val fakeDriver = FakeInlineSpeechDriver(available = true)
        var state by mutableStateOf(
            AgentCoordinatorState(status = AgentRunStatus.PLANNING)
        )
        var cancelCalled = 0

        composeTestRule.setContent {
            DexCalcTheme(darkTheme = true) {
                DexCalcAgentScreen(
                    state = state,
                    sessionState = AgentAuthSessionState.Unauthenticated,
                    backendHealth = null,
                    currentRoute = "ai_agent",
                    onBackClick = {},
                    onSendPrompt = { _, _ -> },
                    onRetry = {},
                    onCancelRun = {
                        cancelCalled++
                        state = state.copy(status = AgentRunStatus.CANCELLED)
                    },
                    onStartNewConversation = {},
                    onApproveRequest = { _, _ -> },
                    onExecuteToolRequest = {},
                    onNavigateTo = {},
                    speechDriverOverride = fakeDriver,
                    hasRecordAudioPermissionOverride = true
                )
            }
        }
        composeTestRule.waitForIdle()

        // During AI generation: Plus + Generation Stop shown; Mic and Send hidden
        composeTestRule.onNodeWithTag("agent_attach_button").assertIsDisplayed()
        composeTestRule.onNodeWithTag("agent_stop_button").assertIsDisplayed()
        composeTestRule.onAllNodesWithTag("agent_mic_button").assertCountEquals(0)
        composeTestRule.onAllNodesWithTag("agent_send_button").assertCountEquals(0)

        // Inner Stop square is visibly sized (14-16dp) and centered inside the circular Stop button
        val stopButtonBounds = composeTestRule.onNodeWithTag("agent_stop_button").getUnclippedBoundsInRoot()
        val squareBounds = composeTestRule.onNodeWithTag("agent_stop_square_glyph", useUnmergedTree = true)
            .getUnclippedBoundsInRoot()
        assertTrue(
            "Expected Stop square width in 14..16dp, was ${squareBounds.width}",
            squareBounds.width >= 14.dp && squareBounds.width <= 16.dp
        )
        assertTrue(
            "Expected Stop square height in 14..16dp, was ${squareBounds.height}",
            squareBounds.height >= 14.dp && squareBounds.height <= 16.dp
        )
        val buttonCenterX = (stopButtonBounds.left + stopButtonBounds.right) / 2
        val buttonCenterY = (stopButtonBounds.top + stopButtonBounds.bottom) / 2
        val squareCenterX = (squareBounds.left + squareBounds.right) / 2
        val squareCenterY = (squareBounds.top + squareBounds.bottom) / 2
        assertEquals(buttonCenterX.value, squareCenterX.value, 1.5f)
        assertEquals(buttonCenterY.value, squareCenterY.value, 1.5f)

        // Tapping Generation Stop interrupts run without triggering voice recording
        composeTestRule.onNodeWithTag("agent_stop_button").performClick()
        composeTestRule.waitForIdle()
        assertEquals(1, cancelCalled)
        assertEquals(0, fakeDriver.startCount)
        composeTestRule.onNodeWithTag("agent_mic_button").assertIsDisplayed()
    }

    @Test
    fun test07_recognitionErrorShowsBannerPreservesTextAndAllowsManualTyping() {
        val fakeDriver = FakeInlineSpeechDriver(available = true)
        val sentPrompts = mutableListOf<String>()

        composeTestRule.setContent {
            DexCalcTheme(darkTheme = true) {
                DexCalcAgentScreen(
                    state = AgentCoordinatorState(),
                    sessionState = AgentAuthSessionState.Unauthenticated,
                    backendHealth = null,
                    currentRoute = "ai_agent",
                    onBackClick = {},
                    onSendPrompt = { prompt, _ -> sentPrompts.add(prompt) },
                    onRetry = {},
                    onCancelRun = {},
                    onStartNewConversation = {},
                    onApproveRequest = { _, _ -> },
                    onExecuteToolRequest = {},
                    onNavigateTo = {},
                    speechDriverOverride = fakeDriver,
                    hasRecordAudioPermissionOverride = true
                )
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("agent_mic_button").performClick()
        composeTestRule.waitForIdle()

        composeTestRule.runOnUiThread {
            fakeDriver.emitPartial("Half spoken draft")
            fakeDriver.emitError(
                code = 2,
                message = "Network unavailable for speech recognition. You can still type.",
                recoverableSilence = false
            )
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("agent_voice_error_banner").assertIsDisplayed()
        composeTestRule.onNodeWithTag("agent_prompt_input")
            .assertIsDisplayed()
            .assertTextContains("Half spoken draft")

        composeTestRule.onNodeWithTag("agent_send_button").performClick()
        composeTestRule.waitForIdle()
        assertEquals(listOf("Half spoken draft"), sentPrompts)
    }

    @Test
    fun test08_controllerSegmentJoiningAndMultiUtteranceFinalResults() {
        val fakeDriver = FakeInlineSpeechDriver(available = true)
        val controller = InlineVoiceSessionController(
            driver = fakeDriver,
            autoContinueUtterances = false
        )

        assertEquals("Hello world", appendTranscriptSegment("Hello", "world"))
        assertEquals("Hello, world", appendTranscriptSegment("Hello", ", world"))
        assertEquals("Hello\nworld", appendTranscriptSegment("Hello\n", "world"))

        controller.startRecording("Base text")
        assertEquals(VoiceComposerMode.LISTENING, controller.uiState.mode)

        fakeDriver.emitPartial("first part")
        assertEquals("Base text first part", controller.uiState.fullLiveTranscript)

        fakeDriver.emitFinal("first part.")
        assertEquals("Base text first part.", controller.uiState.committedCombinedText)
        assertEquals("", controller.uiState.interimText)

        fakeDriver.emitPartial("second part")
        assertEquals("Base text first part. second part", controller.uiState.fullLiveTranscript)

        val stopped = controller.stopRecordingAndPreserve()
        assertEquals("Base text first part. second part", stopped)
        assertEquals(VoiceComposerMode.STOPPED, controller.uiState.mode)
        assertFalse(controller.uiState.isListening)
    }
}
