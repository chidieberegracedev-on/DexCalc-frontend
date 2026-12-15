package com.example.agent.coordinator

import android.os.SystemClock
import android.util.Log
import com.example.agent.executor.AgentToolExecutor
import com.example.agent.model.AgentApprovalRequest
import com.example.agent.model.AgentAttachment
import com.example.agent.model.AgentAttachmentUploadStatus
import com.example.agent.model.AgentConversationThread
import com.example.agent.model.AgentDocumentReferenceData
import com.example.agent.model.AgentEvent
import com.example.agent.model.AgentEventType
import com.example.agent.model.AgentLibraryUploadItem
import com.example.agent.model.AgentMessage
import com.example.agent.model.AgentPendingSubmission
import com.example.agent.model.AgentProject
import com.example.agent.model.AgentRun
import com.example.agent.model.AgentRunStatus
import com.example.agent.model.AgentStructuredResponse
import com.example.agent.model.AgentThreadCursor
import com.example.agent.model.AgentThreadMutationResult
import com.example.agent.model.AgentThreadsListCursor
import com.example.agent.model.AgentToolRequest
import com.example.agent.model.AgentToolResult
import com.example.agent.network.AgentApiClient
import com.example.agent.network.AgentApiResult
import com.example.agent.registry.AgentLocalToolRegistry
import com.example.agent.repository.AgentRepository
import com.example.agent.repository.AttachmentUploadOutcome
import com.example.agent.repository.ResolvedArtifactDownload
import com.example.data.db.DEFAULT_AGENT_ACCOUNT_ID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.time.Instant
import java.util.Collections
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

/**
 * Redacted non-PII execution diagnostics for tracing agent turns and distinguishing
 * duplicate API calls from duplicate UI rendering.
 */
data class AgentRunDiagnostics(
    val totalStartRequestsSent: Int = 0,
    val turnStartRequestsSent: Int = 0,
    val continueRequestsSent: Int = 0,
    val statusPollsSent: Int = 0,
    val lastHttpStatusCode: Int? = null,
    val lastJwtAttached: Boolean = false,
    val lastClientMessageId: String? = null,
    val lastBackendRunId: String? = null,
    val lastPolledRunId: String? = null,
    val lastBackendStatusRaw: String? = null,
    val lastEventsCount: Int = 0,
    val lastPendingToolRequestsCount: Int = 0,
    val lastMessagesCount: Int = 0,
    val lastStructuredResponsePresent: Boolean = false,
    val lastErrorCode: String? = null,
    val lastErrorMessage: String? = null,
    val ignoredStaleResponsesCount: Int = 0
)

/**
 * Immutable UI state for the full-screen Upload Library.
 */
data class AgentLibraryUiState(
    val items: List<AgentLibraryUploadItem> = emptyList(),
    val filterKind: String = "all", // "all" | "photo" | "file"
    val searchQuery: String = "",
    val selectedUploadIds: Set<String> = emptySet(),
    val isLoading: Boolean = false,
    val isLoadingMore: Boolean = false,
    val hasMore: Boolean = false,
    val nextCursor: String? = null,
    val errorMessage: String? = null
)

/**
 * Immutable UI/domain state managed by [AgentRunCoordinator].
 */
data class AgentCoordinatorState(
    val activeRunId: String? = null,
    val activeClientMessageId: String? = null,
    val conversationId: String? = null,
    val interactionId: String? = null,
    val activeThreadTitle: String? = null,
    val activeThreadHasServerTitle: Boolean = false,
    val isIncognito: Boolean = false,
    val currentAccountUserId: String = DEFAULT_AGENT_ACCOUNT_ID,
    val lastPrompt: String? = null,
    val status: AgentRunStatus = AgentRunStatus.IDLE,
    val activeSkills: List<String> = emptyList(),
    val events: List<AgentEvent> = emptyList(),
    val messages: List<AgentMessage> = emptyList(),
    val pendingApprovals: List<AgentApprovalRequest> = emptyList(),
    val structuredResponse: AgentStructuredResponse? = null,
    val streamingAssistantText: String = "",
    val elapsedSeconds: Int? = null,
    val submittingApprovalId: String? = null,
    val conversationHistory: List<AgentConversationThread> = emptyList(),
    val pinnedConversationHistory: List<AgentConversationThread> = emptyList(),
    val archivedConversationHistory: List<AgentConversationThread> = emptyList(),
    val hasMoreArchivedThreads: Boolean = false,
    val isLoadingArchivedThreads: Boolean = false,
    val nextArchivedThreadsCursor: AgentThreadsListCursor? = null,
    val archivedThreadsCount: Int? = null,
    val projects: List<AgentProject> = emptyList(),
    val isLoadingProjects: Boolean = false,
    val projectThreadsByProjectId: Map<String, List<AgentConversationThread>> = emptyMap(),
    val hasMoreProjectThreadsByProjectId: Map<String, Boolean> = emptyMap(),
    val nextProjectThreadsCursorByProjectId: Map<String, AgentThreadsListCursor?> = emptyMap(),
    val isLoadingProjectThreads: Boolean = false,
    val pinCount: Int = 0,
    val pinLimit: Int = 5,
    val hasMoreAccountThreads: Boolean = false,
    val isRefreshingAccountThreads: Boolean = false,
    val isLoadingMoreAccountThreads: Boolean = false,
    val accountThreadsErrorMessage: String? = null,
    val nextAccountThreadsCursor: AgentThreadsListCursor? = null,
    val draftPromptText: String = "",
    val draftAttachments: List<AgentAttachment> = emptyList(),
    val isUploadingAttachments: Boolean = false,
    val errorCode: String? = null,
    val errorMessage: String? = null,
    val isSessionExpired: Boolean = false,
    val isOfflineError: Boolean = false,
    val isReconnectingStatusPoll: Boolean = false,
    val hasMoreHistory: Boolean = false,
    val isLoadingOlderMessages: Boolean = false,
    val isSyncingHistory: Boolean = false,
    val nextHistoryCursor: AgentThreadCursor? = null,
    val diagnostics: AgentRunDiagnostics = AgentRunDiagnostics(),
    val libraryState: AgentLibraryUiState = AgentLibraryUiState(),
    val newlyCompletedAssistantMessageIds: Set<String> = emptySet(),
    val regeneratingMessageId: String? = null
)

/**
 * Coordinates the multi-turn lifecycle of a DexCalc AI Agent run:
 * 1. Assigns a fresh canonical UUID `clientMessageId` for every intentional Send action, persists it
 *    in Room before `/start`, and retains it until terminal state (reusing it ONLY on retries).
 * 2. Correlates returned `threadId`, `runId`, and `interactionId` strictly to the initiating submission.
 * 3. Polls `/api/v1/agent/status?runId=...` with progressive intervals (`1s -> 2s -> 3s -> 5s`) and no
 *    artificial end-to-end run timeout; transient timeouts/network drops back off and retry while keeping
 *    the run active locally.
 * 4. Persists active non-terminal runs in Room (`agent_active_runs`) so polling survives Activity
 *    recreation, backgrounding, and force-stop recovery without creating duplicate runs.
 * 5. Synchronizes account-wide conversations (`?threads=1`), paginated thread history (`?threadId=...`),
 *    persistent server-generated titles, incognito exclusion, and strict per-account isolation.
 * 6. Validates and executes allowlisted local tools via [AgentToolExecutor] and pauses on
 *    `DESTRUCTIVE_OR_SENSITIVE` tools to surface [AgentApprovalRequest].
 */
