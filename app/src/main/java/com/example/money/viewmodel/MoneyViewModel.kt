package com.example.money.viewmodel

import android.app.Application
import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import androidx.annotation.VisibleForTesting
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.agent.auth.AgentAuthSessionState
import com.example.agent.auth.AgentSessionTokenProvider
import com.example.agent.auth.ConfigurableAgentSessionTokenProvider
import com.example.agent.config.AgentConfig
import com.example.data.db.DexCalcDatabase
import com.example.money.data.db.MoneyAccountEntity
import com.example.money.data.db.MoneyCategoryEntity
import com.example.money.data.db.MoneyGoalEntity
import com.example.money.data.db.MoneySubscriptionEntity
import com.example.money.data.db.MoneyTransactionEntity
import com.example.money.data.remote.MoneySupabaseRemoteDataSource
import com.example.money.data.repository.MoneyMutationResult
import com.example.money.data.repository.MoneyRepository
import com.example.money.domain.MoneyAccountSummary
import com.example.money.domain.MoneyCalculations
import com.example.money.domain.MoneyCheckinPrompt
import com.example.money.domain.MoneyDate
import com.example.money.domain.MoneyGoalSummary
import com.example.money.domain.MoneyHistoryFilter
import com.example.money.domain.MoneyHistoryGroup
import com.example.money.domain.MoneyManageSection
import com.example.money.domain.MoneyMath
import com.example.money.domain.MoneyOverviewSummary
import com.example.money.domain.MoneyReportPeriod
import com.example.money.domain.MoneyReportSummary
import com.example.money.domain.MoneySubscriptionSummary
import com.example.money.domain.MoneyTab
import com.example.money.domain.MoneyWorkspaceData
import com.example.money.export.MoneyExporter
import com.example.money.sync.MoneySyncEngine
import com.example.money.sync.MoneySyncMetadataStore
import com.example.money.sync.MoneySyncOutcome
import com.example.money.sync.MoneySyncScheduler
import com.example.money.sync.MoneySyncStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.math.BigDecimal

sealed class MoneySheetState {
    object None : MoneySheetState()
    data class Transaction(val existing: MoneyTransactionEntity? = null) : MoneySheetState()
    data class Account(val existing: MoneyAccountEntity? = null, val currentBalance: BigDecimal = MoneyMath.ZERO) : MoneySheetState()
    data class Goal(val existing: MoneyGoalEntity? = null, val savedAmount: BigDecimal = MoneyMath.ZERO) : MoneySheetState()
    data class Subscription(val existing: MoneySubscriptionEntity? = null, val daysUnused: Int = 5) : MoneySheetState()
    data class Category(val existing: MoneyCategoryEntity? = null, val initialKind: String = "expense") : MoneySheetState()
    object Settings : MoneySheetState()
}

data class MoneyUiState(
    val userId: String = MoneyRepository.LOCAL_USER_ID,
    val currencyCode: String = "USD",
    val activeTab: MoneyTab = MoneyTab.OVERVIEW,
    val manageSection: MoneyManageSection = MoneyManageSection.ACCOUNTS,
    val historyFilter: MoneyHistoryFilter = MoneyHistoryFilter.ALL,
    val historyQuery: String = "",
    val reportPeriod: MoneyReportPeriod = MoneyReportPeriod.MONTH,
    val customStartDate: String = MoneyDate.isoDaysAgo(29),
    val customEndDate: String = MoneyDate.todayIso(),
    val showOnboarding: Boolean = false,
    val onboardingStep: Int = 0, // 0..4, 5 = AI Data Access notice
    val onboardingSelectedGoals: Set<String> = emptySet(),
    val onboardingTrackingMethod: String? = null,
    val onboardingStartingBalanceInput: String = "",
    val onboardingBudgetInput: String = "",
    val showCurrencyPicker: Boolean = false,
    val tourStepIndex: Int? = null, // 0..4 when active
    val checkinStepIndex: Int = 0,
    val checkinFeedbackText: String? = null,
    val checkinPrompt: MoneyCheckinPrompt? = null,
    val activeSheet: MoneySheetState = MoneySheetState.None,
    val isAiDataAccessPermitted: Boolean = false,
    val aiDataAccessTier: String = "full",
    val aiAccessDecidedAt: String? = null,
    val hasActionableBadge: Boolean = false,
    val syncStatus: MoneySyncStatus = MoneySyncStatus.Idle,
    val pendingSyncCount: Int = 0,
    val toastMessage: String? = null,
    val workspace: MoneyWorkspaceData? = null,
    val overview: MoneyOverviewSummary? = null,
    val accountSummaries: List<MoneyAccountSummary> = emptyList(),
    val goalSummaries: List<MoneyGoalSummary> = emptyList(),
    val subscriptionSummaries: List<MoneySubscriptionSummary> = emptyList(),
    val reportSummary: MoneyReportSummary? = null,
    val historyGroups: List<MoneyHistoryGroup> = emptyList()
)

private data class MoneyFilterControls(
    val activeTab: MoneyTab,
    val manageSection: MoneyManageSection,
    val historyFilter: MoneyHistoryFilter,
    val historyQuery: String,
    val reportPeriod: MoneyReportPeriod,
    val customStartDate: String,
    val customEndDate: String
)

