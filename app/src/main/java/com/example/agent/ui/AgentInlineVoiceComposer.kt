package com.example.agent.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.content.MediaType
import androidx.compose.foundation.content.ReceiveContentListener
import androidx.compose.foundation.content.TransferableContent
import androidx.compose.foundation.content.consume
import androidx.compose.foundation.content.contentReceiver
import androidx.compose.foundation.content.hasMediaType
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MicNone
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.agent.model.AgentAttachment
import kotlinx.coroutines.delay
import java.util.Locale
import kotlin.math.max
import kotlin.math.sin

// ============================================================================
// Inline Voice Composer State Machine & Speech Recognition Driver
// ============================================================================

enum class VoiceComposerMode {
    IDLE,
    LISTENING,
    STOPPED,
    SENDING
}

data class InlineVoiceUiState(
    val mode: VoiceComposerMode = VoiceComposerMode.IDLE,
    val preSessionText: String = "",
    val sessionCommittedText: String = "",
    val interimText: String = "",
    val latestRmsNormalized: Float = 0f,
    val errorMessage: String? = null,
    val isVoiceAvailable: Boolean = true
) {
    val isListening: Boolean
        get() = mode == VoiceComposerMode.LISTENING

    val committedCombinedText: String
        get() = appendTranscriptSegment(preSessionText, sessionCommittedText)

    val fullLiveTranscript: String
        get() = appendTranscriptSegment(committedCombinedText, interimText)
}

/**
 * Joins speech or manual text segments cleanly without introducing duplicate words or awkward spacing.
 */
fun appendTranscriptSegment(base: String, addition: String): String {
    val cleanAdd = addition.trim()
    if (cleanAdd.isEmpty()) return base
    if (base.isEmpty()) return cleanAdd
    val startsWithPunctuation = cleanAdd.first() in charArrayOf(',', '.', '!', '?', ';', ':', ')', ']', '}')
    val needsSpace = !base.last().isWhitespace() && !startsWithPunctuation
    return if (needsSpace) "$base $cleanAdd" else "$base$cleanAdd"
}

/**
 * Callbacks emitted by an in-app speech recognition engine.
 */
interface InlineSpeechCallbacks {
    fun onReadyForSpeech() {}
    fun onRmsChanged(normalizedLevel: Float)
    fun onPartialResult(text: String)
    fun onFinalResult(text: String)
    fun onError(code: Int, message: String, recoverableSilence: Boolean)
}

/**
 * Abstraction over Android's in-app [SpeechRecognizer] so production speech recognition
 * and deterministic JVM/Robolectric tests share the exact same state machine.
 */
interface InlineSpeechSessionDriver {
    fun isAvailable(): Boolean
    fun startListening(callbacks: InlineSpeechCallbacks)
    fun stopListening()
    fun cancel()
    fun destroy()
}

/**
 * Real in-app Android [SpeechRecognizer] driver.
 * Never launches an external Google voice popup or system overlay.
 */
class AndroidSpeechRecognizerDriver(
    context: Context
) : InlineSpeechSessionDriver {

    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())
    private var recognizer: SpeechRecognizer? = null
    private var activeCallbacks: InlineSpeechCallbacks? = null
    private var isDestroyed = false

    override fun isAvailable(): Boolean {
        return runCatching { SpeechRecognizer.isRecognitionAvailable(appContext) }.getOrDefault(false)
    }

    override fun startListening(callbacks: InlineSpeechCallbacks) {
        runOnMain {
            if (isDestroyed) return@runOnMain
            if (!isAvailable()) {
                callbacks.onError(
                    code = SpeechRecognizer.ERROR_CLIENT,
                    message = "Speech recognition is not available on this device.",
                    recoverableSilence = false
                )
                return@runOnMain
            }
            activeCallbacks = callbacks
            val sr = ensureRecognizer() ?: run {
                callbacks.onError(
                    code = SpeechRecognizer.ERROR_CLIENT,
                    message = "Unable to initialize speech recognition.",
                    recoverableSilence = false
                )
                return@runOnMain
            }
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault().toLanguageTag())
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
                putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, appContext.packageName)
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 4000L)
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 3000L)
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS, 10000L)
            }
            runCatching {
                sr.startListening(intent)
            }.onFailure {
                callbacks.onError(
                    code = SpeechRecognizer.ERROR_CLIENT,
                    message = "Could not start voice recognition. Try again or type manually.",
                    recoverableSilence = false
                )
            }
        }
    }

    override fun stopListening() {
        runOnMain {
            runCatching { recognizer?.stopListening() }
        }
    }

    override fun cancel() {
        runOnMain {
            activeCallbacks = null
            runCatching { recognizer?.cancel() }
        }
    }

    override fun destroy() {
        runOnMain {
            isDestroyed = true
            activeCallbacks = null
            runCatching { recognizer?.cancel() }
            runCatching { recognizer?.destroy() }
            recognizer = null
        }
    }

    private fun ensureRecognizer(): SpeechRecognizer? {
        recognizer?.let { return it }
        val created = runCatching { SpeechRecognizer.createSpeechRecognizer(appContext) }.getOrNull()
            ?: return null
        created.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {
                activeCallbacks?.onReadyForSpeech()
            }

            override fun onBeginningOfSpeech() = Unit

            override fun onRmsChanged(rmsdB: Float) {
                // Android SpeechRecognizer typically reports -2f..10f dB
                val normalized = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f)
                activeCallbacks?.onRmsChanged(normalized)
            }

            override fun onBufferReceived(buffer: ByteArray?) = Unit

            override fun onEndOfSpeech() = Unit

            override fun onError(error: Int) {
                val cb = activeCallbacks ?: return
                val isSilence = error == SpeechRecognizer.ERROR_NO_MATCH ||
                    error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT
                val message = when (error) {
                    SpeechRecognizer.ERROR_AUDIO -> "Audio recording error. Check microphone access."
                    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Microphone permission is required for voice input."
                    SpeechRecognizer.ERROR_NETWORK,
                    SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Network unavailable for speech recognition. You can still type."
                    SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "Voice input is busy. Please try again in a moment."
                    SpeechRecognizer.ERROR_SERVER -> "Speech service temporarily unavailable. You can still type."
                    SpeechRecognizer.ERROR_NO_MATCH,
                    SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "Didn't catch that. Keep speaking or tap Stop."
                    else -> "Voice recognition stopped. Your text has been preserved."
                }
                cb.onError(error, message, isSilence)
            }

            override fun onResults(results: Bundle?) {
                val text = results
                    ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull()
                    .orEmpty()
                activeCallbacks?.onFinalResult(text)
            }

            override fun onPartialResults(partialResults: Bundle?) {
                val text = partialResults
                    ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull()
                    .orEmpty()
                if (text.isNotBlank()) {
                    activeCallbacks?.onPartialResult(text)
                }
            }

            override fun onEvent(eventType: Int, params: Bundle?) = Unit
        })
        recognizer = created
        return created
    }

    private fun runOnMain(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            block()
        } else {
            mainHandler.post(block)
        }
    }
}