class AgentRunCoordinator(
    private val repository: AgentRepository,
    private val toolExecutor: AgentToolExecutor,
    private val maxToolContinuationRounds: Int = 6,
    private val monotonicClockMillis: () -> Long = { SystemClock.elapsedRealtime() },
    private val pollIntervalMillis: Long = USE_PROGRESSIVE_POLL_SCHEDULE,
    private val maxStatusPollAttempts: Int = Int.MAX_VALUE,
    private val pollScheduleMillis: List<Long> = DEFAULT_PROGRESSIVE_POLL_SCHEDULE_MS,
    private val pollErrorBackoffMillis: List<Long> = DEFAULT_POLL_ERROR_BACKOFF_MS,
    private val maxConsecutivePollNetworkFailures: Int = Int.MAX_VALUE
) {

    companion object {
        const val ERROR_CODE_IDEMPOTENCY_CONFLICT = "IDEMPOTENCY_KEY_REUSED_WITH_DIFFERENT_REQUEST"
        const val ERROR_CODE_RUN_IN_PROGRESS = "RUN_IN_PROGRESS"
        const val ERROR_CODE_STALE_RUN_CORRELATION = "STALE_RUN_CORRELATION"
        const val USE_PROGRESSIVE_POLL_SCHEDULE = -1L
        val DEFAULT_PROGRESSIVE_POLL_SCHEDULE_MS = listOf(1_000L, 2_000L, 3_000L, 5_000L)
        const val STREAMING_POLL_DELAY_MS = 350L
        val DEFAULT_POLL_ERROR_BACKOFF_MS = listOf(2_000L, 4_000L, 8_000L, 15_000L, 30_000L)
    }

    private data class AgentSubmissionContext(
        val submissionToken: String,
        val threadSessionToken: Long,
        val localUserMessageId: String,
        val clientMessageId: String,
        val prompt: String,
        val rawPrompt: String,
        val attachments: List<AgentAttachment>,
        var attachmentIds: List<String> = emptyList(),
        val defaultCurrency: String,
        val selectedTaxCountry: String,
        val currentRoute: String?,
        val isIncognito: Boolean = false,
        var localDraftThreadId: String? = null,
        val initialRequestThreadId: String? = null,
        var threadId: String? = null,
        var runId: String? = null,
        var interactionId: String? = null,
        var pairedServerUserMessageId: String? = null,
        var startAcceptedByServer: Boolean = false,
        val isRetry: Boolean = false,
        var isTerminal: Boolean = false,
        val regeneratingTargetMessageId: String? = null,
        val regeneratingServerMessageId: String? = null
    ) {
        fun toPersistedPendingSubmission(): AgentPendingSubmission = AgentPendingSubmission(
            clientMessageId = clientMessageId,
            localUserMessageId = localUserMessageId,
            prompt = prompt,
            rawPrompt = rawPrompt,
            threadId = threadId,
            initialRequestThreadId = initialRequestThreadId,
            localDraftThreadId = localDraftThreadId,
            runId = runId,
            startAcceptedByServer = startAcceptedByServer,
            attachmentIds = attachmentIds,
            attachments = attachments.map { it.sanitizedForWireContext() },
            defaultCurrency = defaultCurrency,
            selectedTaxCountry = selectedTaxCountry,
            currentRoute = currentRoute,
            isIncognito = isIncognito
        )
    }

    private data class CompletedRunRecord(
        val runId: String,
        val clientMessageId: String,
        val normalizedPrompt: String
    )

    private val _state = MutableStateFlow(
        AgentCoordinatorState(
            currentAccountUserId = repository.currentAccountUserId(),
            conversationHistory = repository.getConversationHistory()
        )
    )
    val state: StateFlow<AgentCoordinatorState> = _state.asStateFlow()

    // Queued tool requests waiting to be sent once pending approvals are resolved
    private val completedResultsForCurrentRound = mutableListOf<AgentToolResult>()
    private var lastCurrency: String = "USD"
    private var lastTaxCountry: String = "United States"
    private var lastRoute: String? = null
    private var lastAttachments: List<AgentAttachment> = emptyList()
    private var runStartMonotonicMillis: Long = 0L

    // Per-submission identity, correlation, and obsolete-run isolation
    private val submissionInFlight = AtomicBoolean(false)
    private val activeThreadSessionToken = AtomicLong(0L)
    @Volatile
    private var activeSubmission: AgentSubmissionContext? = null
    @Volatile
    private var retryableSubmission: AgentSubmissionContext? = null
    private val supersededSubmissionTokens = Collections.synchronizedSet(mutableSetOf<String>())
    private val completedRunsByRunId = Collections.synchronizedMap(mutableMapOf<String, CompletedRunRecord>())

    // Spec v1.2 §2.2 & §2.5: Reactive Room observer scope and active thread subscription
    private var observerScope: CoroutineScope? = null
    private var threadMessagesObserverJob: Job? = null
    @Volatile
    private var observedRoomThreadId: String? = null

    fun attachObserverScope(scope: CoroutineScope) {
        observerScope = scope
        val activeConvId = _state.value.conversationId
        if (!activeConvId.isNullOrBlank() && !_state.value.isIncognito) {
            attachRoomObserverForThread(activeConvId)
        }
    }

    private fun detachRoomObserver() {
        threadMessagesObserverJob?.cancel()
        threadMessagesObserverJob = null
        observedRoomThreadId = null
    }

    private fun attachRoomObserverForThread(threadId: String?) {
        val cleanId = threadId?.trim()?.takeIf { it.isNotBlank() }
        if (cleanId == null || _state.value.isIncognito || !repository.hasRoomDatabase()) {
            detachRoomObserver()
            return
        }
        val scope = observerScope ?: return
        if (observedRoomThreadId == cleanId && threadMessagesObserverJob?.isActive == true) {
            return
        }
        detachRoomObserver()
        observedRoomThreadId = cleanId
        val expectedToken = activeThreadSessionToken.get()
        threadMessagesObserverJob = scope.launch {
            repository.observeThreadMessagesFromRoom(cleanId).collect { roomMessages ->
                if (activeThreadSessionToken.get() != expectedToken) return@collect
                val visibleId = _state.value.conversationId
                val draftId = activeSubmission?.localDraftThreadId
                if (visibleId != cleanId && draftId != cleanId) return@collect
                if (roomMessages.isEmpty()) return@collect
                val visibleRoomMessages = roomMessages.filterNot { msg ->
                    msg.role == "assistant" &&
                        msg.effectiveStatus != "completed" &&
                        msg.content.isBlank() &&
                        msg.structuredResponse == null &&
                        msg.assistant == null
                }
                if (visibleRoomMessages.isEmpty()) return@collect
                val normalizedRoom = deduplicateMergedMessages(visibleRoomMessages)
                val latestStructured = normalizedRoom
                    .lastOrNull { it.role == "assistant" }
                    ?.effectiveStructuredResponse
                    ?: _state.value.structuredResponse
                if (normalizedRoom != _state.value.messages) {
                    _state.value = _state.value.copy(
                        messages = normalizedRoom,
                        structuredResponse = latestStructured
                    )
                }
            }
        }
    }

    /**
     * Returns true when the coordinator is ready to accept a new prompt submission
     * (no in-flight run currently executing).
     */
    fun canStartNewSubmission(): Boolean {
        if (submissionInFlight.get()) return false
        val status = _state.value.status
        return status == AgentRunStatus.IDLE || status.isTerminal
    }

    private fun isSubmissionCurrent(submission: AgentSubmissionContext?): Boolean {
        if (submission == null) return false
        if (submission.submissionToken in supersededSubmissionTokens) return false
        if (submission.threadSessionToken != activeThreadSessionToken.get()) return false
        return activeSubmission?.submissionToken == submission.submissionToken
    }

    private fun computeActivePollDelayMs(pollAttemptZeroBased: Int): Long {
        if (pollIntervalMillis >= 0L) return pollIntervalMillis
        // While the answer is being streamed, poll quickly so text appears as it is written.
        if (_state.value.streamingAssistantText.isNotBlank()) return STREAMING_POLL_DELAY_MS
        if (pollScheduleMillis.isEmpty()) return 5_000L
        return pollScheduleMillis[pollAttemptZeroBased.coerceIn(0, pollScheduleMillis.lastIndex)]
    }

    private fun computeErrorBackoffDelayMs(consecutiveErrorCountOneBased: Int): Long {
        if (pollIntervalMillis >= 0L) return pollIntervalMillis
        if (pollErrorBackoffMillis.isEmpty()) return 5_000L
        val idx = (consecutiveErrorCountOneBased - 1).coerceIn(0, pollErrorBackoffMillis.lastIndex)
        return pollErrorBackoffMillis[idx]
    }

    private fun supersedeActiveSubmission() {
        activeSubmission?.let { prev ->
            supersededSubmissionTokens.add(prev.submissionToken)
        }
    }

    private fun incrementIgnoredStaleResponses(reason: String) {
        val prevDiag = _state.value.diagnostics
        _state.value = _state.value.copy(
            diagnostics = prevDiag.copy(
                ignoredStaleResponsesCount = prevDiag.ignoredStaleResponsesCount + 1
            )
        )
        logTrace("ignored_stale_response reason=$reason count=${prevDiag.ignoredStaleResponsesCount + 1}")
    }

    /**
     * Updates the persistent composer draft text without auto-submitting.
     */
    fun updateDraftPromptText(text: String) {
        _state.value = _state.value.copy(draftPromptText = text)
        persistComposerDraft()
    }

    /** Writes the current message box (text + attachments) to disk for the visible chat. */
    private fun persistComposerDraft() {
        val st = _state.value
        if (st.isIncognito) return
        repository.saveComposerDraft(st.conversationId, st.draftPromptText, st.draftAttachments)
    }

    /** Puts a chat's saved draft back into the message box (no-op when there is none or the box is already filled). */
    private fun restoreComposerDraft(threadId: String?) {
        val st = _state.value
        if (st.isIncognito) return
        if (st.draftPromptText.isNotBlank() || st.draftAttachments.isNotEmpty()) return
        val draft = repository.loadComposerDraft(threadId) ?: return
        _state.value = st.copy(
            draftPromptText = draft.text,
            draftAttachments = draft.attachments.take(AgentRepository.MAX_ATTACHMENTS_PER_SEND)
        )
    }

    /**
     * Adds an attachment to the persistent composer draft strip.
     */
    fun addDraftAttachment(attachment: AgentAttachment) {
        val current = _state.value.draftAttachments
        if (current.size >= AgentRepository.MAX_ATTACHMENTS_PER_SEND) return
        val incomingUploadId = attachment.effectiveUploadId
        if (current.any { it.id == attachment.id || (incomingUploadId != null && it.effectiveUploadId == incomingUploadId) }) {
            return
        }
        _state.value = _state.value.copy(draftAttachments = current + attachment)
        persistComposerDraft()
    }

    /**
     * Removes an attachment from the persistent composer draft strip.
     */
    fun removeDraftAttachment(attachmentId: String) {
        val removed = _state.value.draftAttachments.firstOrNull { it.id == attachmentId }
        if (removed != null) {
            repository.clearAttachmentUploadSession(removed)
        } else {
            repository.clearAttachmentUploadSessionById(attachmentId)
        }
        val remaining = _state.value.draftAttachments.filterNot { it.id == attachmentId }
        val anyStillUploading = remaining.any { it.parsedUploadStatus.isInProgress }
        _state.value = _state.value.copy(
            draftAttachments = remaining,
            isUploadingAttachments = anyStillUploading
        )
        persistComposerDraft()
    }

    /**
     * Replaces all draft attachments in the persistent composer state.
     */
    fun setDraftAttachments(attachments: List<AgentAttachment>) {
        _state.value = _state.value.copy(
            draftAttachments = attachments.take(AgentRepository.MAX_ATTACHMENTS_PER_SEND)
        )
        persistComposerDraft()
    }

    /**
     * Executes the stage-resumable attachment upload for a single draft attachment and updates
     * its progress/status in [AgentCoordinatorState.draftAttachments].
     */
    suspend fun uploadDraftAttachment(
        attachment: AgentAttachment,
        rawBytesOverride: ByteArray? = null
    ): AttachmentUploadOutcome {
        val latestAttachment = _state.value.draftAttachments.firstOrNull { it.id == attachment.id } ?: attachment
        val existsInDraft = _state.value.draftAttachments.any { it.id == latestAttachment.id }
        if (!existsInDraft) {
            addDraftAttachment(
                latestAttachment.copy(
                    uploadStatus = AgentAttachmentUploadStatus.SELECTED.wireValue,
                    uploadProgress = 0f
                )
            )
        }
        _state.value = _state.value.copy(isUploadingAttachments = true)
        try {
            val outcome = repository.uploadAndFinalizeAttachment(
                attachment = latestAttachment,
                threadId = AgentRepository.sanitizeServerConversationId(_state.value.conversationId),
                rawBytesOverride = rawBytesOverride,
                onProgress = { updatedAtt ->
                    updateSingleDraftAttachment(updatedAtt)
                }
            )
            updateSingleDraftAttachment(outcome.attachment)
            val canonicalThreadId = AgentRepository.sanitizeServerConversationId(outcome.resolvedThreadId)
            if (canonicalThreadId != null && _state.value.conversationId.isNullOrBlank()) {
                _state.value = _state.value.copy(conversationId = canonicalThreadId)
                repository.clearComposerDraft(null)
                persistComposerDraft()
            }
            return outcome
        } finally {
            val anyStillUploading = _state.value.draftAttachments.any {
                it.parsedUploadStatus in listOf(
                    AgentAttachmentUploadStatus.PREPARING,
                    AgentAttachmentUploadStatus.UPLOAD_URL_READY,
                    AgentAttachmentUploadStatus.UPLOADING,
                    AgentAttachmentUploadStatus.COMPLETING
                )
            }
            _state.value = _state.value.copy(isUploadingAttachments = anyStillUploading)
        }
    }

    suspend fun retryDraftAttachmentUpload(
        attachment: AgentAttachment,
        rawBytesOverride: ByteArray? = null
    ): AttachmentUploadOutcome = uploadDraftAttachment(attachment, rawBytesOverride)

    private fun updateSingleDraftAttachment(updated: AgentAttachment) {
        val currentList = _state.value.draftAttachments
        val idx = currentList.indexOfFirst { it.id == updated.id }
        if (idx >= 0) {
            val mutable = currentList.toMutableList()
            val statusChanged = currentList[idx].uploadStatus != updated.uploadStatus
            mutable[idx] = updated
            _state.value = _state.value.copy(draftAttachments = mutable)
            // Progress ticks are frequent; only touch the disk when the upload state actually changes.
            if (statusChanged) persistComposerDraft()
        }
    }

    /**
     * Starts a new agent run or continues an existing multi-message conversation.
     *
     * Rules enforced:
     * - Rapid duplicate taps while a run is actively in flight are ignored.
     * - Every intentional new Send action receives a fresh `UUID.randomUUID().toString()` as `clientMessageId`.
     * - Retrying the exact same failed submission reuses its original `clientMessageId` and `localUserMessageId`.
     * - Stale active run state (`activeRunId`, `interactionId`, `structuredResponse`, `events`) is cleared
     *   immediately before dispatching the new submission.
     */
    suspend fun startRun(
        prompt: String,
        conversationId: String? = null,
        defaultCurrency: String = "USD",
        selectedTaxCountry: String = "United States",
        currentRoute: String? = null,
        attachments: List<AgentAttachment> = emptyList(),
        reuseExistingUserMessageId: String? = null,
        reuseClientMessageId: String? = null,
        reuseAttachmentIds: List<String> = emptyList()
    ) {
        val rawPrompt = prompt.trim()
        if (rawPrompt.isEmpty() && attachments.isEmpty()) return

        // Block send if any attachment explicitly failed upload and has not been retried or removed
        if (attachments.any { it.parsedUploadStatus == AgentAttachmentUploadStatus.FAILED }) {
            val failedAtt = attachments.first { it.parsedUploadStatus == AgentAttachmentUploadStatus.FAILED }
            _state.value = _state.value.copy(
                errorCode = failedAtt.errorCode ?: "ATTACHMENT_UPLOAD_FAILED",
                errorMessage = failedAtt.errorMessage
                    ?: "One or more attachments failed to upload. Retry or remove the failed attachment before sending."
            )
            return
        }

        val isExplicitRetry = reuseExistingUserMessageId != null || reuseClientMessageId != null
        if (!isExplicitRetry) {
            val status = _state.value.status
            if (status != AgentRunStatus.IDLE && !status.isTerminal) return
            if (!submissionInFlight.compareAndSet(false, true)) return
            retryableSubmission = null
            repository.clearPendingSubmission()
        } else {
            submissionInFlight.set(true)
        }

        val cleanPrompt = if (rawPrompt.isNotEmpty()) {
            rawPrompt
        } else {
            "Analyze attached ${attachments.joinToString { it.name }}"
        }

        // Isolate/supersede any older in-flight or polling submission before starting this one
        supersedeActiveSubmission()

        val existingUserMsgForRetry = reuseExistingUserMessageId?.let { id ->
            _state.value.messages.lastOrNull {
                it.role == "user" && (it.id == id || it.serverMessageId == id || "msg_user_${it.clientMessageId}" == id)
            }
        }

        // Fresh canonical UUID for every intentional new Send; reuse ONLY when explicitly retrying
        // a submission that has not yet been accepted by the server.
        val canonicalClientUuid = when {
            !reuseClientMessageId.isNullOrBlank() -> reuseClientMessageId.trim()
            existingUserMsgForRetry != null && existingUserMsgForRetry.serverMessageId.isNullOrBlank() ->
                existingUserMsgForRetry.clientMessageId?.takeIf { it.isNotBlank() }
                    ?: reuseExistingUserMessageId.removePrefix("msg_user_").takeIf { it.isNotBlank() }
                    ?: UUID.randomUUID().toString()
            else -> UUID.randomUUID().toString()
        }

        val userMsgId = reuseExistingUserMessageId ?: "msg_user_$canonicalClientUuid"
        var effectiveConversationId = AgentRepository.sanitizeServerConversationId(
            conversationId ?: _state.value.conversationId
        )
        val initialTargetThreadId = effectiveConversationId

        val myThreadSessionToken = activeThreadSessionToken.get()
        val isIncognitoTurn = _state.value.isIncognito

        val submission = AgentSubmissionContext(
            submissionToken = UUID.randomUUID().toString(),
            threadSessionToken = myThreadSessionToken,
            localUserMessageId = userMsgId,
            clientMessageId = canonicalClientUuid,
            prompt = cleanPrompt,
            rawPrompt = rawPrompt,
            attachments = attachments,
            attachmentIds = reuseAttachmentIds.distinct().take(AgentRepository.MAX_ATTACHMENTS_PER_SEND),
            defaultCurrency = defaultCurrency,
            selectedTaxCountry = selectedTaxCountry,
            currentRoute = currentRoute,
            isIncognito = isIncognitoTurn,
            initialRequestThreadId = initialTargetThreadId,
            threadId = effectiveConversationId,
            runId = null,
            interactionId = null,
            pairedServerUserMessageId = existingUserMsgForRetry?.serverMessageId,
            startAcceptedByServer = false,
            isRetry = isExplicitRetry,
            isTerminal = false
        )
        activeSubmission = submission
        retryableSubmission = submission
        if (!submission.isIncognito) {
            repository.persistPendingSubmission(submission.toPersistedPendingSubmission())
        }

        try {
            lastCurrency = defaultCurrency
            lastTaxCountry = selectedTaxCountry
            lastRoute = currentRoute
            runStartMonotonicMillis = monotonicClockMillis()
            completedResultsForCurrentRound.clear()

            // Immediately clear stale response/run state so no older run or response can bleed into this submission
            _state.value = _state.value.copy(
                activeRunId = null,
                activeClientMessageId = canonicalClientUuid,
                interactionId = null,
                structuredResponse = null,
                streamingAssistantText = "",
                events = emptyList(),
                pendingApprovals = emptyList(),
                elapsedSeconds = null,
                errorCode = null,
                errorMessage = null,
                isSessionExpired = false,
                isOfflineError = false
            )

            // Upload any selected/pending local attachments that have readable bytes before calling /start.
            // Existing Library items (with a valid permanent `libraryUploadId` and `READY` status) are NEVER re-uploaded.
            val finalizedAttachments = mutableListOf<AgentAttachment>()
            for (att in attachments.take(AgentRepository.MAX_ATTACHMENTS_PER_SEND)) {
                val statusNow = att.parsedUploadStatus
                val isAlreadyUploadedInLibrary = att.libraryUploadId != null &&
                    statusNow == AgentAttachmentUploadStatus.READY
                if (!isAlreadyUploadedInLibrary &&
                    (statusNow == AgentAttachmentUploadStatus.SELECTED ||
                        statusNow == AgentAttachmentUploadStatus.PENDING ||
                        (statusNow != AgentAttachmentUploadStatus.READY &&
                            att.remoteAttachmentId.isNullOrBlank() &&
                            att.libraryUploadId.isNullOrBlank() &&
                            repository.readAttachmentBytes(att) != null))
                ) {
                    val outcome = repository.uploadAndFinalizeAttachment(
                        attachment = att,
                        threadId = effectiveConversationId,
                        onProgress = { progressAtt -> updateSingleDraftAttachment(progressAtt) }
                    )
                    if (!isSubmissionCurrent(submission)) {
                        incrementIgnoredStaleResponses("superseded_during_attachment_upload")
                        return
                    }
                    if (!outcome.isSuccess) {
                        updateSingleDraftAttachment(outcome.attachment)
                        transitionToUnexpectedError(
                            errorCode = outcome.errorCode ?: "ATTACHMENT_UPLOAD_FAILED",
                            errorMessage = outcome.errorMessage ?: "Could not upload attachment ${att.name}.",
                            submission = submission
                        )
                        return
                    }
                    if (!outcome.resolvedThreadId.isNullOrBlank()) {
                        effectiveConversationId = outcome.resolvedThreadId
                        submission.threadId = effectiveConversationId
                    }
                    finalizedAttachments.add(outcome.attachment)
                } else {
                    finalizedAttachments.add(att)
                }
            }
            lastAttachments = finalizedAttachments

            // Only legacy thread-scoped attachmentIds go into `attachmentIds`; Library `uploadId`s are sent via `attachments: [{ "uploadId": "..." }]`
            val readyLegacyAttachmentIds = (
                reuseAttachmentIds + finalizedAttachments.mapNotNull { att ->
                    if (att.libraryUploadId == null && att.parsedUploadStatus == AgentAttachmentUploadStatus.READY) {
                        att.threadScopedAttachmentId
                    } else {
                        null
                    }
                }
                )
                .distinct()
                .take(AgentRepository.MAX_ATTACHMENTS_PER_SEND)
            submission.attachmentIds = readyLegacyAttachmentIds

            val nowMs = System.currentTimeMillis()
            val persistThreadId = effectiveConversationId ?: "local_draft_$canonicalClientUuid"
            val nextLocalSeq = if (!submission.isIncognito && repository.hasRoomDatabase()) {
                repository.getNextLocalSeqFromRoom(persistThreadId)
            } else {
                (_state.value.messages.maxOfOrNull { it.seq ?: 0L } ?: 0L) + 1L
            }
            val committedUserMsg: AgentMessage
            val matchingExistingUser = if (reuseExistingUserMessageId != null) {
                _state.value.messages.lastOrNull {
                    it.role == "user" && (
                        it.id == reuseExistingUserMessageId ||
                            it.serverMessageId == reuseExistingUserMessageId ||
                            (!it.clientMessageId.isNullOrBlank() && "msg_user_${it.clientMessageId}" == reuseExistingUserMessageId)
                        )
                }
            } else {
                null
            }
            val updatedMessages = if (matchingExistingUser != null) {
                var found: AgentMessage? = null
                // Remove any failed/stale assistant placeholder belonging to the failed turn being retried
                val baseMessages = _state.value.messages.filterNot { msg ->
                    msg.role == "assistant" && msg.effectiveStatus == "failed" && msg.structuredResponse == null && msg.content.isBlank()
                }
                val mapped = baseMessages.map { msg ->
                    if (msg.id == matchingExistingUser.id) {
                        msg.copy(
                            clientMessageId = canonicalClientUuid,
                            attachments = finalizedAttachments.ifEmpty { msg.attachments },
                            isPendingLocal = true,
                            seq = msg.seq?.takeIf { it > 0L } ?: nextLocalSeq,
                            status = "sending"
                        ).also { found = it }
                    } else {
                        msg
                    }
                }
                committedUserMsg = found ?: matchingExistingUser.copy(
                    clientMessageId = canonicalClientUuid,
                    attachments = finalizedAttachments.ifEmpty { matchingExistingUser.attachments },
                    isPendingLocal = true,
                    seq = matchingExistingUser.seq?.takeIf { it > 0L } ?: nextLocalSeq,
                    status = "sending"
                )
                mapped
            } else {
                val userMsg = AgentMessage(
                    id = userMsgId,
                    role = "user",
                    content = rawPrompt,
                    createdAt = nowMs,
                    createdAtIso = Instant.ofEpochMilli(nowMs).toString(),
                    attachments = finalizedAttachments,
                    clientMessageId = canonicalClientUuid,
                    isPendingLocal = true,
                    seq = nextLocalSeq,
                    status = "sending"
                )
                committedUserMsg = userMsg
                _state.value.messages + userMsg
            }

            // Spec v1.2 §2.4: Persist clientMessageId + pending user message into Room BEFORE calling /start
            if (!submission.isIncognito) {
                if (effectiveConversationId == null) {
                    submission.localDraftThreadId = persistThreadId
                }
                repository.persistPendingSubmission(submission.toPersistedPendingSubmission())
                repository.persistPendingUserMessageToRoom(
                    threadId = persistThreadId,
                    message = committedUserMsg,
                    titleHint = cleanPrompt.lines().firstOrNull()?.take(48),
                    isIncognito = false
                )
                attachRoomObserverForThread(persistThreadId)
            }

            val prevDiag = _state.value.diagnostics
            val updatedDiag = prevDiag.copy(
                totalStartRequestsSent = prevDiag.totalStartRequestsSent + 1,
                turnStartRequestsSent = 1,
                lastClientMessageId = canonicalClientUuid,
                lastErrorCode = null,
                lastErrorMessage = null
            )

            // Clear draft composer attachments & text once the user message bubble is committed
            // The message is being sent, so the saved draft for this chat is no longer a draft.
            repository.clearComposerDraft(_state.value.conversationId)
            repository.clearComposerDraft(null)
            _state.value = _state.value.copy(
                activeRunId = null,
                activeClientMessageId = canonicalClientUuid,
                conversationId = effectiveConversationId,
                interactionId = null,
                lastPrompt = cleanPrompt,
                status = AgentRunStatus.PLANNING,
                events = emptyList(),
                messages = updatedMessages,
                pendingApprovals = emptyList(),
                structuredResponse = null,
                streamingAssistantText = "",
                elapsedSeconds = null,
                draftPromptText = "",
                draftAttachments = emptyList(),
                errorCode = null,
                errorMessage = null,
                isSessionExpired = false,
                isOfflineError = false,
                isReconnectingStatusPoll = false,
                diagnostics = updatedDiag
            )

            logTrace("start_dispatched clientMsgId=$canonicalClientUuid totalStartReqs=${updatedDiag.totalStartRequestsSent}")

            val apiResult = repository.startAgentRun(
                prompt = cleanPrompt,
                conversationId = effectiveConversationId,
                previousInteractionId = null,
                defaultCurrency = defaultCurrency,
                selectedTaxCountry = selectedTaxCountry,
                currentRoute = currentRoute,
                attachments = finalizedAttachments,
                clientMessageId = canonicalClientUuid,
                attachmentIds = readyLegacyAttachmentIds,
                incognito = if (submission.isIncognito) true else null
            )
            if (!isSubmissionCurrent(submission)) {
                incrementIgnoredStaleResponses("superseded_before_start_result")
                return
            }
            recordWireDiagnostics("start", apiResult)
            handleRunApiResult(apiResult, round = 0, submission = submission)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (isSubmissionCurrent(submission)) {
                transitionToUnexpectedError(
                    errorCode = "CLIENT_ERROR",
                    errorMessage = e.message ?: "Unexpected error starting DexCalc AI.",
                    submission = submission
                )
            }
        } finally {
            if (activeSubmission?.submissionToken == submission.submissionToken) {
                submissionInFlight.set(false)
            }
        }
    }

    /**
     * Retries the last failed/cancelled submission or resumes polling its exact runId after a transient
     * network drop during polling.
     *
     * Guarantees:
     * - Retains the original `clientMessageId`, `localUserMessageId`, and original request `threadId`
     *   ONLY when `/api/v1/agent/start` has NOT yet been accepted by the server.
     * - If `/api/v1/agent/start` already succeeded (`startAcceptedByServer == true`) and the run later
     *   failed during execution, generates a fresh `clientMessageId` for the new execution attempt while
     *   reusing the existing user message bubble so no 409 conflict or duplicate user bubble occurs.
     * - Never creates a duplicate user message bubble.
     * - Never displays an older assistant response.
     * - Supersedes any obsolete polling loop so two polling jobs cannot coexist.
     */
    suspend fun retryLastOperation() {
        val current = _state.value
        val activeConvId = AgentRepository.sanitizeServerConversationId(current.conversationId)
        val persistedPending = if (retryableSubmission == null) {
            repository.restorePendingSubmission()?.takeIf { saved ->
                val savedThreadId = AgentRepository.sanitizeServerConversationId(saved.threadId)
                // Never allow a pending submission from Thread A to leak into Thread B
                activeConvId == null || savedThreadId == null || savedThreadId == activeConvId
            }?.let { saved ->
                AgentSubmissionContext(
                    submissionToken = UUID.randomUUID().toString(),
                    threadSessionToken = activeThreadSessionToken.get(),
                    localUserMessageId = saved.localUserMessageId,
                    clientMessageId = saved.clientMessageId,
                    prompt = saved.prompt,
                    rawPrompt = saved.rawPrompt,
                    attachments = saved.attachments,
                    attachmentIds = saved.attachmentIds,
                    defaultCurrency = saved.defaultCurrency,
                    selectedTaxCountry = saved.selectedTaxCountry,
                    currentRoute = saved.currentRoute,
                    isIncognito = saved.isIncognito,
                    localDraftThreadId = saved.localDraftThreadId,
                    initialRequestThreadId = saved.initialRequestThreadId,
                    threadId = saved.threadId,
                    runId = saved.runId,
                    startAcceptedByServer = saved.startAcceptedByServer,
                    isRetry = true,
                    isTerminal = false
                )
            }
        } else {
            null
        }
        val pendingRetry = retryableSubmission ?: persistedPending

        if (pendingRetry != null) {
            val boundRunId = pendingRetry.runId?.takeIf { it.isNotBlank() && it != "pending" }
            val canResumePollingSameRun = boundRunId != null &&
                (current.isOfflineError ||
                    current.errorCode == "NETWORK_UNAVAILABLE" ||
                    current.errorCode == "NETWORK_TIMEOUT" ||
                    current.errorCode == "RUN_TIMEOUT")

            if (canResumePollingSameRun && boundRunId != null) {
                resumePollingSubmission(pendingRetry, boundRunId)
                return
            }

            // Determine whether /start was already accepted by the server:
            // - If /start was NOT yet accepted (e.g. network timeout before response), reuse the exact
            //   original clientMessageId and the exact original request threadId (`initialRequestThreadId`).
            // - If /start WAS already accepted (or if an idempotency conflict occurred), the original
            //   clientMessageId has already been consumed on the backend, so allocate a fresh UUID for the
            //   new run while reusing the same user message bubble in the confirmed thread.
            val wasStartAlreadyAccepted = pendingRetry.startAcceptedByServer ||
                !boundRunId.isNullOrBlank() ||
                !pendingRetry.pairedServerUserMessageId.isNullOrBlank()
            val shouldAllocateFreshClientId = wasStartAlreadyAccepted ||
                current.errorCode == ERROR_CODE_IDEMPOTENCY_CONFLICT

            val retryClientId = if (shouldAllocateFreshClientId) {
                UUID.randomUUID().toString()
            } else {
                pendingRetry.clientMessageId
            }

            val retryTargetThreadId = if (shouldAllocateFreshClientId) {
                pendingRetry.threadId ?: current.conversationId
            } else {
                pendingRetry.initialRequestThreadId
            }

            val existingUserBubbleId = current.messages.lastOrNull { msg ->
                msg.role == "user" && (
                    msg.id == pendingRetry.localUserMessageId ||
                        msg.clientMessageId == pendingRetry.clientMessageId ||
                        (!pendingRetry.pairedServerUserMessageId.isNullOrBlank() &&
                            (msg.id == pendingRetry.pairedServerUserMessageId ||
                                msg.serverMessageId == pendingRetry.pairedServerUserMessageId))
                    )
            }?.id ?: pendingRetry.localUserMessageId

            _state.value = current.copy(
                activeRunId = null,
                status = AgentRunStatus.IDLE,
                structuredResponse = null,
                streamingAssistantText = "",
                errorCode = null,
                errorMessage = null,
                isOfflineError = false
            )
            startRun(
                prompt = pendingRetry.rawPrompt.ifBlank { pendingRetry.prompt },
                conversationId = retryTargetThreadId,
                defaultCurrency = pendingRetry.defaultCurrency,
                selectedTaxCountry = pendingRetry.selectedTaxCountry,
                currentRoute = pendingRetry.currentRoute,
                attachments = pendingRetry.attachments,
                reuseExistingUserMessageId = existingUserBubbleId,
                reuseClientMessageId = retryClientId,
                reuseAttachmentIds = pendingRetry.attachmentIds
            )
            return
        }

        // Fallback for cold-recovered non-terminal runs where no in-memory retryableSubmission exists
        val activeRunId = current.activeRunId
        if (!activeRunId.isNullOrBlank() && activeRunId != "pending" && current.status != AgentRunStatus.COMPLETED) {
            recoverPendingOperation(activeRunId)
        } else if (current.status != AgentRunStatus.COMPLETED &&
            (!current.lastPrompt.isNullOrBlank() || lastAttachments.isNotEmpty())
        ) {
            val lastUserMsg = current.messages.lastOrNull { it.role == "user" }
            val tailMessagesAfterUser = if (lastUserMsg != null) {
                val uIdx = current.messages.indexOfLast { it.id == lastUserMsg.id }
                if (uIdx >= 0) current.messages.subList(uIdx + 1, current.messages.size) else emptyList()
            } else {
                emptyList()
            }
            val canReuseLastUserBubble = lastUserMsg != null &&
                tailMessagesAfterUser.all { it.role == "assistant" && (it.effectiveStatus == "failed" || it.content.isBlank()) }
            val existingUserMsgId = if (canReuseLastUserBubble) lastUserMsg?.id else null
            val targetPrompt = lastUserMsg?.content?.takeIf { it.isNotBlank() } ?: current.lastPrompt.orEmpty()
            val isSamePromptAndUnconfirmed = canReuseLastUserBubble &&
                lastUserMsg?.serverMessageId.isNullOrBlank() &&
                lastUserMsg?.content?.trim() == targetPrompt.trim() &&
                current.errorCode != ERROR_CODE_IDEMPOTENCY_CONFLICT
            val existingClientId = if (isSamePromptAndUnconfirmed) {
                lastUserMsg?.clientMessageId
            } else {
                null
            }
            _state.value = current.copy(
                activeRunId = null,
                status = AgentRunStatus.IDLE,
                structuredResponse = null,
                streamingAssistantText = "",
                errorCode = null,
                errorMessage = null,
                isOfflineError = false
            )
            startRun(
                prompt = targetPrompt,
                conversationId = current.conversationId,
                defaultCurrency = lastCurrency,
                selectedTaxCountry = lastTaxCountry,
                currentRoute = lastRoute,
                attachments = lastAttachments,
                reuseExistingUserMessageId = existingUserMsgId,
                reuseClientMessageId = existingClientId
            )
        }
    }

    private suspend fun resumePollingSubmission(original: AgentSubmissionContext, boundRunId: String) {
        supersedeActiveSubmission()
        submissionInFlight.set(true)

        val resumed = original.copy(
            submissionToken = UUID.randomUUID().toString(),
            threadSessionToken = activeThreadSessionToken.get(),
            runId = boundRunId,
            isRetry = true,
            isTerminal = false
        )
        activeSubmission = resumed
        retryableSubmission = resumed

        _state.value = _state.value.copy(
            activeRunId = boundRunId,
            activeClientMessageId = resumed.clientMessageId,
            status = AgentRunStatus.PLANNING,
            structuredResponse = null,
            errorCode = null,
            errorMessage = null,
            isOfflineError = false
        )

        try {
            val curDiag = _state.value.diagnostics
            _state.value = _state.value.copy(
                diagnostics = curDiag.copy(
                    statusPollsSent = curDiag.statusPollsSent + 1,
                    lastPolledRunId = boundRunId
                )
            )
            val statusResult = repository.pollRunStatus(boundRunId)
            if (!isSubmissionCurrent(resumed)) {
                incrementIgnoredStaleResponses("superseded_during_retry_poll")
                return
            }
            recordWireDiagnostics("retry_poll_status", statusResult)
            handleRunApiResult(statusResult, round = 0, submission = resumed)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (isSubmissionCurrent(resumed)) {
                transitionToUnexpectedError(
                    errorCode = "RECOVERY_ERROR",
                    errorMessage = e.message ?: "Unable to resume pending operation.",
                    submission = resumed
                )
            }
        } finally {
            if (activeSubmission?.submissionToken == resumed.submissionToken) {
                submissionInFlight.set(false)
            }
        }
    }

    /**
     * Archives the current non-incognito conversation if non-empty and resets so the next prompt
     * starts a brand-new thread. Never creates or persists an empty local thread on screen open.
     */
    fun startNewConversation(incognito: Boolean = false) {
        activeThreadSessionToken.incrementAndGet()
        detachRoomObserver()
        supersedeActiveSubmission()
        activeSubmission = null
        retryableSubmission = null
        submissionInFlight.set(false)
        archiveCurrentThreadIfNonEmpty()
        completedResultsForCurrentRound.clear()
        completedRunsByRunId.clear()
        lastAttachments = emptyList()
        runStartMonotonicMillis = 0L
        repository.clearPersistedSnapshot()
        repository.clearPendingSubmission()
        val prev = _state.value
        val activeHistory = repository.getConversationHistory().filter { !it.isArchived }
        val pinnedHistory = activeHistory
            .filter { it.isPinned }
            .sortedWith(
                compareByDescending<AgentConversationThread> { it.pinnedAt ?: 0L }
                    .thenByDescending { it.updatedAt }
            )
            .take(5)
        _state.value = AgentCoordinatorState(
            isIncognito = incognito,
            currentAccountUserId = repository.currentAccountUserId(),
            conversationHistory = activeHistory,
            pinnedConversationHistory = pinnedHistory,
            archivedConversationHistory = prev.archivedConversationHistory,
            hasMoreArchivedThreads = prev.hasMoreArchivedThreads,
            nextArchivedThreadsCursor = prev.nextArchivedThreadsCursor,
            archivedThreadsCount = prev.archivedThreadsCount,
            projects = prev.projects,
            projectThreadsByProjectId = prev.projectThreadsByProjectId,
            hasMoreProjectThreadsByProjectId = prev.hasMoreProjectThreadsByProjectId,
            nextProjectThreadsCursorByProjectId = prev.nextProjectThreadsCursorByProjectId,
            pinCount = pinnedHistory.size,
            pinLimit = prev.pinLimit,
            hasMoreAccountThreads = prev.hasMoreAccountThreads,
            nextAccountThreadsCursor = prev.nextAccountThreadsCursor
        )
    }

    /**
     * Toggles incognito mode on an unsent new conversation without creating a local thread.
     */
    fun setIncognitoMode(enabled: Boolean) {
        if (_state.value.messages.isEmpty()) {
            _state.value = _state.value.copy(isIncognito = enabled)
        } else {
            startNewConversation(incognito = enabled)
        }
    }

    /**
     * Loads a previously saved conversation thread from immediate local cache into the active view.
     */
    fun loadConversationThread(conversationId: String) {
        activeThreadSessionToken.incrementAndGet()
        detachRoomObserver()
        supersedeActiveSubmission()
        activeSubmission = null
        retryableSubmission = null
        submissionInFlight.set(false)
        repository.clearPendingSubmission()
        archiveCurrentThreadIfNonEmpty()
        val thread = repository.getConversationThread(conversationId) ?: return
        completedResultsForCurrentRound.clear()
        completedRunsByRunId.clear()
        val resolvedConvId = AgentRepository.sanitizeServerConversationId(thread.conversationId) ?: thread.conversationId
        val prev = _state.value
        val activeHistory = repository.getConversationHistory().filter { !it.isArchived }
        val pinnedHistory = activeHistory
            .filter { it.isPinned }
            .sortedWith(
                compareByDescending<AgentConversationThread> { it.pinnedAt ?: 0L }
                    .thenByDescending { it.updatedAt }
            )
            .take(5)
        _state.value = AgentCoordinatorState(
            activeRunId = thread.runId,
            activeClientMessageId = null,
            conversationId = resolvedConvId,
            interactionId = thread.interactionId,
            activeThreadTitle = thread.title.takeIf { it.isNotBlank() },
            activeThreadHasServerTitle = thread.hasServerTitle,
            isIncognito = false,
            currentAccountUserId = repository.currentAccountUserId(),
            status = AgentRunStatus.COMPLETED,
            events = thread.events,
            messages = AgentRepository.mergeAndSortThreadMessages(thread.messages, emptyList()),
            structuredResponse = thread.structuredResponse,
            elapsedSeconds = thread.elapsedSeconds,
            conversationHistory = activeHistory,
            pinnedConversationHistory = pinnedHistory,
            archivedConversationHistory = prev.archivedConversationHistory,
            hasMoreArchivedThreads = prev.hasMoreArchivedThreads,
            nextArchivedThreadsCursor = prev.nextArchivedThreadsCursor,
            archivedThreadsCount = prev.archivedThreadsCount,
            projects = prev.projects,
            projectThreadsByProjectId = prev.projectThreadsByProjectId,
            hasMoreProjectThreadsByProjectId = prev.hasMoreProjectThreadsByProjectId,
            nextProjectThreadsCursorByProjectId = prev.nextProjectThreadsCursorByProjectId,
            pinCount = pinnedHistory.size,
            pinLimit = prev.pinLimit,
            hasMoreAccountThreads = prev.hasMoreAccountThreads,
            nextAccountThreadsCursor = prev.nextAccountThreadsCursor
        )
        attachRoomObserverForThread(resolvedConvId)
        restoreComposerDraft(resolvedConvId)
    }

    /**
     * Hydrates persisted conversation threads for the active account from Room on app startup/restart
     * without wiping local cache.
     */
    suspend fun hydrateFromLocalCache() {
        val accountId = repository.currentAccountUserId()
        val threads = repository.loadAllThreadsFromRoom(accountId)
        val pinned = repository.loadPinnedThreadsFromRoom(accountId)
        val archived = repository.loadArchivedThreadsFromRoom(accountId)
        val projects = repository.loadProjectsFromRoom(accountId)
        val archivedCount = repository.resolveVerifiedArchivedCount(accountId)
        _state.value = _state.value.copy(
            currentAccountUserId = accountId,
            conversationHistory = threads,
            pinnedConversationHistory = pinned,
            archivedConversationHistory = archived,
            archivedThreadsCount = archivedCount,
            projects = projects,
            pinCount = pinned.size
        )
        if (_state.value.conversationId.isNullOrBlank()) restoreComposerDraft(null)
    }

    /**
     * Phase 2: Discovers all account-wide conversations across devices via
     * `GET /api/v1/agent/status?mode=threads&limit=50`, merges into the current account's isolated
     * Room cache, and updates `conversationHistory` without deleting local data on network failure.
     */
    suspend fun syncAccountThreads(limit: Int = 30): Boolean {
        val expectedAccountId = repository.currentAccountUserId()
        _state.value = _state.value.copy(
            isRefreshingAccountThreads = true,
            accountThreadsErrorMessage = null
        )
        val res = repository.syncAccountThreadsToRoom(limit = limit)
        if (repository.currentAccountUserId() != expectedAccountId) {
            incrementIgnoredStaleResponses("account_switched_during_threads_sync")
            return false
        }
        return when (res) {
            is AgentApiResult.Success -> {
                val synced = res.data
                val activeConvId = _state.value.conversationId
                val updatedActiveThread = activeConvId?.let { id ->
                    synced.threads.firstOrNull { it.conversationId == id }
                }
                _state.value = _state.value.copy(
                    currentAccountUserId = expectedAccountId,
                    conversationHistory = synced.threads,
                    pinnedConversationHistory = synced.pinnedThreads,
                    archivedThreadsCount = synced.archivedCount ?: _state.value.archivedThreadsCount,
                    pinCount = synced.pinCount,
                    pinLimit = synced.pinLimit,
                    hasMoreAccountThreads = synced.hasMore,
                    isRefreshingAccountThreads = false,
                    accountThreadsErrorMessage = null,
                    nextAccountThreadsCursor = synced.nextCursor,
                    activeThreadTitle = updatedActiveThread?.title?.takeIf { it.isNotBlank() }
                        ?: _state.value.activeThreadTitle,
                    activeThreadHasServerTitle = (updatedActiveThread?.hasServerTitle == true) ||
                        _state.value.activeThreadHasServerTitle
                )
                true
            }
            is AgentApiResult.UnauthorizedSessionExpired -> {
                _state.value = _state.value.copy(
                    isRefreshingAccountThreads = false,
                    isSessionExpired = true,
                    accountThreadsErrorMessage = res.message,
                    errorCode = res.errorCode,
                    errorMessage = res.message
                )
                false
            }
            is AgentApiResult.NetworkError -> {
                val friendlyMsg = AgentApiClient.sanitizeUserFacingErrorMessage(
                    raw = res.message,
                    fallback = "Could not load conversation history. Check your connection and try again."
                )
                _state.value = _state.value.copy(
                    isRefreshingAccountThreads = false,
                    accountThreadsErrorMessage = friendlyMsg
                )
                false
            }
            is AgentApiResult.HttpError -> {
                val friendlyMsg = AgentApiClient.sanitizeUserFacingErrorMessage(
                    raw = res.message,
                    fallback = "Could not load conversation history. Tap Retry to try again."
                )
                _state.value = _state.value.copy(
                    isRefreshingAccountThreads = false,
                    accountThreadsErrorMessage = friendlyMsg
                )
                false
            }
        }
    }

    /**
     * Loads the next page of account-wide conversations using `nextCursor.beforeUpdatedAt` and `beforeId`.
     */
    suspend fun loadMoreAccountThreads(limit: Int = 30): Boolean {
        val current = _state.value
        val cursor = current.nextAccountThreadsCursor
        if (current.isLoadingMoreAccountThreads || !current.hasMoreAccountThreads || cursor == null) {
            return false
        }
        val expectedAccountId = repository.currentAccountUserId()
        _state.value = _state.value.copy(isLoadingMoreAccountThreads = true)
        val res = repository.syncAccountThreadsToRoom(
            limit = limit,
            beforeUpdatedAt = cursor.beforeUpdatedAt,
            beforeId = cursor.beforeId
        )
        if (repository.currentAccountUserId() != expectedAccountId) {
            incrementIgnoredStaleResponses("account_switched_during_threads_pagination")
            return false
        }
        return when (res) {
            is AgentApiResult.Success -> {
                val synced = res.data
                _state.value = _state.value.copy(
                    currentAccountUserId = expectedAccountId,
                    conversationHistory = synced.threads,
                    pinnedConversationHistory = synced.pinnedThreads,
                    archivedThreadsCount = synced.archivedCount ?: _state.value.archivedThreadsCount,
                    pinCount = synced.pinCount,
                    pinLimit = synced.pinLimit,
                    hasMoreAccountThreads = synced.hasMore,
                    nextAccountThreadsCursor = synced.nextCursor,
                    isLoadingMoreAccountThreads = false
                )
                true
            }
            else -> {
                _state.value = _state.value.copy(isLoadingMoreAccountThreads = false)
                false
            }
        }
    }

    /**
     * Enforces strict multi-account isolation whenever the user signs in, signs out, or switches accounts.
     * Immediately clears active screen state from any previous account, loads ONLY the new account's
     * Room-scoped threads, and syncs cross-device conversations when authenticated.
     */
    suspend fun onAccountSessionChanged(
        newAccountUserId: String = repository.currentAccountUserId(),
        isAuthenticatedAccount: Boolean = repository.isAuthenticatedCrossDeviceAccount()
    ) {
        val previousAccount = _state.value.currentAccountUserId
        if (previousAccount != newAccountUserId) {
            activeThreadSessionToken.incrementAndGet()
            detachRoomObserver()
            supersedeActiveSubmission()
            activeSubmission = null
            retryableSubmission = null
            submissionInFlight.set(false)
            completedResultsForCurrentRound.clear()
            completedRunsByRunId.clear()
            lastAttachments = emptyList()
            runStartMonotonicMillis = 0L
            repository.clearPendingSubmission(previousAccount)
            repository.clearPendingSubmission(newAccountUserId)
            repository.onAccountSwitched()

            val newAccountThreads = repository.loadAllThreadsFromRoom(newAccountUserId)
            val newAccountPinned = repository.loadPinnedThreadsFromRoom(newAccountUserId)
            val newAccountArchived = repository.loadArchivedThreadsFromRoom(newAccountUserId)
            val newAccountProjects = repository.loadProjectsFromRoom(newAccountUserId)
            val newArchivedCount = repository.resolveVerifiedArchivedCount(newAccountUserId)
            _state.value = AgentCoordinatorState(
                currentAccountUserId = newAccountUserId,
                conversationHistory = newAccountThreads,
                pinnedConversationHistory = newAccountPinned,
                archivedConversationHistory = newAccountArchived,
                archivedThreadsCount = newArchivedCount,
                projects = newAccountProjects,
                pinCount = newAccountPinned.size,
                libraryState = AgentLibraryUiState(),
                newlyCompletedAssistantMessageIds = emptySet()
            )
        }
        if (isAuthenticatedAccount) {
            if (_state.value.isSessionExpired) {
                _state.value = _state.value.copy(
                    isSessionExpired = false,
                    errorCode = null,
                    errorMessage = null
                )
            }
            syncAccountThreads()
            val activeConvId = _state.value.conversationId
            if (!activeConvId.isNullOrBlank()) {
                syncActiveThreadIfConnected()
            }
        }
    }

    /**
     * Spec v1.2 §3.1 & §2.4: Opens a conversation thread by `threadId` (NEVER sends a message):
     * loads cached messages from Room immediately, attaches the reactive Room observer, then runs
     * incremental sync via `GET /api/v1/agent/status?mode=messages&threadId=<id>&afterSeq=<maxSeq>&limit=100`.
     */
    suspend fun openAndSyncConversationThread(
        conversationId: String,
        pageLimit: Int = 100
    ) {
        val myThreadToken = activeThreadSessionToken.incrementAndGet()
        detachRoomObserver()
        supersedeActiveSubmission()
        activeSubmission = null
        retryableSubmission = null
        submissionInFlight.set(false)
        repository.clearPendingSubmission()
        archiveCurrentThreadIfNonEmpty()
        completedResultsForCurrentRound.clear()
        completedRunsByRunId.clear()

        val canonicalThreadId = AgentRepository.sanitizeServerConversationId(conversationId)
        val cachedSnapshot = repository.loadThreadFromRoom(conversationId)
        val cachedThread = cachedSnapshot?.thread
        val initialMessages = cachedThread?.messages.orEmpty()
            .let { AgentRepository.mergeAndSortThreadMessages(it, emptyList()) }
        val latestAssistantStructured = initialMessages.lastOrNull { it.role == "assistant" }?.effectiveStructuredResponse
            ?: cachedThread?.structuredResponse

        val resolvedOpenId = canonicalThreadId ?: cachedThread?.conversationId ?: conversationId
        val prev = _state.value
        val activeThreads = repository.loadAllThreadsFromRoom()
        val pinnedThreads = repository.loadPinnedThreadsFromRoom()
        _state.value = AgentCoordinatorState(
            activeRunId = cachedThread?.runId,
            activeClientMessageId = null,
            conversationId = resolvedOpenId,
            interactionId = cachedThread?.interactionId,
            activeThreadTitle = cachedThread?.title?.takeIf { it.isNotBlank() },
            activeThreadHasServerTitle = cachedThread?.hasServerTitle == true,
            isIncognito = false,
            currentAccountUserId = repository.currentAccountUserId(),
            status = if (initialMessages.isNotEmpty()) AgentRunStatus.COMPLETED else AgentRunStatus.IDLE,
            events = cachedThread?.events.orEmpty(),
            messages = initialMessages,
            structuredResponse = latestAssistantStructured,
            elapsedSeconds = cachedThread?.elapsedSeconds,
            conversationHistory = activeThreads,
            pinnedConversationHistory = pinnedThreads,
            archivedConversationHistory = prev.archivedConversationHistory,
            hasMoreArchivedThreads = prev.hasMoreArchivedThreads,
            nextArchivedThreadsCursor = prev.nextArchivedThreadsCursor,
            archivedThreadsCount = prev.archivedThreadsCount,
            projects = prev.projects,
            projectThreadsByProjectId = prev.projectThreadsByProjectId,
            hasMoreProjectThreadsByProjectId = prev.hasMoreProjectThreadsByProjectId,
            nextProjectThreadsCursorByProjectId = prev.nextProjectThreadsCursorByProjectId,
            pinCount = pinnedThreads.size,
            pinLimit = prev.pinLimit,
            hasMoreAccountThreads = prev.hasMoreAccountThreads,
            nextAccountThreadsCursor = prev.nextAccountThreadsCursor,
            hasMoreHistory = cachedSnapshot?.hasMore ?: false,
            nextHistoryCursor = cachedSnapshot?.nextCursor,
            isSyncingHistory = canonicalThreadId != null
        )

        attachRoomObserverForThread(resolvedOpenId)
        restoreComposerDraft(resolvedOpenId)

        if (canonicalThreadId == null) {
            return
        }

        // Initial open MUST pass explicit `afterSeq = 0`; incremental sync passes highest confirmed `seq`.
        // If the newest message is the person's own and nothing answers it locally (app closed or killed mid-answer),
        // do not trust the incremental cursor: refetch the whole thread so the finished reply is restored.
        val lastLocalIsUnanswered = initialMessages.lastOrNull()?.role.equals("user", ignoreCase = true)
        val initialAfterSeq = if (lastLocalIsUnanswered) 0L
        else repository.getMaxConfirmedSeqFromRoom(canonicalThreadId).coerceAtLeast(0L)
        val syncRes = repository.withThreadSyncLock(canonicalThreadId) {
            var currentAfterSeq = initialAfterSeq
            var pageCount = 0
            val maxForwardPages = 10
            var firstResult: AgentApiResult<com.example.agent.model.AgentThreadStatusResponse>? = null
            val accumulatedMessages = mutableListOf<AgentMessage>()
            val accumulatedActiveRuns = LinkedHashMap<String, AgentRun>()
            var resolvedThreadMeta: com.example.agent.model.AgentThreadMetadata? = null
            var lastPayload: com.example.agent.model.AgentThreadStatusResponse? = null

            while (pageCount < maxForwardPages) {
                pageCount++
                val pageRes = repository.fetchThreadHistoryStatus(
                    threadId = canonicalThreadId,
                    limit = pageLimit,
                    afterSeq = currentAfterSeq
                )
                if (firstResult == null) {
                    firstResult = pageRes
                }
                if (pageRes !is AgentApiResult.Success) {
                    if (lastPayload != null) {
                        break
                    } else {
                        return@withThreadSyncLock pageRes
                    }
                }
                val norm = pageRes.data.normalized()
                if (norm.thread != null) {
                    resolvedThreadMeta = norm.thread
                }
                accumulatedMessages.addAll(norm.messages)
                norm.activeRuns.forEach { r ->
                    if (r.runId.isNotBlank()) accumulatedActiveRuns[r.runId] = r
                }
                lastPayload = norm
                val nextSeq = norm.nextAfterSeq
                if (norm.hasMore && nextSeq != null && nextSeq > currentAfterSeq && norm.messages.isNotEmpty()) {
                    currentAfterSeq = nextSeq
                } else {
                    break
                }
            }

            val finalPayload = lastPayload
            if (finalPayload != null) {
                AgentApiResult.Success(
                    finalPayload.copy(
                        thread = finalPayload.thread ?: resolvedThreadMeta,
                        messages = accumulatedMessages,
                        activeRuns = accumulatedActiveRuns.values.toList()
                    ),
                    (firstResult as? AgentApiResult.Success)?.wireDiagnostics
                        ?: com.example.agent.network.AgentWireDiagnostics(httpCode = 200)
                )
            } else {
                firstResult!!
            }
        }

        // Isolate late responses if user switched to another thread or started a new conversation
        if (activeThreadSessionToken.get() != myThreadToken || _state.value.conversationId != canonicalThreadId) {
            incrementIgnoredStaleResponses("thread_switched_during_history_sync")
            return
        }

        when (syncRes) {
            is AgentApiResult.Success -> {
                val payload = syncRes.data.normalized()
                val reconciledMessages = AgentRepository.mergeAndSortThreadMessages(
                    localMessages = _state.value.messages,
                    serverMessages = payload.messages
                )
                val latestStructured = reconciledMessages
                    .lastOrNull { it.role == "assistant" }
                    ?.effectiveStructuredResponse
                    ?: _state.value.structuredResponse

                val resolvedInteractionId = payload.thread?.lastInteractionId
                    ?.takeIf { it.isNotBlank() }
                    ?: _state.value.interactionId

                val firstUserContent = reconciledMessages.firstOrNull { it.role == "user" }?.content
                val serverTitle = payload.thread?.effectiveTitle
                val resolvedTitle = when {
                    !serverTitle.isNullOrBlank() -> serverTitle
                    cachedThread?.hasServerTitle == true && cachedThread.title.isNotBlank() -> cachedThread.title
                    !cachedThread?.title.isNullOrBlank() -> cachedThread!!.title
                    !firstUserContent.isNullOrBlank() -> firstUserContent.lines().firstOrNull()?.take(48) ?: "Conversation"
                    else -> "Conversation"
                }
                val resolvedHasServerTitle = !serverTitle.isNullOrBlank() || (cachedThread?.hasServerTitle == true)
                val resolvedSubtitle = payload.thread?.subtitle?.takeIf { it.isNotBlank() }
                    ?: latestStructured?.summaryText?.replace("**", "")?.lines()?.firstOrNull { it.isNotBlank() }?.take(64)
                    ?: reconciledMessages.lastOrNull { it.role == "assistant" }?.content?.take(64)
                    ?: "${reconciledMessages.size} messages"

                val resolvedUpdatedAt = maxOf(
                    AgentRepository.parseTimestampMillis(payload.thread?.updatedAt ?: 0L, payload.thread?.updatedAtIso),
                    reconciledMessages.lastOrNull()?.createdAt ?: 0L,
                    cachedThread?.updatedAt ?: 0L
                ).takeIf { it > 0L } ?: System.currentTimeMillis()

                val persistedThread = AgentConversationThread(
                    conversationId = canonicalThreadId,
                    interactionId = resolvedInteractionId,
                    runId = payload.activeRuns.firstOrNull()?.runId ?: _state.value.activeRunId,
                    title = resolvedTitle,
                    subtitle = resolvedSubtitle,
                    updatedAt = resolvedUpdatedAt,
                    createdAt = cachedThread?.createdAt ?: resolvedUpdatedAt,
                    hasServerTitle = resolvedHasServerTitle,
                    isIncognito = false,
                    messages = reconciledMessages,
                    events = _state.value.events,
                    structuredResponse = latestStructured,
                    elapsedSeconds = _state.value.elapsedSeconds
                )
                repository.saveThreadToRoom(
                    thread = persistedThread,
                    hasMore = payload.hasMore,
                    nextCursor = payload.nextCursor,
                    lastSyncedAt = System.currentTimeMillis()
                )
                val refreshedHistory = repository.loadAllThreadsFromRoom()

                if (activeThreadSessionToken.get() != myThreadToken) {
                    incrementIgnoredStaleResponses("thread_switched_after_room_save")
                    return
                }

                _state.value = _state.value.copy(
                    conversationId = canonicalThreadId,
                    interactionId = resolvedInteractionId,
                    activeThreadTitle = resolvedTitle,
                    activeThreadHasServerTitle = resolvedHasServerTitle,
                    messages = reconciledMessages,
                    structuredResponse = latestStructured,
                    hasMoreHistory = payload.hasMore,
                    nextHistoryCursor = payload.nextCursor,
                    isSyncingHistory = false,
                    isOfflineError = false,
                    status = if (reconciledMessages.isNotEmpty() && _state.value.status == AgentRunStatus.IDLE) {
                        AgentRunStatus.COMPLETED
                    } else {
                        _state.value.status
                    },
                    conversationHistory = refreshedHistory
                )

                // Combine server activeRuns and locally persisted active runs for this thread
                val serverActiveRunIds = payload.activeRuns
                    .filter { it.runId.isNotBlank() && !it.parsedStatus.isTerminal }
                    .map { it.runId }
                    .toSet()
                val persistedActiveRuns = repository.loadActiveRunsForThreadFromRoom(canonicalThreadId)
                    .filter { it.runId.isNotBlank() && it.runId !in serverActiveRunIds }
                    .map { entity ->
                        AgentRun(
                            runId = entity.runId,
                            threadId = entity.threadId ?: canonicalThreadId,
                            conversationId = entity.threadId ?: canonicalThreadId,
                            interactionId = entity.interactionId,
                            status = entity.status
                        )
                    }

                val resumableRuns = payload.activeRuns
                    .filter { r -> r.runId.isNotBlank() && !r.parsedStatus.isTerminal } + persistedActiveRuns
                for (activeRun in resumableRuns) {
                    if (activeThreadSessionToken.get() != myThreadToken || _state.value.conversationId != canonicalThreadId) {
                        incrementIgnoredStaleResponses("thread_switched_before_active_run_resume")
                        return
                    }
                    resumeActiveRunFromThreadSync(
                        activeRun = activeRun,
                        expectedThreadToken = myThreadToken,
                        expectedThreadId = canonicalThreadId
                    )
                }
            }
            is AgentApiResult.NetworkError -> {
                // Offline: preserve cached messages and any pending unsent local messages intact
                _state.value = _state.value.copy(
                    isSyncingHistory = false,
                    isOfflineError = true
                )
            }
            is AgentApiResult.UnauthorizedSessionExpired -> {
                _state.value = _state.value.copy(
                    isSyncingHistory = false,
                    isSessionExpired = true,
                    errorCode = syncRes.errorCode,
                    errorMessage = syncRes.message
                )
            }
            is AgentApiResult.HttpError -> {
                // Keep local Room cache visible on server error
                _state.value = _state.value.copy(
                    isSyncingHistory = false
                )
            }
        }
    }

    /**
     * Phase B: Loads an older page of messages when the user scrolls toward the top of a conversation,
     * using `beforeCreatedAt` + `beforeId` from `nextCursor`, deduplicating by server ID without
     * reordering or duplicating existing messages.
     */
    suspend fun loadOlderMessages(pageLimit: Int = 50): Boolean {
        val current = _state.value
        val canonicalThreadId = AgentRepository.sanitizeServerConversationId(current.conversationId) ?: return false
        if (current.isLoadingOlderMessages || !current.hasMoreHistory) return false

        val myThreadToken = activeThreadSessionToken.get()
        val earliestConfirmed = current.messages.firstOrNull { !it.isPendingLocal }
        val cursorBeforeCreatedAt = current.nextHistoryCursor?.beforeCreatedAt?.takeIf { it.isNotBlank() }
            ?: earliestConfirmed?.createdAtIso?.takeIf { it.isNotBlank() }
            ?: earliestConfirmed?.let { Instant.ofEpochMilli(it.createdAt).toString() }
        val cursorBeforeId = current.nextHistoryCursor?.beforeId?.takeIf { it.isNotBlank() }
            ?: earliestConfirmed?.serverMessageId?.takeIf { it.isNotBlank() }
            ?: earliestConfirmed?.id

        if (cursorBeforeCreatedAt.isNullOrBlank() && cursorBeforeId.isNullOrBlank()) return false

        _state.value = _state.value.copy(isLoadingOlderMessages = true)
        val olderRes = repository.fetchThreadHistoryStatus(
            threadId = canonicalThreadId,
            limit = pageLimit,
            beforeCreatedAt = cursorBeforeCreatedAt,
            beforeId = cursorBeforeId
        )

        if (activeThreadSessionToken.get() != myThreadToken || _state.value.conversationId != canonicalThreadId) {
            incrementIgnoredStaleResponses("thread_switched_during_older_page_load")
            return false
        }

        return when (olderRes) {
            is AgentApiResult.Success -> {
                val payload = olderRes.data.normalized()
                val merged = AgentRepository.mergeAndSortThreadMessages(
                    localMessages = _state.value.messages,
                    serverMessages = payload.messages
                )
                val existingThread = repository.loadThreadFromRoom(canonicalThreadId)?.thread
                val updatedThread = AgentConversationThread(
                    conversationId = canonicalThreadId,
                    interactionId = _state.value.interactionId,
                    runId = _state.value.activeRunId,
                    title = existingThread?.title ?: "Financial analysis",
                    subtitle = existingThread?.subtitle ?: "${merged.size} messages",
                    updatedAt = existingThread?.updatedAt ?: System.currentTimeMillis(),
                    messages = merged,
                    events = _state.value.events,
                    structuredResponse = _state.value.structuredResponse,
                    elapsedSeconds = _state.value.elapsedSeconds
                )
                repository.saveThreadToRoom(
                    thread = updatedThread,
                    hasMore = payload.hasMore,
                    nextCursor = payload.nextCursor,
                    lastSyncedAt = System.currentTimeMillis()
                )
                if (activeThreadSessionToken.get() != myThreadToken) {
                    incrementIgnoredStaleResponses("thread_switched_after_older_page_save")
                    return false
                }
                _state.value = _state.value.copy(
                    messages = merged,
                    hasMoreHistory = payload.hasMore,
                    nextHistoryCursor = payload.nextCursor,
                    isLoadingOlderMessages = false
                )
                true
            }
            else -> {
                _state.value = _state.value.copy(isLoadingOlderMessages = false)
                false
            }
        }
    }

    /**
     * Re-syncs the currently open conversation when network connectivity returns or app resumes,
     * deduplicated via repository thread lock, preserving local drafts and unsent pending messages.
     */
    suspend fun syncActiveThreadIfConnected() {
        val current = _state.value
        val canonicalThreadId = AgentRepository.sanitizeServerConversationId(current.conversationId) ?: return
        if (current.isIncognito || submissionInFlight.get() || current.isSyncingHistory) return
        val myThreadToken = activeThreadSessionToken.get()
        _state.value = _state.value.copy(isSyncingHistory = true)

        val unansweredTail = current.messages.lastOrNull()?.role.equals("user", ignoreCase = true)
        val maxConfirmedSeq = if (unansweredTail) 0L else repository.getMaxConfirmedSeqFromRoom(canonicalThreadId).coerceAtLeast(0L)
        val syncRes = repository.withThreadSyncLock(canonicalThreadId) {
            repository.fetchThreadHistoryStatus(
                threadId = canonicalThreadId,
                limit = 100,
                afterSeq = maxConfirmedSeq
            )
        }
        if (activeThreadSessionToken.get() != myThreadToken || _state.value.conversationId != canonicalThreadId) {
            incrementIgnoredStaleResponses("thread_switched_during_reconnect_sync")
            return
        }
        when (syncRes) {
            is AgentApiResult.Success -> {
                val payload = syncRes.data.normalized()
                val reconciled = AgentRepository.mergeAndSortThreadMessages(
                    localMessages = _state.value.messages,
                    serverMessages = payload.messages
                )
                val latestStructured = reconciled.lastOrNull { it.role == "assistant" }?.effectiveStructuredResponse
                    ?: _state.value.structuredResponse
                val existingThread = repository.loadThreadFromRoom(canonicalThreadId)?.thread
                val serverTitle = payload.thread?.effectiveTitle
                val resolvedTitle = serverTitle
                    ?: existingThread?.title?.takeIf { it.isNotBlank() }
                    ?: _state.value.activeThreadTitle
                    ?: "Conversation"
                val resolvedHasServerTitle = !serverTitle.isNullOrBlank() ||
                    (existingThread?.hasServerTitle == true) ||
                    _state.value.activeThreadHasServerTitle
                val threadObj = AgentConversationThread(
                    conversationId = canonicalThreadId,
                    interactionId = payload.thread?.lastInteractionId ?: _state.value.interactionId,
                    runId = payload.activeRuns.firstOrNull()?.runId ?: _state.value.activeRunId,
                    title = resolvedTitle,
                    subtitle = payload.thread?.subtitle ?: existingThread?.subtitle ?: "${reconciled.size} messages",
                    updatedAt = maxOf(
                        AgentRepository.parseTimestampMillis(payload.thread?.updatedAt ?: 0L, payload.thread?.updatedAtIso),
                        reconciled.lastOrNull()?.createdAt ?: 0L,
                        existingThread?.updatedAt ?: 0L
                    ).takeIf { it > 0L } ?: System.currentTimeMillis(),
                    createdAt = existingThread?.createdAt ?: System.currentTimeMillis(),
                    hasServerTitle = resolvedHasServerTitle,
                    isIncognito = false,
                    messages = reconciled,
                    events = _state.value.events,
                    structuredResponse = latestStructured,
                    elapsedSeconds = _state.value.elapsedSeconds
                )
                repository.saveThreadToRoom(
                    thread = threadObj,
                    hasMore = payload.hasMore,
                    nextCursor = payload.nextCursor,
                    lastSyncedAt = System.currentTimeMillis()
                )
                _state.value = _state.value.copy(
                    activeThreadTitle = resolvedTitle,
                    activeThreadHasServerTitle = resolvedHasServerTitle,
                    messages = reconciled,
                    structuredResponse = latestStructured,
                    hasMoreHistory = payload.hasMore,
                    nextHistoryCursor = payload.nextCursor,
                    isSyncingHistory = false,
                    isOfflineError = false,
                    conversationHistory = repository.loadAllThreadsFromRoom()
                )
                val serverActiveRunIds = payload.activeRuns
                    .filter { it.runId.isNotBlank() && !it.parsedStatus.isTerminal }
                    .map { it.runId }
                    .toSet()
                val persistedActiveRuns = repository.loadActiveRunsForThreadFromRoom(canonicalThreadId)
                    .filter { it.runId.isNotBlank() && it.runId !in serverActiveRunIds }
                    .map { entity ->
                        AgentRun(
                            runId = entity.runId,
                            threadId = entity.threadId ?: canonicalThreadId,
                            conversationId = entity.threadId ?: canonicalThreadId,
                            interactionId = entity.interactionId,
                            status = entity.status
                        )
                    }
                val resumableRuns = payload.activeRuns
                    .filter { it.runId.isNotBlank() && !it.parsedStatus.isTerminal } + persistedActiveRuns
                for (activeRun in resumableRuns) {
                    if (activeThreadSessionToken.get() != myThreadToken || _state.value.conversationId != canonicalThreadId) {
                        return
                    }
                    resumeActiveRunFromThreadSync(activeRun, myThreadToken, canonicalThreadId)
                }
            }
            else -> {
                _state.value = _state.value.copy(isSyncingHistory = false)
            }
        }
    }

    private suspend fun resumeActiveRunFromThreadSync(
        activeRun: AgentRun,
        expectedThreadToken: Long,
        expectedThreadId: String
    ) {
        val targetRunId = activeRun.runId.takeIf { it.isNotBlank() } ?: return
        val lastUserMsg = _state.value.messages.lastOrNull { it.role == "user" }
        val resumeSubmission = AgentSubmissionContext(
            submissionToken = UUID.randomUUID().toString(),
            threadSessionToken = expectedThreadToken,
            localUserMessageId = lastUserMsg?.id.orEmpty(),
            clientMessageId = lastUserMsg?.clientMessageId?.takeIf { it.isNotBlank() }
                ?: UUID.randomUUID().toString(),
            prompt = lastUserMsg?.content.orEmpty(),
            rawPrompt = lastUserMsg?.content.orEmpty(),
            attachments = emptyList(),
            defaultCurrency = lastCurrency,
            selectedTaxCountry = lastTaxCountry,
            currentRoute = lastRoute,
            isIncognito = false,
            initialRequestThreadId = expectedThreadId,
            threadId = expectedThreadId,
            runId = targetRunId,
            interactionId = activeRun.effectiveInteractionId ?: _state.value.interactionId,
            pairedServerUserMessageId = lastUserMsg?.serverMessageId ?: lastUserMsg?.id,
            startAcceptedByServer = true,
            isRetry = true
        )
        activeSubmission = resumeSubmission
        retryableSubmission = resumeSubmission

        // Apply initial running/tool-pending/approval-pending state immediately
        applyServerRunState(activeRun, submission = resumeSubmission)

        if (activeRun.parsedStatus == AgentRunStatus.AWAITING_APPROVAL || activeRun.pendingApprovals.isNotEmpty()) {
            return
        }

        val curDiag = _state.value.diagnostics
        _state.value = _state.value.copy(
            diagnostics = curDiag.copy(
                statusPollsSent = curDiag.statusPollsSent + 1,
                lastPolledRunId = targetRunId
            )
        )
        val pollRes = repository.pollRunStatus(targetRunId)
        if (activeThreadSessionToken.get() != expectedThreadToken ||
            _state.value.conversationId != expectedThreadId ||
            !isSubmissionCurrent(resumeSubmission)
        ) {
            incrementIgnoredStaleResponses("thread_switched_during_active_run_poll")
            return
        }
        recordWireDiagnostics("resume_active_run_status", pollRes)
        handleRunApiResult(pollRes, round = 0, submission = resumeSubmission)
    }

    /**
     * Explicit suspend flush of the current non-incognito thread (and its messages/artifactIds) to Room.
     * Never fabricates a random timestamp-based `local_draft_<timestamp>` ID; uses the canonical server
     * `conversationId` or the active submission's `localDraftThreadId`.
     */
    suspend fun persistCurrentThreadToRoom() {
        val current = _state.value
        if (current.isIncognito || current.messages.isEmpty()) return
        val convId = current.conversationId?.takeIf { it.isNotBlank() }
            ?: activeSubmission?.localDraftThreadId?.takeIf { it.isNotBlank() }
            ?: retryableSubmission?.localDraftThreadId?.takeIf { it.isNotBlank() }
            ?: return
        val firstUserPrompt = current.messages.firstOrNull { it.role == "user" }?.content
            ?.takeIf { it.isNotBlank() }
            ?: current.lastPrompt
            ?: "Conversation"
        val title = current.activeThreadTitle?.takeIf { it.isNotBlank() }
            ?: firstUserPrompt.lines().firstOrNull()?.take(48)
            ?: "Conversation"
        val subtitle = current.structuredResponse?.summaryText
            ?.replace("**", "")
            ?.lines()
            ?.firstOrNull { it.isNotBlank() }
            ?.take(64)
            ?: current.messages.lastOrNull { it.role == "assistant" }?.content?.take(64)
            ?: "${current.messages.size} messages"

        val thread = AgentConversationThread(
            conversationId = convId,
            interactionId = current.interactionId,
            runId = current.activeRunId,
            title = title,
            subtitle = subtitle,
            updatedAt = System.currentTimeMillis(),
            hasServerTitle = current.activeThreadHasServerTitle,
            isIncognito = false,
            messages = current.messages,
            events = current.events,
            structuredResponse = current.structuredResponse,
            elapsedSeconds = current.elapsedSeconds
        )
        repository.saveThreadToRoom(
            thread = thread,
            hasMore = current.hasMoreHistory,
            nextCursor = current.nextHistoryCursor
        )
        _state.value = _state.value.copy(
            conversationHistory = repository.loadAllThreadsFromRoom()
        )
    }

    /**
     * Approves or rejects a pending destructive/sensitive tool action.
     */
    suspend fun resolveApproval(
        approvalId: String,
        approved: Boolean,
        userNote: String? = null
    ) {
        val currentState = _state.value
        val approval = currentState.pendingApprovals.firstOrNull { it.approvalId == approvalId }
            ?: return
        val runId = approval.runId
        val submission = activeSubmission?.takeIf { it.runId == runId || it.runId == null }?.also {
            if (it.runId == null && runId.isNotBlank()) {
                it.runId = runId
            }
        } ?: AgentSubmissionContext(
            submissionToken = UUID.randomUUID().toString(),
            threadSessionToken = activeThreadSessionToken.get(),
            localUserMessageId = currentState.messages.lastOrNull { it.role == "user" }?.id ?: "msg_user_approval",
            clientMessageId = currentState.activeClientMessageId
                ?: currentState.messages.lastOrNull { it.role == "user" }?.clientMessageId
                ?: UUID.randomUUID().toString(),
            prompt = currentState.lastPrompt.orEmpty(),
            rawPrompt = currentState.lastPrompt.orEmpty(),
            attachments = lastAttachments,
            defaultCurrency = lastCurrency,
            selectedTaxCountry = lastTaxCountry,
            currentRoute = lastRoute,
            isIncognito = currentState.isIncognito,
            threadId = currentState.conversationId,
            runId = runId.takeIf { it.isNotBlank() },
            interactionId = currentState.interactionId
        ).also {
            activeSubmission = it
        }

        _state.value = currentState.copy(submittingApprovalId = approvalId)

        val remainingApprovals = currentState.pendingApprovals.filterNot { it.approvalId == approvalId }

        val toolResult: AgentToolResult = if (approved) {
            appendLocalEvent(
                runId = runId,
                type = AgentEventType.TOOL_STARTED,
                title = AgentActivityFormatter.describeToolInvocation(approval.toolRequest, isCompleted = false),
                toolId = approval.toolRequest.toolId,
                toolRequestId = approval.toolRequest.requestId
            )
            val executed = toolExecutor.execute(approval.toolRequest, isApprovedByUser = true)
            appendLocalEvent(
                runId = runId,
                type = if (executed.isSuccess) AgentEventType.TOOL_COMPLETED else AgentEventType.FAILED,
                title = if (executed.isSuccess) {
                    AgentActivityFormatter.describeToolInvocation(approval.toolRequest, isCompleted = true)
                } else {
                    "Action could not be completed"
                },
                message = executed.errorMessage,
                toolId = approval.toolRequest.toolId,
                toolRequestId = approval.toolRequest.requestId,
                errorCode = executed.errorCode
            )
            executed
        } else {
            AgentToolResult(
                requestId = approval.toolRequest.requestId,
                toolCallId = approval.toolRequest.effectiveToolCallId,
                toolId = approval.toolRequest.toolId,
                status = AgentToolResult.STATUS_ERROR,
                errorCode = "USER_REJECTED_APPROVAL",
                errorMessage = userNote ?: "User declined approval for ${approval.toolRequest.toolId}"
            )
        }

        try {
            val approveApiResult = repository.submitApproval(
                runId = runId,
                approvalId = approvalId,
                approved = approved,
                toolResult = toolResult,
                userNote = userNote
            )
            if (!isSubmissionCurrent(submission)) {
                incrementIgnoredStaleResponses("superseded_during_approval")
                return
            }
            recordWireDiagnostics("approve", approveApiResult)

            _state.value = _state.value.copy(
                pendingApprovals = remainingApprovals,
                submittingApprovalId = null,
                status = if (remainingApprovals.isEmpty()) AgentRunStatus.AWAITING_CONTINUATION else AgentRunStatus.AWAITING_APPROVAL
            )

            handleRunApiResult(approveApiResult, round = 1, submission = submission)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (isSubmissionCurrent(submission)) {
                _state.value = _state.value.copy(submittingApprovalId = null)
                transitionToUnexpectedError(
                    errorCode = "APPROVAL_FAILED",
                    errorMessage = e.message ?: "Could not submit approval decision.",
                    submission = submission
                )
            }
        }
    }

    /**
     * Cancels the currently active run immediately (even before a backend runId is returned),
     * halting shimmer and notifying the backend when a runId exists.
     */
    suspend fun cancelActiveRun(reason: String = "User cancelled run") {
        val cancelledSubmission = activeSubmission
        supersedeActiveSubmission()
        cancelledSubmission?.isTerminal = true
        submissionInFlight.set(false)
        val runId = cancelledSubmission?.runId ?: _state.value.activeRunId

        _state.value = _state.value.copy(
            status = AgentRunStatus.CANCELLED,
            activeClientMessageId = null,
            pendingApprovals = emptyList(),
            submittingApprovalId = null,
            elapsedSeconds = null,
            structuredResponse = null,
            streamingAssistantText = ""
        )

        if (!runId.isNullOrBlank() && runId != "pending") {
            repository.clearActiveRunFromRoom(runId)
            val cancelResult = repository.cancelAgentRun(runId, reason)
            // Only apply cancel confirmation if no newer submission has started in the meantime
            if (cancelResult is AgentApiResult.Success &&
                activeSubmission?.submissionToken == cancelledSubmission?.submissionToken
            ) {
                applyServerRunState(cancelResult.data, submission = cancelledSubmission, forceCancelled = true)
            }
        }
    }

    /**
     * Phase 6: Recovers an in-progress or awaiting-approval run after process recreation,
     * app backgrounding, force-stop, or configuration change using Room `agent_active_runs`
     * and `GET /api/v1/agent/status?runId=...` WITHOUT creating a duplicate `/start`.
     */
    suspend fun recoverPendingOperation(runIdOverride: String? = null) {
        val persistedActiveRuns = repository.loadActiveRunsFromRoom()
        val activeConvId = AgentRepository.sanitizeServerConversationId(_state.value.conversationId)
        val matchingRoomRun = when {
            !runIdOverride.isNullOrBlank() -> persistedActiveRuns.firstOrNull { it.runId == runIdOverride }
            activeConvId != null -> persistedActiveRuns.firstOrNull { it.threadId == activeConvId }
            else -> persistedActiveRuns.firstOrNull()
        }
        val snapshot = repository.restoreRunSnapshot()
        // When Room is configured, `agent_active_runs` is the authoritative tracker for non-terminal runs.
        // Only fall back to SharedPreferences `KEY_LAST_RUN_JSON` snapshot if Room is unavailable or if
        // the snapshot matches the currently open thread and is not already completed in `_state`.
        val snapshotCandidateRunId = snapshot?.runId?.takeIf { snapRunId ->
            !snapshot.parsedStatus.isTerminal && (
                !repository.hasRoomDatabase() ||
                    matchingRoomRun?.runId == snapRunId ||
                    (activeConvId != null &&
                        AgentRepository.sanitizeServerConversationId(snapshot.effectiveConversationId) == activeConvId &&
                        _state.value.status != AgentRunStatus.COMPLETED)
                )
        }
        val targetRunId = runIdOverride
            ?: matchingRoomRun?.runId
            ?: snapshotCandidateRunId
            ?: _state.value.activeRunId?.takeIf { !_state.value.status.isTerminal && _state.value.status != AgentRunStatus.IDLE }
            ?: return

        // Avoid launching a duplicate poll if this exact run is already actively polling
        if (submissionInFlight.get() && activeSubmission?.runId == targetRunId && !_state.value.status.isTerminal) {
            return
        }

        val recoveredThreadId = matchingRoomRun?.threadId
            ?: snapshot?.effectiveConversationId?.takeIf { snapshot.runId == targetRunId }
            ?: activeConvId

        // Never allow recovery of an older thread's run to hijack a different currently open thread
        if (runIdOverride == null && activeConvId != null && recoveredThreadId != null && recoveredThreadId != activeConvId) {
            incrementIgnoredStaleResponses("recover_thread_mismatch active=$activeConvId recovered=$recoveredThreadId")
            return
        }

        supersedeActiveSubmission()
        submissionInFlight.set(true)

        // Hydrate cached thread messages from Room so user message & thread context stay visible after force-stop
        if (recoveredThreadId != null && _state.value.messages.isEmpty()) {
            repository.loadThreadFromRoom(recoveredThreadId)?.let { cached ->
                _state.value = _state.value.copy(
                    conversationId = recoveredThreadId,
                    activeThreadTitle = cached.thread.title.takeIf { it.isNotBlank() },
                    activeThreadHasServerTitle = cached.thread.hasServerTitle,
                    messages = AgentRepository.mergeAndSortThreadMessages(cached.thread.messages, emptyList()),
                    hasMoreHistory = cached.hasMore,
                    nextHistoryCursor = cached.nextCursor,
                    conversationHistory = repository.loadAllThreadsFromRoom()
                )
            }
        }

        if (snapshot != null && snapshot.runId == targetRunId &&
            (runIdOverride == null || _state.value.messages.isEmpty())
        ) {
            applyServerRunState(snapshot, submission = null)
        }

        val lastUserMsg = _state.value.messages.lastOrNull { it.role == "user" }
            ?: snapshot?.messages?.lastOrNull { it.role == "user" }
        val recoveredPrompt = lastUserMsg?.content?.takeIf { it.isNotBlank() }
            ?: matchingRoomRun?.prompt?.takeIf { it.isNotBlank() }
            ?: _state.value.lastPrompt.orEmpty()

        val recoverySubmission = AgentSubmissionContext(
            submissionToken = UUID.randomUUID().toString(),
            threadSessionToken = activeThreadSessionToken.get(),
            localUserMessageId = lastUserMsg?.id.orEmpty(),
            clientMessageId = matchingRoomRun?.clientMessageId?.takeIf { it.isNotBlank() }
                ?: lastUserMsg?.clientMessageId?.takeIf { it.isNotBlank() }
                ?: UUID.randomUUID().toString(),
            prompt = recoveredPrompt,
            rawPrompt = recoveredPrompt,
            attachments = lastAttachments,
            defaultCurrency = lastCurrency,
            selectedTaxCountry = lastTaxCountry,
            currentRoute = lastRoute,
            isIncognito = false,
            initialRequestThreadId = recoveredThreadId,
            threadId = recoveredThreadId,
            runId = targetRunId,
            interactionId = matchingRoomRun?.interactionId
                ?: snapshot?.effectiveInteractionId
                ?: _state.value.interactionId,
            pairedServerUserMessageId = lastUserMsg?.serverMessageId ?: lastUserMsg?.id,
            startAcceptedByServer = true,
            isRetry = true
        )
        activeSubmission = recoverySubmission
        retryableSubmission = recoverySubmission

        if (_state.value.status == AgentRunStatus.IDLE) {
            _state.value = _state.value.copy(
                activeRunId = targetRunId,
                conversationId = recoveredThreadId ?: _state.value.conversationId,
                status = AgentRunStatus.fromWireName(matchingRoomRun?.status ?: "in_progress")
            )
        }

        try {
            val curDiag = _state.value.diagnostics
            _state.value = _state.value.copy(
                diagnostics = curDiag.copy(
                    statusPollsSent = curDiag.statusPollsSent + 1,
                    lastPolledRunId = targetRunId
                )
            )
            val statusResult = repository.pollRunStatus(targetRunId)
            if (!isSubmissionCurrent(recoverySubmission)) {
                incrementIgnoredStaleResponses("superseded_during_recovery")
                return
            }
            recordWireDiagnostics("recover_status", statusResult)
            if (statusResult is AgentApiResult.NetworkError) {
                // Keep recovered active run alive and continue resilient status polling with backoff
                val seedRun = AgentRun(
                    runId = targetRunId,
                    threadId = recoveredThreadId,
                    conversationId = recoveredThreadId,
                    interactionId = recoverySubmission.interactionId,
                    status = matchingRoomRun?.status ?: "in_progress"
                )
                handleRunApiResult(AgentApiResult.Success(seedRun), round = 0, submission = recoverySubmission)
            } else {
                handleRunApiResult(statusResult, round = 0, submission = recoverySubmission)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (isSubmissionCurrent(recoverySubmission)) {
                transitionToUnexpectedError(
                    errorCode = "RECOVERY_ERROR",
                    errorMessage = e.message ?: "Unable to recover pending operation.",
                    submission = recoverySubmission
                )
            }
        } finally {
            if (activeSubmission?.submissionToken == recoverySubmission.submissionToken) {
                submissionInFlight.set(false)
            }
        }
    }

    /**
     * Restores only the local persisted snapshot without making a network request (used on cold start).
     * Never overwrites a different already-open conversation thread.
     */
    fun restoreLocalSnapshotIfPresent(): Boolean {
        val snapshot = repository.restoreRunSnapshot() ?: return false
        val currentConvId = AgentRepository.sanitizeServerConversationId(_state.value.conversationId)
        val snapshotConvId = AgentRepository.sanitizeServerConversationId(snapshot.effectiveConversationId)
        if (currentConvId != null && snapshotConvId != null && currentConvId != snapshotConvId) {
            incrementIgnoredStaleResponses("snapshot_thread_mismatch current=$currentConvId snapshot=$snapshotConvId")
            return false
        }
        applyServerRunState(snapshot, submission = null)
        return true
    }

    /**
     * Returns true iff [run] and [submission] belong to the currently active, visible conversation thread.
     * Prevents delayed polls from Thread A from leaking into Thread B if the user switched threads or tapped New Chat.
     */
    private fun isRunOwnedByVisibleThread(
        run: AgentRun,
        submission: AgentSubmissionContext?
    ): Boolean {
        if (submission != null && !isSubmissionCurrent(submission)) {
            return false
        }
        val runThreadId = AgentRepository.sanitizeServerConversationId(
            run.effectiveConversationId ?: submission?.threadId
        )
        val visibleThreadId = AgentRepository.sanitizeServerConversationId(_state.value.conversationId)
        if (runThreadId != null && visibleThreadId != null && runThreadId != visibleThreadId) {
            return false
        }
        // If the user tapped New Chat (visibleThreadId == null && messages.isEmpty() && no active submission),
        // an older thread's background poll must not populate the empty new chat screen.
        if (submission == null && runThreadId != null && visibleThreadId == null && _state.value.messages.isEmpty()) {
            return false
        }
        return true
    }

    /**
     * Updates an inactive/background thread's Room cache when a delayed status poll completes after the user
     * switched to another conversation or started a new chat, without touching the visible conversation's state.
     */
    private suspend fun updateOwnedThreadCacheInBackground(
        rawRun: AgentRun,
        submission: AgentSubmissionContext?
    ) {
        val run = rawRun.normalized()
        if (submission?.isIncognito == true || run.effectiveIsIncognito) return
        val targetThreadId = AgentRepository.sanitizeServerConversationId(
            run.effectiveConversationId ?: submission?.threadId
        ) ?: return

        val pendingDraftId = submission?.localDraftThreadId
        if (pendingDraftId != null && pendingDraftId != targetThreadId) {
            repository.migratePendingLocalThreadToServerThread(pendingDraftId, targetThreadId)
            submission.localDraftThreadId = null
        }

        val cachedSnapshot = repository.loadThreadFromRoom(targetThreadId)
        val existingThread = cachedSnapshot?.thread
        val baseMessages = existingThread?.messages.orEmpty()
        val effectiveStatus = run.parsedStatus
        val resolvedStructured = if (effectiveStatus == AgentRunStatus.FAILED || effectiveStatus == AgentRunStatus.CANCELLED) {
            null
        } else {
            run.effectiveStructuredResponse ?: existingThread?.structuredResponse
        }
        val mergedMessages = mergeMessagesSafely(
            existingMessages = baseMessages,
            run = run,
            submission = submission,
            effectiveStatus = effectiveStatus,
            resolvedStructured = resolvedStructured,
            streamingDelta = "",
            computedElapsedSeconds = existingThread?.elapsedSeconds,
            completedSteps = emptyList()
        )
        if (mergedMessages.isEmpty()) return

        val firstUserPrompt = mergedMessages.firstOrNull { it.role == "user" }?.content
            ?.takeIf { it.isNotBlank() }
            ?: submission?.prompt
            ?: "Conversation"
        val incomingServerTitle = run.effectiveThreadTitle
        val resolvedTitle = when {
            !incomingServerTitle.isNullOrBlank() && existingThread?.hasServerTitle != true -> incomingServerTitle
            existingThread?.hasServerTitle == true && existingThread.title.isNotBlank() -> existingThread.title
            !incomingServerTitle.isNullOrBlank() -> incomingServerTitle
            !existingThread?.title.isNullOrBlank() -> existingThread!!.title
            else -> firstUserPrompt.lines().firstOrNull()?.take(48) ?: "Conversation"
        }
        val resolvedHasServerTitle = (existingThread?.hasServerTitle == true) || !incomingServerTitle.isNullOrBlank()
        val resolvedSubtitle = resolvedStructured?.summaryText
            ?.replace("**", "")
            ?.lines()
            ?.firstOrNull { it.isNotBlank() }
            ?.take(64)
            ?: mergedMessages.lastOrNull { it.role == "assistant" }?.content?.take(64)
            ?: existingThread?.subtitle
            ?: "${mergedMessages.size} messages"

        val updatedThread = AgentConversationThread(
            conversationId = targetThreadId,
            interactionId = run.effectiveInteractionId ?: submission?.interactionId ?: existingThread?.interactionId,
            runId = run.runId.takeIf { it.isNotBlank() } ?: submission?.runId ?: existingThread?.runId,
            title = resolvedTitle,
            subtitle = resolvedSubtitle,
            updatedAt = System.currentTimeMillis(),
            createdAt = existingThread?.createdAt ?: System.currentTimeMillis(),
            hasServerTitle = resolvedHasServerTitle,
            isIncognito = false,
            messages = mergedMessages,
            events = existingThread?.events.orEmpty(),
            structuredResponse = resolvedStructured,
            elapsedSeconds = existingThread?.elapsedSeconds
        )
        repository.saveThreadToRoom(
            thread = updatedThread,
            hasMore = cachedSnapshot?.hasMore,
            nextCursor = cachedSnapshot?.nextCursor
        )
        val runIdToSync = run.runId.takeIf { it.isNotBlank() } ?: submission?.runId
        if (!runIdToSync.isNullOrBlank()) {
            if (effectiveStatus.isTerminal) {
                repository.clearActiveRunFromRoom(runIdToSync)
            } else {
                repository.saveActiveRunToRoom(
                    runId = runIdToSync,
                    threadId = targetThreadId,
                    clientMessageId = submission?.clientMessageId,
                    interactionId = run.effectiveInteractionId ?: submission?.interactionId,
                    prompt = submission?.rawPrompt?.ifBlank { submission.prompt }.orEmpty(),
                    status = run.status
                )
            }
        }
        _state.value = _state.value.copy(
            conversationHistory = repository.loadAllThreadsFromRoom()
        )
    }

    /**
     * Executes a single local tool request directly (e.g. triggered from a checklist toggle in a structured response).
     * For `plan.toggle_checklist_item`, updates the in-memory structured response checklist state ONLY when
     * [AgentToolExecutor] confirms Room persistence (`result.isSuccess == true`).
     */
    suspend fun executeDirectActionTool(toolRequest: AgentToolRequest): AgentToolResult {
        val runId = _state.value.activeRunId ?: "local_action"
        val definition = AgentLocalToolRegistry.getTool(toolRequest.toolId)
        if (definition != null && (definition.requiresApproval || toolRequest.requiresApproval)) {
            val approval = toolExecutor.createApprovalRequest(runId, toolRequest)
            appendLocalEvent(
                runId = runId,
                type = AgentEventType.AWAITING_APPROVAL,
                title = "Approval required: ${definition.title}",
                message = approval.impactSummary,
                toolId = toolRequest.toolId,
                toolRequestId = toolRequest.requestId
            )
            _state.value = _state.value.copy(
                activeRunId = runId,
                status = AgentRunStatus.AWAITING_APPROVAL,
                pendingApprovals = (_state.value.pendingApprovals + approval).distinctBy { it.approvalId }
            )
            return AgentToolResult(
                requestId = toolRequest.requestId,
                toolCallId = toolRequest.effectiveToolCallId,
                toolId = toolRequest.toolId,
                status = AgentToolResult.STATUS_AWAITING_APPROVAL,
                errorCode = "USER_APPROVAL_REQUIRED",
                errorMessage = approval.impactSummary
            )
        }

        val result = toolExecutor.execute(toolRequest, isApprovedByUser = false)
        if (result.isSuccess && toolRequest.toolId == "plan.toggle_checklist_item") {
            val toggledId = (toolRequest.arguments["checklistItemId"] ?: toolRequest.arguments["id"])?.toString()
            val newChecked = (result.output["isChecked"] as? Boolean)
                ?: (toolRequest.arguments["isChecked"] as? Boolean)
                ?: (toolRequest.arguments["checked"] as? Boolean)
            if (toggledId != null && newChecked != null) {
                applyConfirmedChecklistToggle(toggledId, newChecked)
            }
        }
        return result
    }

    private fun applyConfirmedChecklistToggle(itemId: String, checked: Boolean) {
        fun updateStructured(sr: AgentStructuredResponse?): AgentStructuredResponse? {
            if (sr == null) return null
            val updatedBlocks = sr.blocks.map { block ->
                val cl = block.checklist
                val updatedChecklist = cl?.let {
                    val updatedItems = it.items.map { item ->
                        if (item.id == itemId) item.copy(checked = checked) else item
                    }
                    val completedCount = updatedItems.count { it.checked }
                    it.copy(
                        items = updatedItems,
                        completedCount = completedCount,
                        totalCount = updatedItems.size
                    )
                }
                val updatedLegacyRows = if (block.checklistItems.isNotEmpty()) {
                    block.checklistItems.map { row ->
                        if (row.id.toString() == itemId) row.copy(isChecked = checked) else row
                    }
                } else {
                    block.checklistItems
                }
                block.copy(
                    checklist = updatedChecklist,
                    checklistItems = updatedLegacyRows
                )
            }
            return sr.copy(blocks = updatedBlocks)
        }

        val current = _state.value
        val updatedMessages = current.messages.map { msg ->
            if (msg.structuredResponse != null) {
                msg.copy(structuredResponse = updateStructured(msg.structuredResponse))
            } else {
                msg
            }
        }
        _state.value = current.copy(
            messages = updatedMessages,
            structuredResponse = updateStructured(current.structuredResponse)
        )
        archiveCurrentThreadIfNonEmpty()
    }

    private suspend fun handleRunApiResult(
        apiResult: AgentApiResult<AgentRun>,
        round: Int,
        submission: AgentSubmissionContext
    ) {
        if (!isSubmissionCurrent(submission)) {
            if (apiResult is AgentApiResult.Success) {
                updateOwnedThreadCacheInBackground(apiResult.data, submission)
            }
            incrementIgnoredStaleResponses("superseded_in_handleRunApiResult")
            return
        }

        when (apiResult) {
            is AgentApiResult.Success -> {
                var currentRun = apiResult.data.normalized()

                // Validate runId correlation against the exact submission
                val incomingRunId = currentRun.runId.takeIf { it.isNotBlank() }
                val boundRunId = submission.runId
                if (boundRunId != null && incomingRunId != null && incomingRunId != boundRunId) {
                    incrementIgnoredStaleResponses("mismatched_runId expected=$boundRunId got=$incomingRunId")
                    return
                }

                // Prevent silently displaying a previous completed run's answer if a backend replays an old runId
                // for a brand-new submission or for a different prompt under the same clientMessageId
                if (boundRunId == null && incomingRunId != null) {
                    val existingRecord = completedRunsByRunId[incomingRunId]
                    val isDifferentPrompt = existingRecord != null &&
                        existingRecord.normalizedPrompt != submission.prompt.trim()
                    val isDifferentClientMessageId = existingRecord != null &&
                        existingRecord.clientMessageId != submission.clientMessageId
                    if (existingRecord != null && (isDifferentPrompt || isDifferentClientMessageId)) {
                        val conflictCode = if (existingRecord.clientMessageId == submission.clientMessageId) {
                            ERROR_CODE_IDEMPOTENCY_CONFLICT
                        } else {
                            ERROR_CODE_STALE_RUN_CORRELATION
                        }
                        transitionToUnexpectedError(
                            errorCode = conflictCode,
                            errorMessage = "Received a stale response from a previous request instead of the current message.",
                            submission = submission
                        )
                        return
                    }
                    submission.runId = incomingRunId
                }

                // Server returned HTTP 200 for /start or /status: mark this submission's clientMessageId as accepted
                submission.startAcceptedByServer = true
                if (!currentRun.userMessageId.isNullOrBlank()) {
                    submission.pairedServerUserMessageId = currentRun.userMessageId
                }

                val isStillOwnedBeforePromote = isRunOwnedByVisibleThread(currentRun, submission)

                currentRun.effectiveConversationId?.let { serverThreadId ->
                    val cleanServerThreadId = AgentRepository.sanitizeServerConversationId(serverThreadId)
                    if (cleanServerThreadId != null) {
                        submission.threadId = cleanServerThreadId
                        val pendingDraftId = submission.localDraftThreadId
                        if (!submission.isIncognito) {
                            repository.reconcileStartRunInRoom(
                                serverThreadId = cleanServerThreadId,
                                localDraftThreadId = pendingDraftId,
                                clientMessageId = submission.clientMessageId,
                                userMessageId = currentRun.userMessageId,
                                userSeq = currentRun.userSeq,
                                assistantMessageId = currentRun.effectiveAssistantMessageId,
                                assistantSeq = currentRun.assistantSeq,
                                assistantStatus = currentRun.assistantMessageStatus,
                                runId = currentRun.runId.takeIf { it.isNotBlank() },
                                structuredResponse = currentRun.effectiveStructuredResponse,
                                fallbackUserContent = submission.rawPrompt,
                                fallbackUserAttachments = submission.attachments,
                                titleHint = currentRun.effectiveThreadTitle ?: submission.prompt.lines().firstOrNull()?.take(48),
                                hasServerTitleHint = !currentRun.effectiveThreadTitle.isNullOrBlank(),
                                isIncognito = false
                            )
                            submission.localDraftThreadId = null
                            if (!currentRun.parsedStatus.isTerminal) {
                                repository.persistPendingSubmission(submission.toPersistedPendingSubmission())
                            }
                        }
                        if (isStillOwnedBeforePromote && isSubmissionCurrent(submission)) {
                            if (_state.value.conversationId.isNullOrBlank()) {
                                _state.value = _state.value.copy(conversationId = cleanServerThreadId)
                            }
                            attachRoomObserverForThread(cleanServerThreadId)
                        }
                    }
                }
                currentRun.effectiveInteractionId?.let { submission.interactionId = it }

                if (!isStillOwnedBeforePromote || !isRunOwnedByVisibleThread(currentRun, submission)) {
                    updateOwnedThreadCacheInBackground(currentRun, submission)
                    incrementIgnoredStaleResponses("run_belonged_to_inactive_thread")
                    return
                }

                applyServerRunState(currentRun, submission = submission)
                markTerminalSubmissionBookkeeping(currentRun, submission)
                syncActiveRunDurabilityInRoom(currentRun, submission)

                if (!isSubmissionCurrent(submission)) {
                    incrementIgnoredStaleResponses("superseded_after_apply")
                    return
                }

                if (currentRun.pendingToolRequests.isNotEmpty() && !currentRun.parsedStatus.isTerminal) {
                    if (round < maxToolContinuationRounds) {
                        processPendingToolRequests(currentRun, round, submission)
                    } else {
                        transitionToUnexpectedError(
                            errorCode = "MAX_TOOL_ROUNDS",
                            errorMessage = "DexCalc AI exceeded the maximum number of tool steps. Tap Retry to try again.",
                            submission = submission
                        )
                    }
                    return
                }

                // Phase 1: Progressive polling with NO end-to-end run lifetime timeout.
                // Transient /status timeouts or temporary network drops NEVER mark the active run failed;
                // they keep the run active locally, keep the user message visible, and retry with backoff.
                val expectedPollRunId = submission.runId ?: currentRun.runId.takeIf { it.isNotBlank() }
                var pollAttempt = 0
                var consecutivePollNetworkErrors = 0
                while (
                    !expectedPollRunId.isNullOrBlank() &&
                    !currentRun.parsedStatus.isTerminal &&
                    currentRun.parsedStatus != AgentRunStatus.AWAITING_APPROVAL &&
                    currentRun.pendingToolRequests.isEmpty() &&
                    pollAttempt < maxStatusPollAttempts
                ) {
                    if (!isSubmissionCurrent(submission)) {
                        incrementIgnoredStaleResponses("superseded_before_poll_delay")
                        return
                    }
                    val delayMs = if (consecutivePollNetworkErrors > 0) {
                        computeErrorBackoffDelayMs(consecutivePollNetworkErrors)
                    } else {
                        computeActivePollDelayMs(pollAttempt)
                    }
                    delay(delayMs)
                    if (!isSubmissionCurrent(submission)) {
                        incrementIgnoredStaleResponses("superseded_after_poll_delay")
                        return
                    }

                    pollAttempt++
                    val curDiag = _state.value.diagnostics
                    _state.value = _state.value.copy(
                        diagnostics = curDiag.copy(
                            statusPollsSent = curDiag.statusPollsSent + 1,
                            lastPolledRunId = expectedPollRunId
                        )
                    )
                    val polledResult = repository.pollRunStatus(expectedPollRunId)
                    if (!isSubmissionCurrent(submission)) {
                        if (polledResult is AgentApiResult.Success) {
                            updateOwnedThreadCacheInBackground(polledResult.data, submission)
                        }
                        incrementIgnoredStaleResponses("superseded_after_poll_response")
                        return
                    }
                    recordWireDiagnostics("poll_status", polledResult)

                    when (polledResult) {
                        is AgentApiResult.NetworkError -> {
                            consecutivePollNetworkErrors++
                            // Timeout NEVER marks an active run failed. Non-timeout network drops also stay
                            // active and retry with backoff unless a caller explicitly set a finite test cap.
                            val shouldPauseForFiniteCap = !polledResult.isTimeout &&
                                maxConsecutivePollNetworkFailures < Int.MAX_VALUE &&
                                consecutivePollNetworkErrors >= maxConsecutivePollNetworkFailures
                            if (shouldPauseForFiniteCap) {
                                handleRunApiResult(polledResult, round, submission)
                                return
                            }
                            _state.value = _state.value.copy(
                                isReconnectingStatusPoll = true,
                                isOfflineError = !polledResult.isTimeout
                            )
                            continue
                        }
                        is AgentApiResult.HttpError -> {
                            val isTransientServerError = polledResult.httpCode in 500..599 ||
                                polledResult.httpCode == 429 ||
                                polledResult.httpCode == 408
                            if (isTransientServerError) {
                                consecutivePollNetworkErrors++
                                _state.value = _state.value.copy(isReconnectingStatusPoll = true)
                                continue
                            }
                            handleRunApiResult(polledResult, round, submission)
                            return
                        }
                        is AgentApiResult.UnauthorizedSessionExpired -> {
                            handleRunApiResult(polledResult, round, submission)
                            return
                        }
                        is AgentApiResult.Success -> {
                            consecutivePollNetworkErrors = 0
                            if (_state.value.isReconnectingStatusPoll || _state.value.isOfflineError) {
                                _state.value = _state.value.copy(
                                    isReconnectingStatusPoll = false,
                                    isOfflineError = false
                                )
                            }
                        }
                    }

                    val polledRun = polledResult.data.normalized()
                    // Ignore responses belonging to a different runId than the exact submission runId
                    if (polledRun.runId.isNotBlank() && polledRun.runId != expectedPollRunId) {
                        incrementIgnoredStaleResponses("poll_runId_mismatch expected=$expectedPollRunId got=${polledRun.runId}")
                        continue
                    }

                    currentRun = polledRun
                    val isStillOwnedOnPoll = isRunOwnedByVisibleThread(currentRun, submission)
                    currentRun.effectiveConversationId?.let { serverThreadId ->
                        val cleanServerThreadId = AgentRepository.sanitizeServerConversationId(serverThreadId)
                        if (cleanServerThreadId != null) {
                            submission.threadId = cleanServerThreadId
                            val pendingDraftId = submission.localDraftThreadId
                            if (!submission.isIncognito && pendingDraftId != null && pendingDraftId != cleanServerThreadId) {
                                repository.migratePendingLocalThreadToServerThread(pendingDraftId, cleanServerThreadId)
                                submission.localDraftThreadId = null
                            }
                        }
                    }
                    currentRun.effectiveInteractionId?.let { submission.interactionId = it }

                    if (!isStillOwnedOnPoll || !isRunOwnedByVisibleThread(currentRun, submission)) {
                        updateOwnedThreadCacheInBackground(currentRun, submission)
                        incrementIgnoredStaleResponses("poll_belonged_to_inactive_thread")
                        return
                    }

                    applyServerRunState(currentRun, submission = submission)
                    markTerminalSubmissionBookkeeping(currentRun, submission)
                    syncActiveRunDurabilityInRoom(currentRun, submission)

                    if (currentRun.pendingToolRequests.isNotEmpty() && !currentRun.parsedStatus.isTerminal) {
                        if (round < maxToolContinuationRounds) {
                            processPendingToolRequests(currentRun, round, submission)
                        } else {
                            transitionToUnexpectedError(
                                errorCode = "MAX_TOOL_ROUNDS",
                                errorMessage = "DexCalc AI exceeded the maximum number of tool steps. Tap Retry to try again.",
                                submission = submission
                            )
                        }
                        return
                    }
                }

                // Only error if backend returned a non-terminal run with NO runId to poll
                if (!currentRun.parsedStatus.isTerminal &&
                    currentRun.parsedStatus != AgentRunStatus.AWAITING_APPROVAL &&
                    currentRun.runId.isBlank()
                ) {
                    transitionToUnexpectedError(
                        errorCode = "MISSING_RUN_ID",
                        errorMessage = "Backend returned an incomplete run without a run ID. Tap Retry to try again.",
                        submission = submission
                    )
                }
            }
            is AgentApiResult.UnauthorizedSessionExpired -> {
                submission.isTerminal = true
                val runId = submission.runId ?: "session"
                appendLocalEvent(
                    runId = runId,
                    type = AgentEventType.FAILED,
                    title = "Session expired",
                    message = apiResult.message,
                    errorCode = "SESSION_EXPIRED"
                )
                _state.value = _state.value.copy(
                    status = AgentRunStatus.FAILED,
                    activeClientMessageId = null,
                    structuredResponse = null,
                    streamingAssistantText = "",
                    elapsedSeconds = null,
                    isSessionExpired = true,
                    isOfflineError = false,
                    errorCode = "SESSION_EXPIRED",
                    errorMessage = apiResult.message,
                    regeneratingMessageId = null,
                    diagnostics = _state.value.diagnostics.copy(
                        lastErrorCode = "SESSION_EXPIRED",
                        lastErrorMessage = apiResult.message
                    )
                )
            }
            is AgentApiResult.HttpError -> {
                val isRunInProgress = apiResult.httpCode == 409 &&
                    (apiResult.errorCode.equals(ERROR_CODE_RUN_IN_PROGRESS, ignoreCase = true) ||
                        apiResult.message.contains(ERROR_CODE_RUN_IN_PROGRESS, ignoreCase = true) ||
                        apiResult.message.contains("already running", ignoreCase = true))
                val isIdempotencyConflict = apiResult.httpCode == 409 && !isRunInProgress &&
                    (apiResult.errorCode == ERROR_CODE_IDEMPOTENCY_CONFLICT ||
                        apiResult.errorCode.isNullOrBlank() ||
                        apiResult.message.contains(ERROR_CODE_IDEMPOTENCY_CONFLICT, ignoreCase = true))

                // 409 RUN_IN_PROGRESS: reconcile or poll the active run instead of creating another submission
                if (isRunInProgress) {
                    val (conflictRunId, conflictThreadId) = repository.extractRunAndThreadFromErrorBody(apiResult.errorBody)
                    val targetThreadId = AgentRepository.sanitizeServerConversationId(
                        conflictThreadId ?: submission.threadId ?: _state.value.conversationId
                    )
                    if (!conflictRunId.isNullOrBlank()) {
                        if (targetThreadId != null) {
                            submission.threadId = targetThreadId
                        }
                        submission.runId = conflictRunId
                        submission.startAcceptedByServer = true
                        if (!submission.isIncognito) {
                            repository.persistPendingSubmission(submission.toPersistedPendingSubmission())
                        }
                        resumePollingSubmission(submission, conflictRunId)
                        return
                    }
                    if (targetThreadId != null) {
                        val afterSeq = repository.getMaxConfirmedSeqFromRoom(targetThreadId).coerceAtLeast(0L)
                        val reconcileRes = runCatching {
                            repository.fetchThreadHistoryStatus(
                                threadId = targetThreadId,
                                limit = 100,
                                afterSeq = afterSeq
                            )
                        }.getOrNull()
                        if (reconcileRes is AgentApiResult.Success && isSubmissionCurrent(submission)) {
                            val payload = reconcileRes.data.normalized()
                            val activeRun = payload.activeRuns.firstOrNull {
                                it.runId.isNotBlank() && !it.parsedStatus.isTerminal
                            }
                            if (activeRun != null) {
                                val reconciledMessages = AgentRepository.mergeAndSortThreadMessages(
                                    localMessages = _state.value.messages,
                                    serverMessages = payload.messages
                                )
                                _state.value = _state.value.copy(
                                    conversationId = targetThreadId,
                                    messages = reconciledMessages,
                                    errorCode = null,
                                    errorMessage = null
                                )
                                resumeActiveRunFromThreadSync(
                                    activeRun = activeRun,
                                    expectedThreadToken = submission.threadSessionToken,
                                    expectedThreadId = targetThreadId
                                )
                                return
                            } else if (payload.messages.isNotEmpty()) {
                                val reconciledMessages = AgentRepository.mergeAndSortThreadMessages(
                                    localMessages = _state.value.messages,
                                    serverMessages = payload.messages
                                )
                                val latestStructured = reconciledMessages
                                    .lastOrNull { it.role == "assistant" }
                                    ?.effectiveStructuredResponse
                                    ?: _state.value.structuredResponse
                                submission.isTerminal = true
                                repository.clearPendingSubmission()
                                if (retryableSubmission?.submissionToken == submission.submissionToken) {
                                    retryableSubmission = null
                                }
                                _state.value = _state.value.copy(
                                    conversationId = targetThreadId,
                                    activeRunId = null,
                                    activeClientMessageId = null,
                                    status = AgentRunStatus.COMPLETED,
                                    messages = reconciledMessages,
                                    structuredResponse = latestStructured,
                                    errorCode = null,
                                    errorMessage = null
                                )
                                persistCurrentThreadToRoom()
                                return
                            }
                        }
                    }
                }

                submission.isTerminal = true
                val errThreadId = submission.threadId ?: submission.localDraftThreadId
                if (!submission.isIncognito && !errThreadId.isNullOrBlank()) {
                    repository.markPendingUserMessageFailedInRoom(errThreadId, submission.clientMessageId)
                }
                if (isIdempotencyConflict) {
                    // Never allow a conflicted clientMessageId to be reused across app restarts
                    repository.clearPendingSubmission()
                }
                val code = when {
                    isRunInProgress -> ERROR_CODE_RUN_IN_PROGRESS
                    isIdempotencyConflict -> ERROR_CODE_IDEMPOTENCY_CONFLICT
                    !apiResult.errorCode.isNullOrBlank() -> apiResult.errorCode
                    else -> "HTTP_${apiResult.httpCode}"
                }
                val displayMessage = apiResult.message.takeIf { it.isNotBlank() }
                    ?: when {
                        isRunInProgress -> "A response is already running in this chat. Wait for it to finish before sending another message."
                        isIdempotencyConflict -> "This request ID was already used for a different message. Tap Retry to send as a new message."
                        else -> "Backend request failed (HTTP ${apiResult.httpCode})."
                    }
                val runId = when {
                    isRunInProgress -> "run_in_progress"
                    isIdempotencyConflict -> "idempotency_conflict"
                    else -> submission.runId ?: "http_error"
                }
                appendLocalEvent(
                    runId = runId,
                    type = AgentEventType.FAILED,
                    title = when {
                        isRunInProgress -> "Response already running"
                        isIdempotencyConflict -> "Request conflict"
                        else -> "Backend request failed"
                    },
                    message = displayMessage,
                    errorCode = code
                )
                _state.value = _state.value.copy(
                    activeRunId = if (isIdempotencyConflict || isRunInProgress) null else submission.runId,
                    activeClientMessageId = null,
                    status = AgentRunStatus.FAILED,
                    structuredResponse = null,
                    streamingAssistantText = "",
                    elapsedSeconds = null,
                    isOfflineError = false,
                    errorCode = code,
                    errorMessage = displayMessage,
                    regeneratingMessageId = null,
                    diagnostics = _state.value.diagnostics.copy(
                        lastHttpStatusCode = apiResult.httpCode,
                        lastErrorCode = code,
                        lastErrorMessage = displayMessage
                    )
                )
            }
            is AgentApiResult.NetworkError -> {
                submission.isTerminal = true
                val errThreadId = submission.threadId ?: submission.localDraftThreadId
                if (!submission.isIncognito && !errThreadId.isNullOrBlank()) {
                    repository.markPendingUserMessageFailedInRoom(errThreadId, submission.clientMessageId)
                }
                val runId = submission.runId ?: "network_error"
                val code = if (apiResult.isTimeout) "NETWORK_TIMEOUT" else "NETWORK_UNAVAILABLE"
                appendLocalEvent(
                    runId = runId,
                    type = AgentEventType.FAILED,
                    title = if (apiResult.isTimeout) "Connection timed out" else "Offline / Network error",
                    message = apiResult.message,
                    errorCode = code
                )
                _state.value = _state.value.copy(
                    activeRunId = submission.runId,
                    activeClientMessageId = submission.clientMessageId,
                    status = AgentRunStatus.FAILED,
                    structuredResponse = null,
                    streamingAssistantText = "",
                    elapsedSeconds = null,
                    isOfflineError = true,
                    errorCode = code,
                    errorMessage = apiResult.message,
                    regeneratingMessageId = null,
                    diagnostics = _state.value.diagnostics.copy(
                        lastErrorCode = code,
                        lastErrorMessage = apiResult.message
                    )
                )
            }
        }
    }

    private fun markTerminalSubmissionBookkeeping(run: AgentRun, submission: AgentSubmissionContext) {
        val status = run.parsedStatus
        if (status == AgentRunStatus.COMPLETED) {
            submission.isTerminal = true
            val completedRunId = run.runId.takeIf { it.isNotBlank() } ?: submission.runId
            if (!completedRunId.isNullOrBlank()) {
                completedRunsByRunId[completedRunId] = CompletedRunRecord(
                    runId = completedRunId,
                    clientMessageId = submission.clientMessageId,
                    normalizedPrompt = submission.prompt.trim()
                )
            }
            if (retryableSubmission?.submissionToken == submission.submissionToken) {
                retryableSubmission = null
            }
            repository.clearPendingSubmission()
        } else if (status == AgentRunStatus.CANCELLED) {
            submission.isTerminal = true
            if (retryableSubmission?.submissionToken == submission.submissionToken) {
                retryableSubmission = null
            }
            repository.clearPendingSubmission()
        } else if (status == AgentRunStatus.FAILED) {
            submission.isTerminal = true
            submission.startAcceptedByServer = true
            // Clear SharedPreferences pending submission once the server run has reached a terminal
            // FAILED state so that cold restarts or thread switches never re-POST the consumed clientMessageId.
            repository.clearPendingSubmission()
        }
    }

    /**
     * Persists active (non-terminal) run state in Room (`agent_active_runs`) so polling survives
     * Activity recreation, app backgrounding, and force-stop recovery, and removes it once terminal.
     */
    private suspend fun syncActiveRunDurabilityInRoom(
        run: AgentRun,
        submission: AgentSubmissionContext
    ) {
        if (submission.isIncognito || run.effectiveIsIncognito) return
        val runId = run.runId.takeIf { it.isNotBlank() } ?: submission.runId ?: return
        if (run.parsedStatus.isTerminal) {
            repository.clearActiveRunFromRoom(runId)
            repository.persistRunSnapshot(run)
            persistCurrentThreadToRoom()
        } else {
            repository.saveActiveRunToRoom(
                runId = runId,
                threadId = run.effectiveConversationId ?: submission.threadId,
                clientMessageId = submission.clientMessageId,
                interactionId = run.effectiveInteractionId ?: submission.interactionId,
                prompt = submission.rawPrompt.ifBlank { submission.prompt },
                status = run.status
            )
            // Persist immediately on first message response when backend returns server threadId/threadTitle
            if (!run.effectiveConversationId.isNullOrBlank() && !run.effectiveThreadTitle.isNullOrBlank()) {
                persistCurrentThreadToRoom()
            }
        }
    }

    private suspend fun processPendingToolRequests(
        run: AgentRun,
        round: Int,
        submission: AgentSubmissionContext
    ) {
        if (!isSubmissionCurrent(submission)) {
            incrementIgnoredStaleResponses("superseded_before_tools")
            return
        }

        val results = mutableListOf<AgentToolResult>()
        val approvalsNeeded = mutableListOf<AgentApprovalRequest>()

        _state.value = _state.value.copy(status = AgentRunStatus.EXECUTING_LOCAL_TOOLS)

        for (toolReq in run.pendingToolRequests) {
            if (!isSubmissionCurrent(submission)) {
                incrementIgnoredStaleResponses("superseded_during_tool_loop")
                return
            }

            val definition = AgentLocalToolRegistry.getTool(toolReq.toolId)
            val needsApproval = (definition?.requiresApproval == true) || toolReq.requiresApproval

            if (needsApproval) {
                val approval = toolExecutor.createApprovalRequest(run.runId, toolReq)
                approvalsNeeded.add(approval)
                appendLocalEvent(
                    runId = run.runId,
                    type = AgentEventType.AWAITING_APPROVAL,
                    title = "Approval required: ${definition?.title ?: "Confirm change"}",
                    message = approval.impactSummary,
                    toolId = toolReq.toolId,
                    toolRequestId = toolReq.requestId
                )
            } else {
                appendLocalEvent(
                    runId = run.runId,
                    type = AgentEventType.TOOL_STARTED,
                    title = AgentActivityFormatter.describeToolInvocation(toolReq, isCompleted = false),
                    toolId = toolReq.toolId,
                    toolRequestId = toolReq.requestId
                )
                val res = toolExecutor.execute(toolReq, isApprovedByUser = false)
                if (!isSubmissionCurrent(submission)) {
                    incrementIgnoredStaleResponses("superseded_after_tool_exec")
                    return
                }

                results.add(res)
                appendLocalEvent(
                    runId = run.runId,
                    type = if (res.isSuccess) AgentEventType.TOOL_COMPLETED else AgentEventType.FAILED,
                    title = if (res.isSuccess) {
                        AgentActivityFormatter.describeToolInvocation(toolReq, isCompleted = true)
                    } else {
                        "Could not complete step"
                    },
                    message = res.errorMessage,
                    toolId = toolReq.toolId,
                    toolRequestId = toolReq.requestId,
                    errorCode = res.errorCode
                )
            }
        }

        if (approvalsNeeded.isNotEmpty()) {
            completedResultsForCurrentRound.addAll(results)
            _state.value = _state.value.copy(
                status = AgentRunStatus.AWAITING_APPROVAL,
                pendingApprovals = (_state.value.pendingApprovals + approvalsNeeded).distinctBy { it.approvalId }
            )
            return
        }

        if (results.isNotEmpty()) {
            _state.value = _state.value.copy(status = AgentRunStatus.AWAITING_CONTINUATION)
            val allResults = (completedResultsForCurrentRound + results).distinctBy { it.requestId }
            completedResultsForCurrentRound.clear()

            val curDiag = _state.value.diagnostics
            _state.value = _state.value.copy(
                diagnostics = curDiag.copy(continueRequestsSent = curDiag.continueRequestsSent + 1)
            )
            val targetRunId = submission.runId ?: run.runId
            val targetInteractionId = run.effectiveInteractionId ?: submission.interactionId
            val continueResult = repository.continueAgentRun(
                runId = targetRunId,
                interactionId = targetInteractionId,
                toolResults = allResults
            )
            if (!isSubmissionCurrent(submission)) {
                incrementIgnoredStaleResponses("superseded_after_continue")
                return
            }
            recordWireDiagnostics("continue", continueResult)
            handleRunApiResult(continueResult, round = round + 1, submission = submission)
        } else {
            transitionToUnexpectedError(
                errorCode = "EMPTY_TOOL_RESULTS",
                errorMessage = "Requested device steps could not be executed. Tap Retry to try again.",
                submission = submission
            )
        }
    }

    private fun applyServerRunState(
        rawRun: AgentRun,
        submission: AgentSubmissionContext?,
        forceCancelled: Boolean = false
    ) {
        val run = rawRun.normalized()
        val resolvedRunId = run.runId.takeIf { it.isNotBlank() } ?: submission?.runId
        val resolvedInteraction = run.effectiveInteractionId ?: submission?.interactionId
        if (submission != null) {
            if (resolvedRunId != null && submission.runId == null) {
                submission.runId = resolvedRunId
            }
            if (resolvedInteraction != null) {
                submission.interactionId = resolvedInteraction
            }
        }
        val resolvedConversationId = run.effectiveConversationId
            ?: submission?.threadId
            ?: AgentRepository.sanitizeServerConversationId(_state.value.conversationId)

        val sanitizedIncomingEvents = run.events.map { evt ->
            val isCompletedEvt = evt.parsedType == AgentEventType.TOOL_COMPLETED ||
                evt.parsedType == AgentEventType.SERVER_TOOL_COMPLETED ||
                evt.parsedType == AgentEventType.BUILD_PLAN_COMPLETED ||
                evt.parsedType == AgentEventType.BUILD_FILE_COMPLETED ||
                evt.parsedType == AgentEventType.BLOCK_COMPLETED
            val cleanTitle = AgentActivityFormatter.formatEventLabel(
                event = evt,
                forCompletedChecklist = isCompletedEvt
            )
            if (cleanTitle != null) evt.copy(title = cleanTitle) else evt
        }

        val mergedEvents = (_state.value.events + sanitizedIncomingEvents)
            .distinctBy { it.id }

        val deltaText = mergedEvents
            .filter { it.parsedType == AgentEventType.ASSISTANT_DELTA && !it.deltaText.isNullOrEmpty() }
            .joinToString(separator = "") { it.deltaText.orEmpty() }

        val mergedApprovals = if (forceCancelled || run.parsedStatus.isTerminal) {
            emptyList()
        } else {
            (_state.value.pendingApprovals + run.pendingApprovals)
                .distinctBy { it.approvalId }
        }

        val effectiveStatus = when {
            forceCancelled -> AgentRunStatus.CANCELLED
            mergedApprovals.isNotEmpty() || run.events.any { it.parsedType == AgentEventType.AWAITING_APPROVAL } ->
                AgentRunStatus.AWAITING_APPROVAL
            else -> run.parsedStatus
        }

        val computedElapsedSeconds: Int? = when {
            effectiveStatus == AgentRunStatus.COMPLETED -> {
                if (runStartMonotonicMillis > 0L) {
                    val elapsedMs = (monotonicClockMillis() - runStartMonotonicMillis).coerceAtLeast(0L)
                    (elapsedMs / 1000L).coerceAtLeast(1L).toInt()
                } else {
                    _state.value.elapsedSeconds
                }
            }
            effectiveStatus == AgentRunStatus.FAILED || effectiveStatus == AgentRunStatus.CANCELLED -> null
            else -> null
        }

        val completedSteps = if (effectiveStatus == AgentRunStatus.COMPLETED) {
            AgentActivityFormatter.buildCompletedSteps(mergedEvents)
        } else {
            emptyList()
        }

        // Authoritative structuredResponse: prefer structuredResponse, fall back to assistant (via normalized()),
        // NEVER render both, and NEVER carry over a stale response onto a different or failed/cancelled run.
        val resolvedStructured = if (effectiveStatus == AgentRunStatus.FAILED || effectiveStatus == AgentRunStatus.CANCELLED) {
            null
        } else {
            run.effectiveStructuredResponse
                ?: _state.value.structuredResponse?.takeIf {
                    resolvedRunId != null && _state.value.activeRunId == resolvedRunId
                }
        }

        val mergedMessages = mergeMessagesSafely(
            existingMessages = _state.value.messages,
            run = run,
            submission = submission,
            effectiveStatus = effectiveStatus,
            resolvedStructured = resolvedStructured,
            streamingDelta = deltaText,
            computedElapsedSeconds = computedElapsedSeconds,
            completedSteps = completedSteps
        )

        val effectiveErrorCode = run.errorCode?.takeIf { it.isNotBlank() }
        val effectiveErrorMessage = run.errorMessage?.takeIf { it.isNotBlank() }
            ?: if (effectiveStatus == AgentRunStatus.FAILED && effectiveErrorCode != null) {
                "Agent run failed ($effectiveErrorCode)."
            } else {
                null
            }

        val updatedDiagnostics = if (effectiveErrorCode != null || effectiveErrorMessage != null) {
            _state.value.diagnostics.copy(
                lastErrorCode = effectiveErrorCode ?: _state.value.diagnostics.lastErrorCode,
                lastErrorMessage = effectiveErrorMessage ?: _state.value.diagnostics.lastErrorMessage
            )
        } else {
            _state.value.diagnostics
        }

        val incomingServerTitle = run.effectiveThreadTitle
        val resolvedTitle = when {
            !incomingServerTitle.isNullOrBlank() && !_state.value.activeThreadHasServerTitle -> incomingServerTitle
            _state.value.activeThreadHasServerTitle && !_state.value.activeThreadTitle.isNullOrBlank() ->
                _state.value.activeThreadTitle
            !incomingServerTitle.isNullOrBlank() -> incomingServerTitle
            else -> _state.value.activeThreadTitle
        }
        val resolvedHasServerTitle = _state.value.activeThreadHasServerTitle || !incomingServerTitle.isNullOrBlank()
        val resolvedIncognito = _state.value.isIncognito || run.effectiveIsIncognito || (submission?.isIncognito == true)

        val updatedNewlyCompletedIds = if (effectiveStatus == AgentRunStatus.COMPLETED && submission != null) {
            val latestAssistantId = mergedMessages.lastOrNull { msg ->
                msg.role == "assistant" && (
                    (resolvedRunId != null && (msg.turnRunId == resolvedRunId || msg.id == "msg_assistant_$resolvedRunId")) ||
                        (!run.effectiveAssistantMessageId.isNullOrBlank() &&
                            (msg.serverMessageId == run.effectiveAssistantMessageId || msg.id == run.effectiveAssistantMessageId)) ||
                        true
                )
            }?.id
            if (latestAssistantId != null) {
                _state.value.newlyCompletedAssistantMessageIds + latestAssistantId
            } else {
                _state.value.newlyCompletedAssistantMessageIds
            }
        } else {
            _state.value.newlyCompletedAssistantMessageIds
        }

        _state.value = _state.value.copy(
            activeRunId = resolvedRunId ?: _state.value.activeRunId,
            activeClientMessageId = if (effectiveStatus.isTerminal) null else (submission?.clientMessageId ?: _state.value.activeClientMessageId),
            conversationId = resolvedConversationId,
            interactionId = resolvedInteraction,
            activeThreadTitle = resolvedTitle,
            activeThreadHasServerTitle = resolvedHasServerTitle,
            isIncognito = resolvedIncognito,
            status = effectiveStatus,
            activeSkills = (_state.value.activeSkills + run.activeSkills).distinct(),
            events = mergedEvents,
            messages = mergedMessages,
            pendingApprovals = mergedApprovals,
            structuredResponse = resolvedStructured,
            streamingAssistantText = if (effectiveStatus == AgentRunStatus.FAILED || effectiveStatus == AgentRunStatus.CANCELLED) "" else deltaText,
            elapsedSeconds = computedElapsedSeconds,
            errorCode = effectiveErrorCode,
            errorMessage = effectiveErrorMessage,
            isOfflineError = false,
            isReconnectingStatusPoll = false,
            diagnostics = updatedDiagnostics,
            newlyCompletedAssistantMessageIds = updatedNewlyCompletedIds,
            regeneratingMessageId = if (effectiveStatus.isTerminal) null else _state.value.regeneratingMessageId
        )

        if (!resolvedIncognito &&
            (effectiveStatus.isTerminal ||
                effectiveStatus == AgentRunStatus.AWAITING_APPROVAL ||
                (!resolvedConversationId.isNullOrBlank() && !incomingServerTitle.isNullOrBlank()))
        ) {
            archiveCurrentThreadIfNonEmpty()
        }
    }

    /**
     * Reconciles persisted/existing messages with incoming historical [run.messages] and the authoritative
     * current-run [resolvedStructured] response.
     *
     * Core invariants:
     * - Historical messages returned in `run.messages` are NEVER stamped with the new run's `runId`
     *   and NEVER appended after the current user message as if they were the current run's answer.
     * - `clientMessageId` on local user messages is immutable; server DB IDs are stored in `serverMessageId`.
     * - `structuredResponse` (already merged with legacy `assistant` alias in [AgentRun.normalized]) is
     *   the authoritative current-run answer and is deduplicated to a single stable assistant message per `runId`.
     * - Failed/cancelled runs never attach or reuse an assistant response.
     */
    private fun mergeMessagesSafely(
        existingMessages: List<AgentMessage>,
        run: AgentRun,
        submission: AgentSubmissionContext?,
        effectiveStatus: AgentRunStatus,
        resolvedStructured: AgentStructuredResponse?,
        streamingDelta: String,
        computedElapsedSeconds: Int?,
        completedSteps: List<String>
    ): List<AgentMessage> {
        val result = existingMessages.toMutableList()
        val effectiveRunId = run.runId.takeIf { it.isNotBlank() } ?: submission?.runId
        val activeUserLocalId = submission?.localUserMessageId?.takeIf { it.isNotBlank() }
        val regenTargetLocalId = submission?.regeneratingTargetMessageId?.takeIf { it.isNotBlank() }
        val regenTargetServerId = submission?.regeneratingServerMessageId?.takeIf { it.isNotBlank() }
        val isRegenerateSubmission = regenTargetLocalId != null || regenTargetServerId != null

        fun isRegeneratingTarget(msg: AgentMessage): Boolean {
            if (!isRegenerateSubmission) return false
            return (regenTargetLocalId != null && msg.id == regenTargetLocalId) ||
                (regenTargetServerId != null &&
                    (msg.id == regenTargetServerId || msg.effectiveServerMessageId == regenTargetServerId))
        }

        // During a regeneration run, keep the old assistant reply untouched in place while the run is non-terminal;
        // do not append a duplicate assistant reply or remove the old reply until the replacement run completes.
        if (isRegenerateSubmission) {
            if (!effectiveStatus.isTerminal) {
                return result.distinctBy { it.id }
            }
            if (effectiveStatus != AgentRunStatus.COMPLETED) {
                return result.distinctBy { it.id }
            }
            val incomingReplacementAsst = run.messages.lastOrNull { msg ->
                msg.role == "assistant" && !isRegeneratingTarget(msg)
            }
            val newServerMsgId = run.effectiveAssistantMessageId?.takeIf { it != regenTargetServerId }
                ?: incomingReplacementAsst?.effectiveServerMessageId?.takeIf { it != regenTargetServerId }
            val replacementStructured = resolvedStructured ?: incomingReplacementAsst?.effectiveStructuredResponse
            val replacementContent = replacementStructured?.summaryText?.takeIf { it.isNotBlank() }
                ?: incomingReplacementAsst?.content?.takeIf { it.isNotBlank() }
                ?: streamingDelta
            val hasReplacementPayload = (replacementStructured != null &&
                (replacementStructured.summaryText.isNotBlank() || replacementStructured.blocks.isNotEmpty())) ||
                replacementContent.isNotBlank()

            if (hasReplacementPayload && !newServerMsgId.isNullOrBlank()) {
                val targetIdx = result.indexOfLast { isRegeneratingTarget(it) }
                val replacementMsg = AgentMessage(
                    id = newServerMsgId,
                    role = "assistant",
                    content = replacementContent,
                    createdAt = incomingReplacementAsst?.createdAt?.takeIf { it > 0L } ?: System.currentTimeMillis(),
                    createdAtIso = incomingReplacementAsst?.createdAtIso,
                    structuredResponse = replacementStructured,
                    elapsedSeconds = incomingReplacementAsst?.elapsedSeconds ?: computedElapsedSeconds,
                    completedSteps = if (!incomingReplacementAsst?.completedSteps.isNullOrEmpty()) {
                        incomingReplacementAsst!!.completedSteps
                    } else {
                        completedSteps
                    },
                    serverMessageId = newServerMsgId,
                    turnRunId = effectiveRunId,
                    runId = effectiveRunId,
                    isPendingLocal = false,
                    feedbackRating = null
                )
                if (targetIdx >= 0) {
                    result[targetIdx] = replacementMsg
                } else {
                    result.add(replacementMsg)
                }
            }
            return result.distinctBy { it.id }
        }

        fun findActiveUserIdx(): Int =
            result.indexOfLast { msg ->
                msg.role == "user" && (
                    (activeUserLocalId != null && msg.id == activeUserLocalId) ||
                        (!submission?.clientMessageId.isNullOrBlank() && msg.clientMessageId == submission?.clientMessageId) ||
                        (!submission?.pairedServerUserMessageId.isNullOrBlank() &&
                            (msg.id == submission?.pairedServerUserMessageId ||
                                msg.serverMessageId == submission?.pairedServerUserMessageId))
                    )
            }

        // Locate which entry in incoming run.messages represents the active submission's user message
        val activeUserIncomingIdx: Int = if (submission != null && run.messages.isNotEmpty()) {
            val activeIdxInResult = findActiveUserIdx()
            val priorServerUserIds = if (activeIdxInResult > 0) {
                result.subList(0, activeIdxInResult)
                    .filter { it.role == "user" }
                    .flatMap { listOfNotNull(it.id, it.serverMessageId, it.clientMessageId) }
                    .toSet()
            } else {
                emptySet()
            }

            run.messages.indexOfLast { msg ->
                msg.role == "user" && (
                    (!msg.clientMessageId.isNullOrBlank() && msg.clientMessageId == submission.clientMessageId) ||
                        msg.id == submission.localUserMessageId ||
                        (!submission.pairedServerUserMessageId.isNullOrBlank() && msg.id == submission.pairedServerUserMessageId)
                )
            }.takeIf { it >= 0 } ?: run.messages.indexOfLast { msg ->
                if (msg.role != "user") return@indexOfLast false
                if (msg.id in priorServerUserIds) return@indexOfLast false
                val normInc = msg.content.trim()
                val normOpt = submission.rawPrompt.trim()
                val normClean = submission.prompt.trim()
                normInc == normOpt || normInc == normClean || (normOpt.isEmpty() && submission.attachments.isNotEmpty())
            }
        } else {
            -1
        }

        val topLevelServerAsstId = run.effectiveAssistantMessageId?.takeIf { it.isNotBlank() }

        fun matchesCurrentRunAssistant(msg: AgentMessage, candidateServerId: String? = topLevelServerAsstId): Boolean {
            if (msg.role != "assistant") return false
            if (!candidateServerId.isNullOrBlank()) {
                if (msg.id == candidateServerId ||
                    msg.serverMessageId == candidateServerId ||
                    msg.effectiveServerMessageId == candidateServerId
                ) {
                    return true
                }
            }
            if (!effectiveRunId.isNullOrBlank()) {
                if (msg.turnRunId == effectiveRunId ||
                    msg.runId == effectiveRunId ||
                    msg.effectiveRunId == effectiveRunId ||
                    msg.id == "msg_assistant_$effectiveRunId"
                ) {
                    return true
                }
            }
            return false
        }

        // Track historical messages reconciled during this pass so repeated identical text pairs cleanly in order
        val pairedExistingIndices = mutableSetOf<Int>()

        run.messages.forEachIndexed { incomingIdx, incomingRaw ->
            val currentActiveUserIdx = findActiveUserIdx()

            // 1. Exact match by stable ID, serverMessageId, clientMessageId, or (for assistant) runId
            val exactIndex = result.indexOfFirst { existing ->
                existing.id == incomingRaw.id ||
                    (!existing.serverMessageId.isNullOrBlank() && existing.serverMessageId == incomingRaw.id) ||
                    (!existing.effectiveServerMessageId.isNullOrBlank() && existing.effectiveServerMessageId == incomingRaw.id) ||
                    (!incomingRaw.serverMessageId.isNullOrBlank() &&
                        (existing.id == incomingRaw.serverMessageId || existing.serverMessageId == incomingRaw.serverMessageId)) ||
                    (!incomingRaw.clientMessageId.isNullOrBlank() &&
                        (existing.clientMessageId == incomingRaw.clientMessageId ||
                            existing.id == incomingRaw.clientMessageId ||
                            existing.id == "msg_user_${incomingRaw.clientMessageId}")) ||
                    (!existing.clientMessageId.isNullOrBlank() && existing.clientMessageId == incomingRaw.id) ||
                    (incomingRaw.role == "assistant" &&
                        existing.role == "assistant" &&
                        !incomingRaw.effectiveRunId.isNullOrBlank() &&
                        (existing.effectiveRunId == incomingRaw.effectiveRunId ||
                            existing.id == "msg_assistant_${incomingRaw.effectiveRunId}"))
            }
            if (exactIndex >= 0) {
                val existing = result[exactIndex]
                pairedExistingIndices.add(exactIndex)
                val isCurrentUser = existing.id == activeUserLocalId || incomingIdx == activeUserIncomingIdx
                val isCurrentRunAsst = existing.role == "assistant" && (
                    matchesCurrentRunAssistant(existing, topLevelServerAsstId) ||
                        (effectiveRunId != null && incomingRaw.effectiveRunId == effectiveRunId) ||
                        (submission != null && activeUserIncomingIdx >= 0 && incomingIdx > activeUserIncomingIdx)
                    )
                if (isCurrentUser && submission != null && incomingRaw.id != existing.id) {
                    submission.pairedServerUserMessageId = incomingRaw.id
                }
                val promotedServerId = existing.effectiveServerMessageId
                    ?: incomingRaw.effectiveServerMessageId
                    ?: incomingRaw.id.takeIf { !it.startsWith("msg_") }
                val promotedId = if (!promotedServerId.isNullOrBlank() &&
                    (existing.id.startsWith("msg_assistant_") ||
                        (existing.id.startsWith("msg_user_") && !run.userMessageId.isNullOrBlank()))
                ) {
                    promotedServerId
                } else {
                    existing.id
                }
                val resolvedTurnRunId = when {
                    isCurrentUser && effectiveRunId != null -> effectiveRunId
                    isCurrentRunAsst && effectiveRunId != null -> effectiveRunId
                    else -> existing.effectiveRunId ?: incomingRaw.effectiveRunId
                }
                result[exactIndex] = existing.copy(
                    id = promotedId,
                    content = incomingRaw.content.ifBlank { existing.content },
                    createdAt = if (incomingRaw.createdAt > 0L) incomingRaw.createdAt else existing.createdAt,
                    createdAtIso = incomingRaw.createdAtIso ?: existing.createdAtIso,
                    structuredResponse = if (isCurrentRunAsst && resolvedStructured != null) {
                        resolvedStructured
                    } else {
                        existing.structuredResponse ?: incomingRaw.effectiveStructuredResponse
                    },
                    assistant = null,
                    attachments = if (incomingRaw.attachments.isNotEmpty()) incomingRaw.attachments else existing.attachments,
                    elapsedSeconds = incomingRaw.elapsedSeconds ?: existing.elapsedSeconds,
                    completedSteps = if (incomingRaw.completedSteps.isNotEmpty()) incomingRaw.completedSteps else existing.completedSteps,
                    // Preserve immutable clientMessageId; store server ID separately
                    serverMessageId = promotedServerId ?: existing.serverMessageId,
                    isPendingLocal = false,
                    turnRunId = resolvedTurnRunId,
                    runId = resolvedTurnRunId,
                    seq = when {
                        (incomingRaw.seq ?: 0L) > 0L -> incomingRaw.seq
                        isCurrentUser && (run.userSeq ?: 0L) > 0L -> run.userSeq!!
                        isCurrentRunAsst && (run.assistantSeq ?: 0L) > 0L -> run.assistantSeq!!
                        else -> existing.seq
                    },
                    status = incomingRaw.status?.takeIf { it.isNotBlank() }
                        ?: if (isCurrentRunAsst) (run.assistantMessageStatus ?: existing.effectiveStatus) else "completed"
                )
                return@forEachIndexed
            }

            // 2. Reconcile incoming user message
            if (incomingRaw.role == "user") {
                if (submission != null && incomingIdx == activeUserIncomingIdx && currentActiveUserIdx >= 0) {
                    val optimistic = result[currentActiveUserIdx]
                    submission.pairedServerUserMessageId = incomingRaw.id
                    pairedExistingIndices.add(currentActiveUserIdx)
                    val promotedUserId = if (!run.userMessageId.isNullOrBlank()) {
                        run.userMessageId
                    } else {
                        optimistic.id
                    }
                    result[currentActiveUserIdx] = optimistic.copy(
                        id = promotedUserId,
                        createdAt = if (incomingRaw.createdAt > 0L) incomingRaw.createdAt else optimistic.createdAt,
                        createdAtIso = incomingRaw.createdAtIso ?: optimistic.createdAtIso,
                        serverMessageId = incomingRaw.id,
                        isPendingLocal = false,
                        turnRunId = effectiveRunId ?: optimistic.turnRunId,
                        runId = effectiveRunId ?: optimistic.runId,
                        seq = incomingRaw.seq?.takeIf { it > 0L } ?: run.userSeq?.takeIf { it > 0L } ?: optimistic.seq,
                        status = incomingRaw.status?.takeIf { it.isNotBlank() } ?: "completed"
                    )
                    return@forEachIndexed
                }

                // Reconcile historical user message against an existing unpaired historical user message
                val historicalLimit = if (currentActiveUserIdx >= 0) currentActiveUserIdx else result.size
                val matchingHistUserIdx = (0 until historicalLimit).firstOrNull { idx ->
                    idx !in pairedExistingIndices &&
                        result[idx].role == "user" &&
                        result[idx].serverMessageId == null &&
                        result[idx].content.trim() == incomingRaw.content.trim()
                }
                if (matchingHistUserIdx != null) {
                    val existing = result[matchingHistUserIdx]
                    pairedExistingIndices.add(matchingHistUserIdx)
                    result[matchingHistUserIdx] = existing.copy(
                        createdAt = if (incomingRaw.createdAt > 0L) incomingRaw.createdAt else existing.createdAt,
                        createdAtIso = incomingRaw.createdAtIso ?: existing.createdAtIso,
                        serverMessageId = incomingRaw.id,
                        isPendingLocal = false,
                        turnRunId = existing.turnRunId ?: incomingRaw.turnRunId,
                        runId = existing.runId ?: incomingRaw.runId,
                        seq = incomingRaw.seq?.takeIf { it > 0L } ?: existing.seq,
                        status = incomingRaw.status?.takeIf { it.isNotBlank() } ?: "completed"
                    )
                    return@forEachIndexed
                }

                // Missing historical user message: insert before active user message (never after it)
                if (currentActiveUserIdx >= 0) {
                    result.add(currentActiveUserIdx, incomingRaw.copy(serverMessageId = incomingRaw.id))
                } else {
                    result.add(incomingRaw.copy(serverMessageId = incomingRaw.id))
                }
                return@forEachIndexed
            }

            // 3. Reconcile incoming assistant message — strictly distinguish historical vs current run
            if (incomingRaw.role == "assistant") {
                val isCurrentRunAssistant = when {
                    !topLevelServerAsstId.isNullOrBlank() &&
                        (incomingRaw.id == topLevelServerAsstId || incomingRaw.effectiveServerMessageId == topLevelServerAsstId) -> true
                    effectiveRunId != null && incomingRaw.effectiveRunId == effectiveRunId -> true
                    submission != null && activeUserIncomingIdx >= 0 && incomingIdx > activeUserIncomingIdx -> true
                    submission == null -> true // Cold snapshot recovery (no active optimistic user submission)
                    else -> false
                }

                if (!isCurrentRunAssistant) {
                    // Historical assistant message from an earlier turn: match strictly by runId or unpaired placeholder slot (never by answer text)
                    val historicalLimit = if (currentActiveUserIdx >= 0) currentActiveUserIdx else result.size
                    val matchingHistAsstIdx = (0 until historicalLimit).firstOrNull { idx ->
                        if (idx in pairedExistingIndices) return@firstOrNull false
                        val existing = result[idx]
                        if (existing.role != "assistant" || existing.serverMessageId != null) return@firstOrNull false
                        !incomingRaw.effectiveRunId.isNullOrBlank() && existing.effectiveRunId == incomingRaw.effectiveRunId
                    } ?: (0 until historicalLimit).firstOrNull { idx ->
                        idx !in pairedExistingIndices &&
                            result[idx].role == "assistant" &&
                            result[idx].serverMessageId == null &&
                            result[idx].effectiveRunId == null
                    }

                    if (matchingHistAsstIdx != null) {
                        val existing = result[matchingHistAsstIdx]
                        pairedExistingIndices.add(matchingHistAsstIdx)
                        result[matchingHistAsstIdx] = existing.copy(
                            id = incomingRaw.id.takeIf { it.isNotBlank() } ?: existing.id,
                            createdAt = if (incomingRaw.createdAt > 0L) incomingRaw.createdAt else existing.createdAt,
                            createdAtIso = incomingRaw.createdAtIso ?: existing.createdAtIso,
                            serverMessageId = incomingRaw.id,
                            structuredResponse = existing.structuredResponse ?: incomingRaw.effectiveStructuredResponse,
                            assistant = null,
                            isPendingLocal = false,
                            turnRunId = existing.effectiveRunId ?: incomingRaw.effectiveRunId,
                            runId = existing.effectiveRunId ?: incomingRaw.effectiveRunId
                        )
                    } else if (currentActiveUserIdx >= 0) {
                        result.add(currentActiveUserIdx, incomingRaw.copy(serverMessageId = incomingRaw.id, isPendingLocal = false))
                    } else {
                        result.add(incomingRaw.copy(serverMessageId = incomingRaw.id, isPendingLocal = false))
                    }
                    return@forEachIndexed
                }

                // Current-run assistant message: ignore if the current run failed or was cancelled
                if (effectiveStatus == AgentRunStatus.FAILED || effectiveStatus == AgentRunStatus.CANCELLED) {
                    return@forEachIndexed
                }

                val incomingAsstServerId = incomingRaw.effectiveServerMessageId
                    ?: incomingRaw.id.takeIf { !it.startsWith("msg_") }
                    ?: topLevelServerAsstId
                val searchStart = if (currentActiveUserIdx >= 0) currentActiveUserIdx + 1 else 0
                val existingCurrentAsstIdx = (searchStart until result.size).lastOrNull { idx ->
                    val existing = result[idx]
                    matchesCurrentRunAssistant(existing, incomingAsstServerId) ||
                        (existing.role == "assistant" && effectiveRunId == null && currentActiveUserIdx >= 0)
                } ?: result.indices.lastOrNull { idx ->
                    matchesCurrentRunAssistant(result[idx], incomingAsstServerId)
                }

                if (existingCurrentAsstIdx != null) {
                    val existing = result[existingCurrentAsstIdx]
                    pairedExistingIndices.add(existingCurrentAsstIdx)
                    val resolvedServerId = existing.effectiveServerMessageId ?: incomingAsstServerId
                    val resolvedId = resolvedServerId ?: existing.id
                    val resolvedRun = effectiveRunId ?: existing.effectiveRunId ?: incomingRaw.effectiveRunId
                    val resolvedSeq = incomingRaw.seq?.takeIf { it > 0L }
                        ?: run.assistantSeq?.takeIf { it > 0L }
                        ?: existing.seq?.takeIf { it > 0L }
                        ?: ((result.maxOfOrNull { it.seq ?: 0L } ?: 0L) + 1L)
                    result[existingCurrentAsstIdx] = existing.copy(
                        id = resolvedId,
                        createdAt = if (incomingRaw.createdAt > 0L) incomingRaw.createdAt else existing.createdAt,
                        createdAtIso = incomingRaw.createdAtIso ?: existing.createdAtIso,
                        serverMessageId = resolvedServerId,
                        content = incomingRaw.content.ifBlank { existing.content },
                        structuredResponse = resolvedStructured ?: incomingRaw.effectiveStructuredResponse ?: existing.structuredResponse,
                        assistant = null,
                        elapsedSeconds = incomingRaw.elapsedSeconds ?: existing.elapsedSeconds,
                        completedSteps = if (incomingRaw.completedSteps.isNotEmpty()) incomingRaw.completedSteps else existing.completedSteps,
                        isPendingLocal = false,
                        turnRunId = resolvedRun,
                        runId = resolvedRun,
                        seq = resolvedSeq
                    )
                } else {
                    val stableId = incomingAsstServerId
                        ?: effectiveRunId?.let { "msg_assistant_$it" }
                        ?: incomingRaw.id
                    val resolvedSeq = incomingRaw.seq?.takeIf { it > 0L }
                        ?: run.assistantSeq?.takeIf { it > 0L }
                        ?: ((result.maxOfOrNull { it.seq ?: 0L } ?: 0L) + 1L)
                    result.add(
                        incomingRaw.copy(
                            id = stableId,
                            serverMessageId = incomingAsstServerId,
                            structuredResponse = resolvedStructured ?: incomingRaw.structuredResponse,
                            turnRunId = effectiveRunId,
                            runId = effectiveRunId,
                            isPendingLocal = false,
                            seq = resolvedSeq
                        )
                    )
                }
                return@forEachIndexed
            }

            // 4. Other message roles (e.g., system/tool)
            if (currentActiveUserIdx >= 0 && activeUserIncomingIdx >= 0 && incomingIdx < activeUserIncomingIdx) {
                result.add(currentActiveUserIdx, incomingRaw)
            } else {
                result.add(incomingRaw)
            }
        }

        // Failed or cancelled runs must NEVER synthesize or attach an assistant answer
        if (effectiveStatus == AgentRunStatus.FAILED || effectiveStatus == AgentRunStatus.CANCELLED) {
            result.removeAll { msg ->
                matchesCurrentRunAssistant(msg, topLevelServerAsstId) &&
                    msg.structuredResponse == null &&
                    msg.content.isBlank()
            }
            return deduplicateMergedMessages(result)
        }

        val hasStructuredContent = resolvedStructured != null &&
            (resolvedStructured.summaryText.isNotBlank() || resolvedStructured.blocks.isNotEmpty())
        val hasFinalText = effectiveStatus == AgentRunStatus.COMPLETED && streamingDelta.isNotBlank()

        // Reconcile top-level v1.2 userMessageId / userSeq onto active user message even when run.messages is empty
        if (submission != null && (!run.userMessageId.isNullOrBlank() || (run.userSeq ?: 0L) > 0L)) {
            val activeUIdx = findActiveUserIdx()
            if (activeUIdx >= 0) {
                val u = result[activeUIdx]
                val uServerId = run.userMessageId?.takeIf { it.isNotBlank() } ?: u.serverMessageId
                if (!uServerId.isNullOrBlank()) submission.pairedServerUserMessageId = uServerId
                val promotedUserId = uServerId?.takeIf { it.isNotBlank() } ?: u.id
                result[activeUIdx] = u.copy(
                    id = promotedUserId,
                    serverMessageId = uServerId,
                    seq = run.userSeq?.takeIf { it > 0L } ?: u.seq,
                    isPendingLocal = false,
                    turnRunId = effectiveRunId ?: u.turnRunId,
                    runId = effectiveRunId ?: u.runId,
                    status = "completed"
                )
            }
        }

        val activeUserIdxNow = findActiveUserIdx()
        val currentTurnSearchStart = if (activeUserIdxNow >= 0) activeUserIdxNow + 1 else 0

        // Ensure the current run's authoritative structuredResponse (or streaming delta) is rendered ONCE
        // by upserting keyed by top-level `messageId` (`topLevelServerAsstId`) or `runId` (`effectiveRunId`).
        if (hasStructuredContent || hasFinalText) {
            val activeAssistantIdx = (currentTurnSearchStart until result.size).lastOrNull { idx ->
                val msg = result[idx]
                matchesCurrentRunAssistant(msg, topLevelServerAsstId) ||
                    (msg.role == "assistant" && effectiveRunId == null && topLevelServerAsstId == null && activeUserIdxNow >= 0)
            } ?: result.indices.lastOrNull { idx ->
                matchesCurrentRunAssistant(result[idx], topLevelServerAsstId)
            }

            if (activeAssistantIdx != null) {
                val existing = result[activeAssistantIdx]
                val resolvedServerMsgId = topLevelServerAsstId ?: existing.effectiveServerMessageId
                val promotedId = resolvedServerMsgId ?: existing.id
                val resolvedRun = effectiveRunId ?: existing.effectiveRunId
                val resolvedAsstSeq = run.assistantSeq?.takeIf { it > 0L }
                    ?: existing.seq?.takeIf { it > 0L }
                    ?: ((result.maxOfOrNull { it.seq ?: 0L } ?: 0L) + 1L)
                result[activeAssistantIdx] = existing.copy(
                    id = promotedId,
                    content = (resolvedStructured?.summaryText?.takeIf { it.isNotBlank() } ?: streamingDelta).ifBlank { existing.content },
                    structuredResponse = resolvedStructured ?: existing.structuredResponse,
                    elapsedSeconds = existing.elapsedSeconds ?: computedElapsedSeconds,
                    completedSteps = if (existing.completedSteps.isNotEmpty()) existing.completedSteps else completedSteps,
                    serverMessageId = resolvedServerMsgId ?: existing.serverMessageId,
                    turnRunId = resolvedRun,
                    runId = resolvedRun,
                    isPendingLocal = false,
                    seq = resolvedAsstSeq,
                    status = run.assistantMessageStatus?.takeIf { it.isNotBlank() }
                        ?: if (effectiveStatus == AgentRunStatus.COMPLETED) "completed" else "running"
                )
            } else {
                val synthId = topLevelServerAsstId
                    ?: "msg_assistant_${effectiveRunId ?: submission?.clientMessageId ?: UUID.randomUUID()}"
                val nextAsstSeq = run.assistantSeq?.takeIf { it > 0L }
                    ?: ((result.maxOfOrNull { it.seq ?: 0L } ?: 0L) + 1L)
                result.add(
                    AgentMessage(
                        id = synthId,
                        role = "assistant",
                        content = resolvedStructured?.summaryText?.ifBlank { streamingDelta } ?: streamingDelta,
                        structuredResponse = resolvedStructured,
                        elapsedSeconds = computedElapsedSeconds,
                        completedSteps = completedSteps,
                        serverMessageId = topLevelServerAsstId,
                        turnRunId = effectiveRunId,
                        runId = effectiveRunId,
                        isPendingLocal = false,
                        seq = nextAsstSeq,
                        status = run.assistantMessageStatus?.takeIf { it.isNotBlank() }
                            ?: if (effectiveStatus == AgentRunStatus.COMPLETED) "completed" else "running"
                    )
                )
            }
        } else if (!topLevelServerAsstId.isNullOrBlank() || !effectiveRunId.isNullOrBlank()) {
            // Keep the server-declared assistant row visible from the first /start response,
            // even before text or structured content arrives. /status will update this same row.
            val activeAssistantIdx = result.indices.lastOrNull { idx ->
                matchesCurrentRunAssistant(result[idx], topLevelServerAsstId)
            }
            val existing = activeAssistantIdx?.let { result[it] }
            val assistantId = topLevelServerAsstId
                ?: existing?.id?.takeIf { it.isNotBlank() }
                ?: "msg_assistant_$effectiveRunId"
            val assistantSeq = run.assistantSeq?.takeIf { it > 0L }
                ?: existing?.seq?.takeIf { it > 0L }
                ?: ((result.maxOfOrNull { it.seq ?: 0L } ?: 0L) + 1L)
            val placeholder = (existing ?: AgentMessage(
                id = assistantId,
                role = "assistant",
                content = "",
                serverMessageId = topLevelServerAsstId,
                turnRunId = effectiveRunId,
                runId = effectiveRunId,
                isPendingLocal = false,
                seq = assistantSeq,
                status = run.assistantMessageStatus?.takeIf { it.isNotBlank() } ?: "running"
            )).copy(
                id = assistantId,
                serverMessageId = topLevelServerAsstId ?: existing?.serverMessageId,
                turnRunId = effectiveRunId ?: existing?.turnRunId,
                runId = effectiveRunId ?: existing?.runId,
                seq = assistantSeq,
                status = run.assistantMessageStatus?.takeIf { it.isNotBlank() } ?: "running"
            )
            if (activeAssistantIdx != null) {
                result[activeAssistantIdx] = placeholder
            } else {
                result.add(placeholder)
            }
        } else if (effectiveStatus == AgentRunStatus.COMPLETED) {
            // Attach elapsed duration & completed steps ONLY to this run's own assistant message (never an older turn's)
            val currentRunAssistantIdx = (currentTurnSearchStart until result.size).lastOrNull { idx ->
                val msg = result[idx]
                matchesCurrentRunAssistant(msg, topLevelServerAsstId) ||
                    (msg.role == "assistant" && effectiveRunId == null && activeUserIdxNow >= 0)
            } ?: result.indices.lastOrNull { idx ->
                matchesCurrentRunAssistant(result[idx], topLevelServerAsstId)
            }
            if (currentRunAssistantIdx != null) {
                val existing = result[currentRunAssistantIdx]
                val resolvedServerMsgId = topLevelServerAsstId ?: existing.effectiveServerMessageId
                val promotedId = resolvedServerMsgId ?: existing.id
                val resolvedRun = effectiveRunId ?: existing.effectiveRunId
                result[currentRunAssistantIdx] = existing.copy(
                    id = promotedId,
                    elapsedSeconds = existing.elapsedSeconds ?: computedElapsedSeconds,
                    completedSteps = if (existing.completedSteps.isNotEmpty()) existing.completedSteps else completedSteps,
                    serverMessageId = resolvedServerMsgId ?: existing.serverMessageId,
                    turnRunId = resolvedRun,
                    runId = resolvedRun,
                    isPendingLocal = false,
                    seq = run.assistantSeq?.takeIf { it > 0L } ?: existing.seq,
                    status = "completed"
                )
            }
        }

        return deduplicateMergedMessages(result)
    }

    /**
     * Collapses any in-flight assistant placeholder (`msg_assistant_<runId>`) that has since been promoted
     * to a persisted `serverMessageId`, and deduplicates messages by stable `(effectiveServerMessageId ?: runId ?: id)`.
     * Never deduplicates by text content.
     */
    private fun deduplicateMergedMessages(messages: List<AgentMessage>): List<AgentMessage> {
        val promotedRunIds = messages
            .filter { it.role == "assistant" && !it.effectiveRunId.isNullOrBlank() && !it.effectiveServerMessageId.isNullOrBlank() }
            .mapNotNull { it.effectiveRunId }
            .toSet()

        val promotedClientIds = messages
            .filter { it.role == "user" && !it.clientMessageId.isNullOrBlank() && !it.effectiveServerMessageId.isNullOrBlank() }
            .mapNotNull { it.clientMessageId }
            .toSet()

        val filtered = messages.filterNot { msg ->
            (msg.role == "assistant" &&
                msg.effectiveServerMessageId.isNullOrBlank() &&
                !msg.effectiveRunId.isNullOrBlank() &&
                msg.effectiveRunId in promotedRunIds) ||
                (msg.role == "user" &&
                    msg.effectiveServerMessageId.isNullOrBlank() &&
                    !msg.clientMessageId.isNullOrBlank() &&
                    msg.clientMessageId in promotedClientIds)
        }

        val byStableKey = LinkedHashMap<String, AgentMessage>()
        for (msg in filtered) {
            val key = when {
                !msg.effectiveServerMessageId.isNullOrBlank() -> "srv:${msg.effectiveServerMessageId}"
                msg.role == "assistant" && !msg.effectiveRunId.isNullOrBlank() -> "run:${msg.effectiveRunId}"
                msg.role == "user" && !msg.clientMessageId.isNullOrBlank() -> "cli:${msg.clientMessageId}"
                else -> "id:${msg.id}"
            }
            val prev = byStableKey[key]
            if (prev == null) {
                byStableKey[key] = msg
            } else {
                val mergedServerId = msg.effectiveServerMessageId ?: prev.effectiveServerMessageId
                val mergedRunId = msg.effectiveRunId ?: prev.effectiveRunId
                byStableKey[key] = prev.copy(
                    id = mergedServerId ?: msg.id,
                    content = msg.content.ifBlank { prev.content },
                    structuredResponse = msg.structuredResponse ?: prev.structuredResponse,
                    attachments = if (msg.attachments.isNotEmpty()) msg.attachments else prev.attachments,
                    elapsedSeconds = msg.elapsedSeconds ?: prev.elapsedSeconds,
                    completedSteps = if (msg.completedSteps.isNotEmpty()) msg.completedSteps else prev.completedSteps,
                    serverMessageId = mergedServerId ?: prev.serverMessageId,
                    turnRunId = mergedRunId,
                    runId = mergedRunId,
                    isPendingLocal = msg.isPendingLocal && prev.isPendingLocal,
                    feedbackRating = msg.effectiveFeedbackRating ?: prev.effectiveFeedbackRating,
                    seq = maxOf(msg.seq ?: 0L, prev.seq ?: 0L).takeIf { it > 0L },
                    status = msg.status?.takeIf { it.isNotBlank() } ?: prev.status
                )
            }
        }

        // Final adjacent-synthetic guard: if a synthetic local message (without serverMessageId) sits
        // directly adjacent to a persisted server message of the same role with identical normalized text,
        // collapse the synthetic placeholder into the persisted server record so the same message never renders twice.
        val ordered = byStableKey.values.toList()
        if (ordered.size <= 1) return ordered

        fun comparableText(m: AgentMessage): String {
            val fromContent = m.content.trim()
            if (fromContent.isNotEmpty()) return fromContent.replace(Regex("\\s+"), " ")
            val resp = m.effectiveStructuredResponse ?: return ""
            val summary = resp.summaryText.trim()
            if (summary.isNotEmpty()) return summary.replace(Regex("\\s+"), " ")
            val firstText = resp.blocks.firstNotNullOfOrNull { b ->
                b.text?.trim()?.takeIf { it.isNotEmpty() }
                    ?: b.markdown?.trim()?.takeIf { it.isNotEmpty() }
                    ?: b.body?.trim()?.takeIf { it.isNotEmpty() }
            }
            return firstText?.replace(Regex("\\s+"), " ").orEmpty()
        }

        val collapsed = mutableListOf<AgentMessage>()
        for (msg in ordered) {
            val prev = collapsed.lastOrNull()
            if (prev != null && prev.role == msg.role) {
                val prevSynthetic = prev.effectiveServerMessageId.isNullOrBlank() &&
                    (prev.isPendingLocal || prev.id.startsWith("msg_user_") || prev.id.startsWith("msg_assistant_"))
                val curSynthetic = msg.effectiveServerMessageId.isNullOrBlank() &&
                    (msg.isPendingLocal || msg.id.startsWith("msg_user_") || msg.id.startsWith("msg_assistant_"))
                val prevText = comparableText(prev)
                val curText = comparableText(msg)
                if ((prevSynthetic != curSynthetic) && prevText.isNotEmpty() && prevText == curText) {
                    val serverMsg = if (curSynthetic) prev else msg
                    val localMsg = if (curSynthetic) msg else prev
                    collapsed[collapsed.lastIndex] = serverMsg.copy(
                        structuredResponse = serverMsg.structuredResponse ?: localMsg.structuredResponse,
                        attachments = if (serverMsg.attachments.isNotEmpty()) serverMsg.attachments else localMsg.attachments,
                        elapsedSeconds = serverMsg.elapsedSeconds ?: localMsg.elapsedSeconds,
                        completedSteps = if (serverMsg.completedSteps.isNotEmpty()) serverMsg.completedSteps else localMsg.completedSteps,
                        clientMessageId = serverMsg.clientMessageId ?: localMsg.clientMessageId,
                        turnRunId = serverMsg.effectiveRunId ?: localMsg.effectiveRunId,
                        runId = serverMsg.effectiveRunId ?: localMsg.effectiveRunId,
                        isPendingLocal = false
                    )
                    continue
                }
            }
            collapsed.add(msg)
        }
        return if (collapsed.size > 1 && collapsed.all { (it.seq ?: 0L) > 0L }) {
            collapsed.sortedWith(
                compareBy<AgentMessage>(
                    { it.seq ?: Long.MAX_VALUE },
                    { if (it.role == "user") 0 else 1 },
                    { it.serverMessageId ?: it.id }
                )
            )
        } else {
            collapsed
        }
    }

    private fun archiveCurrentThreadIfNonEmpty() {
        val current = _state.value
        if (current.isIncognito || current.messages.isEmpty()) return
        val convId = current.conversationId?.takeIf { it.isNotBlank() }
            ?: activeSubmission?.localDraftThreadId?.takeIf { it.isNotBlank() }
            ?: retryableSubmission?.localDraftThreadId?.takeIf { it.isNotBlank() }
            ?: return
        val firstUserPrompt = current.messages.firstOrNull { it.role == "user" }?.content
            ?.takeIf { it.isNotBlank() }
            ?: current.lastPrompt
            ?: "Conversation"
        val title = current.activeThreadTitle?.takeIf { it.isNotBlank() }
            ?: firstUserPrompt.lines().firstOrNull()?.take(48)
            ?: "Conversation"
        val subtitle = current.structuredResponse?.summaryText
            ?.replace("**", "")
            ?.lines()
            ?.firstOrNull { it.isNotBlank() }
            ?.take(64)
            ?: current.messages.lastOrNull { it.role == "assistant" }?.content?.take(64)
            ?: "${current.messages.size} messages"

        val thread = AgentConversationThread(
            conversationId = convId,
            interactionId = current.interactionId,
            runId = current.activeRunId,
            title = title,
            subtitle = subtitle,
            updatedAt = System.currentTimeMillis(),
            hasServerTitle = current.activeThreadHasServerTitle,
            isIncognito = false,
            messages = current.messages,
            events = current.events,
            structuredResponse = current.structuredResponse,
            elapsedSeconds = current.elapsedSeconds
        )
        repository.upsertConversationThread(thread)
        _state.value = _state.value.copy(
            conversationHistory = repository.getConversationHistory()
        )
    }

    private fun appendLocalEvent(
        runId: String,
        type: AgentEventType,
        title: String,
        message: String? = null,
        toolId: String? = null,
        toolRequestId: String? = null,
        errorCode: String? = null
    ) {
        val evt = AgentEvent(
            id = "local_${type.wireValue}_${UUID.randomUUID()}",
            runId = runId,
            type = type.wireValue,
            title = title,
            message = message,
            toolId = toolId,
            toolRequestId = toolRequestId,
            errorCode = errorCode
        )
        _state.value = _state.value.copy(events = _state.value.events + evt)
    }

    private fun recordWireDiagnostics(endpoint: String, apiResult: AgentApiResult<AgentRun>) {
        val wire = apiResult.wireDiagnostics
        val prev = _state.value.diagnostics
        val updated = when (apiResult) {
            is AgentApiResult.Success -> {
                val r = apiResult.data.normalized()
                prev.copy(
                    lastHttpStatusCode = wire.httpCode,
                    lastJwtAttached = wire.jwtAttached,
                    lastBackendRunId = r.runId.takeIf { it.isNotBlank() },
                    lastBackendStatusRaw = r.status,
                    lastEventsCount = r.events.size,
                    lastPendingToolRequestsCount = r.pendingToolRequests.size,
                    lastMessagesCount = r.messages.size,
                    lastStructuredResponsePresent = r.structuredResponse != null,
                    lastErrorCode = r.errorCode,
                    lastErrorMessage = r.errorMessage
                )
            }
            is AgentApiResult.UnauthorizedSessionExpired -> prev.copy(
                lastHttpStatusCode = apiResult.httpCode,
                lastJwtAttached = wire.jwtAttached,
                lastErrorCode = apiResult.errorCode,
                lastErrorMessage = apiResult.message
            )
            is AgentApiResult.HttpError -> prev.copy(
                lastHttpStatusCode = apiResult.httpCode,
                lastJwtAttached = wire.jwtAttached,
                lastErrorCode = apiResult.errorCode ?: "HTTP_${apiResult.httpCode}",
                lastErrorMessage = apiResult.message
            )
            is AgentApiResult.NetworkError -> prev.copy(
                lastHttpStatusCode = null,
                lastJwtAttached = wire.jwtAttached,
                lastErrorCode = if (apiResult.isTimeout) "NETWORK_TIMEOUT" else "NETWORK_UNAVAILABLE",
                lastErrorMessage = apiResult.message
            )
        }
        _state.value = _state.value.copy(diagnostics = updated)
        logTrace(
            "[$endpoint] http=${updated.lastHttpStatusCode} jwt=${updated.lastJwtAttached} " +
                "clientMsgId=${updated.lastClientMessageId ?: "none"} " +
                "runId=${updated.lastBackendRunId ?: "none"} status=${updated.lastBackendStatusRaw ?: "err"} " +
                "events=${updated.lastEventsCount} tools=${updated.lastPendingToolRequestsCount} " +
                "msgs=${updated.lastMessagesCount} structured=${updated.lastStructuredResponsePresent} " +
                "err=${updated.lastErrorCode ?: "none"}"
        )
    }

    private fun transitionToUnexpectedError(
        errorCode: String,
        errorMessage: String,
        submission: AgentSubmissionContext? = activeSubmission
    ) {
        submission?.isTerminal = true
        val runId = submission?.runId ?: "client_error"
        appendLocalEvent(
            runId = runId,
            type = AgentEventType.FAILED,
            title = "Request could not complete",
            message = errorMessage,
            errorCode = errorCode
        )
        _state.value = _state.value.copy(
            activeRunId = if (errorCode == ERROR_CODE_IDEMPOTENCY_CONFLICT || errorCode == ERROR_CODE_STALE_RUN_CORRELATION) {
                null
            } else {
                submission?.runId
            },
            activeClientMessageId = null,
            status = AgentRunStatus.FAILED,
            structuredResponse = null,
            streamingAssistantText = "",
            elapsedSeconds = null,
            errorCode = errorCode,
            errorMessage = errorMessage,
            diagnostics = _state.value.diagnostics.copy(
                lastErrorCode = errorCode,
                lastErrorMessage = errorMessage
            )
        )
        logTrace("[error] code=$errorCode msg=$errorMessage")
    }

    // ========================================================================
    // Part B: Upload Library Management & Assistant Message Actions
    // ========================================================================

    suspend fun loadLibrary(
        kind: String = _state.value.libraryState.filterKind,
        query: String = _state.value.libraryState.searchQuery,
        reset: Boolean = true,
        limit: Int = 50
    ) {
        val expectedAccountId = repository.currentAccountUserId()
        val normalizedKind = when (kind.trim().lowercase()) {
            "photo", "photos" -> "photo"
            "file", "files" -> "file"
            else -> "all"
        }
        val prev = _state.value.libraryState
        if (!reset && (prev.isLoadingMore || !prev.hasMore || prev.nextCursor.isNullOrBlank())) {
            return
        }
        _state.value = _state.value.copy(
            libraryState = prev.copy(
                filterKind = normalizedKind,
                searchQuery = query,
                isLoading = if (reset) true else prev.isLoading,
                isLoadingMore = if (!reset) true else false,
                errorMessage = null
            )
        )
        val res = repository.listLibraryUploads(
            kind = normalizedKind,
            query = query.trim().takeIf { it.isNotBlank() },
            cursor = if (reset) null else prev.nextCursor,
            limit = limit
        )
        if (repository.currentAccountUserId() != expectedAccountId) {
            incrementIgnoredStaleResponses("account_switched_during_library_load")
            return
        }
        val currentLib = _state.value.libraryState
        // Ignore stale filter/search responses if user changed filter or query in-flight
        if (currentLib.filterKind != normalizedKind || currentLib.searchQuery != query) {
            return
        }
        when (res) {
            is AgentApiResult.Success -> {
                val incoming = res.data.effectiveItems.filter { it.effectiveUploadId.isNotBlank() }
                val mergedItems = if (reset) {
                    incoming.distinctBy { it.effectiveUploadId }
                } else {
                    (currentLib.items + incoming).distinctBy { it.effectiveUploadId }
                }
                _state.value = _state.value.copy(
                    libraryState = currentLib.copy(
                        items = mergedItems,
                        isLoading = false,
                        isLoadingMore = false,
                        hasMore = res.data.hasMore && !res.data.nextCursor.isNullOrBlank(),
                        nextCursor = res.data.nextCursor,
                        errorMessage = null
                    )
                )
            }
            is AgentApiResult.UnauthorizedSessionExpired -> {
                val safeMsg = AgentApiClient.sanitizeUserFacingErrorMessage(
                    res.message,
                    "Sign in to view your uploaded photos and files."
                )
                val codePrefix = res.errorCode.takeIf { it.isNotBlank() && !safeMsg.contains(it) }
                _state.value = _state.value.copy(
                    libraryState = currentLib.copy(
                        isLoading = false,
                        isLoadingMore = false,
                        errorMessage = if (codePrefix != null) "$safeMsg ($codePrefix)" else safeMsg
                    )
                )
            }
            is AgentApiResult.HttpError -> {
                val safeMsg = AgentApiClient.sanitizeUserFacingErrorMessage(
                    res.message,
                    "Couldn't load your library right now."
                )
                val codePrefix = res.errorCode?.takeIf { it.isNotBlank() && !safeMsg.contains(it) }
                _state.value = _state.value.copy(
                    libraryState = currentLib.copy(
                        isLoading = false,
                        isLoadingMore = false,
                        errorMessage = if (codePrefix != null) "$safeMsg ($codePrefix)" else safeMsg
                    )
                )
            }
            is AgentApiResult.NetworkError -> {
                val safeMsg = AgentApiClient.sanitizeUserFacingErrorMessage(
                    res.message,
                    "Couldn't reach your library. Check your connection and try again."
                )
                _state.value = _state.value.copy(
                    libraryState = currentLib.copy(
                        isLoading = false,
                        isLoadingMore = false,
                        errorMessage = safeMsg
                    )
                )
            }
        }
    }

    suspend fun loadMoreLibrary(limit: Int = 50) {
        loadLibrary(
            kind = _state.value.libraryState.filterKind,
            query = _state.value.libraryState.searchQuery,
            reset = false,
            limit = limit
        )
    }

    fun toggleLibrarySelection(uploadId: String) {
        val cleanId = uploadId.trim()
        if (cleanId.isBlank()) return
        val currentLib = _state.value.libraryState
        val next = if (cleanId in currentLib.selectedUploadIds) {
            currentLib.selectedUploadIds - cleanId
        } else {
            val remainingSlots = (AgentRepository.MAX_ATTACHMENTS_PER_SEND - _state.value.draftAttachments.size)
                .coerceAtLeast(1)
            if (currentLib.selectedUploadIds.size >= remainingSlots) {
                currentLib.selectedUploadIds
            } else {
                currentLib.selectedUploadIds + cleanId
            }
        }
        _state.value = _state.value.copy(
            libraryState = currentLib.copy(selectedUploadIds = next)
        )
    }

    fun clearLibrarySelection() {
        val currentLib = _state.value.libraryState
        if (currentLib.selectedUploadIds.isEmpty()) return
        _state.value = _state.value.copy(
            libraryState = currentLib.copy(selectedUploadIds = emptySet())
        )
    }

    /**
     * Adds currently selected library items to composer draft attachments WITHOUT re-uploading bytes.
     */
    fun addSelectedLibraryItemsToDraft(): List<AgentAttachment> {
        val currentLib = _state.value.libraryState
        val selectedIds = currentLib.selectedUploadIds
        if (selectedIds.isEmpty()) return emptyList()
        val chosen = currentLib.items.filter { it.effectiveUploadId in selectedIds }
        return addLibraryItemsToDraft(chosen)
    }

    fun addLibraryItemsToDraft(items: List<AgentLibraryUploadItem>): List<AgentAttachment> {
        if (items.isEmpty()) return emptyList()
        val existingDrafts = _state.value.draftAttachments.toMutableList()
        val existingUploadIds = existingDrafts.mapNotNull { it.effectiveUploadId }.toMutableSet()
        val newlyAdded = mutableListOf<AgentAttachment>()

        for (item in items) {
            if (existingDrafts.size >= AgentRepository.MAX_ATTACHMENTS_PER_SEND) break
            val upId = item.effectiveUploadId
            if (upId.isBlank() || upId in existingUploadIds) continue
            val draft = item.toReadyDraftAttachment()
            existingDrafts.add(draft)
            existingUploadIds.add(upId)
            newlyAdded.add(draft)
        }
        _state.value = _state.value.copy(
            draftAttachments = existingDrafts,
            libraryState = _state.value.libraryState.copy(selectedUploadIds = emptySet())
        )
        return newlyAdded
    }

    suspend fun deleteLibraryUpload(uploadId: String): Boolean {
        val cleanId = uploadId.trim()
        if (cleanId.isBlank()) return false
        val res = repository.deleteLibraryUpload(cleanId)
        if (res is AgentApiResult.Success) {
            val currentLib = _state.value.libraryState
            _state.value = _state.value.copy(
                libraryState = currentLib.copy(
                    items = currentLib.items.filterNot { it.effectiveUploadId == cleanId },
                    selectedUploadIds = currentLib.selectedUploadIds - cleanId
                )
            )
            return true
        }
        return false
    }

    suspend fun resolveFreshLibraryUpload(
        uploadId: String,
        forceRefresh: Boolean = true
    ): AgentLibraryUploadItem? {
        return when (val res = repository.resolveLibraryUpload(uploadId, forceRefresh = forceRefresh)) {
            is AgentApiResult.Success -> res.data
            else -> null
        }
    }

    suspend fun downloadAttachmentForPreview(
        attachment: AgentAttachment
    ): AgentApiResult<ResolvedArtifactDownload> = repository.downloadAttachmentForPreview(attachment)

    /**
     * Submits or clears Good (`"up"`) / Bad (`"down"`) feedback for a completed assistant reply.
     * Always sends the stable backend `messageId` (never `runId`, `clientMessageId`, or a local ID),
     * updates the icon and Room ONLY after the backend returns HTTP 200, and preserves the previous
     * selection on failure while returning the actual safe error message.
     */
    suspend fun submitMessageFeedback(
        message: AgentMessage,
        targetRating: String?
    ): Result<String?> {
        if (!message.role.equals("assistant", ignoreCase = true)) {
            return Result.failure(IllegalStateException("Feedback is only supported on assistant replies."))
        }
        val serverMsgId = message.effectiveServerMessageId?.takeIf { !message.isPendingLocal }
            ?: return Result.failure(IllegalStateException("Feedback isn't available for this message yet."))

        val currentMsgInState = _state.value.messages.firstOrNull {
            it.id == message.id || it.effectiveServerMessageId == serverMsgId
        } ?: message
        val previousRating = currentMsgInState.effectiveFeedbackRating
        val normalizedTarget = AgentMessage.normalizeFeedbackRating(targetRating)
        val nextRating: String? = if (targetRating == null) {
            null
        } else if (previousRating == normalizedTarget) {
            null
        } else {
            normalizedTarget
        }

        fun applyConfirmedFeedback(ratingToApply: String?) {
            val updatedMessages = _state.value.messages.map { msg ->
                if (msg.id == message.id || msg.effectiveServerMessageId == serverMsgId) {
                    msg.copy(feedbackRating = ratingToApply)
                } else {
                    msg
                }
            }
            _state.value = _state.value.copy(messages = updatedMessages)
        }

        return when (val res = repository.submitMessageFeedback(messageId = serverMsgId, rating = nextRating)) {
            is AgentApiResult.Success -> {
                if (!res.data.ok) {
                    return Result.failure(IllegalStateException("Couldn't save feedback right now."))
                }
                val confirmed = if (nextRating == null) {
                    null
                } else {
                    res.data.effectiveRating ?: nextRating
                }
                applyConfirmedFeedback(confirmed)
                persistCurrentThreadToRoom()
                Result.success(confirmed)
            }
            is AgentApiResult.UnauthorizedSessionExpired -> {
                val safeMsg = AgentApiClient.sanitizeUserFacingErrorMessage(
                    res.message,
                    "Sign in to save feedback."
                )
                Result.failure(IllegalStateException(safeMsg))
            }
            is AgentApiResult.HttpError -> {
                val safeMsg = AgentApiClient.sanitizeUserFacingErrorMessage(
                    res.message,
                    "Couldn't save feedback right now."
                )
                Result.failure(IllegalStateException(safeMsg))
            }
            is AgentApiResult.NetworkError -> {
                val safeMsg = AgentApiClient.sanitizeUserFacingErrorMessage(
                    res.message,
                    "Couldn't save feedback. Check your connection."
                )
                Result.failure(IllegalStateException(safeMsg))
            }
        }
    }

    /**
     * Regenerates the final completed assistant reply using `POST /api/v1/agent/start` with
     * `{ "action": "regenerate", "messageId": "<stableServerMessageId>" }`.
     * Keeps the old reply visible while regeneration is in progress, polls the run with the existing
     * status mechanism, and replaces the visible answer only when the replacement response has
     * completed and has a new stable `messageId`.
     */
    suspend fun regenerateAssistantMessage(
        message: AgentMessage,
        defaultCurrency: String = lastCurrency,
        selectedTaxCountry: String = lastTaxCountry,
        currentRoute: String? = lastRoute
    ) {
        if (!canStartNewSubmission()) return
        val serverMsgId = message.effectiveServerMessageId?.takeIf {
            message.role.equals("assistant", ignoreCase = true) && !message.isPendingLocal
        }
        if (serverMsgId.isNullOrBlank()) {
            _state.value = _state.value.copy(
                errorMessage = "Retry isn't available for this response."
            )
            return
        }
        if (!submissionInFlight.compareAndSet(false, true)) return

        val currentThreadToken = activeThreadSessionToken.get()
        val priorMessages = _state.value.messages
        val targetIndex = priorMessages.indexOfLast {
            it.id == message.id || it.effectiveServerMessageId == serverMsgId
        }
        val precedingUserMsg = if (targetIndex > 0) {
            priorMessages.subList(0, targetIndex).lastOrNull { it.role == "user" }
        } else {
            priorMessages.lastOrNull { it.role == "user" }
        }

        val submission = AgentSubmissionContext(
            submissionToken = UUID.randomUUID().toString(),
            threadSessionToken = currentThreadToken,
            localUserMessageId = precedingUserMsg?.id ?: "regen_user_${UUID.randomUUID()}",
            clientMessageId = precedingUserMsg?.clientMessageId ?: UUID.randomUUID().toString(),
            prompt = precedingUserMsg?.content.orEmpty(),
            rawPrompt = precedingUserMsg?.content.orEmpty(),
            attachments = precedingUserMsg?.attachments.orEmpty(),
            defaultCurrency = defaultCurrency,
            selectedTaxCountry = selectedTaxCountry,
            currentRoute = currentRoute,
            isIncognito = _state.value.isIncognito,
            threadId = _state.value.conversationId,
            pairedServerUserMessageId = precedingUserMsg?.serverMessageId,
            regeneratingTargetMessageId = message.id,
            regeneratingServerMessageId = serverMsgId
        )

        activeSubmission = submission
        completedResultsForCurrentRound.clear()
        runStartMonotonicMillis = monotonicClockMillis()

        try {
            // Keep the old assistant reply visible in `messages` while regeneration is in progress
            _state.value = _state.value.copy(
                activeRunId = null,
                status = AgentRunStatus.PLANNING,
                events = emptyList(),
                messages = priorMessages,
                pendingApprovals = emptyList(),
                structuredResponse = null,
                streamingAssistantText = "",
                elapsedSeconds = null,
                errorCode = null,
                errorMessage = null,
                isSessionExpired = false,
                isOfflineError = false,
                isReconnectingStatusPoll = false,
                regeneratingMessageId = message.id
            )

            val apiResult = repository.regenerateAssistantMessage(
                messageId = serverMsgId,
                conversationId = _state.value.conversationId,
                defaultCurrency = defaultCurrency,
                selectedTaxCountry = selectedTaxCountry,
                currentRoute = currentRoute
            )
            if (!isSubmissionCurrent(submission)) {
                incrementIgnoredStaleResponses("superseded_before_regenerate_result")
                return
            }
            recordWireDiagnostics("regenerate", apiResult)

            handleRunApiResult(apiResult, round = 0, submission = submission)
            if (_state.value.status == AgentRunStatus.FAILED || _state.value.status == AgentRunStatus.CANCELLED) {
                // Ensure the previous assistant reply remains intact if regeneration fails or is cancelled
                _state.value = _state.value.copy(
                    messages = priorMessages,
                    regeneratingMessageId = null
                )
            }
            if (_state.value.status == AgentRunStatus.COMPLETED) {
                persistCurrentThreadToRoom()
            }
        } finally {
            _state.value = _state.value.copy(regeneratingMessageId = null)
            submissionInFlight.set(false)
        }
    }

    // ========================================================================
    // Spec v1.2 Phase 2 & Chat History Organization (Pinned, Archived, Projects, Share)
    // ========================================================================

    private suspend fun refreshHistoryListsFromRoom() {
        val accountId = repository.currentAccountUserId()
        val updatedActive = repository.loadAllThreadsFromRoom(accountId)
        val updatedPinned = repository.loadPinnedThreadsFromRoom(accountId)
        val updatedArchived = repository.loadArchivedThreadsFromRoom(accountId)
        val updatedProjects = repository.loadProjectsFromRoom(accountId)
        val verifiedArchivedCount = repository.resolveVerifiedArchivedCount(accountId)
        val cur = _state.value
        val allProjectIds = cur.projectThreadsByProjectId.keys + updatedProjects.map { it.id }
        val updatedProjectMap = allProjectIds.associateWith { projId ->
            updatedActive.filter { !it.isArchived && it.projectId == projId }.sortedByDescending { it.updatedAt }
        }
        _state.value = cur.copy(
            conversationHistory = updatedActive,
            pinnedConversationHistory = updatedPinned,
            archivedConversationHistory = updatedArchived,
            archivedThreadsCount = verifiedArchivedCount,
            projects = updatedProjects,
            projectThreadsByProjectId = updatedProjectMap,
            pinCount = updatedPinned.size
        )
    }

    suspend fun syncArchivedThreads(limit: Int = 50): Boolean {
        val expectedAccountId = repository.currentAccountUserId()
        _state.value = _state.value.copy(isLoadingArchivedThreads = true)
        val res = repository.syncArchivedThreadsToRoom(limit = limit)
        if (repository.currentAccountUserId() != expectedAccountId) {
            incrementIgnoredStaleResponses("account_switched_during_archived_sync")
            return false
        }
        return when (res) {
            is AgentApiResult.Success -> {
                val synced = res.data
                val verifiedCount = repository.resolveVerifiedArchivedCount(expectedAccountId)
                _state.value = _state.value.copy(
                    archivedConversationHistory = synced.threads,
                    hasMoreArchivedThreads = synced.hasMore,
                    nextArchivedThreadsCursor = synced.nextCursor,
                    archivedThreadsCount = verifiedCount ?: synced.threads.size,
                    isLoadingArchivedThreads = false
                )
                true
            }
            else -> {
                val localArchived = repository.loadArchivedThreadsFromRoom(expectedAccountId)
                _state.value = _state.value.copy(
                    archivedConversationHistory = localArchived,
                    isLoadingArchivedThreads = false
                )
                false
            }
        }
    }

    suspend fun loadMoreArchivedThreads(limit: Int = 50): Boolean {
        val cur = _state.value
        val cursor = cur.nextArchivedThreadsCursor
        if (cur.isLoadingArchivedThreads || !cur.hasMoreArchivedThreads || cursor == null) {
            return false
        }
        val expectedAccountId = repository.currentAccountUserId()
        _state.value = cur.copy(isLoadingArchivedThreads = true)
        val res = repository.syncArchivedThreadsToRoom(
            limit = limit,
            beforeUpdatedAt = cursor.beforeUpdatedAt,
            beforeId = cursor.beforeId
        )
        if (repository.currentAccountUserId() != expectedAccountId) {
            incrementIgnoredStaleResponses("account_switched_during_archived_pagination")
            return false
        }
        return when (res) {
            is AgentApiResult.Success -> {
                val synced = res.data
                val verifiedCount = repository.resolveVerifiedArchivedCount(expectedAccountId)
                _state.value = _state.value.copy(
                    archivedConversationHistory = synced.threads,
                    hasMoreArchivedThreads = synced.hasMore,
                    nextArchivedThreadsCursor = synced.nextCursor,
                    archivedThreadsCount = verifiedCount ?: synced.threads.size,
                    isLoadingArchivedThreads = false
                )
                true
            }
            else -> {
                _state.value = _state.value.copy(isLoadingArchivedThreads = false)
                false
            }
        }
    }

    suspend fun syncProjects(): Boolean {
        val expectedAccountId = repository.currentAccountUserId()
        _state.value = _state.value.copy(isLoadingProjects = true)
        val res = repository.syncProjectsToRoom()
        if (repository.currentAccountUserId() != expectedAccountId) {
            incrementIgnoredStaleResponses("account_switched_during_projects_sync")
            return false
        }
        return when (res) {
            is AgentApiResult.Success -> {
                _state.value = _state.value.copy(
                    projects = res.data,
                    isLoadingProjects = false
                )
                true
            }
            else -> {
                val cached = repository.loadProjectsFromRoom(expectedAccountId)
                _state.value = _state.value.copy(
                    projects = cached,
                    isLoadingProjects = false
                )
                false
            }
        }
    }

    suspend fun syncProjectThreads(projectId: String, limit: Int = 50): Boolean {
        val cleanProjectId = projectId.trim()
        if (cleanProjectId.isBlank()) return false
        val expectedAccountId = repository.currentAccountUserId()
        _state.value = _state.value.copy(isLoadingProjectThreads = true)
        val res = repository.syncProjectThreadsToRoom(projectId = cleanProjectId, limit = limit)
        if (repository.currentAccountUserId() != expectedAccountId) {
            incrementIgnoredStaleResponses("account_switched_during_project_threads_sync")
            return false
        }
        return when (res) {
            is AgentApiResult.Success -> {
                val synced = res.data
                val cur = _state.value
                _state.value = cur.copy(
                    projectThreadsByProjectId = cur.projectThreadsByProjectId + (cleanProjectId to synced.threads),
                    hasMoreProjectThreadsByProjectId = cur.hasMoreProjectThreadsByProjectId + (cleanProjectId to synced.hasMore),
                    nextProjectThreadsCursorByProjectId = cur.nextProjectThreadsCursorByProjectId + (cleanProjectId to synced.nextCursor),
                    isLoadingProjectThreads = false
                )
                refreshHistoryListsFromRoom()
                true
            }
            else -> {
                val localList = repository.loadProjectThreadsFromRoom(cleanProjectId, expectedAccountId)
                val cur = _state.value
                _state.value = cur.copy(
                    projectThreadsByProjectId = cur.projectThreadsByProjectId + (cleanProjectId to localList),
                    isLoadingProjectThreads = false
                )
                false
            }
        }
    }

    suspend fun loadMoreProjectThreads(projectId: String, limit: Int = 50): Boolean {
        val cleanProjectId = projectId.trim()
        if (cleanProjectId.isBlank()) return false
        val cur = _state.value
        val hasMore = cur.hasMoreProjectThreadsByProjectId[cleanProjectId] == true
        val cursor = cur.nextProjectThreadsCursorByProjectId[cleanProjectId]
        if (cur.isLoadingProjectThreads || !hasMore || cursor == null) {
            return false
        }
        val expectedAccountId = repository.currentAccountUserId()
        _state.value = cur.copy(isLoadingProjectThreads = true)
        val res = repository.syncProjectThreadsToRoom(
            projectId = cleanProjectId,
            limit = limit,
            beforeUpdatedAt = cursor.beforeUpdatedAt,
            beforeId = cursor.beforeId
        )
        if (repository.currentAccountUserId() != expectedAccountId) {
            incrementIgnoredStaleResponses("account_switched_during_project_threads_pagination")
            return false
        }
        return when (res) {
            is AgentApiResult.Success -> {
                val synced = res.data
                val latest = _state.value
                _state.value = latest.copy(
                    projectThreadsByProjectId = latest.projectThreadsByProjectId + (cleanProjectId to synced.threads),
                    hasMoreProjectThreadsByProjectId = latest.hasMoreProjectThreadsByProjectId + (cleanProjectId to synced.hasMore),
                    nextProjectThreadsCursorByProjectId = latest.nextProjectThreadsCursorByProjectId + (cleanProjectId to synced.nextCursor),
                    isLoadingProjectThreads = false
                )
                true
            }
            else -> {
                _state.value = _state.value.copy(isLoadingProjectThreads = false)
                false
            }
        }
    }

    suspend fun searchThreads(query: String, limit: Int = 50): List<AgentConversationThread> {
        return repository.searchThreads(query = query, limit = limit)
    }

    suspend fun searchArchivedThreads(query: String, limit: Int = 50): List<AgentConversationThread> {
        return repository.searchArchivedThreadsLocal(query = query, limit = limit)
    }

    suspend fun renameThread(threadId: String, newTitle: String): Result<String> {
        val clean = newTitle.trim().take(60)
        if (clean.isBlank()) return Result.failure(IllegalArgumentException("Title cannot be empty."))
        return when (val res = repository.renameThread(threadId, clean)) {
            is AgentApiResult.Success -> {
                val resolvedTitle = res.data.thread?.effectiveTitle
                    ?: res.data.title?.takeIf { it.isNotBlank() }
                    ?: clean
                refreshHistoryListsFromRoom()
                val cur = _state.value
                _state.value = cur.copy(
                    activeThreadTitle = if (cur.conversationId == threadId) resolvedTitle else cur.activeThreadTitle,
                    activeThreadHasServerTitle = if (cur.conversationId == threadId) true else cur.activeThreadHasServerTitle
                )
                Result.success(resolvedTitle)
            }
            is AgentApiResult.HttpError -> Result.failure(IllegalStateException(res.message))
            is AgentApiResult.UnauthorizedSessionExpired -> Result.failure(IllegalStateException(res.message))
            is AgentApiResult.NetworkError -> Result.failure(IllegalStateException(res.message))
        }
    }

    suspend fun pinThread(threadId: String): Result<AgentThreadMutationResult?> {
        return when (val res = repository.pinThread(threadId)) {
            is AgentApiResult.Success -> {
                refreshHistoryListsFromRoom()
                val mut = res.data.result
                val resolvedPinCount = mut?.pinCount ?: res.data.pinCount
                val resolvedPinLimit = (mut?.pinLimit?.takeIf { it > 0 })
                    ?: (res.data.pinLimit?.takeIf { it > 0 })
                    ?: _state.value.pinLimit.takeIf { it > 0 }
                    ?: 5
                if (resolvedPinCount != null) {
                    _state.value = _state.value.copy(
                        pinCount = resolvedPinCount,
                        pinLimit = resolvedPinLimit
                    )
                }
                Result.success(mut)
            }
            is AgentApiResult.HttpError -> {
                val isPinLimit = res.errorCode.equals("PIN_LIMIT_REACHED", ignoreCase = true) ||
                    res.message.contains("pin up to 5", ignoreCase = true) ||
                    (res.httpCode == 409 && (res.errorCode.isNullOrBlank() || res.message.contains("pin", ignoreCase = true)))
                val codePrefix = if (isPinLimit) "PIN_LIMIT_REACHED" else (res.errorCode ?: "HTTP_${res.httpCode}")
                Result.failure(IllegalStateException("$codePrefix: ${res.message}"))
            }
            is AgentApiResult.UnauthorizedSessionExpired -> Result.failure(IllegalStateException(res.message))
            is AgentApiResult.NetworkError -> Result.failure(IllegalStateException(res.message))
        }
    }

    suspend fun unpinThread(threadId: String): Result<AgentThreadMutationResult?> {
        return when (val res = repository.unpinThread(threadId)) {
            is AgentApiResult.Success -> {
                refreshHistoryListsFromRoom()
                val mut = res.data.result
                val resolvedPinCount = mut?.pinCount ?: res.data.pinCount
                val resolvedPinLimit = (mut?.pinLimit?.takeIf { it > 0 })
                    ?: (res.data.pinLimit?.takeIf { it > 0 })
                    ?: _state.value.pinLimit.takeIf { it > 0 }
                    ?: 5
                if (resolvedPinCount != null) {
                    _state.value = _state.value.copy(
                        pinCount = resolvedPinCount,
                        pinLimit = resolvedPinLimit
                    )
                }
                Result.success(mut)
            }
            is AgentApiResult.HttpError -> Result.failure(IllegalStateException(res.message))
            is AgentApiResult.UnauthorizedSessionExpired -> Result.failure(IllegalStateException(res.message))
            is AgentApiResult.NetworkError -> Result.failure(IllegalStateException(res.message))
        }
    }

    suspend fun archiveThreads(threadIds: Collection<String>): Result<Int> {
        val cleanIds = threadIds.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        if (cleanIds.isEmpty()) return Result.success(0)
        return when (val res = repository.archiveThreads(cleanIds)) {
            is AgentApiResult.Success -> {
                refreshHistoryListsFromRoom()
                Result.success(res.data.result?.affectedCount ?: cleanIds.size)
            }
            is AgentApiResult.HttpError -> Result.failure(IllegalStateException(res.message))
            is AgentApiResult.UnauthorizedSessionExpired -> Result.failure(IllegalStateException(res.message))
            is AgentApiResult.NetworkError -> Result.failure(IllegalStateException(res.message))
        }
    }

    suspend fun unarchiveThreads(threadIds: Collection<String>): Result<Int> {
        val cleanIds = threadIds.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        if (cleanIds.isEmpty()) return Result.success(0)
        return when (val res = repository.unarchiveThreads(cleanIds)) {
            is AgentApiResult.Success -> {
                refreshHistoryListsFromRoom()
                Result.success(res.data.result?.affectedCount ?: cleanIds.size)
            }
            is AgentApiResult.HttpError -> Result.failure(IllegalStateException(res.message))
            is AgentApiResult.UnauthorizedSessionExpired -> Result.failure(IllegalStateException(res.message))
            is AgentApiResult.NetworkError -> Result.failure(IllegalStateException(res.message))
        }
    }

    suspend fun moveThreadsToProject(threadIds: Collection<String>, projectId: String?): Result<Unit> {
        val cleanIds = threadIds.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        if (cleanIds.isEmpty()) return Result.success(Unit)
        return when (val res = repository.moveThreadsToProject(cleanIds, projectId)) {
            is AgentApiResult.Success -> {
                refreshHistoryListsFromRoom()
                Result.success(Unit)
            }
            is AgentApiResult.HttpError -> Result.failure(IllegalStateException(res.message))
            is AgentApiResult.UnauthorizedSessionExpired -> Result.failure(IllegalStateException(res.message))
            is AgentApiResult.NetworkError -> Result.failure(IllegalStateException(res.message))
        }
    }

    suspend fun createProject(name: String, threadIds: Collection<String> = emptyList()): Result<AgentProject> {
        val cleanName = name.trim().take(40)
        if (cleanName.isBlank()) return Result.failure(IllegalArgumentException("Project name cannot be empty."))
        val cleanIds = threadIds.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        return when (val res = repository.createProject(cleanName, cleanIds)) {
            is AgentApiResult.Success -> {
                refreshHistoryListsFromRoom()
                val created = res.data.project
                    ?: _state.value.projects.firstOrNull { it.name.equals(cleanName, ignoreCase = true) }
                    ?: AgentProject(
                        id = UUID.randomUUID().toString(),
                        name = cleanName,
                        createdAt = Instant.now().toString(),
                        updatedAt = Instant.now().toString(),
                        threadCount = cleanIds.size
                    )
                Result.success(created)
            }
            is AgentApiResult.HttpError -> Result.failure(IllegalStateException(res.message))
            is AgentApiResult.UnauthorizedSessionExpired -> Result.failure(IllegalStateException(res.message))
            is AgentApiResult.NetworkError -> Result.failure(IllegalStateException(res.message))
        }
    }

    suspend fun deleteThread(threadId: String): Result<Unit> {
        return when (val res = repository.deleteThread(threadId)) {
            is AgentApiResult.Success -> {
                if (_state.value.conversationId == threadId) {
                    startNewConversation(incognito = false)
                }
                refreshHistoryListsFromRoom()
                Result.success(Unit)
            }
            is AgentApiResult.HttpError -> Result.failure(IllegalStateException(res.message))
            is AgentApiResult.UnauthorizedSessionExpired -> Result.failure(IllegalStateException(res.message))
            is AgentApiResult.NetworkError -> Result.failure(IllegalStateException(res.message))
        }
    }

    suspend fun deleteThreads(threadIds: Set<String>): Result<Unit> {
        return deleteThreadsReturningIds(threadIds).map { Unit }
    }

    suspend fun deleteThreadsReturningIds(threadIds: Set<String>): Result<Set<String>> {
        val cleanIds = threadIds.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        if (cleanIds.isEmpty()) return Result.success(emptySet())
        val activeConvId = _state.value.conversationId
        val res = if (cleanIds.size == 1) {
            repository.deleteThread(cleanIds.first())
        } else {
            repository.deleteThreads(cleanIds)
        }
        return when (res) {
            is AgentApiResult.Success -> {
                val confirmedIds = res.data.deletedIds.ifEmpty { cleanIds }.toSet()
                if (activeConvId != null && activeConvId in confirmedIds) {
                    startNewConversation(incognito = false)
                }
                refreshHistoryListsFromRoom()
                Result.success(confirmedIds)
            }
            is AgentApiResult.HttpError -> Result.failure(IllegalStateException(res.message))
            is AgentApiResult.UnauthorizedSessionExpired -> Result.failure(IllegalStateException(res.message))
            is AgentApiResult.NetworkError -> Result.failure(IllegalStateException(res.message))
        }
    }

    suspend fun buildShareableConversationText(threadId: String): String? {
        return repository.buildShareableConversationText(threadId)
    }

    suspend fun renameArtifact(artifactId: String, title: String): Result<String> {
        return when (val res = repository.renameArtifact(artifactId, title)) {
            is AgentApiResult.Success -> Result.success(res.data.title?.takeIf { it.isNotBlank() } ?: title.trim())
            is AgentApiResult.HttpError -> Result.failure(IllegalStateException(res.message))
            is AgentApiResult.UnauthorizedSessionExpired -> Result.failure(IllegalStateException(res.message))
            is AgentApiResult.NetworkError -> Result.failure(IllegalStateException(res.message))
        }
    }

    suspend fun deleteArtifact(artifactId: String): Result<Unit> {
        return when (val res = repository.deleteArtifact(artifactId)) {
            is AgentApiResult.Success -> Result.success(Unit)
            is AgentApiResult.HttpError -> Result.failure(IllegalStateException(res.message))
            is AgentApiResult.UnauthorizedSessionExpired -> Result.failure(IllegalStateException(res.message))
            is AgentApiResult.NetworkError -> Result.failure(IllegalStateException(res.message))
        }
    }

    /**
     * Spec v1.2 §6.3: "Ask AI to change this" — closes the artifact viewer and places the
     * artifact as a ready document reference in the active chat composer.
     */
    fun attachDocumentReferenceToComposer(docRef: AgentDocumentReferenceData) {
        val refId = docRef.artifactId?.trim()?.takeIf { it.isNotBlank() }
            ?: "docref_${UUID.randomUUID().toString().take(8)}"
        val displayTitle = docRef.title?.takeIf { it.isNotBlank() } ?: docRef.fileName ?: "Artifact"
        val mime = docRef.effectiveMimeType
        val attachment = AgentAttachment(
            id = "artifact_ref_$refId",
            name = displayTitle,
            mimeType = mime,
            sizeBytes = docRef.sizeBytes,
            kind = "document_reference",
            uploadStatus = AgentAttachmentUploadStatus.READY.wireValue,
            uploadProgress = 1f,
            remoteAttachmentId = docRef.artifactId,
            uploadId = docRef.artifactId,
            signedUrl = docRef.downloadUrl ?: docRef.previewUrl
        )
        val existing = _state.value.draftAttachments
        val alreadyAttached = existing.any {
            it.id == attachment.id ||
                (!docRef.artifactId.isNullOrBlank() && it.effectiveUploadId == docRef.artifactId)
        }
        val nextAttachments = if (alreadyAttached) existing else (existing + attachment).take(AgentRepository.MAX_ATTACHMENTS_PER_SEND)
        _state.value = _state.value.copy(
            draftAttachments = nextAttachments
        )
    }

    private fun logTrace(msg: String) {
        runCatching { Log.d("DexCalcAgent", msg) }
    }
}
