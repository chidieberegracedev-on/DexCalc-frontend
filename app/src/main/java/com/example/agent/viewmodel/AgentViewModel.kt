package com.example.agent.viewmodel

import android.app.Application
import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.agent.auth.AgentAuthSessionState
import com.example.agent.auth.ConfigurableAgentSessionTokenProvider
import com.example.agent.auth.SupabaseProfileRepository
import com.example.agent.config.AgentConfig
import com.example.agent.coordinator.AgentCoordinatorState
import com.example.agent.coordinator.AgentRunCoordinator
import com.example.agent.executor.AgentToolExecutor
import com.example.agent.model.AgentAccountProfile
import com.example.agent.model.AgentAttachment
import com.example.agent.model.AgentConversationThread
import com.example.agent.model.AgentDocumentReferenceData
import com.example.agent.model.AgentHealthResponse
import com.example.agent.model.AgentLibraryUploadItem
import com.example.agent.model.AgentMemoryExportData
import com.example.agent.model.AgentMemoryItem
import com.example.agent.model.AgentMemorySettings
import com.example.agent.model.AgentMemorySummary
import com.example.agent.model.AgentMessage
import com.example.agent.model.AgentRunStatus
import com.example.agent.model.AgentToolRequest
import com.example.agent.model.AgentToolResult
import com.example.agent.network.AgentApiClient
import com.example.agent.network.AgentApiResult
import com.example.agent.repository.AgentRepository
import com.example.agent.repository.ResolvedArtifactDownload
import com.example.agent.repository.deleteAccount
import com.example.agent.repository.deleteAllMemories
import com.example.agent.repository.deleteCustomAvatar
import com.example.agent.repository.deleteMemoryItem
import com.example.agent.repository.exportMemories
import com.example.agent.repository.getAccountProfile
import com.example.agent.repository.getMemorySettings
import com.example.agent.repository.getMemorySummary
import com.example.agent.repository.listSavedMemories
import com.example.agent.repository.saveMemoryItem
import com.example.agent.repository.setMemoryEnabled
import com.example.agent.repository.setMemoryIncognito
import com.example.agent.repository.updateAccountProfile
import com.example.agent.repository.updateMemoryItem
import com.example.agent.repository.uploadAndCompleteAvatar
import com.example.agent.sync.AgentSyncScheduler
import com.example.data.db.DexCalcDatabase
import com.example.data.preferences.UserSettings
import com.example.data.repository.CalendarRepository
import com.example.data.repository.PlanRepository
import com.example.reminder.AndroidReminderScheduler
import com.example.ui.onboarding.OnboardingController
import com.example.ui.onboarding.OnboardingUiState
import com.example.ui.onboarding.StartupAuthRouteDecision
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * AndroidViewModel exposing the DexCalc AI Agent state, progress events,
 * structured responses, Supabase session state, Onboarding controller, and approval actions to Jetpack Compose UI.
 */