/**
 * Deterministic controller managing inline voice input sessions:
 * Idle -> Listening -> Stopped (preserve & edit) -> Resume (append) -> Cancel (discard session only) -> Send (single submission).
 */
class InlineVoiceSessionController(
    private val driver: InlineSpeechSessionDriver,
    private val autoContinueUtterances: Boolean = true,
    private val scheduleRestart: (delayMs: Long, action: () -> Unit) -> Unit = { delayMs, action ->
        Handler(Looper.getMainLooper()).postDelayed(action, delayMs)
    }
) {
    var uiState by mutableStateOf(
        InlineVoiceUiState(isVoiceAvailable = driver.isAvailable())
    )
        private set

    private var activeSessionToken: Long = 0L
    private var consecutiveSilenceRetries: Int = 0
    private val maxSilenceRetries = 3

    fun startRecording(existingDraftText: String) {
        if (!driver.isAvailable()) {
            uiState = uiState.copy(
                mode = if (existingDraftText.isNotBlank()) VoiceComposerMode.STOPPED else VoiceComposerMode.IDLE,
                isVoiceAvailable = false,
                errorMessage = "Voice input is not available on this device. You can still type below."
            )
            return
        }
        val token = ++activeSessionToken
        consecutiveSilenceRetries = 0
        uiState = InlineVoiceUiState(
            mode = VoiceComposerMode.LISTENING,
            preSessionText = existingDraftText,
            sessionCommittedText = "",
            interimText = "",
            latestRmsNormalized = 0.15f,
            errorMessage = null,
            isVoiceAvailable = true
        )
        startDriverSession(token)
    }

    /**
     * Stops active recording, commits all available recognized text (including partial results),
     * returns the combined text so the composer stays editable, and does NOT send.
     */
    fun stopRecordingAndPreserve(): String {
        val current = uiState
        val preserved = if (current.isListening) current.fullLiveTranscript else current.preSessionText
        activeSessionToken++
        runCatching { driver.stopListening() }
        runCatching { driver.cancel() }
        uiState = InlineVoiceUiState(
            mode = if (preserved.isNotBlank()) VoiceComposerMode.STOPPED else VoiceComposerMode.IDLE,
            preSessionText = preserved,
            sessionCommittedText = "",
            interimText = "",
            latestRmsNormalized = 0f,
            errorMessage = null,
            isVoiceAvailable = driver.isAvailable()
        )
        return preserved
    }

    /**
     * Cancels active recording immediately, discards ONLY words captured in the cancelled session,
     * preserves whatever text existed before recording started, and never sends.
     */
    fun cancelRecording(): String {
        val restored = uiState.preSessionText
        activeSessionToken++
        runCatching { driver.cancel() }
        uiState = InlineVoiceUiState(
            mode = if (restored.isNotBlank()) VoiceComposerMode.STOPPED else VoiceComposerMode.IDLE,
            preSessionText = restored,
            sessionCommittedText = "",
            interimText = "",
            latestRmsNormalized = 0f,
            errorMessage = null,
            isVoiceAvailable = driver.isAvailable()
        )
        return restored
    }

    /**
     * Finalizes any active recording and returns the exact text to submit, clearing voice session state
     * so late callbacks cannot cause duplicate sends or re-populate the composer.
     */
    fun finalizeForSend(currentManualText: String): String {
        val current = uiState
        val textToSend = if (current.isListening) {
            current.fullLiveTranscript.trim()
        } else {
            currentManualText.trim()
        }
        activeSessionToken++
        if (current.isListening) {
            runCatching { driver.cancel() }
        }
        uiState = InlineVoiceUiState(
            mode = VoiceComposerMode.SENDING,
            preSessionText = "",
            sessionCommittedText = "",
            interimText = "",
            latestRmsNormalized = 0f,
            errorMessage = null,
            isVoiceAvailable = driver.isAvailable()
        )
        return textToSend
    }

    fun markSendSettled(hasRemainingDraft: Boolean = false) {
        if (uiState.mode == VoiceComposerMode.SENDING) {
            uiState = uiState.copy(
                mode = if (hasRemainingDraft) VoiceComposerMode.STOPPED else VoiceComposerMode.IDLE
            )
        }
    }

    fun onManualDraftEdited(newText: String) {
        if (!uiState.isListening) {
            uiState = uiState.copy(
                mode = if (newText.isNotBlank()) VoiceComposerMode.STOPPED else VoiceComposerMode.IDLE,
                preSessionText = newText,
                errorMessage = null
            )
        }
    }

    fun showPermissionDeniedError() {
        activeSessionToken++
        uiState = uiState.copy(
            mode = if (uiState.preSessionText.isNotBlank()) VoiceComposerMode.STOPPED else VoiceComposerMode.IDLE,
            errorMessage = "Microphone permission denied. Enable it in Settings or continue typing."
        )
    }

    fun dismissError() {
        uiState = uiState.copy(errorMessage = null)
    }

    fun destroy() {
        activeSessionToken++
        runCatching { driver.destroy() }
    }

    private fun startDriverSession(token: Long) {
        driver.startListening(object : InlineSpeechCallbacks {
            override fun onRmsChanged(normalizedLevel: Float) {
                if (token != activeSessionToken || !uiState.isListening) return
                uiState = uiState.copy(latestRmsNormalized = normalizedLevel.coerceIn(0f, 1f))
            }

            override fun onPartialResult(text: String) {
                if (token != activeSessionToken || !uiState.isListening) return
                val clean = text.trim()
                if (clean.isEmpty()) return
                consecutiveSilenceRetries = 0
                uiState = uiState.copy(interimText = clean, errorMessage = null)
            }

            override fun onFinalResult(text: String) {
                if (token != activeSessionToken || !uiState.isListening) return
                consecutiveSilenceRetries = 0
                val finalSegment = text.trim().ifEmpty { uiState.interimText.trim() }
                val updatedCommitted = appendTranscriptSegment(uiState.sessionCommittedText, finalSegment)
                uiState = uiState.copy(
                    sessionCommittedText = updatedCommitted,
                    interimText = "",
                    errorMessage = null
                )
                // Seamlessly continue listening for multi-sentence dictation until user taps Stop, Cancel, or Send
                if (autoContinueUtterances) {
                    scheduleRestart(140L) {
                        if (token == activeSessionToken && uiState.isListening) {
                            startDriverSession(token)
                        }
                    }
                }
            }

            override fun onError(code: Int, message: String, recoverableSilence: Boolean) {
                if (token != activeSessionToken || !uiState.isListening) return
                if (recoverableSilence && autoContinueUtterances && consecutiveSilenceRetries < maxSilenceRetries) {
                    consecutiveSilenceRetries++
                    // Commit any interim text so silence boundary never loses words
                    val committed = appendTranscriptSegment(uiState.sessionCommittedText, uiState.interimText)
                    uiState = uiState.copy(
                        sessionCommittedText = committed,
                        interimText = ""
                    )
                    scheduleRestart(160L) {
                        if (token == activeSessionToken && uiState.isListening) {
                            startDriverSession(token)
                        }
                    }
                    return
                }
                // Preserve any text already captured before leaving listening state
                val preserved = uiState.fullLiveTranscript
                activeSessionToken++
                runCatching { driver.cancel() }
                uiState = InlineVoiceUiState(
                    mode = if (preserved.isNotBlank()) VoiceComposerMode.STOPPED else VoiceComposerMode.IDLE,
                    preSessionText = preserved,
                    sessionCommittedText = "",
                    interimText = "",
                    latestRmsNormalized = 0f,
                    errorMessage = message,
                    isVoiceAvailable = driver.isAvailable()
                )
            }
        })
    }
}