private data class MoneyOverlayControls(
    val showOnboarding: Boolean,
    val onboardingStep: Int,
    val onboardingGoals: Set<String>,
    val onboardingTrackingMethod: String?,
    val onboardingStartingBalanceInput: String,
    val onboardingBudgetInput: String,
    val showCurrencyPicker: Boolean,
    val tourStepIndex: Int?,
    val checkinStepIndex: Int,
    val checkinFeedbackText: String?,
    val activeSheet: MoneySheetState,
    val toastMessage: String?
)

private data class MoneyStatusSlice(
    val hasActionableBadge: Boolean,
    val syncStatus: MoneySyncStatus,
    val pendingSyncCount: Int
)

@OptIn(ExperimentalCoroutinesApi::class)
class MoneyViewModel(application: Application) : AndroidViewModel(application) {

    private var db: DexCalcDatabase = DexCalcDatabase.getDatabase(application)
    private var dao = db.moneyDao()
    var repository = MoneyRepository(dao)
        private set

    private val agentConfig = AgentConfig()
    private var tokenProvider: AgentSessionTokenProvider = ConfigurableAgentSessionTokenProvider(
        context = application,
        config = agentConfig
    )
    private var syncMetadataStore: MoneySyncMetadataStore = MoneySyncMetadataStore(application)
    private var remoteDataSource: MoneySupabaseRemoteDataSource = MoneySupabaseRemoteDataSource(
        config = agentConfig,
        tokenProvider = tokenProvider
    )
    private var syncEngine: MoneySyncEngine = MoneySyncEngine(
        dao = dao,
        remote = remoteDataSource,
        metadataStore = syncMetadataStore
    )

    private val _activeUserId = MutableStateFlow(resolveUserId(tokenProvider.sessionState.value))
    private val _syncStatus = MutableStateFlow(initialSyncStatusFor(tokenProvider.sessionState.value, _activeUserId.value))

    private val _activeTab = MutableStateFlow(MoneyTab.OVERVIEW)
    private val _manageSection = MutableStateFlow(MoneyManageSection.ACCOUNTS)
    private val _historyFilter = MutableStateFlow(MoneyHistoryFilter.ALL)
    private val _historyQuery = MutableStateFlow("")
    private val _reportPeriod = MutableStateFlow(MoneyReportPeriod.MONTH)
    private val _customStartDate = MutableStateFlow(MoneyDate.isoDaysAgo(29))
    private val _customEndDate = MutableStateFlow(MoneyDate.todayIso())

    private val _showOnboarding = MutableStateFlow(false)
    private val _onboardingStep = MutableStateFlow(0)
    private val _onboardingGoals = MutableStateFlow<Set<String>>(emptySet())
    private val _onboardingTrackingMethod = MutableStateFlow<String?>(null)
    private val _onboardingStartingBalanceInput = MutableStateFlow("")
    private val _onboardingBudgetInput = MutableStateFlow("")
    private val _showCurrencyPicker = MutableStateFlow(false)
    private val _tourStepIndex = MutableStateFlow<Int?>(null)
    private val _checkinStepIndex = MutableStateFlow(0)
    private val _checkinFeedbackText = MutableStateFlow<String?>(null)
    private val _activeSheet = MutableStateFlow<MoneySheetState>(MoneySheetState.None)
    private val _toastMessage = MutableStateFlow<String?>(null)

    private var initializedOnboardingUserId: String? = null
    private var defaultAppCurrency = "USD"
    private var sessionObserverJob: Job? = null
    private var debouncedSyncJob: Job? = null
    private var immediateSyncJob: Job? = null
    private var networkCallback: ConnectivityManager.NetworkCallback? = null
    @Volatile
    private var wasNetworkUnavailable: Boolean = false
    @Volatile
    private var scheduleBackgroundSyncWork: Boolean = true

    private val _daoVersion = MutableStateFlow(0)

