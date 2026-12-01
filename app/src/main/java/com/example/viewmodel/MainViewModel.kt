package com.example.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.db.CalculationHistory
import com.example.data.db.DexCalcDatabase
import com.example.data.db.SavedCalculation
import com.example.data.preferences.UserSettings
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val db = DexCalcDatabase.getDatabase(application)
    private val historyDao = db.historyDao()
    private val savedDao = db.savedCalculationDao()
    private val planDao = db.planDao()
    private val planItemDao = db.planItemDao()
    private val planChecklistItemDao = db.planChecklistItemDao()
    private val scheduleDao = db.scheduleDao()
    val planRepository = com.example.data.repository.PlanRepository(planDao, planItemDao, planChecklistItemDao, savedDao)
    val reminderScheduler = com.example.reminder.AndroidReminderScheduler(application)
    val calendarRepository = com.example.data.repository.CalendarRepository(
        scheduleDao,
        planItemDao,
        planDao,
        savedDao,
        reminderScheduler = reminderScheduler,
        onDataChanged = {
            viewModelScope.launch {
                com.example.widget.DexCalcWidgetUpdater.updateAll(application)
            }
        }
    )
    val userSettings = UserSettings(application)

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _savedSearchQuery = MutableStateFlow("")
    val savedSearchQuery: StateFlow<String> = _savedSearchQuery.asStateFlow()

    private val _planSearchQuery = MutableStateFlow("")
    val planSearchQuery: StateFlow<String> = _planSearchQuery.asStateFlow()

    private val _planStatusFilter = MutableStateFlow<String?>(null) // null = ALL, "ACTIVE", "ARCHIVED"
    val planStatusFilter: StateFlow<String?> = _planStatusFilter.asStateFlow()

    // --- Phase 4 Calendar State ---
    private val _calendarSelectedDate = MutableStateFlow(getStartOfTodayMillis())
    val calendarSelectedDate: StateFlow<Long> = _calendarSelectedDate.asStateFlow()

    private val _calendarViewMode = MutableStateFlow(com.example.data.calendar.CalendarViewMode.MONTH)
    val calendarViewMode: StateFlow<com.example.data.calendar.CalendarViewMode> = _calendarViewMode.asStateFlow()

    private val _calendarSearchQuery = MutableStateFlow("")
    val calendarSearchQuery: StateFlow<String> = _calendarSearchQuery.asStateFlow()

    private val _calendarTypeFilter = MutableStateFlow<com.example.data.db.ScheduleType?>(null)
    val calendarTypeFilter: StateFlow<com.example.data.db.ScheduleType?> = _calendarTypeFilter.asStateFlow()

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    val selectedDayItems: StateFlow<List<com.example.data.calendar.CalendarItem>> = _calendarSelectedDate
        .flatMapLatest { dateMillis ->
            calendarRepository.observeSelectedDayItems(dateMillis)
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

    val calendarAllItems: StateFlow<List<com.example.data.calendar.CalendarItem>> = calendarRepository
        .observeAllUnifiedItems()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    val calendarAgendaGroups: StateFlow<List<com.example.data.calendar.AgendaGroup>> = combine(
        _calendarSearchQuery,
        _calendarTypeFilter
    ) { query, filter ->
        query to filter
    }.flatMapLatest { (query, filter) ->
        calendarRepository.observeAgendaGroups(query, filter)
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    val upcomingItems: StateFlow<List<com.example.data.calendar.CalendarItem>> = calendarRepository
        .observeUpcoming(4)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    val plansList: StateFlow<List<com.example.data.repository.PlanWithProgress>> = combine(
        _planSearchQuery,
        _planStatusFilter
    ) { query, filter ->
        query to filter
    }.flatMapLatest { (query, filter) ->
        planRepository.observePlansList(query, filter)
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    val activePlans: StateFlow<List<com.example.data.repository.PlanWithProgress>> = planRepository.observePlansList("", "ACTIVE")
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    val savedCalculationsList: StateFlow<List<SavedCalculation>> = _savedSearchQuery
        .flatMapLatest { query ->
            if (query.isBlank()) {
                savedDao.getAllSaved()
            } else {
                savedDao.searchSaved(query)
            }
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

    val recentSavedCalculations: StateFlow<List<SavedCalculation>> = savedDao.getRecentSaved(5)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

    // Holds calculation state for restoring inputs during Recalculate
    val restoredCalculationState = MutableStateFlow<SavedCalculation?>(null)

    val historyList: StateFlow<List<CalculationHistory>> = searchQuery
        .flatMapLatest { query ->
            if (query.isBlank()) {
                historyDao.getAllHistory()
            } else {
                historyDao.searchHistory(query)
            }
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

    val recentHistory: StateFlow<List<CalculationHistory>> = historyDao.getRecentHistory(5)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

    private val allHistoryRaw: Flow<List<CalculationHistory>> = historyDao.getAllHistory()

    val totalHistoryCount: StateFlow<Int> = allHistoryRaw
        .map { it.size }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = 0
        )

    val calculatorUsageCounts: StateFlow<Map<String, Int>> = allHistoryRaw
        .map { items ->
            items.groupingBy { it.calculatorType }.eachCount()
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyMap()
        )

    val favoriteHistory: StateFlow<List<CalculationHistory>> = historyDao.getFavoriteHistory()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

    val defaultCurrency: StateFlow<String> = userSettings.defaultCurrencyFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), "USD")

    val selectedTaxCountry: StateFlow<String> = userSettings.selectedTaxCountryFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), "Nigeria")

    val appLanguage: StateFlow<String> = userSettings.languageFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), com.example.util.LocaleHelper.getCurrentLanguageTag())

    val numberFormat: StateFlow<String> = userSettings.numberFormatFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), "1,234.56")

    val favoriteCalculators: StateFlow<Set<String>> = userSettings.favoriteCalculatorsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), setOf("CURRENCY", "SALARY", "TAX", "COMPOUND"))

    val lastCalcState: StateFlow<Pair<String?, String?>> = userSettings.lastCalculatorStateFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), Pair(null, null))

    val autoSaveCalculations: StateFlow<Boolean> = userSettings.autoSaveCalculationsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), true)

    val showWorkedExamples: StateFlow<Boolean> = userSettings.showWorkedExamplesFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), true)

    val showRecommendations: StateFlow<Boolean> = userSettings.showRecommendationsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), true)

    val rememberLastInputs: StateFlow<Boolean> = userSettings.rememberLastInputsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), true)

    val useDexNumericPad: StateFlow<Boolean> = userSettings.useDexNumericPadFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), true)

    val liveResultPreview: StateFlow<Boolean> = userSettings.liveResultPreviewFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

    val analyticsEnabled: StateFlow<Boolean> = userSettings.analyticsEnabledFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), true)

    val crashlyticsEnabled: StateFlow<Boolean> = userSettings.crashlyticsEnabledFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), true)

    val autoRefreshRates: StateFlow<Boolean> = userSettings.autoRefreshRatesFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), true)

    val themeMode: StateFlow<String> = userSettings.themeModeFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), "SYSTEM")

    val widgetHideAmounts: StateFlow<Boolean> = userSettings.widgetHideAmountsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

    val widgetSizes: StateFlow<Map<String, String>> = userSettings.widgetSizesFlow
        .stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5000),
            mapOf("upcoming" to "m", "today" to "m", "goals" to "m", "checklist" to "m")
        )

    // In-memory cache of the last calculation input signature per calculator type
    private val lastCalculationHashes = mutableMapOf<String, String>()
    // In-memory cache of the last saved history ID per calculator type
    private val lastSavedHistoryIdByCalc = mutableMapOf<String, Long>()

    fun setSearchQuery(query: String) {
        _searchQuery.value = query
    }

    /**
     * Executes or deduplicates a calculation for a specific calculator type.
     * Returns true if a NEW calculation was performed and saved (meaning ad counter & analytics should advance),
     * or false if inputs are unchanged (deduplicated: no duplicate history row, no ad counter increment).
     */
    fun processCalculation(
        calculatorType: String,
        calculatorTitle: String,
        inputSignature: String,
        inputsSummary: String,
        resultSummary: String,
        resultJson: String,
        onRecordIdReady: (Long) -> Unit
    ): Boolean {
        val previousHash = lastCalculationHashes[calculatorType]
        if (previousHash == inputSignature) {
            // Deduplicate! Same inputs -> do not create duplicate history record, do not increment ad counter.
            lastSavedHistoryIdByCalc[calculatorType]?.let { onRecordIdReady(it) }
            return false
        }

        // New unique calculation!
        lastCalculationHashes[calculatorType] = inputSignature
        viewModelScope.launch {
            val history = CalculationHistory(
                calculatorType = calculatorType,
                calculatorTitle = calculatorTitle,
                inputsJson = inputsSummary,
                resultSummary = resultSummary,
                resultJson = resultJson,
                isFavorite = false,
                inputState = inputSignature
            )
            val newId = historyDao.insert(history)
            lastSavedHistoryIdByCalc[calculatorType] = newId
            onRecordIdReady(newId)
            userSettings.saveLastCalculatorState(calculatorType, inputsSummary)
        }
        return true
    }

    fun saveCalculation(
        calculatorType: String,
        calculatorTitle: String,
        inputsJson: String,
        resultSummary: String,
        resultJson: String
    ) {
        viewModelScope.launch {
            val history = CalculationHistory(
                calculatorType = calculatorType,
                calculatorTitle = calculatorTitle,
                inputsJson = inputsJson,
                resultSummary = resultSummary,
                resultJson = resultJson
            )
            val newId = historyDao.insert(history)
            lastSavedHistoryIdByCalc[calculatorType] = newId
            userSettings.saveLastCalculatorState(calculatorType, inputsJson)
        }
    }

    fun setHistoryFavorite(id: Long, isFavorite: Boolean) {
        viewModelScope.launch {
            historyDao.updateFavorite(id, isFavorite)
        }
    }

    fun toggleHistoryFavorite(id: Long, currentFav: Boolean) {
        viewModelScope.launch {
            historyDao.updateFavorite(id, !currentFav)
        }
    }

    fun deleteHistoryItem(id: Long) {
        viewModelScope.launch {
            historyDao.deleteById(id)
        }
    }

    fun restoreHistoryItem(history: CalculationHistory) {
        viewModelScope.launch {
            historyDao.insert(history)
        }
    }

    fun deleteHistoryItems(ids: Set<Long>) {
        viewModelScope.launch {
            historyDao.deleteBatch(ids.toList())
        }
    }

    fun clearAllHistory() {
        viewModelScope.launch {
            historyDao.clearAll()
        }
    }

    fun setSavedSearchQuery(query: String) {
        _savedSearchQuery.value = query
    }

    fun saveCalculation(
        title: String,
        calculatorId: String,
        calculatorTitle: String,
        inputState: String,
        inputsSummary: String,
        resultState: String,
        resultSummary: String,
        currencyContext: String = "USD",
        onSaved: ((Long) -> Unit)? = null
    ) {
        viewModelScope.launch {
            val id = saveCalculationItem(
                title = title,
                calculatorId = calculatorId,
                calculatorTitle = calculatorTitle,
                inputState = inputState,
                inputsSummary = inputsSummary,
                resultState = resultState,
                resultSummary = resultSummary,
                currencyContext = currencyContext
            )
            onSaved?.invoke(id)
        }
    }

    suspend fun saveCalculationItem(
        title: String,
        calculatorId: String,
        calculatorTitle: String,
        inputState: String,
        inputsSummary: String,
        resultState: String,
        resultSummary: String,
        currencyContext: String
    ): Long {
        val item = SavedCalculation(
            title = title.ifBlank { "$calculatorTitle Calculation" },
            calculatorId = calculatorId,
            calculatorTitle = calculatorTitle,
            inputState = inputState,
            inputsSummary = inputsSummary,
            resultState = resultState,
            resultSummary = resultSummary,
            currencyContext = currencyContext
        )
        val id = savedDao.insert(item)
        com.example.telemetry.DexAnalytics.logEvent("calculation_saved", android.os.Bundle().apply {
            putString("calculator_type", calculatorId)
        })
        return id
    }

    fun updateSavedCalculation(saved: SavedCalculation) {
        viewModelScope.launch {
            savedDao.update(saved.copy(updatedAt = System.currentTimeMillis()))
        }
    }

    fun renameSavedCalculation(id: Long, newTitle: String, calculatorType: String = "") {
        viewModelScope.launch {
            savedDao.rename(id, newTitle)
            com.example.telemetry.DexAnalytics.logEvent("saved_calculation_renamed", android.os.Bundle().apply {
                if (calculatorType.isNotBlank()) putString("calculator_type", calculatorType)
            })
        }
    }

    suspend fun duplicateSavedCalculation(id: Long): Long? {
        val original = savedDao.getById(id) ?: return null
        val copy = original.copy(
            id = 0,
            title = "${original.title} Copy",
            createdAt = System.currentTimeMillis(),
            updatedAt = System.currentTimeMillis()
        )
        val newId = savedDao.insert(copy)
        com.example.telemetry.DexAnalytics.logEvent("saved_calculation_duplicated", android.os.Bundle().apply {
            putString("calculator_type", original.calculatorId)
        })
        return newId
    }

    fun deleteSavedCalculation(id: Long, calculatorType: String = "") {
        viewModelScope.launch {
            savedDao.deleteById(id)
            com.example.telemetry.DexAnalytics.logEvent("saved_calculation_deleted", android.os.Bundle().apply {
                if (calculatorType.isNotBlank()) putString("calculator_type", calculatorType)
            })
        }
    }

    suspend fun getSavedCalculation(id: Long): SavedCalculation? {
        val item = savedDao.getById(id)
        if (item != null) {
            com.example.telemetry.DexAnalytics.logEvent("saved_calculation_opened", android.os.Bundle().apply {
                putString("calculator_type", item.calculatorId)
            })
        }
        return item
    }

    fun prepareRecalculate(saved: SavedCalculation) {
        restoredCalculationState.value = saved
        com.example.telemetry.DexAnalytics.logEvent("saved_calculation_recalculated", android.os.Bundle().apply {
            putString("calculator_type", saved.calculatorId)
        })
    }

    fun prepareRepeatHistory(history: CalculationHistory): String {
        val calcInfo = com.example.data.CalculatorRegistry.getInfo(history.calculatorType)
        if (history.inputState.isNotBlank()) {
            restoredCalculationState.value = SavedCalculation(
                id = history.id,
                title = history.calculatorTitle,
                calculatorId = history.calculatorType,
                calculatorTitle = history.calculatorTitle,
                inputState = history.inputState,
                inputsSummary = history.inputsJson,
                resultState = history.resultJson,
                resultSummary = history.resultSummary
            )
        } else {
            restoredCalculationState.value = null
        }
        com.example.telemetry.DexAnalytics.logEvent("history_calculation_repeated", android.os.Bundle().apply {
            putString("calculator_type", history.calculatorType)
        })
        return calcInfo.route
    }

    fun clearRestoredCalculationState() {
        restoredCalculationState.value = null
    }

    fun setDefaultCurrency(currencyCode: String) {
        viewModelScope.launch {
            userSettings.setDefaultCurrency(currencyCode)
        }
    }

    fun setTaxCountry(country: String) {
        viewModelScope.launch {
            userSettings.setTaxCountry(country)
        }
    }

    fun setAppLanguage(languageTag: String) {
        viewModelScope.launch {
            userSettings.setLanguage(languageTag)
            com.example.util.LocaleHelper.applyLanguage(getApplication(), languageTag)
        }
    }

    fun setNumberFormat(format: String) {
        viewModelScope.launch {
            userSettings.setNumberFormat(format)
        }
    }

    fun setAutoSaveCalculations(enabled: Boolean) {
        viewModelScope.launch {
            userSettings.setAutoSaveCalculations(enabled)
        }
    }

    fun setShowWorkedExamples(enabled: Boolean) {
        viewModelScope.launch {
            userSettings.setShowWorkedExamples(enabled)
        }
    }

    fun setShowRecommendations(enabled: Boolean) {
        viewModelScope.launch {
            userSettings.setShowRecommendations(enabled)
        }
    }

    fun setRememberLastInputs(enabled: Boolean) {
        viewModelScope.launch {
            userSettings.setRememberLastInputs(enabled)
        }
    }

    fun setUseDexNumericPad(enabled: Boolean) {
        viewModelScope.launch {
            userSettings.setUseDexNumericPad(enabled)
        }
    }

    fun setLiveResultPreview(enabled: Boolean) {
        viewModelScope.launch {
            userSettings.setLiveResultPreview(enabled)
        }
    }

    fun setAnalyticsEnabled(enabled: Boolean) {
        viewModelScope.launch {
            userSettings.setAnalyticsEnabled(enabled)
            com.example.telemetry.DexAnalytics.setAnalyticsCollectionEnabled(enabled)
        }
    }

    fun setCrashlyticsEnabled(enabled: Boolean) {
        viewModelScope.launch {
            userSettings.setCrashlyticsEnabled(enabled)
            com.example.telemetry.DexCrashlytics.setCrashlyticsCollectionEnabled(enabled)
        }
    }

    fun setAutoRefreshRates(enabled: Boolean) {
        viewModelScope.launch {
            userSettings.setAutoRefreshRates(enabled)
        }
    }

    fun toggleFavoriteCalculator(calcType: String) {
        viewModelScope.launch {
            userSettings.toggleFavoriteCalculator(calcType)
        }
    }

    fun setThemeMode(mode: String) {
        viewModelScope.launch {
            userSettings.setThemeMode(mode)
            refreshWidgets()
        }
    }

    fun setWidgetHideAmounts(enabled: Boolean) {
        viewModelScope.launch {
            userSettings.setWidgetHideAmounts(enabled)
            refreshWidgets()
        }
    }

    fun setWidgetSize(widgetId: String, sizeKey: String) {
        viewModelScope.launch {
            userSettings.setWidgetSize(widgetId, sizeKey)
        }
    }

    // --- Phase 3: Plans System Methods ---

    fun setPlanSearchQuery(query: String) {
        _planSearchQuery.value = query
    }

    fun setPlanStatusFilter(filter: String?) {
        _planStatusFilter.value = filter
    }

    private fun refreshWidgets() {
        viewModelScope.launch {
            com.example.widget.DexCalcWidgetUpdater.updateAll(getApplication())
        }
    }

    fun createPlan(
        title: String,
        description: String = "",
        type: String = com.example.data.db.PlanType.FINANCIAL_PLAN.name,
        onCreated: (Long) -> Unit
    ) {
        viewModelScope.launch {
            val id = planRepository.createPlan(title, description, type)
            com.example.telemetry.DexAnalytics.logEvent("plan_created", android.os.Bundle().apply {
                putString("plan_type", type)
            })
            refreshWidgets()
            onCreated(id)
        }
    }

    fun renamePlan(planId: Long, newTitle: String) {
        viewModelScope.launch {
            planRepository.renamePlan(planId, newTitle)
            com.example.telemetry.DexAnalytics.logEvent("plan_renamed", android.os.Bundle())
            refreshWidgets()
        }
    }

    fun archivePlan(planId: Long) {
        viewModelScope.launch {
            planRepository.updatePlanStatus(planId, com.example.data.db.PlanStatus.ARCHIVED)
            com.example.telemetry.DexAnalytics.logEvent("plan_archived", android.os.Bundle())
            refreshWidgets()
        }
    }

    fun unarchivePlan(planId: Long) {
        viewModelScope.launch {
            planRepository.updatePlanStatus(planId, com.example.data.db.PlanStatus.ACTIVE)
            refreshWidgets()
        }
    }

    fun deletePlan(planId: Long) {
        viewModelScope.launch {
            planRepository.deletePlan(planId)
            com.example.telemetry.DexAnalytics.logEvent("plan_deleted", android.os.Bundle())
            refreshWidgets()
        }
    }

    fun getPlanDetail(planId: Long): Flow<com.example.data.repository.PlanDetailData?> {
        return planRepository.getPlanDetail(planId)
    }

    fun addNoteToPlan(planId: Long, title: String, body: String) {
        viewModelScope.launch {
            planRepository.addNote(planId, title, body)
            com.example.telemetry.DexAnalytics.logEvent("plan_item_added", android.os.Bundle().apply {
                putString("item_type", "NOTE")
            })
        }
    }

    fun updateNoteInPlan(itemId: Long, planId: Long, title: String, body: String) {
        viewModelScope.launch {
            planRepository.updateNote(itemId, planId, title, body)
        }
    }

    fun addChecklistToPlan(planId: Long, title: String, initialItems: List<String>) {
        viewModelScope.launch {
            planRepository.addChecklist(planId, title, initialItems)
            com.example.telemetry.DexAnalytics.logEvent("plan_item_added", android.os.Bundle().apply {
                putString("item_type", "CHECKLIST")
            })
            refreshWidgets()
        }
    }

    fun addChecklistItem(planId: Long, parentItemId: Long, text: String) {
        viewModelScope.launch {
            planRepository.addChecklistItem(planId, parentItemId, text)
            refreshWidgets()
        }
    }

    fun toggleChecklistItem(checklistId: Long, planId: Long, completed: Boolean) {
        viewModelScope.launch {
            planRepository.toggleChecklistItem(checklistId, planId, completed)
            com.example.telemetry.DexAnalytics.logEvent("plan_item_completed", android.os.Bundle().apply {
                putString("item_type", "CHECKLIST_ITEM")
            })
            refreshWidgets()
        }
    }

    fun deleteChecklistItem(checklistId: Long, planId: Long) {
        viewModelScope.launch {
            planRepository.deleteChecklistItem(checklistId, planId)
            refreshWidgets()
        }
    }

    fun addTaskToPlan(planId: Long, title: String, description: String = "", dueDate: Long? = null) {
        viewModelScope.launch {
            planRepository.addTask(planId, title, description, dueDate)
            com.example.telemetry.DexAnalytics.logEvent("plan_item_added", android.os.Bundle().apply {
                putString("item_type", "TASK")
            })
            refreshWidgets()
        }
    }

    fun toggleTask(taskId: Long, planId: Long, completed: Boolean) {
        viewModelScope.launch {
            planRepository.toggleTask(taskId, planId, completed)
            com.example.telemetry.DexAnalytics.logEvent("plan_item_completed", android.os.Bundle().apply {
                putString("item_type", "TASK")
            })
            refreshWidgets()
        }
    }

    fun updateTaskInPlan(taskId: Long, planId: Long, title: String, description: String, dueDate: Long?) {
        viewModelScope.launch {
            planRepository.updateTask(taskId, planId, title, description, dueDate)
            refreshWidgets()
        }
    }

    fun addCalculationToPlan(planId: Long, savedCalculationId: Long, onAdded: (() -> Unit)? = null) {
        viewModelScope.launch {
            planRepository.addCalculationReference(planId, savedCalculationId)
            com.example.telemetry.DexAnalytics.logEvent("saved_calculation_added_to_plan", android.os.Bundle())
            refreshWidgets()
            onAdded?.invoke()
        }
    }

    fun addMetricToPlan(planId: Long, label: String, value: String, unit: String = "") {
        viewModelScope.launch {
            planRepository.addMetric(planId, label, value, unit)
            com.example.telemetry.DexAnalytics.logEvent("plan_item_added", android.os.Bundle().apply {
                putString("item_type", "METRIC")
            })
            refreshWidgets()
        }
    }

    fun updateMetricInPlan(itemId: Long, planId: Long, label: String, value: String, unit: String) {
        viewModelScope.launch {
            planRepository.updateMetric(itemId, planId, label, value, unit)
            refreshWidgets()
        }
    }

    fun deletePlanItem(itemId: Long, planId: Long) {
        viewModelScope.launch {
            planRepository.deleteItem(itemId, planId)
            refreshWidgets()
        }
    }

    // --- Phase 4: Calendar & Scheduling Methods ---

    fun setCalendarSelectedDate(dateMillis: Long) {
        _calendarSelectedDate.value = getStartOfDayMillis(dateMillis)
        com.example.telemetry.DexAnalytics.logEvent("calendar_date_selected", android.os.Bundle())
    }

    fun setCalendarViewMode(mode: com.example.data.calendar.CalendarViewMode) {
        _calendarViewMode.value = mode
        com.example.telemetry.DexAnalytics.logEvent("calendar_view_changed", android.os.Bundle().apply {
            putString("view_mode", mode.name)
        })
    }

    fun setCalendarSearchQuery(query: String) {
        _calendarSearchQuery.value = query
        if (query.length >= 3) {
            com.example.telemetry.DexAnalytics.logEvent("schedule_search", android.os.Bundle())
        }
    }

    fun setCalendarTypeFilter(type: com.example.data.db.ScheduleType?) {
        _calendarTypeFilter.value = type
        if (type != null) {
            com.example.telemetry.DexAnalytics.logEvent("schedule_type_selected", android.os.Bundle().apply {
                putString("schedule_type", type.name)
            })
        }
    }

    fun createScheduleEntry(
        type: com.example.data.db.ScheduleType,
        title: String,
        description: String = "",
        startAt: Long,
        endAt: Long? = null,
        allDay: Boolean = false,
        recurrence: String = "NONE",
        recurrenceInterval: Int = 1,
        recurrenceEndAt: Long? = null,
        recurrenceOccurrences: Int? = null,
        linkedPlanId: Long? = null,
        linkedPlanItemId: Long? = null,
        linkedSavedCalculationId: Long? = null,
        amount: Double? = null,
        currencyCode: String? = null,
        category: String? = null,
        reminderOffsetMinutes: Int? = null,
        onCreated: ((Long) -> Unit)? = null
    ) {
        viewModelScope.launch {
            val id = calendarRepository.createScheduleEntry(
                type = type,
                title = title,
                description = description,
                startAt = startAt,
                endAt = endAt,
                allDay = allDay,
                recurrence = recurrence,
                recurrenceInterval = recurrenceInterval,
                recurrenceEndAt = recurrenceEndAt,
                recurrenceOccurrences = recurrenceOccurrences,
                linkedPlanId = linkedPlanId,
                linkedPlanItemId = linkedPlanItemId,
                linkedSavedCalculationId = linkedSavedCalculationId,
                amount = amount,
                currencyCode = currencyCode,
                category = category,
                reminderOffsetMinutes = reminderOffsetMinutes
            )
            com.example.telemetry.DexAnalytics.logEvent("schedule_created", android.os.Bundle().apply {
                putString("type", type.name)
                putBoolean("is_recurring", recurrence != "NONE")
                putBoolean("has_plan_link", linkedPlanId != null)
                putBoolean("has_calc_link", linkedSavedCalculationId != null)
            })
            onCreated?.invoke(id)
        }
    }

    fun updateScheduleEntry(entry: com.example.data.db.ScheduleEntry, onUpdated: (() -> Unit)? = null) {
        viewModelScope.launch {
            calendarRepository.updateScheduleEntry(entry)
            com.example.telemetry.DexAnalytics.logEvent("schedule_updated", android.os.Bundle().apply {
                putString("type", entry.type)
            })
            onUpdated?.invoke()
        }
    }

    fun updateScheduleReminder(scheduleId: Long, reminderOffsetMinutes: Int?, onUpdated: (() -> Unit)? = null) {
        viewModelScope.launch {
            calendarRepository.updateScheduleReminder(scheduleId, reminderOffsetMinutes)
            com.example.telemetry.DexAnalytics.logEvent("schedule_reminder_updated", android.os.Bundle().apply {
                putInt("offset_minutes", reminderOffsetMinutes ?: -1)
            })
            onUpdated?.invoke()
        }
    }

    fun deleteScheduleEntry(id: Long, onDeleted: (() -> Unit)? = null) {
        viewModelScope.launch {
            calendarRepository.deleteScheduleEntry(id)
            com.example.telemetry.DexAnalytics.logEvent("schedule_deleted", android.os.Bundle())
            onDeleted?.invoke()
        }
    }

    fun toggleCalendarItemCompletion(item: com.example.data.calendar.CalendarItem, completed: Boolean) {
        viewModelScope.launch {
            when (item.source) {
                com.example.data.calendar.CalendarItemSource.SCHEDULE_ENTRY -> {
                    calendarRepository.toggleScheduleCompletion(item.rawId, completed)
                }
                com.example.data.calendar.CalendarItemSource.PLAN_TASK -> {
                    calendarRepository.togglePlanTaskCompletion(item.rawId, completed)
                }
            }
            com.example.telemetry.DexAnalytics.logEvent("schedule_completed", android.os.Bundle().apply {
                putBoolean("completed", completed)
                putString("source", item.source.name)
            })
        }
    }

    fun updatePlanTaskDueDate(planItemId: Long, newDueDate: Long) {
        viewModelScope.launch {
            calendarRepository.updatePlanTaskDueDate(planItemId, newDueDate)
        }
    }

    fun deletePlanTask(planItemId: Long, onDeleted: (() -> Unit)? = null) {
        viewModelScope.launch {
            calendarRepository.deletePlanTask(planItemId)
            onDeleted?.invoke()
        }
    }

    suspend fun getCalendarItemById(compoundId: String): com.example.data.calendar.CalendarItem? {
        return calendarRepository.getCalendarItemById(compoundId)
    }

    fun getCalendarItemsForPlan(planId: Long): kotlinx.coroutines.flow.Flow<List<com.example.data.calendar.CalendarItem>> {
        return calendarRepository.observeEntriesForPlan(planId)
    }

    fun getCalendarItemsForSavedCalculation(savedCalcId: Long): kotlinx.coroutines.flow.Flow<List<com.example.data.calendar.CalendarItem>> {
        return calendarRepository.observeEntriesForSavedCalculation(savedCalcId)
    }

    companion object {
        fun getStartOfTodayMillis(): Long {
            return getStartOfDayMillis(System.currentTimeMillis())
        }

        fun getStartOfDayMillis(millis: Long): Long {
            return java.util.Calendar.getInstance().apply {
                timeInMillis = millis
                set(java.util.Calendar.HOUR_OF_DAY, 0)
                set(java.util.Calendar.MINUTE, 0)
                set(java.util.Calendar.SECOND, 0)
                set(java.util.Calendar.MILLISECOND, 0)
            }.timeInMillis
        }
    }
}