// ============================================================================
// Animated Right-to-Left Audio Waveform / Equaliser
// ============================================================================

@Composable
fun AgentInlineVoiceWaveform(
    latestRmsNormalized: Float,
    modifier: Modifier = Modifier,
    barCount: Int = 34
) {
    val samples = remember(barCount) {
        mutableStateListOf<Float>().apply {
            repeat(barCount) { idx ->
                val base = 0.14f + 0.08f * ((sin(idx * 0.55f) + 1f) * 0.5f)
                add(base)
            }
        }
    }
    val currentRms by rememberUpdatedState(latestRmsNormalized)

    // Continuous right-to-left scrolling bar buffer driven by real SpeechRecognizer RMS samples
    LaunchedEffect(barCount) {
        var tick = 0
        while (true) {
            delay(70L)
            tick++
            val waveIdle = 0.14f + 0.10f * ((sin(tick * 0.42f) + 1f) * 0.5f)
            val speechBoost = currentRms.coerceIn(0f, 1f) * 0.82f
            val nextAmplitude = (waveIdle + speechBoost).coerceIn(0.14f, 0.96f)
            if (samples.isNotEmpty()) {
                samples.removeAt(0)
                samples.add(nextAmplitude)
            }
        }
    }

    val activeColor = AgentColors.Text
    val idleColor = AgentColors.Muted

    Canvas(
        modifier = modifier
            .height(30.dp)
            .testTag("agent_voice_waveform")
            .semantics { contentDescription = "Listening audio waveform" }
    ) {
        val count = samples.size
        if (count == 0 || size.width <= 0f || size.height <= 0f) return@Canvas
        val barWidth = 2.3.dp.toPx().coerceAtMost(size.width / (count * 1.8f))
        val step = if (count > 1) (size.width - barWidth) / (count - 1) else 0f
        val centerY = size.height / 2f
        val maxBarHeight = size.height * 0.86f
        val minBarHeight = 4.dp.toPx()

        for (i in 0 until count) {
            val amp = samples[i].coerceIn(0.12f, 1f)
            val barHeight = (maxBarHeight * amp).coerceAtLeast(minBarHeight)
            val x = i * step
            val topY = centerY - (barHeight / 2f)
            val edgeAlpha = when {
                i < 2 -> 0.45f + i * 0.2f
                i > count - 3 -> 0.45f + (count - 1 - i) * 0.2f
                else -> 1f
            }
            val barColor = if (amp > 0.34f) {
                activeColor.copy(alpha = (0.55f + amp * 0.4f).coerceIn(0f, 1f) * edgeAlpha)
            } else {
                idleColor.copy(alpha = (0.58f + amp * 0.35f).coerceIn(0f, 1f) * edgeAlpha)
            }
            drawRoundRect(
                color = barColor,
                topLeft = Offset(x, topY),
                size = Size(barWidth, barHeight),
                cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f)
            )
        }
    }
}