    val hasActionableBadge: StateFlow<Boolean> = combine(_activeUserId, _daoVersion) { uid, _ -> uid }
        .flatMapLatest { uid -> repository.observeHasActionableItems(uid) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), false)

    private val pendingSyncCountFlow = combine(_activeUserId, _daoVersion) { uid, _ -> uid }
        .flatMapLatest { uid -> repository.observePendingDirtyCount(uid) }

    private val workspaceFlow = combine(_activeUserId, _daoVersion) { uid, _ -> uid }
        .flatMapLatest { uid -> repository.observeWorkspaceData(uid) }

    private val filterControlsFlow = combine(
        _activeTab,
        _manageSection,
        _historyFilter,
        _historyQuery,
        _reportPeriod
    ) { tab, section, filter, query, period ->
        MoneyFilterControls(
            activeTab = tab,
            manageSection = section,
            historyFilter = filter,
            historyQuery = query,
            reportPeriod = period,
            customStartDate = _customStartDate.value,
            customEndDate = _customEndDate.value
        )
    }.combine(_customStartDate) { ctrl, start ->
        ctrl.copy(customStartDate = start)
    }.combine(_customEndDate) { ctrl, end ->
        ctrl.copy(customEndDate = end)
    }

    private val overlayFlow = combine(
        combine(
            _showOnboarding,
            _onboardingStep,
            _onboardingGoals,
            _onboardingTrackingMethod,
            _onboardingStartingBalanceInput
        ) { showOb, obStep, obGoals, obMethod, obBal ->
            MoneyOverlayControls(
                showOnboarding = showOb,
                onboardingStep = obStep,
                onboardingGoals = obGoals,
                onboardingTrackingMethod = obMethod,
                onboardingStartingBalanceInput = obBal,
                onboardingBudgetInput = "",
                showCurrencyPicker = false,
                tourStepIndex = null,
                checkinStepIndex = 0,
                checkinFeedbackText = null,
                activeSheet = MoneySheetState.None,
                toastMessage = null
            )
        },
        combine(
            _onboardingBudgetInput,
            _showCurrencyPicker,
            _tourStepIndex,
            _checkinStepIndex,
            _checkinFeedbackText
        ) { obBud, curPicker, tourIdx, chkIdx, chkFeedback ->
            listOf<Any?>(obBud, curPicker, tourIdx, chkIdx, chkFeedback)
        },
        combine(_activeSheet, _toastMessage) { sheet, toast -> sheet to toast }
    ) { base, mid, tail ->
        base.copy(
            onboardingBudgetInput = mid[0] as String,
            showCurrencyPicker = mid[1] as Boolean,
            tourStepIndex = mid[2] as Int?,
            checkinStepIndex = mid[3] as Int,
            checkinFeedbackText = mid[4] as String?,
            activeSheet = tail.first,
            toastMessage = tail.second
        )
    }

    private val statusSliceFlow = combine(
        hasActionableBadge,
        _syncStatus,
        pendingSyncCountFlow
    ) { badge, syncStatus, pendingCount ->
        MoneyStatusSlice(
            hasActionableBadge = badge,
            syncStatus = syncStatus,
            pendingSyncCount = pendingCount
        )
    }

    val uiState: StateFlow<MoneyUiState> = combine(
        workspaceFlow,
        filterControlsFlow,
        overlayFlow,
        statusSliceFlow
    ) { workspace, filters, overlay, statusSlice ->
        val todayIso = MoneyDate.todayIso()
        val profile = workspace.profile
        val currencyCode = profile?.currencyCode ?: defaultAppCurrency
        val accountSummaries = MoneyCalculations.computeAccountSummaries(workspace.accounts, workspace.transactions)
        val goalSummaries = MoneyCalculations.computeGoalSummaries(
            workspace.goals,
            workspace.goalContributions,
            todayIso
        )
        val subSummaries = MoneyCalculations.computeSubscriptionSummaries(workspace.subscriptions, todayIso)
        val flaggedSubs = subSummaries.filter { it.isFlagged }
        val overview = MoneyCalculations.computeOverviewSummary(
            profile = profile,
            accounts = workspace.accounts,
            categories = workspace.categories,
            transactions = workspace.transactions,
            goals = workspace.goals,
            goalContributions = workspace.goalContributions,
            subscriptions = workspace.subscriptions,
            todayIso = todayIso
        )
        val report = MoneyCalculations.computeReportSummary(
            period = filters.reportPeriod,
            customStart = filters.customStartDate,
            customEnd = filters.customEndDate,
            transactions = workspace.transactions,
            categories = workspace.categories,
            todayIso = todayIso
        )
        val historyGroups = MoneyCalculations.buildHistoryGroups(
            transactions = workspace.transactions,
            categories = workspace.categories,
            filter = filters.historyFilter,
            query = filters.historyQuery,
            todayIso = todayIso
        )
        val checkinPrompt = if (overlay.checkinFeedbackText != null) {
            null
        } else {
            MoneyCalculations.buildCheckinPrompt(
                stepIndex = overlay.checkinStepIndex,
                flaggedSubscriptions = flaggedSubs,
                currencyCode = currencyCode
            )
        }

        MoneyUiState(
            userId = workspace.userId,
            currencyCode = currencyCode,
            activeTab = filters.activeTab,
            manageSection = filters.manageSection,
            historyFilter = filters.historyFilter,
            historyQuery = filters.historyQuery,
            reportPeriod = filters.reportPeriod,
            customStartDate = filters.customStartDate,
            customEndDate = filters.customEndDate,
            showOnboarding = overlay.showOnboarding,
            onboardingStep = overlay.onboardingStep,
            onboardingSelectedGoals = overlay.onboardingGoals,
            onboardingTrackingMethod = overlay.onboardingTrackingMethod,
            onboardingStartingBalanceInput = overlay.onboardingStartingBalanceInput,
            onboardingBudgetInput = overlay.onboardingBudgetInput,
            showCurrencyPicker = overlay.showCurrencyPicker,
            tourStepIndex = overlay.tourStepIndex,
            checkinStepIndex = overlay.checkinStepIndex,
            checkinFeedbackText = overlay.checkinFeedbackText,
            checkinPrompt = checkinPrompt,
            activeSheet = overlay.activeSheet,
            isAiDataAccessPermitted = repository.isAiDataAccessPermitted(profile),
            aiDataAccessTier = profile?.aiDataAccess ?: "full",
            aiAccessDecidedAt = profile?.aiAccessDecidedAt,
            hasActionableBadge = statusSlice.hasActionableBadge,
            syncStatus = statusSlice.syncStatus,
            pendingSyncCount = statusSlice.pendingSyncCount,
            toastMessage = overlay.toastMessage,
            workspace = workspace,
            overview = overview,
            accountSummaries = accountSummaries,
            goalSummaries = goalSummaries,
            subscriptionSummaries = subSummaries,
            reportSummary = report,
            historyGroups = historyGroups
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), MoneyUiState())

    init {
        observeTokenProviderSessions()
        viewModelScope.launch {
            repository.ensureStarterData(_activeUserId.value, defaultAppCurrency)
        }
        registerConnectivityReconnectObserver(application)
    }

    private fun observeTokenProviderSessions() {
        sessionObserverJob?.cancel()
        sessionObserverJob = viewModelScope.launch {
            tokenProvider.sessionState.collect { session ->
                handleSessionChange(session)
            }
        }
    }

    @Volatile
    private var lastHandledSession: AgentAuthSessionState? = null

    private suspend fun handleSessionChange(session: AgentAuthSessionState) {
        lastHandledSession = session
        val resolvedId = resolveUserId(session)
        val userChanged = _activeUserId.value != resolvedId
        if (userChanged) {
            debouncedSyncJob?.cancel()
            immediateSyncJob?.cancel()
            initializedOnboardingUserId = null
        }
        // Strictly NO silent reassignment of guest/local_user records to an authenticated account.
        _activeUserId.value = resolvedId
        repository.ensureStarterData(resolvedId, defaultAppCurrency)

        when (session) {
            is AgentAuthSessionState.AuthenticatedUser -> {
                if (resolvedId != MoneyRepository.LOCAL_USER_ID) {
                    val lastSync = syncMetadataStore.getLastSyncedAt(resolvedId)
                    val pending = repository.countPendingDirty(resolvedId)
                    _syncStatus.value = if (lastSync != null && pending == 0) {
                        MoneySyncStatus.Synced(lastSync, 0)
                    } else {
                        MoneySyncStatus.Idle
                    }
                    triggerImmediateSync()
                } else {
                    _syncStatus.value = MoneySyncStatus.LocalOnly
                }
            }
            is AgentAuthSessionState.Expired -> {
                val pending = repository.countPendingDirty(resolvedId)
                _syncStatus.value = MoneySyncStatus.AuthRequired(
                    reason = session.reason,
                    pendingCount = pending
                )
            }
            is AgentAuthSessionState.GuestSession,
            AgentAuthSessionState.Unauthenticated -> {
                _syncStatus.value = MoneySyncStatus.LocalOnly
            }
        }
    }

    /**
     * Synchronizes live auth changes from [com.example.agent.viewmodel.AgentViewModel] so sign-in,
     * sign-out, token refresh, or guest mode transitions take effect immediately without waiting for
     * an app restart.
     */
    fun onAuthSessionChanged(session: AgentAuthSessionState) {
        val provider = tokenProvider
        if (provider.sessionState.value != session && provider is ConfigurableAgentSessionTokenProvider) {
            runCatching {
                provider.updateSession(session)
            }.onFailure {
                // Keep state consistent if a malformed token appeared in an edge case
                viewModelScope.launch { handleSessionChange(session) }
            }
        } else if (lastHandledSession != session) {
            viewModelScope.launch { handleSessionChange(session) }
        }
    }

    fun syncDefaultCurrencyFromApp(currencyCode: String) {
        defaultAppCurrency = currencyCode.ifBlank { "USD" }
    }

    fun onEnterMoneyManager() {
        viewModelScope.launch {
            val uid = _activeUserId.value
            repository.ensureStarterData(uid, defaultAppCurrency)
            val profile = uiState.value.workspace?.profile
            if (initializedOnboardingUserId != uid) {
                initializedOnboardingUserId = uid
                if (profile == null || profile.onboardingCompletedAt == null) {
                    _onboardingStep.value = 0
                    _onboardingGoals.value = profile?.onboardingGoalsCsv
                        ?.split(",")?.map { it.trim() }?.filter { it.isNotEmpty() }?.toSet()
                        ?: emptySet()
                    _onboardingTrackingMethod.value = profile?.trackingMethod
                    _onboardingBudgetInput.value = profile?.monthlyBudgetCents?.let {
                        MoneyMath.centsToBigDecimal(it).stripTrailingZeros().toPlainString()
                    }.orEmpty()
                    _showOnboarding.value = true
                }
            }
            if (tokenProvider.sessionState.value is AgentAuthSessionState.AuthenticatedUser) {
                triggerImmediateSync()
            }
        }
    }

    fun syncNow() {
        val session = tokenProvider.sessionState.value
        if (session is AgentAuthSessionState.GuestSession || session is AgentAuthSessionState.Unauthenticated) {
            _syncStatus.value = MoneySyncStatus.LocalOnly
            showToast("Guest data stays on this device")
            return
        }
        triggerImmediateSync()
    }

    private fun scheduleMutationSync() {
        val session = tokenProvider.sessionState.value
        val uid = _activeUserId.value
        if (session !is AgentAuthSessionState.AuthenticatedUser || uid == MoneyRepository.LOCAL_USER_ID || uid.startsWith("guest:")) {
            if (session is AgentAuthSessionState.GuestSession || session is AgentAuthSessionState.Unauthenticated) {
                _syncStatus.value = MoneySyncStatus.LocalOnly
            }
            return
        }
        if (scheduleBackgroundSyncWork) {
            MoneySyncScheduler.enqueueConnectedSync(getApplication())
        }
        debouncedSyncJob?.cancel()
        debouncedSyncJob = viewModelScope.launch {
            delay(MUTATION_SYNC_DEBOUNCE_MS)
            executeSyncNow()
        }
    }

    private fun triggerImmediateSync() {
        debouncedSyncJob?.cancel()
        if (immediateSyncJob?.isActive == true) return
        immediateSyncJob = viewModelScope.launch {
            executeSyncNow()
        }
    }

    private suspend fun executeSyncNow() {
        val uid = _activeUserId.value
        val session = tokenProvider.sessionState.value
        if (session is AgentAuthSessionState.GuestSession ||
            session is AgentAuthSessionState.Unauthenticated ||
            uid == MoneyRepository.LOCAL_USER_ID ||
            uid.startsWith("guest:")
        ) {
            _syncStatus.value = MoneySyncStatus.LocalOnly
            return
        }

        val pendingBefore = repository.countPendingDirty(uid)
        _syncStatus.value = MoneySyncStatus.Syncing(pendingBefore)
        val outcome = syncEngine.syncUser(uid)
        // Guard against account switch mid-sync
        if (_activeUserId.value != uid) return

        _syncStatus.value = when (outcome) {
            is MoneySyncOutcome.Success ->
                MoneySyncStatus.Synced(lastSyncedAtIso = outcome.syncedAtIso, pendingCount = outcome.pendingCount)
            is MoneySyncOutcome.SkippedUnauthenticated ->
                if (outcome.isGuest) MoneySyncStatus.LocalOnly
                else MoneySyncStatus.AuthRequired(outcome.reason, outcome.pendingCount)
            is MoneySyncOutcome.AuthExpired ->
                MoneySyncStatus.AuthRequired(outcome.reason, outcome.pendingCount)
            is MoneySyncOutcome.Offline ->
                MoneySyncStatus.Offline(outcome.pendingCount)
            is MoneySyncOutcome.Error ->
                MoneySyncStatus.Error(outcome.message, outcome.pendingCount, outcome.isRetryable)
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
                    val status = _syncStatus.value
                    val hasPending = uiState.value.pendingSyncCount > 0
                    if ((wasNetworkUnavailable || status is MoneySyncStatus.Offline || status is MoneySyncStatus.Error || hasPending) &&
                        tokenProvider.sessionState.value is AgentAuthSessionState.AuthenticatedUser
                    ) {
                        wasNetworkUnavailable = false
                        triggerImmediateSync()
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

    @VisibleForTesting
    internal fun configureSyncForTest(
        testDao: com.example.money.data.db.MoneyDao,
        testTokenProvider: AgentSessionTokenProvider,
        testRemoteDataSource: MoneySupabaseRemoteDataSource,
        testMetadataStore: MoneySyncMetadataStore = MoneySyncMetadataStore(null),
        enableBackgroundWorkerScheduling: Boolean = false
    ) {
        dao = testDao
        repository = MoneyRepository(testDao)
        tokenProvider = testTokenProvider
        syncMetadataStore = testMetadataStore
        remoteDataSource = testRemoteDataSource
        syncEngine = MoneySyncEngine(
            dao = testDao,
            remote = testRemoteDataSource,
            metadataStore = testMetadataStore
        )
        scheduleBackgroundSyncWork = enableBackgroundWorkerScheduling
        lastHandledSession = null
        _daoVersion.value += 1
        observeTokenProviderSessions()
    }

    override fun onCleared() {
        super.onCleared()
        networkCallback?.let { cb ->
            runCatching {
                val cm = getApplication<Application>().getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                cm?.unregisterNetworkCallback(cb)
            }
        }
        networkCallback = null
    }

    fun selectTab(tab: MoneyTab) {
        _activeTab.value = tab
    }

    fun selectManageSection(section: MoneyManageSection) {
        _manageSection.value = section
    }

    fun openManageSection(section: MoneyManageSection) {
        _activeTab.value = MoneyTab.MANAGE
        _manageSection.value = section
    }

    fun setHistoryFilter(filter: MoneyHistoryFilter) {
        _historyFilter.value = filter
    }

    fun setHistoryQuery(query: String) {
        _historyQuery.value = query
    }

    fun setReportPeriod(period: MoneyReportPeriod) {
        _reportPeriod.value = period
    }

    fun setCustomDateRange(startIso: String, endIso: String) {
        if (MoneyDate.isValidIsoDate(startIso)) _customStartDate.value = startIso
        if (MoneyDate.isValidIsoDate(endIso)) _customEndDate.value = endIso
    }

    // -------- Onboarding & AI Consent --------

    fun toggleOnboardingGoal(key: String) {
        val current = _onboardingGoals.value
        _onboardingGoals.value = if (current.contains(key)) current - key else current + key
    }

    fun selectOnboardingTrackingMethod(key: String) {
        _onboardingTrackingMethod.value = key
    }

    fun setOnboardingStartingBalance(value: String) {
        _onboardingStartingBalanceInput.value = value
    }

    fun setOnboardingBudget(value: String) {
        _onboardingBudgetInput.value = value
    }

    fun nextOnboardingStep() {
        val current = _onboardingStep.value
        if (current == 3) {
            val uid = _activeUserId.value
            val startCents = MoneyMath.parseDecimalOrNull(_onboardingStartingBalanceInput.value)
                ?.let { MoneyMath.bigDecimalToCents(it) } ?: 0L
            val budgetCents = MoneyMath.parsePositiveDecimalOrNull(_onboardingBudgetInput.value)
                ?.let { MoneyMath.bigDecimalToCents(it) }
            val currency = uiState.value.currencyCode
            viewModelScope.launch {
                repository.saveOnboardingStep3Setup(
                    userId = uid,
                    goalKeys = _onboardingGoals.value.toList(),
                    trackingMethod = _onboardingTrackingMethod.value,
                    currencyCode = currency,
                    startingBalanceCents = startCents,
                    monthlyBudgetCents = budgetCents
                )
                scheduleMutationSync()
            }
        }
        if (current < 5) {
            _onboardingStep.value = current + 1
        }
    }

    fun previousOnboardingStep() {
        val current = _onboardingStep.value
        if (current > 0) {
            _onboardingStep.value = current - 1
        }
    }

    fun skipOnboarding() {
        viewModelScope.launch {
            repository.skipOnboarding(_activeUserId.value)
            scheduleMutationSync()
            _showOnboarding.value = false
            showToast("Finish setup anytime in Settings")
        }
    }

    fun finishOnboardingAndDecideAiAccess(tier: String, startTourAfter: Boolean) {
        viewModelScope.launch {
            repository.completeOnboardingWithAiConsent(_activeUserId.value, tier)
            scheduleMutationSync()
            _showOnboarding.value = false
            if (startTourAfter) {
                _activeTab.value = MoneyTab.OVERVIEW
                _tourStepIndex.value = 0
            }
        }
    }

    fun redoSetupQuestions() {
        _activeSheet.value = MoneySheetState.None
        _onboardingStep.value = 0
        _showOnboarding.value = true
    }

    // -------- Tour --------

    fun startTour() {
        _activeSheet.value = MoneySheetState.None
        _activeTab.value = MoneyTab.OVERVIEW
        _tourStepIndex.value = 0
    }

    fun advanceTour() {
        val current = _tourStepIndex.value ?: return
        val next = current + 1
        if (next >= 5) {
            finishTour()
            return
        }
        when (next) {
            0 -> _activeTab.value = MoneyTab.OVERVIEW
            2 -> _activeTab.value = MoneyTab.REPORTS
            3 -> {
                _activeTab.value = MoneyTab.MANAGE
                _manageSection.value = MoneyManageSection.CATEGORIES
            }
        }
        _tourStepIndex.value = next
    }

    fun skipTour() {
        finishTour()
    }

    private fun finishTour() {
        _tourStepIndex.value = null
        _activeTab.value = MoneyTab.OVERVIEW
        viewModelScope.launch {
            repository.markTourCompleted(_activeUserId.value)
            scheduleMutationSync()
        }
        showToast("You’re all set")
    }

    // -------- Currency & Settings --------

    fun openCurrencyPicker() {
        _showCurrencyPicker.value = true
    }

    fun closeCurrencyPicker() {
        _showCurrencyPicker.value = false
    }

    fun selectCurrency(code: String) {
        _showCurrencyPicker.value = false
        viewModelScope.launch {
            repository.updateCurrency(_activeUserId.value, code)
            scheduleMutationSync()
        }
    }

    fun updateMonthlyBudget(rawInput: String) {
        val cents = MoneyMath.parsePositiveDecimalOrNull(rawInput)
            ?.let { MoneyMath.bigDecimalToCents(it) }
        viewModelScope.launch {
            repository.updateMonthlyBudget(_activeUserId.value, cents)
            scheduleMutationSync()
        }
    }

    fun updateAiDataAccess(tier: String) {
        viewModelScope.launch {
            repository.updateAiDataAccess(_activeUserId.value, tier)
            scheduleMutationSync()
            val label = when (tier) {
                "full" -> "Full access"
                "summary" -> "Summary only"
                else -> "Turned off"
            }
            showToast("AI access: $label")
        }
    }

    // -------- Sheets --------

    fun openNewTransactionSheet() {
        _activeSheet.value = MoneySheetState.Transaction(null)
    }

    fun openEditTransactionSheet(tx: MoneyTransactionEntity) {
        _activeSheet.value = MoneySheetState.Transaction(tx)
    }

    fun openAccountSheet(summary: MoneyAccountSummary? = null) {
        _activeSheet.value = MoneySheetState.Account(
            existing = summary?.account,
            currentBalance = summary?.balance ?: MoneyMath.ZERO
        )
    }

    fun openGoalSheet(summary: MoneyGoalSummary? = null) {
        _activeSheet.value = MoneySheetState.Goal(
            existing = summary?.goal,
            savedAmount = summary?.savedAmount ?: MoneyMath.ZERO
        )
    }

    fun openSubscriptionSheet(summary: MoneySubscriptionSummary? = null) {
        _activeSheet.value = MoneySheetState.Subscription(
            existing = summary?.subscription,
            daysUnused = summary?.daysSinceLastUsed ?: 5
        )
    }

    fun openCategorySheet(category: MoneyCategoryEntity? = null, initialKind: String = "expense") {
        _activeSheet.value = MoneySheetState.Category(existing = category, initialKind = initialKind)
    }

    fun openSettingsSheet() {
        _activeSheet.value = MoneySheetState.Settings
    }

    fun dismissSheet() {
        _activeSheet.value = MoneySheetState.None
    }

    fun openOpeningBalancesFromSettings() {
        _activeSheet.value = MoneySheetState.None
        openManageSection(MoneyManageSection.ACCOUNTS)
    }

    // -------- CRUD Operations --------

    fun saveTransaction(
        existingId: String?,
        accountId: String,
        categoryId: String,
        kind: String,
        amountRaw: String,
        occurredOn: String,
        note: String
    ) {
        val decimal = MoneyMath.parsePositiveDecimalOrNull(amountRaw)
        if (decimal == null) {
            showToast("Enter a positive amount")
            return
        }
        viewModelScope.launch {
            val result = repository.saveTransaction(
                userId = _activeUserId.value,
                existingId = existingId,
                accountId = accountId,
                categoryId = categoryId,
                kind = kind,
                amountCents = MoneyMath.bigDecimalToCents(decimal),
                occurredOn = occurredOn,
                note = note
            )
            handleMutationResult(result, closeSheetOnSuccess = true)
        }
    }

    fun deleteTransaction(txId: String) {
        viewModelScope.launch {
            handleMutationResult(repository.softDeleteTransaction(txId), closeSheetOnSuccess = true)
        }
    }

    fun saveAccount(
        existingId: String?,
        name: String,
        type: String,
        openingBalanceRaw: String
    ) {
        val openingCents = MoneyMath.parseDecimalOrNull(openingBalanceRaw)
            ?.let { MoneyMath.bigDecimalToCents(it) } ?: 0L
        viewModelScope.launch {
            val result = repository.saveAccount(
                userId = _activeUserId.value,
                existingId = existingId,
                name = name,
                type = type,
                openingBalanceCents = openingCents
            )
            handleMutationResult(result, closeSheetOnSuccess = true)
        }
    }

    fun deleteAccount(accountId: String) {
        viewModelScope.launch {
            val result = repository.softDeleteAccount(_activeUserId.value, accountId)
            handleMutationResult(result, closeSheetOnSuccess = true)
        }
    }

    fun saveCategory(
        existingId: String?,
        name: String,
        icon: String,
        kind: String
    ) {
        viewModelScope.launch {
            val result = repository.saveCategory(
                userId = _activeUserId.value,
                existingId = existingId,
                name = name,
                icon = icon,
                kind = kind
            )
            handleMutationResult(result, closeSheetOnSuccess = true)
        }
    }

    fun deleteCategory(categoryId: String) {
        viewModelScope.launch {
            val result = repository.softDeleteCategory(_activeUserId.value, categoryId)
            handleMutationResult(result, closeSheetOnSuccess = true)
        }
    }

    fun saveGoal(
        existingId: String?,
        name: String,
        note: String,
        icon: String,
        targetRaw: String,
        targetDate: String?
    ) {
        val targetCents = MoneyMath.parsePositiveDecimalOrNull(targetRaw)
            ?.let { MoneyMath.bigDecimalToCents(it) } ?: 0L
        viewModelScope.launch {
            val result = repository.saveGoal(
                userId = _activeUserId.value,
                existingId = existingId,
                name = name,
                note = note,
                icon = icon,
                targetAmountCents = targetCents,
                targetDate = targetDate
            )
            handleMutationResult(result, closeSheetOnSuccess = true)
        }
    }

    fun addGoalContribution(
        goalSummary: MoneyGoalSummary,
        amountToAdd: BigDecimal,
        sourceAccountId: String?
    ) {
        val addCents = MoneyMath.bigDecimalToCents(amountToAdd)
        val currency = uiState.value.currencyCode
        viewModelScope.launch {
            val result = repository.addGoalContribution(
                userId = _activeUserId.value,
                goalId = goalSummary.goal.id,
                amountCents = addCents,
                accountId = sourceAccountId,
                currencyCode = currency,
                currentSavedCents = MoneyMath.bigDecimalToCents(goalSummary.savedAmount),
                targetAmountCents = goalSummary.goal.targetAmountCents
            )
            handleMutationResult(result, closeSheetOnSuccess = false)
            if (result is MoneyMutationResult.Success) {
                _activeSheet.value = MoneySheetState.Goal(
                    existing = goalSummary.goal,
                    savedAmount = goalSummary.savedAmount + amountToAdd
                )
            }
        }
    }

    fun deleteGoal(goalId: String) {
        viewModelScope.launch {
            handleMutationResult(repository.softDeleteGoal(goalId), closeSheetOnSuccess = true)
        }
    }

    fun saveSubscription(
        existingId: String?,
        name: String,
        amountRaw: String,
        cycle: String,
        nextDueOn: String,
        usedDaysAgo: Int
    ) {
        val amountCents = MoneyMath.parsePositiveDecimalOrNull(amountRaw)
            ?.let { MoneyMath.bigDecimalToCents(it) } ?: 0L
        viewModelScope.launch {
            val result = repository.saveSubscription(
                userId = _activeUserId.value,
                existingId = existingId,
                name = name,
                amountCents = amountCents,
                cycle = cycle,
                nextDueOn = nextDueOn,
                usedDaysAgo = usedDaysAgo
            )
            handleMutationResult(result, closeSheetOnSuccess = true)
        }
    }

    fun keepSubscription(subscriptionId: String) {
        viewModelScope.launch {
            handleMutationResult(repository.keepSubscription(subscriptionId), closeSheetOnSuccess = false)
        }
    }

    fun cancelSubscription(subscriptionId: String) {
        val currency = uiState.value.currencyCode
        viewModelScope.launch {
            handleMutationResult(
                repository.cancelSubscription(subscriptionId, currency),
                closeSheetOnSuccess = false
            )
        }
    }

    fun deleteSubscription(subscriptionId: String) {
        viewModelScope.launch {
            handleMutationResult(repository.softDeleteSubscription(subscriptionId), closeSheetOnSuccess = true)
        }
    }

    // -------- Check-in --------

    fun selectCheckinOption(prompt: MoneyCheckinPrompt, optionIndex: Int) {
        val option = prompt.options.getOrNull(optionIndex) ?: return
        _checkinStepIndex.value = prompt.stepIndex + 1
        _checkinFeedbackText.value = option.feedbackText
        viewModelScope.launch {
            repository.recordCheckinAnswer(
                userId = _activeUserId.value,
                questionKey = prompt.questionKey,
                answerKey = option.answerKey,
                subjectId = prompt.subjectId,
                usedDaysOverride = option.usedDaysOverride
            )
            scheduleMutationSync()
        }
    }

    fun advanceCheckinFeedback() {
        _checkinFeedbackText.value = null
    }

    // -------- Exports --------

    fun exportCsv(allData: Boolean = false) {
        val state = uiState.value
        val workspace = state.workspace ?: return
        val transactions = if (allData) {
            workspace.transactions
        } else {
            state.reportSummary?.periodTransactions ?: workspace.transactions
        }
        val prefix = if (allData) "dexcalc_money_all" else "dexcalc_money_${state.reportPeriod.label.lowercase()}"
        viewModelScope.launch {
            runCatching {
                val file = withContext(Dispatchers.IO) {
                    MoneyExporter.writeCsvFile(
                        context = getApplication(),
                        fileNamePrefix = prefix,
                        currencyCode = state.currencyCode,
                        transactions = transactions,
                        accounts = workspace.accounts,
                        categories = workspace.categories
                    )
                }
                MoneyExporter.shareExportedFile(
                    context = getApplication(),
                    file = file,
                    mimeType = "text/csv",
                    chooserTitle = if (allData) "Export all Money Manager data" else "Export CSV"
                )
            }.onSuccess {
                showToast(if (allData) "All data CSV ready" else "CSV ready")
            }.onFailure {
                showToast("Could not create CSV export")
            }
        }
    }

    fun exportPdf() {
        val state = uiState.value
        val workspace = state.workspace ?: return
        val report = state.reportSummary ?: return
        viewModelScope.launch {
            runCatching {
                val file = withContext(Dispatchers.IO) {
                    MoneyExporter.writePdfReportFile(
                        context = getApplication(),
                        fileNamePrefix = "dexcalc_money_${state.reportPeriod.label.lowercase()}",
                        currencyCode = state.currencyCode,
                        periodLabel = state.reportPeriod.label,
                        report = report,
                        accounts = workspace.accounts,
                        categories = workspace.categories
                    )
                }
                MoneyExporter.shareExportedFile(
                    context = getApplication(),
                    file = file,
                    mimeType = "application/pdf",
                    chooserTitle = "Export PDF report"
                )
            }.onSuccess {
                showToast("PDF report ready")
            }.onFailure {
                showToast("Could not create PDF report")
            }
        }
    }

    fun shareSummary() {
        val state = uiState.value
        val report = state.reportSummary ?: return
        val text = MoneyExporter.buildPlainTextSummary(
            currencyCode = state.currencyCode,
            periodLabel = state.reportPeriod.label,
            report = report
        )
        MoneyExporter.shareReportText(
            context = getApplication(),
            title = "Money Manager ${state.reportPeriod.label} Summary",
            text = text
        )
    }

    fun showToast(message: String) {
        _toastMessage.value = message
        viewModelScope.launch {
            delay(1800)
            if (_toastMessage.value == message) {
                _toastMessage.value = null
            }
        }
    }

    private fun handleMutationResult(result: MoneyMutationResult, closeSheetOnSuccess: Boolean) {
        when (result) {
            is MoneyMutationResult.Success -> {
                if (closeSheetOnSuccess) {
                    _activeSheet.value = MoneySheetState.None
                }
                showToast(result.message)
                scheduleMutationSync()
            }
            is MoneyMutationResult.Error -> {
                showToast(result.message)
            }
        }
    }

    private fun resolveUserId(session: AgentAuthSessionState): String = when (session) {
        is AgentAuthSessionState.AuthenticatedUser -> session.userId.ifBlank { MoneyRepository.LOCAL_USER_ID }
        is AgentAuthSessionState.GuestSession -> session.guestSessionId.ifBlank { MoneyRepository.LOCAL_USER_ID }
        is AgentAuthSessionState.Expired -> session.previousUserId?.takeIf { it.isNotBlank() } ?: MoneyRepository.LOCAL_USER_ID
        AgentAuthSessionState.Unauthenticated -> MoneyRepository.LOCAL_USER_ID
    }

    private fun initialSyncStatusFor(session: AgentAuthSessionState, userId: String): MoneySyncStatus = when (session) {
        is AgentAuthSessionState.AuthenticatedUser -> {
            if (userId == MoneyRepository.LOCAL_USER_ID) MoneySyncStatus.LocalOnly
            else syncMetadataStore.getLastSyncedAt(userId)?.let { MoneySyncStatus.Synced(it, 0) } ?: MoneySyncStatus.Idle
        }
        is AgentAuthSessionState.Expired -> MoneySyncStatus.AuthRequired(session.reason, 0)
        is AgentAuthSessionState.GuestSession,
        AgentAuthSessionState.Unauthenticated -> MoneySyncStatus.LocalOnly
    }

    companion object {
        private const val MUTATION_SYNC_DEBOUNCE_MS = 1_200L
    }
}