class AgentViewModel(
    application: Application
) : AndroidViewModel(application) {

    private val db = DexCalcDatabase.getDatabase(application)
    private val userSettings = UserSettings(application)
    private val reminderScheduler = AndroidReminderScheduler(application)
    private val planRepository = PlanRepository(
        db.planDao(),
        db.planItemDao(),
        db.planChecklistItemDao(),
        db.savedCalculationDao()
    )
    private val calendarRepository = CalendarRepository(
        scheduleDao = db.scheduleDao(),
        planItemDao = db.planItemDao(),
        planDao = db.planDao(),
        savedCalculationDao = db.savedCalculationDao(),
        reminderScheduler = reminderScheduler
    )

    private val _agentConfig = MutableStateFlow(AgentConfig())
    val agentConfig: StateFlow<AgentConfig> = _agentConfig.asStateFlow()

    private val _backendHealth = MutableStateFlow<AgentHealthResponse?>(null)
    val backendHealth: StateFlow<AgentHealthResponse?> = _backendHealth.asStateFlow()

    val tokenProvider: ConfigurableAgentSessionTokenProvider = ConfigurableAgentSessionTokenProvider(
        context = application,
        config = _agentConfig.value
    )

    val profileRepository: SupabaseProfileRepository = SupabaseProfileRepository(
        context = application,
        config = _agentConfig.value,
        tokenProvider = tokenProvider
    )

    val onboardingController: OnboardingController = OnboardingController(
        scope = viewModelScope,
        tokenProvider = tokenProvider,
        profileRepository = profileRepository
    )

    val onboardingUiState: StateFlow<OnboardingUiState>
        get() = onboardingController.uiState

    val startupDecision: StateFlow<StartupAuthRouteDecision>
        get() = onboardingController.startupDecision

    private var navigationHandler: ((String) -> Unit)? = null

    val toolExecutor: AgentToolExecutor = AgentToolExecutor(
        context = application,
        historyDao = db.historyDao(),
        savedCalculationDao = db.savedCalculationDao(),
        scheduleDao = db.scheduleDao(),
        planRepository = planRepository,
        calendarRepository = calendarRepository,
        userSettings = userSettings,
        reminderScheduler = reminderScheduler,
        onNavigateCallback = { route -> navigationHandler?.invoke(route) }
    )

    private var apiClient = AgentApiClient(
        config = _agentConfig.value,
        tokenProvider = tokenProvider
    )

    private var repository = AgentRepository(
        apiClient = apiClient,
        appContext = application,
        agentChatDao = db.agentChatDao()
    )

    private var coordinator = AgentRunCoordinator(
        repository = repository,
        toolExecutor = toolExecutor
    )

    val agentRepository: AgentRepository
        get() = repository

    val coordinatorState: StateFlow<AgentCoordinatorState>
        get() = coordinator.state

    val sessionState: StateFlow<AgentAuthSessionState>
        get() = tokenProvider.sessionState

    private var networkCallback: ConnectivityManager.NetworkCallback? = null
    @Volatile
    private var wasNetworkUnavailable: Boolean = false
    @Volatile
    private var lastObservedSessionKey: String? = null

    init {
        tokenProvider.restorePersistedSession()
        val initialAccountId = repository.currentAccountUserId()
        val initialAuth = tokenProvider.sessionState.value is AgentAuthSessionState.AuthenticatedUser &&
            repository.isAuthenticatedCrossDeviceAccount()
        lastObservedSessionKey = "$initialAccountId::$initialAuth"
        coordinator.attachObserverScope(viewModelScope)
        coordinator.restoreLocalSnapshotIfPresent()
        viewModelScope.launch {
            coordinator.hydrateFromLocalCache()
            if (repository.isAuthenticatedCrossDeviceAccount()) {
                refreshAccountProfile()
                coordinator.syncAccountThreads()
            }
            val activeConvId = coordinator.state.value.conversationId
            if (!activeConvId.isNullOrBlank()) {
                coordinator.syncActiveThreadIfConnected()
            }
            if (coordinator.canStartNewSubmission()) {
                coordinator.recoverPendingOperation()
            }
        }
        observeAccountSessionChanges()
        registerConnectivityReconnectObserver(application)
    }

    private fun observeAccountSessionChanges() {
        viewModelScope.launch {
            tokenProvider.sessionState
                .collect { session ->
                    val accountId = repository.currentAccountUserId()
                    val isAuthenticated = session is AgentAuthSessionState.AuthenticatedUser &&
                        repository.isAuthenticatedCrossDeviceAccount()
                    val sessionKey = "$accountId::$isAuthenticated"
                    if (lastObservedSessionKey == null) {
                        lastObservedSessionKey = sessionKey
                        return@collect
                    }
                    if (lastObservedSessionKey != sessionKey) {
                        lastObservedSessionKey = sessionKey
                        activeRunJob?.cancel()
                        activeRunJob = null
                        isDispatchingPrompt = false
                        coordinator.onAccountSessionChanged(
                            newAccountUserId = accountId,
                            isAuthenticatedAccount = isAuthenticated
                        )
                        if (isAuthenticated) {
                            refreshAccountProfile()
                        } else {
                            clearAccountAndMemoryState()
                        }
                        if (isAuthenticated && coordinator.canStartNewSubmission()) {
                            coordinator.recoverPendingOperation()
                        }
                    }
                }
        }
    }

    private fun registerConnectivityReconnectObserver(app: Application) {
        runCatching {
            val cm = app.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return
            val callback = object : ConnectivityManager.NetworkCallback() {
                override fun onLost(network: Network) {
                    wasNetworkUnavailable = true
                }

                override fun onAvailable(network: Network) {
                    if (wasNetworkUnavailable ||
                        coordinator.state.value.isOfflineError ||
                        coordinator.state.value.isReconnectingStatusPoll
                    ) {
                        wasNetworkUnavailable = false
                        viewModelScope.launch {
                            if (repository.isAuthenticatedCrossDeviceAccount()) {
                                coordinator.syncAccountThreads()
                            }
                            coordinator.syncActiveThreadIfConnected()
                            if (coordinator.canStartNewSubmission()) {
                                coordinator.recoverPendingOperation()
                            }
                        }
                    }
                }
            }
            val request = NetworkRequest.Builder()
                .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                .build()
            cm.registerNetworkCallback(request, callback)
            networkCallback = callback
        }
    }

    /**
     * Triggered when the app returns to foreground (`ON_RESUME`).
     * Refreshes account-wide conversations, active thread state, and resumes any persisted active runs.
     */
    fun onAppForegrounded() {
        viewModelScope.launch {
            if (repository.isAuthenticatedCrossDeviceAccount()) {
                coordinator.syncAccountThreads()
            }
            val activeConvId = coordinator.state.value.conversationId
            if (!activeConvId.isNullOrBlank()) {
                coordinator.syncActiveThreadIfConnected()
            }
            if (coordinator.canStartNewSubmission()) {
                coordinator.recoverPendingOperation()
            }
        }
    }

    private fun isCoordinatorRunActive(): Boolean {
        val status = coordinator.state.value.status
        return !status.isTerminal && status != AgentRunStatus.IDLE
    }

    /**
     * Triggered when the app moves to the background (`ON_STOP`).
     * Schedules WorkManager background sync & active-run recovery when a run is in progress.
     */
    fun onAppBackgrounded() {
        viewModelScope.launch {
            val hasActiveRun = isCoordinatorRunActive() ||
                repository.loadActiveRunsFromRoom().isNotEmpty()
            if (hasActiveRun) {
                AgentSyncScheduler.enqueueConnectedSync(getApplication())
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        runCatching {
            val cm = getApplication<Application>().getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            networkCallback?.let { cm?.unregisterNetworkCallback(it) }
            networkCallback = null
        }
    }

    fun setNavigationHandler(handler: (String) -> Unit) {
        navigationHandler = handler
    }

    fun updateAgentConfig(newConfig: AgentConfig) {
        _agentConfig.value = newConfig
        apiClient = AgentApiClient(config = newConfig, tokenProvider = tokenProvider)
        repository = AgentRepository(
            apiClient = apiClient,
            appContext = getApplication(),
            agentChatDao = db.agentChatDao()
        )
        coordinator = AgentRunCoordinator(repository = repository, toolExecutor = toolExecutor)
        coordinator.attachObserverScope(viewModelScope)
        coordinator.restoreLocalSnapshotIfPresent()
        viewModelScope.launch {
            coordinator.hydrateFromLocalCache()
            if (repository.isAuthenticatedCrossDeviceAccount()) {
                coordinator.syncAccountThreads()
            }
        }
    }

    fun checkBackendHealth() {
        viewModelScope.launch {
            val res = repository.checkHealth()
            if (res is AgentApiResult.Success) {
                _backendHealth.value = res.data
            }
        }
    }

    fun setAuthenticatedSession(
        userId: String,
        email: String?,
        accessToken: String,
        refreshToken: String? = null,
        expiresAtEpochMillis: Long = System.currentTimeMillis() + 3_600_000L
    ) {
        runCatching {
            tokenProvider.updateSession(
                AgentAuthSessionState.AuthenticatedUser(
                    userId = userId,
                    email = email,
                    accessToken = accessToken,
                    refreshToken = refreshToken,
                    expiresAtEpochMillis = expiresAtEpochMillis
                )
            )
        }
    }

    fun signInWithSupabase(
        email: String,
        password: String,
        onResult: (Result<AgentAuthSessionState.AuthenticatedUser>) -> Unit = {}
    ) {
        viewModelScope.launch {
            val result = tokenProvider.signInWithSupabaseEmailPassword(email, password)
            onResult(result)
        }
    }

    fun signUpWithSupabase(
        email: String,
        password: String,
        onResult: (Result<AgentAuthSessionState.AuthenticatedUser>) -> Unit = {}
    ) {
        viewModelScope.launch {
            val result = tokenProvider.signUpWithSupabaseEmailPassword(email, password)
            onResult(result)
        }
    }

    fun signOutSession() {
        clearAccountAndMemoryState()
        onboardingController.resetToWelcomeOnSignOut()
        viewModelScope.launch {
            tokenProvider.signOutFromSupabase()
        }
    }

    fun updateDraftPrompt(text: String) {
        coordinator.updateDraftPromptText(text)
    }

    fun addDraftAttachment(attachment: AgentAttachment, autoUpload: Boolean = true) {
        coordinator.addDraftAttachment(attachment)
        if (autoUpload) {
            viewModelScope.launch {
                coordinator.uploadDraftAttachment(attachment)
            }
        }
    }

    fun removeDraftAttachment(attachmentId: String) {
        coordinator.removeDraftAttachment(attachmentId)
    }

    fun setDraftAttachments(attachments: List<AgentAttachment>) {
        coordinator.setDraftAttachments(attachments)
    }

    fun retryDraftAttachmentUpload(attachment: AgentAttachment) {
        viewModelScope.launch {
            coordinator.retryDraftAttachmentUpload(attachment)
        }
    }

    @Volatile
    private var isDispatchingPrompt: Boolean = false
    private var activeRunJob: Job? = null

    fun sendPrompt(
        prompt: String,
        currentRoute: String? = null,
        attachments: List<AgentAttachment> = emptyList()
    ) {
        if (isDispatchingPrompt || !coordinator.canStartNewSubmission()) return
        isDispatchingPrompt = true
        activeRunJob?.cancel()
        activeRunJob = viewModelScope.launch {
            try {
                val defaultCurrency = runCatching { userSettings.defaultCurrencyFlow.first() }.getOrDefault("USD")
                val taxCountry = runCatching { userSettings.selectedTaxCountryFlow.first() }.getOrDefault("United States")
                coordinator.startRun(
                    prompt = prompt,
                    defaultCurrency = defaultCurrency,
                    selectedTaxCountry = taxCountry,
                    currentRoute = currentRoute,
                    attachments = attachments
                )
                if (isCoordinatorRunActive() || repository.loadActiveRunsFromRoom().isNotEmpty()) {
                    AgentSyncScheduler.enqueueConnectedSync(getApplication())
                }
            } finally {
                isDispatchingPrompt = false
            }
        }
    }

    fun retryLastAction() {
        activeRunJob?.cancel()
        isDispatchingPrompt = true
        activeRunJob = viewModelScope.launch {
            try {
                coordinator.retryLastOperation()
                if (isCoordinatorRunActive() || repository.loadActiveRunsFromRoom().isNotEmpty()) {
                    AgentSyncScheduler.enqueueConnectedSync(getApplication())
                }
            } finally {
                isDispatchingPrompt = false
            }
        }
    }

    fun startNewConversation(incognito: Boolean = false) {
        activeRunJob?.cancel()
        activeRunJob = null
        isDispatchingPrompt = false
        coordinator.startNewConversation(incognito = incognito)
    }

    fun setIncognitoMode(enabled: Boolean) {
        coordinator.setIncognitoMode(enabled)
    }

    fun syncAccountThreads() {
        viewModelScope.launch {
            if (repository.isAuthenticatedCrossDeviceAccount()) {
                coordinator.syncAccountThreads()
            }
        }
    }

    fun loadMoreAccountThreads() {
        viewModelScope.launch {
            if (repository.isAuthenticatedCrossDeviceAccount()) {
                coordinator.loadMoreAccountThreads()
            }
        }
    }

    fun loadConversationThread(conversationId: String) {
        activeRunJob?.cancel()
        activeRunJob = null
        isDispatchingPrompt = false
        activeRunJob = viewModelScope.launch {
            coordinator.openAndSyncConversationThread(conversationId)
        }
    }

    fun loadOlderMessages() {
        viewModelScope.launch {
            coordinator.loadOlderMessages()
        }
    }

    fun approveOrRejectAction(approvalId: String, approved: Boolean, userNote: String? = null) {
        activeRunJob?.cancel()
        activeRunJob = viewModelScope.launch {
            coordinator.resolveApproval(approvalId, approved, userNote)
        }
    }

    fun cancelRun() {
        activeRunJob?.cancel()
        activeRunJob = null
        isDispatchingPrompt = false
        viewModelScope.launch {
            coordinator.cancelActiveRun()
        }
    }

    fun executeActionTool(
        toolRequest: AgentToolRequest,
        onResult: (AgentToolResult) -> Unit = {}
    ) {
        viewModelScope.launch {
            val result = coordinator.executeDirectActionTool(toolRequest)
            onResult(result)
        }
    }

    fun recoverIfNeeded() {
        if (isDispatchingPrompt || !coordinator.canStartNewSubmission()) return
        activeRunJob?.cancel()
        activeRunJob = viewModelScope.launch {
            coordinator.recoverPendingOperation()
        }
    }

    // ========================================================================
    // Part B: Upload Library & Message Actions
    // ========================================================================

    fun loadLibrary(
        kind: String = coordinator.state.value.libraryState.filterKind,
        query: String = coordinator.state.value.libraryState.searchQuery,
        reset: Boolean = true
    ) {
        viewModelScope.launch {
            coordinator.loadLibrary(kind = kind, query = query, reset = reset)
        }
    }

    fun loadMoreLibrary() {
        viewModelScope.launch {
            coordinator.loadMoreLibrary()
        }
    }

    fun toggleLibrarySelection(uploadId: String) {
        coordinator.toggleLibrarySelection(uploadId)
    }

    fun clearLibrarySelection() {
        coordinator.clearLibrarySelection()
    }

    fun addSelectedLibraryItemsToDraft(): List<AgentAttachment> {
        return coordinator.addSelectedLibraryItemsToDraft()
    }

    fun deleteLibraryUpload(uploadId: String) {
        viewModelScope.launch {
            coordinator.deleteLibraryUpload(uploadId)
        }
    }

    suspend fun resolveFreshLibraryUpload(uploadId: String, forceRefresh: Boolean = true): AgentLibraryUploadItem? {
        return coordinator.resolveFreshLibraryUpload(uploadId, forceRefresh = forceRefresh)
    }

    suspend fun downloadAttachmentForPreview(attachment: AgentAttachment): AgentApiResult<ResolvedArtifactDownload> {
        return coordinator.downloadAttachmentForPreview(attachment)
    }

    fun submitMessageFeedback(
        message: AgentMessage,
        targetRating: String?,
        onResult: (Result<String?>) -> Unit = {}
    ) {
        viewModelScope.launch {
            val res = coordinator.submitMessageFeedback(message = message, targetRating = targetRating)
            onResult(res)
        }
    }

    fun regenerateAssistantMessage(
        message: AgentMessage,
        currentRoute: String? = null
    ) {
        if (isDispatchingPrompt || !coordinator.canStartNewSubmission()) return
        isDispatchingPrompt = true
        activeRunJob?.cancel()
        activeRunJob = viewModelScope.launch {
            try {
                val defaultCurrency = runCatching { userSettings.defaultCurrencyFlow.first() }.getOrDefault("USD")
                val taxCountry = runCatching { userSettings.selectedTaxCountryFlow.first() }.getOrDefault("United States")
                coordinator.regenerateAssistantMessage(
                    message = message,
                    defaultCurrency = defaultCurrency,
                    selectedTaxCountry = taxCountry,
                    currentRoute = currentRoute
                )
                coordinator.persistCurrentThreadToRoom()
            } finally {
                isDispatchingPrompt = false
            }
        }
    }

    // ========================================================================
    // Spec v1.2 Phase 2 & Chat History Organization: Search, Pin, Archive, Projects, Share
    // ========================================================================

    fun syncArchivedThreads() {
        viewModelScope.launch {
            if (repository.isAuthenticatedCrossDeviceAccount()) {
                coordinator.syncArchivedThreads()
            }
        }
    }

    fun loadMoreArchivedThreads() {
        viewModelScope.launch {
            if (repository.isAuthenticatedCrossDeviceAccount()) {
                coordinator.loadMoreArchivedThreads()
            }
        }
    }

    fun syncProjects() {
        viewModelScope.launch {
            if (repository.isAuthenticatedCrossDeviceAccount()) {
                coordinator.syncProjects()
            }
        }
    }

    fun syncProjectThreads(projectId: String) {
        viewModelScope.launch {
            if (repository.isAuthenticatedCrossDeviceAccount()) {
                coordinator.syncProjectThreads(projectId)
            }
        }
    }

    fun loadMoreProjectThreads(projectId: String) {
        viewModelScope.launch {
            if (repository.isAuthenticatedCrossDeviceAccount()) {
                coordinator.loadMoreProjectThreads(projectId)
            }
        }
    }

    suspend fun searchThreads(query: String): List<AgentConversationThread> {
        return coordinator.searchThreads(query)
    }

    suspend fun searchArchivedThreads(query: String): List<AgentConversationThread> {
        return coordinator.searchArchivedThreads(query)
    }

    fun renameThread(
        threadId: String,
        newTitle: String,
        onResult: (Result<String>) -> Unit = {}
    ) {
        viewModelScope.launch {
            val res = coordinator.renameThread(threadId, newTitle)
            onResult(res)
        }
    }

    fun pinThread(
        threadId: String,
        onResult: (Result<com.example.agent.model.AgentThreadMutationResult?>) -> Unit = {}
    ) {
        viewModelScope.launch {
            val res = coordinator.pinThread(threadId)
            onResult(res)
        }
    }

    fun unpinThread(
        threadId: String,
        onResult: (Result<com.example.agent.model.AgentThreadMutationResult?>) -> Unit = {}
    ) {
        viewModelScope.launch {
            val res = coordinator.unpinThread(threadId)
            onResult(res)
        }
    }

    fun archiveThreads(
        threadIds: Collection<String>,
        onResult: (Result<Int>) -> Unit = {}
    ) {
        viewModelScope.launch {
            val res = coordinator.archiveThreads(threadIds)
            onResult(res)
        }
    }

    fun unarchiveThreads(
        threadIds: Collection<String>,
        onResult: (Result<Int>) -> Unit = {}
    ) {
        viewModelScope.launch {
            val res = coordinator.unarchiveThreads(threadIds)
            onResult(res)
        }
    }

    fun moveThreadsToProject(
        threadIds: Collection<String>,
        projectId: String?,
        onResult: (Result<Unit>) -> Unit = {}
    ) {
        viewModelScope.launch {
            val res = coordinator.moveThreadsToProject(threadIds, projectId)
            onResult(res)
        }
    }

    fun createProject(
        name: String,
        threadIds: Collection<String> = emptyList(),
        onResult: (Result<com.example.agent.model.AgentProject>) -> Unit = {}
    ) {
        viewModelScope.launch {
            val res = coordinator.createProject(name, threadIds)
            onResult(res)
        }
    }

    fun deleteThread(
        threadId: String,
        onResult: (Result<Unit>) -> Unit = {}
    ) {
        viewModelScope.launch {
            val res = coordinator.deleteThread(threadId)
            onResult(res)
        }
    }

    fun deleteThreads(
        threadIds: Set<String>,
        onResult: (Result<Unit>) -> Unit = {}
    ) {
        viewModelScope.launch {
            val res = coordinator.deleteThreads(threadIds)
            onResult(res)
        }
    }

    fun deleteThreadsWithResult(
        threadIds: Set<String>,
        onResult: (Result<Set<String>>) -> Unit
    ) {
        viewModelScope.launch {
            val res = coordinator.deleteThreadsReturningIds(threadIds)
            onResult(res)
        }
    }

    suspend fun buildShareableConversationText(threadId: String): String? {
        return coordinator.buildShareableConversationText(threadId)
    }

    fun renameArtifact(
        artifactId: String,
        newTitle: String,
        onResult: (Result<String>) -> Unit = {}
    ) {
        viewModelScope.launch {
            val res = coordinator.renameArtifact(artifactId, newTitle)
            onResult(res)
        }
    }

    fun deleteArtifact(
        artifactId: String,
        onResult: (Result<Unit>) -> Unit = {}
    ) {
        viewModelScope.launch {
            val res = coordinator.deleteArtifact(artifactId)
            onResult(res)
        }
    }

    /**
     * Spec v1.2 §6.3: "Ask AI to change this" — attaches the viewed artifact as a
     * `document_reference` into the active chat composer so the user can type their requested edit.
     */
    fun attachDocumentReferenceToComposer(docRef: AgentDocumentReferenceData) {
        coordinator.attachDocumentReferenceToComposer(docRef)
    }

    // ========================================================================
    // Account, Profile, Avatar & Memory State and Operations (/api/v1/agent/memory)
    // ========================================================================

    private val _accountProfile = MutableStateFlow<AgentAccountProfile?>(null)
    val accountProfile: StateFlow<AgentAccountProfile?> = _accountProfile.asStateFlow()

    private val _isLoadingAccountProfile = MutableStateFlow(false)
    val isLoadingAccountProfile: StateFlow<Boolean> = _isLoadingAccountProfile.asStateFlow()

    private val _isUploadingAvatar = MutableStateFlow(false)
    val isUploadingAvatar: StateFlow<Boolean> = _isUploadingAvatar.asStateFlow()

    private val _memorySettings = MutableStateFlow<AgentMemorySettings?>(null)
    val memorySettings: StateFlow<AgentMemorySettings?> = _memorySettings.asStateFlow()

    private val _isLoadingMemorySettings = MutableStateFlow(false)
    val isLoadingMemorySettings: StateFlow<Boolean> = _isLoadingMemorySettings.asStateFlow()

    private val _memorySettingsError = MutableStateFlow<String?>(null)
    val memorySettingsError: StateFlow<String?> = _memorySettingsError.asStateFlow()

    private val _memorySummary = MutableStateFlow<AgentMemorySummary?>(null)
    val memorySummary: StateFlow<AgentMemorySummary?> = _memorySummary.asStateFlow()

    private val _isLoadingMemorySummary = MutableStateFlow(false)
    val isLoadingMemorySummary: StateFlow<Boolean> = _isLoadingMemorySummary.asStateFlow()

    private val _memorySummaryError = MutableStateFlow<String?>(null)
    val memorySummaryError: StateFlow<String?> = _memorySummaryError.asStateFlow()

    private val _savedMemories = MutableStateFlow<List<AgentMemoryItem>>(emptyList())
    val savedMemories: StateFlow<List<AgentMemoryItem>> = _savedMemories.asStateFlow()

    private val _isLoadingSavedMemories = MutableStateFlow(false)
    val isLoadingSavedMemories: StateFlow<Boolean> = _isLoadingSavedMemories.asStateFlow()

    private val _savedMemoriesError = MutableStateFlow<String?>(null)
    val savedMemoriesError: StateFlow<String?> = _savedMemoriesError.asStateFlow()

    private fun clearAccountAndMemoryState() {
        _accountProfile.value = null
        _isLoadingAccountProfile.value = false
        _isUploadingAvatar.value = false
        _memorySettings.value = null
        _isLoadingMemorySettings.value = false
        _memorySettingsError.value = null
        _memorySummary.value = null
        _isLoadingMemorySummary.value = false
        _memorySummaryError.value = null
        _savedMemories.value = emptyList()
        _isLoadingSavedMemories.value = false
        _savedMemoriesError.value = null
    }

    fun refreshAccountProfile() {
        val session = tokenProvider.sessionState.value as? AgentAuthSessionState.AuthenticatedUser ?: return
        viewModelScope.launch {
            _isLoadingAccountProfile.value = true
            try {
                val res = repository.getAccountProfile(
                    fallbackUserId = session.userId,
                    fallbackEmail = session.email.orEmpty(),
                    fallbackDisplayName = session.displayName.orEmpty()
                )
                if (res is AgentApiResult.Success) {
                    _accountProfile.value = res.data
                    if (res.data.displayName.isNotBlank() && res.data.displayName != session.displayName) {
                        runCatching {
                            tokenProvider.updateSession(session.copy(displayName = res.data.displayName))
                        }
                    }
                } else if (_accountProfile.value == null) {
                    _accountProfile.value = AgentAccountProfile(
                        userId = session.userId,
                        email = session.email.orEmpty(),
                        displayName = session.displayName.orEmpty()
                    )
                }
            } finally {
                _isLoadingAccountProfile.value = false
            }
        }
    }

    fun updateAccountDisplayName(
        displayName: String,
        onResult: (Result<AgentAccountProfile>) -> Unit = {}
    ) {
        viewModelScope.launch {
            val res = repository.updateAccountProfile(
                displayName = displayName,
                fallbackProfile = _accountProfile.value
            )
            when (res) {
                is AgentApiResult.Success -> {
                    _accountProfile.value = res.data
                    val currentSession = tokenProvider.sessionState.value
                    if (currentSession is AgentAuthSessionState.AuthenticatedUser) {
                        runCatching {
                            tokenProvider.updateSession(currentSession.copy(displayName = res.data.displayName))
                        }
                    }
                    onResult(Result.success(res.data))
                }
                is AgentApiResult.HttpError -> onResult(Result.failure(IllegalStateException(friendlyAccountMessage(res.message))))
                is AgentApiResult.UnauthorizedSessionExpired -> onResult(Result.failure(IllegalStateException(friendlyAccountMessage(res.message))))
                is AgentApiResult.NetworkError -> onResult(Result.failure(IllegalStateException(friendlyAccountMessage(res.message))))
            }
        }
    }

    fun updateAccountPreferredName(
        preferredName: String,
        onResult: (Result<AgentAccountProfile>) -> Unit = {}
    ) {
        viewModelScope.launch {
            val res = repository.updateAccountProfile(
                preferredName = preferredName,
                fallbackProfile = _accountProfile.value
            )
            when (res) {
                is AgentApiResult.Success -> {
                    _accountProfile.value = res.data
                    onResult(Result.success(res.data))
                }
                is AgentApiResult.HttpError -> onResult(Result.failure(IllegalStateException(friendlyAccountMessage(res.message))))
                is AgentApiResult.UnauthorizedSessionExpired -> onResult(Result.failure(IllegalStateException(friendlyAccountMessage(res.message))))
                is AgentApiResult.NetworkError -> onResult(Result.failure(IllegalStateException(friendlyAccountMessage(res.message))))
            }
        }
    }

    fun uploadAccountAvatar(
        bytes: ByteArray,
        contentType: String,
        onResult: (Result<AgentAccountProfile>) -> Unit = {}
    ) {
        viewModelScope.launch {
            _isUploadingAvatar.value = true
            try {
                val res = repository.uploadAndCompleteAvatar(
                    bytes = bytes,
                    contentType = contentType,
                    fallbackProfile = _accountProfile.value
                )
                when (res) {
                    is AgentApiResult.Success -> {
                        _accountProfile.value = res.data
                        onResult(Result.success(res.data))
                    }
                    is AgentApiResult.HttpError -> onResult(Result.failure(IllegalStateException(friendlyAccountMessage(res.message))))
                    is AgentApiResult.UnauthorizedSessionExpired -> onResult(Result.failure(IllegalStateException(friendlyAccountMessage(res.message))))
                    is AgentApiResult.NetworkError -> onResult(Result.failure(IllegalStateException(friendlyAccountMessage(res.message))))
                }
            } finally {
                _isUploadingAvatar.value = false
            }
        }
    }

    fun removeAccountCustomAvatar(
        onResult: (Result<AgentAccountProfile>) -> Unit = {}
    ) {
        viewModelScope.launch {
            _isUploadingAvatar.value = true
            try {
                val res = repository.deleteCustomAvatar(fallbackProfile = _accountProfile.value)
                when (res) {
                    is AgentApiResult.Success -> {
                        _accountProfile.value = res.data
                        onResult(Result.success(res.data))
                    }
                    is AgentApiResult.HttpError -> onResult(Result.failure(IllegalStateException(friendlyAccountMessage(res.message))))
                    is AgentApiResult.UnauthorizedSessionExpired -> onResult(Result.failure(IllegalStateException(friendlyAccountMessage(res.message))))
                    is AgentApiResult.NetworkError -> onResult(Result.failure(IllegalStateException(friendlyAccountMessage(res.message))))
                }
            } finally {
                _isUploadingAvatar.value = false
            }
        }
    }

    fun loadMemorySettings() {
        viewModelScope.launch {
            _isLoadingMemorySettings.value = true
            _memorySettingsError.value = null
            try {
                when (val res = repository.getMemorySettings()) {
                    is AgentApiResult.Success -> {
                        _memorySettings.value = res.data
                    }
                    is AgentApiResult.HttpError -> {
                        _memorySettingsError.value = friendlyAccountMessage(res.message)
                    }
                    is AgentApiResult.UnauthorizedSessionExpired -> {
                        _memorySettingsError.value = friendlyAccountMessage(res.message)
                    }
                    is AgentApiResult.NetworkError -> {
                        _memorySettingsError.value = friendlyAccountMessage(res.message)
                    }
                }
            } finally {
                _isLoadingMemorySettings.value = false
            }
        }
    }

    fun setMemoryEnabledState(
        enabled: Boolean,
        consentAccepted: Boolean? = null,
        onResult: (Result<AgentMemorySettings>) -> Unit = {}
    ) {
        viewModelScope.launch {
            when (val res = repository.setMemoryEnabled(enabled = enabled, consentAccepted = consentAccepted)) {
                is AgentApiResult.Success -> {
                    _memorySettings.value = res.data
                    onResult(Result.success(res.data))
                    // Refresh from server to guarantee canonical consent/timestamp sync
                    val refreshed = repository.getMemorySettings()
                    if (refreshed is AgentApiResult.Success) {
                        _memorySettings.value = refreshed.data
                    }
                }
                is AgentApiResult.HttpError -> onResult(Result.failure(IllegalStateException(friendlyAccountMessage(res.message))))
                is AgentApiResult.UnauthorizedSessionExpired -> onResult(Result.failure(IllegalStateException(friendlyAccountMessage(res.message))))
                is AgentApiResult.NetworkError -> onResult(Result.failure(IllegalStateException(friendlyAccountMessage(res.message))))
            }
        }
    }

    fun setMemoryIncognitoState(
        incognito: Boolean,
        onResult: (Result<AgentMemorySettings>) -> Unit = {}
    ) {
        viewModelScope.launch {
            when (val res = repository.setMemoryIncognito(incognito = incognito)) {
                is AgentApiResult.Success -> {
                    _memorySettings.value = res.data
                    coordinator.setIncognitoMode(incognito)
                    onResult(Result.success(res.data))
                }
                is AgentApiResult.HttpError -> onResult(Result.failure(IllegalStateException(friendlyAccountMessage(res.message))))
                is AgentApiResult.UnauthorizedSessionExpired -> onResult(Result.failure(IllegalStateException(friendlyAccountMessage(res.message))))
                is AgentApiResult.NetworkError -> onResult(Result.failure(IllegalStateException(friendlyAccountMessage(res.message))))
            }
        }
    }

    fun loadMemorySummary(refresh: Boolean = false) {
        viewModelScope.launch {
            _isLoadingMemorySummary.value = true
            _memorySummaryError.value = null
            try {
                when (val res = repository.getMemorySummary(refresh = refresh)) {
                    is AgentApiResult.Success -> {
                        _memorySummary.value = res.data
                    }
                    is AgentApiResult.HttpError -> {
                        _memorySummaryError.value = friendlyAccountMessage(res.message)
                    }
                    is AgentApiResult.UnauthorizedSessionExpired -> {
                        _memorySummaryError.value = friendlyAccountMessage(res.message)
                    }
                    is AgentApiResult.NetworkError -> {
                        _memorySummaryError.value = friendlyAccountMessage(res.message)
                    }
                }
            } finally {
                _isLoadingMemorySummary.value = false
            }
        }
    }

    fun loadSavedMemories(query: String? = null) {
        viewModelScope.launch {
            _isLoadingSavedMemories.value = true
            _savedMemoriesError.value = null
            try {
                when (val res = repository.listSavedMemories(query = query)) {
                    is AgentApiResult.Success -> {
                        _savedMemories.value = res.data.items
                    }
                    is AgentApiResult.HttpError -> {
                        _savedMemoriesError.value = friendlyAccountMessage(res.message)
                    }
                    is AgentApiResult.UnauthorizedSessionExpired -> {
                        _savedMemoriesError.value = friendlyAccountMessage(res.message)
                    }
                    is AgentApiResult.NetworkError -> {
                        _savedMemoriesError.value = friendlyAccountMessage(res.message)
                    }
                }
            } finally {
                _isLoadingSavedMemories.value = false
            }
        }
    }

    fun saveMemory(
        content: String,
        category: String? = null,
        onResult: (Result<AgentMemoryItem>) -> Unit = {}
    ) {
        viewModelScope.launch {
            when (val res = repository.saveMemoryItem(content = content, category = category)) {
                is AgentApiResult.Success -> {
                    _savedMemories.value = listOf(res.data) + _savedMemories.value.filterNot { it.id == res.data.id }
                    onResult(Result.success(res.data))
                }
                is AgentApiResult.HttpError -> onResult(Result.failure(IllegalStateException(friendlyAccountMessage(res.message))))
                is AgentApiResult.UnauthorizedSessionExpired -> onResult(Result.failure(IllegalStateException(friendlyAccountMessage(res.message))))
                is AgentApiResult.NetworkError -> onResult(Result.failure(IllegalStateException(friendlyAccountMessage(res.message))))
            }
        }
    }

    fun updateMemory(
        memoryId: String,
        content: String,
        category: String? = null,
        onResult: (Result<AgentMemoryItem>) -> Unit = {}
    ) {
        viewModelScope.launch {
            when (val res = repository.updateMemoryItem(memoryId = memoryId, content = content, category = category)) {
                is AgentApiResult.Success -> {
                    _savedMemories.value = _savedMemories.value.map { existing ->
                        if (existing.id == memoryId) res.data else existing
                    }
                    onResult(Result.success(res.data))
                }
                is AgentApiResult.HttpError -> onResult(Result.failure(IllegalStateException(friendlyAccountMessage(res.message))))
                is AgentApiResult.UnauthorizedSessionExpired -> onResult(Result.failure(IllegalStateException(friendlyAccountMessage(res.message))))
                is AgentApiResult.NetworkError -> onResult(Result.failure(IllegalStateException(friendlyAccountMessage(res.message))))
            }
        }
    }

    fun deleteMemory(
        memoryId: String,
        onResult: (Result<Boolean>) -> Unit = {}
    ) {
        viewModelScope.launch {
            when (val res = repository.deleteMemoryItem(memoryId = memoryId)) {
                is AgentApiResult.Success -> {
                    _savedMemories.value = _savedMemories.value.filterNot { it.id == memoryId }
                    onResult(Result.success(true))
                }
                is AgentApiResult.HttpError -> onResult(Result.failure(IllegalStateException(friendlyAccountMessage(res.message))))
                is AgentApiResult.UnauthorizedSessionExpired -> onResult(Result.failure(IllegalStateException(friendlyAccountMessage(res.message))))
                is AgentApiResult.NetworkError -> onResult(Result.failure(IllegalStateException(friendlyAccountMessage(res.message))))
            }
        }
    }

    fun deleteAllMemories(
        onResult: (Result<Boolean>) -> Unit = {}
    ) {
        viewModelScope.launch {
            when (val res = repository.deleteAllMemories()) {
                is AgentApiResult.Success -> {
                    _savedMemories.value = emptyList()
                    _memorySummary.value = AgentMemorySummary(summary = "", memoryCount = 0)
                    _memorySettings.value = _memorySettings.value?.copy(memoryCount = 0)
                    onResult(Result.success(true))
                }
                is AgentApiResult.HttpError -> onResult(Result.failure(IllegalStateException(friendlyAccountMessage(res.message))))
                is AgentApiResult.UnauthorizedSessionExpired -> onResult(Result.failure(IllegalStateException(friendlyAccountMessage(res.message))))
                is AgentApiResult.NetworkError -> onResult(Result.failure(IllegalStateException(friendlyAccountMessage(res.message))))
            }
        }
    }

    fun exportMemories(
        onResult: (Result<AgentMemoryExportData>) -> Unit = {}
    ) {
        viewModelScope.launch {
            when (val res = repository.exportMemories()) {
                is AgentApiResult.Success -> onResult(Result.success(res.data))
                is AgentApiResult.HttpError -> onResult(Result.failure(IllegalStateException(friendlyAccountMessage(res.message))))
                is AgentApiResult.UnauthorizedSessionExpired -> onResult(Result.failure(IllegalStateException(friendlyAccountMessage(res.message))))
                is AgentApiResult.NetworkError -> onResult(Result.failure(IllegalStateException(friendlyAccountMessage(res.message))))
            }
        }
    }

    fun deleteUserAccount(
        confirmEmail: String,
        onResult: (Result<Boolean>) -> Unit = {}
    ) {
        viewModelScope.launch {
            when (val res = repository.deleteAccount(confirmEmail = confirmEmail)) {
                is AgentApiResult.Success -> {
                    clearAccountAndMemoryState()
                    onboardingController.resetToWelcomeOnSignOut()
                    tokenProvider.clearSession()
                    onResult(Result.success(true))
                }
                is AgentApiResult.HttpError -> onResult(Result.failure(IllegalStateException(friendlyAccountMessage(res.message))))
                is AgentApiResult.UnauthorizedSessionExpired -> onResult(Result.failure(IllegalStateException(friendlyAccountMessage(res.message))))
                is AgentApiResult.NetworkError -> onResult(Result.failure(IllegalStateException(friendlyAccountMessage(res.message))))
            }
        }
    }
}