// ============================================================================
// DexCalc Inline Voice & Stable Expandable Multiline Composer
// ============================================================================

// Refined proportions (~10% smaller visual buttons, keeping 46dp accessible touch targets)
private val ComposerControlTouchSize = 46.dp
private val ComposerControlVisualSize = 42.dp
private val ComposerControlGap = 4.dp
private val ComposerMaxInputHeight = 156.dp

data class RichContentImageCandidate(
    val uri: Uri,
    val mimeType: String? = null,
    val label: String? = null
)

private val UNSUPPORTED_RASTER_IMAGE_MIMES = setOf("image/svg+xml")

private fun isSupportedRichImageMime(mimeType: String?): Boolean {
    val clean = mimeType?.substringBefore(';')?.trim()?.lowercase(Locale.US).orEmpty()
    if (!clean.startsWith("image/")) return false
    return clean !in UNSUPPORTED_RASTER_IMAGE_MIMES
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun AgentInlineComposer(
    promptFieldValue: TextFieldValue,
    onPromptFieldValueChange: (TextFieldValue) -> Unit,
    voiceState: InlineVoiceUiState,
    selectedAttachments: List<AgentAttachment>,
    isRunActive: Boolean,
    isSendingInFlight: Boolean,
    composerFocusRequester: FocusRequester,
    onToggleAttachMenu: () -> Unit,
    onRemoveAttachment: (String) -> Unit,
    onRetryAttachmentUpload: ((AgentAttachment) -> Unit)?,
    onStartVoiceRecording: () -> Unit,
    onStopVoiceRecording: () -> Unit,
    onCancelVoiceRecording: () -> Unit,
    onSendClick: () -> Unit,
    onCancelActiveRun: () -> Unit,
    onDismissVoiceError: () -> Unit,
    onPreviewAttachment: ((AgentAttachment) -> Unit)? = null,
    onResolveFreshUpload: (suspend (String) -> com.example.agent.model.AgentLibraryUploadItem?)? = null,
    onReceiveRichImages: ((List<RichContentImageCandidate>) -> Boolean)? = null,
    onRichContentRejected: ((String) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val isListening = voiceState.isListening
    val effectiveText = if (isListening) voiceState.fullLiveTranscript else promptFieldValue.text
    val hasSendableInput = effectiveText.trim().isNotEmpty() || selectedAttachments.isNotEmpty()

    val textFieldState = remember {
        TextFieldState(
            initialText = promptFieldValue.text,
            initialSelection = promptFieldValue.selection
        )
    }
    val latestPromptFieldValue by rememberUpdatedState(promptFieldValue)
    val latestOnPromptFieldValueChange by rememberUpdatedState(onPromptFieldValueChange)
    val latestIsRunActive by rememberUpdatedState(isRunActive)
    val latestOnReceiveRichImages by rememberUpdatedState(onReceiveRichImages)
    val latestOnRichContentRejected by rememberUpdatedState(onRichContentRejected)

    // Keep TextFieldState synchronized with external prompt changes (draft restore, suggestions, voice, send clear)
    LaunchedEffect(promptFieldValue) {
        val currentText = textFieldState.text.toString()
        val currentSelection = textFieldState.selection
        val targetLen = promptFieldValue.text.length
        val clampedSelection = TextRange(
            start = promptFieldValue.selection.start.coerceIn(0, targetLen),
            end = promptFieldValue.selection.end.coerceIn(0, targetLen)
        )
        if (currentText != promptFieldValue.text || currentSelection != clampedSelection) {
            textFieldState.edit {
                replace(0, length, promptFieldValue.text)
                selection = clampedSelection
            }
        }
    }

    // Propagate user / IME text edits back to the hoisted TextFieldValue state
    LaunchedEffect(textFieldState) {
        snapshotFlow {
            textFieldState.text.toString() to textFieldState.selection
        }.collect { (editedText, editedSelection) ->
            val currentExternal = latestPromptFieldValue
            if (editedText != currentExternal.text || editedSelection != currentExternal.selection) {
                latestOnPromptFieldValueChange(
                    TextFieldValue(
                        text = editedText,
                        selection = editedSelection
                    )
                )
            }
        }
    }

    // Receive rich content from Google Gboard (InputConnection.commitContent) and clipboard/drag image drops
    val receiveContentListener = remember(context) {
        ReceiveContentListener { transferableContent ->
            val clipData = transferableContent.clipEntry.clipData
            val clipDesc = transferableContent.clipMetadata.clipDescription
            val clipLabel = clipDesc.label?.toString()
            val clipImageMime = (0 until clipDesc.mimeTypeCount)
                .asSequence()
                .mapNotNull { idx -> clipDesc.getMimeType(idx) }
                .firstOrNull { it.startsWith("image/", ignoreCase = true) }

            val imageCandidates = mutableListOf<RichContentImageCandidate>()
            var hasUnsupportedUri = false

            for (i in 0 until clipData.itemCount) {
                val uri = clipData.getItemAt(i).uri ?: continue
                val resolverMime = runCatching { context.contentResolver.getType(uri) }.getOrNull()
                val effectiveMime = when {
                    resolverMime?.startsWith("image/", ignoreCase = true) == true -> resolverMime
                    clipImageMime != null -> clipImageMime
                    transferableContent.hasMediaType(MediaType.Image) -> resolverMime ?: clipImageMime
                    else -> resolverMime
                }
                if (isSupportedRichImageMime(effectiveMime) ||
                    (effectiveMime == null && transferableContent.hasMediaType(MediaType.Image))
                ) {
                    imageCandidates.add(
                        RichContentImageCandidate(
                            uri = uri,
                            mimeType = effectiveMime,
                            label = clipLabel
                        )
                    )
                } else {
                    hasUnsupportedUri = true
                }
            }

            when {
                imageCandidates.isNotEmpty() -> {
                    if (latestIsRunActive) {
                        latestOnRichContentRejected?.invoke("Wait for the current response to finish before attaching images.")
                    } else {
                        latestOnReceiveRichImages?.invoke(imageCandidates)
                    }
                    transferableContent.consume { item -> item.uri != null }
                }
                hasUnsupportedUri -> {
                    latestOnRichContentRejected?.invoke("Only images and screenshots can be inserted from the keyboard.")
                    transferableContent.consume { item -> item.uri != null }
                }
                transferableContent.source == TransferableContent.Source.Keyboard &&
                    !transferableContent.hasMediaType(MediaType.Text) -> {
                    latestOnRichContentRejected?.invoke("Only images and screenshots can be inserted from the keyboard.")
                    null
                }
                else -> transferableContent
            }
        }
    }

    val inputTextStyle = remember(AgentColors.Text) {
        TextStyle(
            fontFamily = AgentInterFontFamily,
            fontSize = 16.sp,
            lineHeight = 23.sp,
            color = AgentColors.Text
        )
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        // Non-disruptive inline voice permission / recognition error banner
        AnimatedVisibility(
            visible = !voiceState.errorMessage.isNullOrBlank(),
            enter = fadeIn(tween(140)) + expandVertically(expandFrom = Alignment.Bottom),
            exit = fadeOut(tween(110)) + shrinkVertically(shrinkTowards = Alignment.Bottom)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(AgentColors.WarningBg)
                    .border(1.dp, AgentColors.WarningBorder, RoundedCornerShape(18.dp))
                    .padding(horizontal = 12.dp, vertical = 8.dp)
                    .testTag("agent_voice_error_banner"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                AgentStrokeGlyph(
                    type = AgentGlyphType.ALERT,
                    modifier = Modifier.size(16.dp),
                    color = AgentColors.Warning
                )
                Text(
                    text = voiceState.errorMessage.orEmpty(),
                    fontFamily = AgentInterFontFamily,
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                    color = AgentColors.WarningBody,
                    modifier = Modifier.weight(1f)
                )
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .clickable(onClick = onDismissVoiceError)
                        .testTag("agent_voice_error_dismiss"),
                    contentAlignment = Alignment.Center
                ) {
                    AgentStrokeGlyph(
                        type = AgentGlyphType.CLOSE,
                        modifier = Modifier.size(14.dp),
                        color = AgentColors.WarningBody
                    )
                }
            }
        }

        // Main Floating Composer Card — preserves DexCalc ComposerBg, ComposerBorder & Rounded Shape
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("agent_floating_composer")
                .clip(RoundedCornerShape(27.dp))
                .background(AgentColors.ComposerBg)
                .border(1.dp, AgentColors.ComposerBorder, RoundedCornerShape(27.dp))
                .padding(horizontal = 6.dp, vertical = 6.dp)
        ) {
            val density = LocalDensity.current
            val textMeasurer = rememberTextMeasurer()

            // Exact invariant single-row text width (reserving space for Plus + Mic + Send + inner padding).
            // Measuring text against this invariant width completely eliminates single/multi-line oscillation.
            val singleRowTextWidthPx = remember(maxWidth, density) {
                val innerPx = with(density) { maxWidth.roundToPx() }
                val reservedPx = with(density) {
                    (ComposerControlTouchSize * 3 + ComposerControlGap * 3 + 8.dp).roundToPx()
                }
                (innerPx - reservedPx).coerceAtLeast(with(density) { 80.dp.roundToPx() })
            }

            // Hysteresis state: expands only when actual text wraps past 1 line in the single-row slot
            // or a newline is inserted; contracts smoothly with a 24dp margin to prevent boundary flicker.
            val lastExpandedRef = remember { booleanArrayOf(false) }

            val expandWidthPx = singleRowTextWidthPx
            val collapseWidthPx = (singleRowTextWidthPx - with(density) { 24.dp.roundToPx() })
                .coerceAtLeast(with(density) { 48.dp.roundToPx() })

            val exceedsSingleRowExpand = remember(promptFieldValue.text, inputTextStyle, expandWidthPx) {
                if (promptFieldValue.text.isEmpty()) {
                    false
                } else if (promptFieldValue.text.contains('\n')) {
                    true
                } else {
                    textMeasurer.measure(
                        text = promptFieldValue.text,
                        style = inputTextStyle,
                        softWrap = true,
                        maxLines = 2,
                        constraints = Constraints(maxWidth = expandWidthPx)
                    ).let { it.lineCount > 1 || it.hasVisualOverflow }
                }
            }

            val exceedsSingleRowCollapse = remember(promptFieldValue.text, inputTextStyle, collapseWidthPx) {
                if (promptFieldValue.text.isEmpty()) {
                    false
                } else if (promptFieldValue.text.contains('\n')) {
                    true
                } else {
                    textMeasurer.measure(
                        text = promptFieldValue.text,
                        style = inputTextStyle,
                        softWrap = true,
                        maxLines = 2,
                        constraints = Constraints(maxWidth = collapseWidthPx)
                    ).let { it.lineCount > 1 || it.hasVisualOverflow }
                }
            }

            val isExpandedMultiline = when {
                promptFieldValue.text.isEmpty() -> false
                promptFieldValue.text.contains('\n') -> true
                lastExpandedRef[0] -> exceedsSingleRowCollapse
                else -> exceedsSingleRowExpand
            }
            SideEffect {
                lastExpandedRef[0] = isExpandedMultiline
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .animateContentSize(
                        animationSpec = tween(durationMillis = 140, easing = FastOutSlowInEasing)
                    )
            ) {
                // Horizontal Scrollable Attachment Preview Strip
                if (selectedAttachments.isNotEmpty()) {
                    LazyRow(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 6.dp, end = 6.dp, top = 2.dp, bottom = 6.dp)
                            .testTag("agent_composer_attachment_strip"),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(selectedAttachments, key = { it.id }) { att ->
                            AgentComposerCompactAttachmentTile(
                                attachment = att,
                                onRemove = { onRemoveAttachment(att.id) },
                                onRetryUpload = if (onRetryAttachmentUpload != null) {
                                    { onRetryAttachmentUpload(att) }
                                } else {
                                    null
                                },
                                onPreview = if (onPreviewAttachment != null) {
                                    { onPreviewAttachment(att) }
                                } else {
                                    null
                                },
                                onResolveFreshUpload = onResolveFreshUpload
                            )
                        }
                    }
                }

                if (isListening) {
                    // ================================================================
                    // ACTIVE INLINE VOICE-RECORDING STATE
                    // Upper: Live progressive transcript inside the typing panel
                    // Bottom: [X Cancel] [Animated R->L Waveform] [Recording Stop] [Send if transcript exists]
                    // ================================================================
                    val transcriptScroll = rememberScrollState()
                    val committedText = voiceState.committedCombinedText
                    val interimText = voiceState.interimText
                    val fullText = voiceState.fullLiveTranscript

                    LaunchedEffect(fullText) {
                        transcriptScroll.animateScrollTo(transcriptScroll.maxValue)
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 44.dp, max = ComposerMaxInputHeight)
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                            .testTag("agent_voice_transcript_container")
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .verticalScroll(transcriptScroll)
                        ) {
                            if (fullText.isBlank()) {
                                Text(
                                    text = "Listening...",
                                    fontFamily = AgentInterFontFamily,
                                    fontSize = 16.sp,
                                    lineHeight = 23.sp,
                                    color = AgentColors.Muted,
                                    modifier = Modifier.testTag("agent_voice_transcript_text")
                                )
                            } else {
                                val annotated = remember(committedText, interimText, AgentColors.Text, AgentColors.SubtleText) {
                                    buildAnnotatedString {
                                        if (committedText.isNotEmpty()) {
                                            withStyle(SpanStyle(color = AgentColors.Text)) {
                                                append(committedText)
                                            }
                                        }
                                        if (interimText.isNotBlank()) {
                                            val cleanInterim = interimText.trim()
                                            val startsPunct = cleanInterim.first() in charArrayOf(',', '.', '!', '?', ';', ':', ')', ']', '}')
                                            if (committedText.isNotEmpty() && !committedText.last().isWhitespace() && !startsPunct) {
                                                append(" ")
                                            }
                                            withStyle(SpanStyle(color = AgentColors.SubtleText.copy(alpha = 0.78f))) {
                                                append(cleanInterim)
                                            }
                                        }
                                    }
                                }
                                Text(
                                    text = annotated,
                                    fontFamily = AgentInterFontFamily,
                                    fontSize = 16.sp,
                                    lineHeight = 23.sp,
                                    modifier = Modifier.testTag("agent_voice_transcript_text")
                                )
                            }
                        }

                        if (transcriptScroll.value > 0) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(22.dp)
                                    .align(Alignment.TopCenter)
                                    .background(
                                        Brush.verticalGradient(
                                            colors = listOf(
                                                AgentColors.ComposerBg,
                                                Color.Transparent
                                            )
                                        )
                                    )
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(4.dp))

                    // Bottom Voice Control Row: [X] [Waveform] [Recording Stop] [Conditional Send]
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("agent_voice_controls_row"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(ComposerControlGap)
                    ) {
                        // Left: Cancel (X) button
                        Box(
                            modifier = Modifier
                                .size(ComposerControlTouchSize)
                                .clip(CircleShape)
                                .testTag("agent_voice_cancel_button")
                                .semantics { contentDescription = "Cancel voice recording" }
                                .clickable(onClick = onCancelVoiceRecording),
                            contentAlignment = Alignment.Center
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(ComposerControlVisualSize)
                                    .clip(CircleShape)
                                    .background(AgentColors.Surface3),
                                contentAlignment = Alignment.Center
                            ) {
                                AgentStrokeGlyph(
                                    type = AgentGlyphType.CLOSE,
                                    modifier = Modifier.size(17.dp),
                                    color = AgentColors.Text
                                )
                            }
                        }

                        // Centre: Animated right-to-left audio waveform
                        AgentInlineVoiceWaveform(
                            latestRmsNormalized = voiceState.latestRmsNormalized,
                            modifier = Modifier
                                .weight(1f)
                                .padding(horizontal = 4.dp)
                        )

                        // Right of waveform: Voice Recording Stop button (ends capture & preserves transcript)
                        Box(
                            modifier = Modifier
                                .size(ComposerControlTouchSize)
                                .clip(CircleShape)
                                .testTag("agent_voice_stop_button")
                                .semantics { contentDescription = "Stop voice recording" }
                                .clickable(onClick = onStopVoiceRecording),
                            contentAlignment = Alignment.Center
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(ComposerControlVisualSize)
                                    .clip(CircleShape)
                                    .background(AgentColors.Surface3),
                                contentAlignment = Alignment.Center
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(14.dp)
                                        .clip(RoundedCornerShape(3.dp))
                                        .background(AgentColors.Text)
                                        .testTag("agent_voice_stop_square_glyph")
                                )
                            }
                        }

                        // Extreme right: Send button ONLY when valid non-whitespace transcript or attachments exist
                        androidx.compose.animation.AnimatedVisibility(
                            visible = hasSendableInput && !isRunActive,
                            enter = fadeIn(tween(140)) + expandHorizontally(
                                expandFrom = Alignment.End,
                                animationSpec = tween(140, easing = FastOutSlowInEasing)
                            ),
                            exit = fadeOut(tween(110)) + shrinkHorizontally(
                                shrinkTowards = Alignment.End,
                                animationSpec = tween(110, easing = FastOutSlowInEasing)
                            )
                        ) {
                            ComposerSendButton(
                                isSendingInFlight = isSendingInFlight,
                                onSendClick = onSendClick
                            )
                        }
                    }
                } else {
                    // ================================================================
                    // DEFAULT / STOPPED / AI-GENERATING COMPOSER STATE
                    // State rules:
                    // - Empty composer:    [Plus] [Input] [Mic]              (NO Send button)
                    // - Text entered:      [Plus] [Input] [Mic] [Send]
                    // - Recording stopped: [Plus] [Input] [Mic] [Send if text]
                    // - AI generating:     [Plus] [Input] [Generation Stop]  (NO Mic or Send)
                    // ================================================================
                    val composerInputScroll = rememberScrollState()
                    val showMicButton = voiceState.isVoiceAvailable && !isRunActive
                    val showRightActionButton = isRunActive || hasSendableInput

                    ComposerAdaptiveLayout(
                        stacked = isExpandedMultiline,
                        horizontalGap = ComposerControlGap,
                        verticalGap = 4.dp,
                        plusButton = {
                            Box(
                                modifier = Modifier
                                    .size(ComposerControlTouchSize)
                                    .clip(CircleShape)
                                    .testTag("agent_attach_button")
                                    .semantics { contentDescription = "Add attachment" }
                                    .clickable(onClick = onToggleAttachMenu),
                                contentAlignment = Alignment.Center
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(ComposerControlVisualSize)
                                        .clip(CircleShape)
                                        .background(AgentColors.Surface3),
                                    contentAlignment = Alignment.Center
                                ) {
                                    AgentStrokeGlyph(
                                        type = AgentGlyphType.PLUS,
                                        modifier = Modifier.size(18.dp),
                                        color = AgentColors.Text
                                    )
                                }
                            }
                        },
                        textInput = {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(
                                        min = if (isExpandedMultiline) 36.dp else ComposerControlTouchSize,
                                        max = ComposerMaxInputHeight
                                    )
                                    .padding(
                                        horizontal = if (isExpandedMultiline) 10.dp else 4.dp
                                    ),
                                contentAlignment = Alignment.CenterStart
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .verticalScroll(composerInputScroll)
                                        .padding(
                                            top = if (isExpandedMultiline) 6.dp else 8.dp,
                                            bottom = if (isExpandedMultiline) 4.dp else 8.dp
                                        ),
                                    contentAlignment = Alignment.CenterStart
                                ) {
                                    if (textFieldState.text.isEmpty() && promptFieldValue.text.isEmpty()) {
                                        Text(
                                            text = "Ask DexCalc AI",
                                            fontFamily = AgentInterFontFamily,
                                            fontSize = 16.sp,
                                            lineHeight = 23.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            color = AgentColors.Muted
                                        )
                                    }
                                    BasicTextField(
                                        state = textFieldState,
                                        textStyle = inputTextStyle,
                                        cursorBrush = SolidColor(AgentColors.Text),
                                        lineLimits = TextFieldLineLimits.MultiLine(maxHeightInLines = 8),
                                        keyboardOptions = KeyboardOptions(
                                            capitalization = KeyboardCapitalization.Sentences,
                                            imeAction = ImeAction.Default
                                        ),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .focusRequester(composerFocusRequester)
                                            .contentReceiver(receiveContentListener)
                                            .testTag("agent_prompt_input")
                                    )
                                }

                                if (isExpandedMultiline && composerInputScroll.value > 0) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(20.dp)
                                            .align(Alignment.TopCenter)
                                            .background(
                                                Brush.verticalGradient(
                                                    colors = listOf(
                                                        AgentColors.ComposerBg,
                                                        Color.Transparent
                                                    )
                                                )
                                            )
                                    )
                                }
                            }
                        },
                        micButton = {
                            if (showMicButton) {
                                Box(
                                    modifier = Modifier
                                        .size(ComposerControlTouchSize)
                                        .clip(CircleShape)
                                        .testTag("agent_mic_button")
                                        .semantics { contentDescription = "Voice input" }
                                        .clickable(onClick = onStartVoiceRecording),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.MicNone,
                                        contentDescription = null,
                                        tint = AgentColors.Text,
                                        modifier = Modifier.size(23.dp)
                                    )
                                }
                            } else {
                                Spacer(modifier = Modifier.size(0.dp))
                            }
                        },
                        rightActionButton = {
                            when {
                                isRunActive -> {
                                    ComposerStopGenerationButton(
                                        onCancelActiveRun = onCancelActiveRun
                                    )
                                }
                                showRightActionButton -> {
                                    ComposerSendButton(
                                        isSendingInFlight = isSendingInFlight,
                                        onSendClick = onSendClick
                                    )
                                }
                                else -> {
                                    Spacer(modifier = Modifier.size(0.dp))
                                }
                            }
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun ComposerSendButton(
    isSendingInFlight: Boolean,
    onSendClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(ComposerControlTouchSize)
            .clip(CircleShape)
            .testTag("agent_send_button")
            .semantics { contentDescription = "Send prompt" }
            .clickable(enabled = !isSendingInFlight, onClick = onSendClick),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(ComposerControlVisualSize)
                .clip(CircleShape)
                .background(AgentColors.Text),
            contentAlignment = Alignment.Center
        ) {
            AgentStrokeGlyph(
                type = AgentGlyphType.SEND_UP,
                modifier = Modifier.size(18.dp),
                color = AgentColors.InvertedText
            )
        }
    }
}

@Composable
private fun ComposerStopGenerationButton(
    onCancelActiveRun: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(ComposerControlTouchSize)
            .clip(CircleShape)
            .testTag("agent_stop_button")
            .semantics { contentDescription = "Stop active run" }
            .clickable(onClick = onCancelActiveRun),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(ComposerControlVisualSize)
                .clip(CircleShape)
                .background(AgentColors.Text),
            contentAlignment = Alignment.Center
        ) {
            // Balanced 15dp rounded filled square centered inside the 42dp circle
            Box(
                modifier = Modifier
                    .size(15.dp)
                    .clip(RoundedCornerShape(3.5.dp))
                    .background(AgentColors.InvertedText)
                    .testTag("agent_stop_square_glyph")
            )
        }
    }
}

/**
 * Adaptive single-row <-> stacked two-row layout for the composer that NEVER unmounts [textInput],
 * preserving IME connection, keyboard focus, and cursor position across line-count transitions.
 */
@Composable
private fun ComposerAdaptiveLayout(
    stacked: Boolean,
    horizontalGap: Dp,
    verticalGap: Dp,
    plusButton: @Composable () -> Unit,
    textInput: @Composable () -> Unit,
    micButton: @Composable () -> Unit,
    rightActionButton: @Composable () -> Unit,
    modifier: Modifier = Modifier
) {
    Layout(
        content = {
            plusButton()
            textInput()
            micButton()
            rightActionButton()
        },
        modifier = modifier.fillMaxWidth()
    ) { measurables, constraints ->
        val hGap = horizontalGap.roundToPx()
        val vGap = verticalGap.roundToPx()
        val loose = constraints.copy(minWidth = 0, minHeight = 0)

        val plusPlaceable = measurables[0].measure(loose)
        val micPlaceable = measurables[2].measure(loose)
        val rightActionPlaceable = measurables[3].measure(loose)

        val hasMic = micPlaceable.width > 0
        val hasRightAction = rightActionPlaceable.width > 0

        if (!stacked) {
            val rightControlsWidth = (if (hasMic) micPlaceable.width else 0) +
                (if (hasRightAction) rightActionPlaceable.width else 0) +
                (if (hasMic && hasRightAction) hGap else 0)
            val rightGap = if (hasMic || hasRightAction) hGap else 0
            val availableInputWidth = max(
                0,
                constraints.maxWidth - plusPlaceable.width - hGap - rightControlsWidth - rightGap
            )
            val inputPlaceable = measurables[1].measure(
                Constraints(
                    minWidth = availableInputWidth,
                    maxWidth = availableInputWidth,
                    minHeight = 0,
                    maxHeight = constraints.maxHeight
                )
            )
            val totalHeight = max(
                inputPlaceable.height,
                max(plusPlaceable.height, max(micPlaceable.height, rightActionPlaceable.height))
            )

            layout(constraints.maxWidth, totalHeight) {
                plusPlaceable.placeRelative(0, totalHeight - plusPlaceable.height)

                val inputX = plusPlaceable.width + hGap
                val inputY = (totalHeight - inputPlaceable.height) / 2
                inputPlaceable.placeRelative(inputX, inputY)

                var nextRightEdge = constraints.maxWidth
                if (hasRightAction) {
                    val actionX = nextRightEdge - rightActionPlaceable.width
                    rightActionPlaceable.placeRelative(actionX, totalHeight - rightActionPlaceable.height)
                    nextRightEdge = actionX - hGap
                }
                if (hasMic) {
                    val micX = nextRightEdge - micPlaceable.width
                    micPlaceable.placeRelative(micX, totalHeight - micPlaceable.height)
                }
            }
        } else {
            val inputPlaceable = measurables[1].measure(
                Constraints(
                    minWidth = constraints.maxWidth,
                    maxWidth = constraints.maxWidth,
                    minHeight = 0,
                    maxHeight = constraints.maxHeight
                )
            )
            val controlsRowHeight = max(
                plusPlaceable.height,
                max(micPlaceable.height, rightActionPlaceable.height)
            )
            val totalHeight = inputPlaceable.height + vGap + controlsRowHeight

            layout(constraints.maxWidth, totalHeight) {
                inputPlaceable.placeRelative(0, 0)

                val rowTop = inputPlaceable.height + vGap
                plusPlaceable.placeRelative(0, rowTop + (controlsRowHeight - plusPlaceable.height) / 2)

                var nextRightEdge = constraints.maxWidth
                if (hasRightAction) {
                    val actionX = nextRightEdge - rightActionPlaceable.width
                    rightActionPlaceable.placeRelative(
                        actionX,
                        rowTop + (controlsRowHeight - rightActionPlaceable.height) / 2
                    )
                    nextRightEdge = actionX - hGap
                }
                if (hasMic) {
                    val micX = nextRightEdge - micPlaceable.width
                    micPlaceable.placeRelative(
                        micX,
                        rowTop + (controlsRowHeight - micPlaceable.height) / 2
                    )
                }
            }
        }
    }
}
