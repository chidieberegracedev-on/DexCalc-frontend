package com.example.agent.executor

import android.content.Context
import com.example.agent.model.AgentApprovalRequest
import com.example.agent.model.AgentToolRequest
import com.example.agent.model.AgentToolResult
import com.example.agent.registry.AgentLocalToolRegistry
import com.example.agent.registry.ToolValidationResult
import com.example.data.CalculatorRegistry
import com.example.data.calendar.formatRecurrenceSummary
import com.example.data.currency.CurrencyRepository
import com.example.data.db.CalculationHistory
import com.example.data.db.CalculationHistoryDao
import com.example.data.db.PlanStatus
import com.example.data.db.PlanType
import com.example.data.db.SavedCalculation
import com.example.data.db.SavedCalculationDao
import com.example.data.db.ScheduleDao
import com.example.data.db.ScheduleType
import com.example.data.preferences.UserSettings
import com.example.data.repository.CalendarRepository
import com.example.data.repository.PlanRepository
import com.example.data.tax.TaxEngine
import com.example.engine.BreakEvenEngine
import com.example.engine.BusinessLoanEngine
import com.example.engine.CompoundInterestEngine
import com.example.engine.DiscountEngine
import com.example.engine.MortgageEngine
import com.example.engine.PercentageEngine
import com.example.engine.PercentageMode
import com.example.engine.ProfitMarginEngine
import com.example.engine.RoiEngine
import com.example.engine.SalaryEngine
import com.example.engine.SmartResult
import com.example.reminder.AndroidReminderScheduler
import com.example.ui.navigation.NavRoutes
import com.example.ui.screens.requestOrOpenNotificationPermission
import com.example.widget.DexCalcWidgetUpdater
import kotlinx.coroutines.flow.first
import java.util.concurrent.ConcurrentHashMap

/**
 * Executes allowlisted local DexCalc tools against the existing Room repositories,
 * preferences, system schedulers, and all 11 calculation engines.
 */
class AgentToolExecutor(
    private val context: Context,
    private val historyDao: CalculationHistoryDao,
    private val savedCalculationDao: SavedCalculationDao,
    private val scheduleDao: ScheduleDao,
    private val planRepository: PlanRepository,
    private val calendarRepository: CalendarRepository,
    private val userSettings: UserSettings,
    private val reminderScheduler: AndroidReminderScheduler = AndroidReminderScheduler(context),
    private val onNavigateCallback: ((String) -> Unit)? = null
) {

    /**
     * In-memory idempotency cache keyed by `idempotencyKey ?: requestId`.
     * Prevents duplicate side effects when `/continue` or tool execution is retried.
     */
    private val idempotencyCache = ConcurrentHashMap<String, AgentToolResult>()

    fun clearIdempotencyCache() {
        idempotencyCache.clear()
    }

    /**
     * Builds an [AgentApprovalRequest] when a tool requires explicit user confirmation.
     */
    fun createApprovalRequest(runId: String, request: AgentToolRequest): AgentApprovalRequest {
        val definition = AgentLocalToolRegistry.getTool(request.toolId)
        val title = definition?.title ?: "Confirm Action"
        val description = request.reason ?: definition?.description ?: "Confirm this sensitive operation."
        val impact = when (request.toolId) {
            "plan.delete" -> "Permanently deletes Plan #${request.arguments["planId"]} and all its tasks, notes, and checklists."
            "saved.delete" -> "Permanently deletes Saved Calculation #${request.arguments["savedCalculationId"]}."
            "history.delete" -> if (request.arguments["clearAll"] == true) {
                "Permanently clears all calculation history records."
            } else {
                "Permanently deletes Calculation History record #${request.arguments["historyId"]}."
            }
            "calendar.delete_item" -> "Permanently deletes Calendar Schedule '${request.arguments["scheduleId"]}' and cancels its alarms."
            else -> "Executes ${request.toolId} on local device data."
        }

        return AgentApprovalRequest(
            approvalId = "approval_${request.requestId}",
            runId = runId,
            toolRequest = request,
            title = title,
            description = description,
            impactSummary = impact
        )
    }

    /**
     * Validates and executes [request].
     *
     * @param isApprovedByUser Must be `true` when executing a destructive/sensitive tool or a tool
     *                         marked `requiresApproval = true`.
     */
    suspend fun execute(
        request: AgentToolRequest,
        isApprovedByUser: Boolean = false
    ): AgentToolResult {
        val cacheKey = (request.idempotencyKey?.takeIf { it.isNotBlank() } ?: request.requestId).trim()
        if (cacheKey.isNotEmpty()) {
            val cached = idempotencyCache[cacheKey]
            if (cached != null && cached.status != AgentToolResult.STATUS_AWAITING_APPROVAL) {
                return cached.copy(
                    status = AgentToolResult.STATUS_DEDUPLICATED,
                    fromIdempotencyCache = true
                )
            }
        }

        // 1. Validate tool allowlist & schema
        when (val validation = AgentLocalToolRegistry.validateRequest(request.toolId, request.arguments)) {
            is ToolValidationResult.UnauthorizedTool -> {
                return AgentToolResult(
                    requestId = request.requestId,
                    toolId = request.toolId,
                    status = AgentToolResult.STATUS_REJECTED_UNAUTHORIZED,
                    errorCode = "UNAUTHORIZED_TOOL",
                    errorMessage = "Tool '${validation.toolId}' is not in the DexCalc Android allowlist."
                )
            }
            is ToolValidationResult.InvalidArguments -> {
                return AgentToolResult(
                    requestId = request.requestId,
                    toolId = request.toolId,
                    status = AgentToolResult.STATUS_ERROR,
                    errorCode = "INVALID_ARGUMENTS",
                    errorMessage = validation.errors.joinToString("; ")
                )
            }
            is ToolValidationResult.Valid -> Unit
        }

        val definition = AgentLocalToolRegistry.getTool(request.toolId)!!

        // 2. Enforce approval gate for destructive/sensitive tools
        if ((definition.requiresApproval || request.requiresApproval) && !isApprovedByUser) {
            return AgentToolResult(
                requestId = request.requestId,
                toolId = request.toolId,
                status = AgentToolResult.STATUS_AWAITING_APPROVAL,
                errorCode = "USER_APPROVAL_REQUIRED",
                errorMessage = "Tool '${request.toolId}' requires explicit user confirmation before execution."
            )
        }

        // 3. Dispatch to existing local repositories & calculation engines
        return try {
            val outputMap = dispatchValidatedTool(request.toolId, request.arguments)
            val result = AgentToolResult(
                requestId = request.requestId,
                toolCallId = request.effectiveToolCallId,
                toolId = request.toolId,
                status = AgentToolResult.STATUS_SUCCESS,
                output = outputMap
            )
            if (cacheKey.isNotEmpty()) {
                idempotencyCache[cacheKey] = result
            }
            result
        } catch (e: ToolExecutionCodedException) {
            AgentToolResult(
                requestId = request.requestId,
                toolCallId = request.effectiveToolCallId,
                toolId = request.toolId,
                status = AgentToolResult.STATUS_ERROR,
                errorCode = e.errorCode,
                errorMessage = e.message
            )
        } catch (e: Exception) {
            AgentToolResult(
                requestId = request.requestId,
                toolCallId = request.effectiveToolCallId,
                toolId = request.toolId,
                status = AgentToolResult.STATUS_ERROR,
                errorCode = "EXECUTION_FAILED",
                errorMessage = e.message ?: "Unexpected error executing ${request.toolId}"
            )
        }
    }

    private class ToolExecutionCodedException(
        val errorCode: String,
        override val message: String
    ) : IllegalStateException(message)

    private suspend fun dispatchValidatedTool(
        toolId: String,
        args: Map<String, Any?>
    ): Map<String, Any?> {
        return when (toolId) {
            // ----------------------------------------------------------------
            // GROUP 1: APPLICATION & NAVIGATION
            // ----------------------------------------------------------------
            "app.navigate" -> {
                val route = args.requireString("route")
                onNavigateCallback?.invoke(route)
                mapOf("navigatedTo" to route)
            }
            "app.open_calculator" -> {
                val calcId = args.requireString("calculatorId")
                val info = CalculatorRegistry.allCalculators.find { it.key.equals(calcId, ignoreCase = true) }
                    ?: throw IllegalArgumentException("Unknown calculatorId: $calcId")
                val savedId = args.optionalLong("savedCalculationId")
                onNavigateCallback?.invoke(info.route)
                mapOf(
                    "calculatorId" to info.key,
                    "route" to info.route,
                    "restoredSavedCalculationId" to savedId
                )
            }
            "app.search" -> {
                val query = args.requireString("query").trim()
                val limit = (args.optionalInt("limit") ?: 10).coerceIn(1, 50)
                val calculators = CalculatorRegistry.allCalculators.filter {
                    it.key.contains(query, ignoreCase = true) ||
                        it.route.contains(query, ignoreCase = true)
                }.take(limit).map { mapOf("calculatorId" to it.key, "route" to it.route) }

                val saved = savedCalculationDao.searchSaved(query).first().take(limit).map {
                    mapOf("id" to it.id, "title" to it.title, "calculatorId" to it.calculatorId, "resultSummary" to it.resultSummary)
                }
                val history = historyDao.getAllHistory().first().filter {
                    it.calculatorTitle.contains(query, true) ||
                        it.inputsJson.contains(query, true) ||
                        it.resultSummary.contains(query, true)
                }.take(limit).map {
                    mapOf("id" to it.id, "calculatorType" to it.calculatorType, "resultSummary" to it.resultSummary)
                }
                val plans = planRepository.observePlansList(searchQuery = query, statusFilter = null).first().take(limit).map {
                    mapOf("id" to it.plan.id, "title" to it.plan.title, "type" to it.plan.type, "progress" to it.progressFraction)
                }
                val schedules = calendarRepository.observeAllUnifiedItems().first().filter {
                    it.title.contains(query, true) ||
                        it.description.contains(query, true) ||
                        (it.category?.contains(query, true) == true)
                }.take(limit).map {
                    mapOf("id" to it.id, "title" to it.title, "type" to it.type.name, "startAt" to it.startAt)
                }

                mapOf(
                    "query" to query,
                    "calculators" to calculators,
                    "savedCalculations" to saved,
                    "history" to history,
                    "plans" to plans,
                    "schedules" to schedules
                )
            }
            "app.open_item" -> {
                val itemType = args.requireString("itemType")
                val itemId = args.requireString("itemId")
                val route = when (itemType) {
                    "PLAN" -> NavRoutes.planDetailRoute(itemId.toLong())
                    "SAVED_CALCULATION" -> NavRoutes.savedCalculationDetailRoute(itemId.toLong())
                    "SCHEDULE" -> NavRoutes.scheduleDetailRoute(itemId)
                    else -> throw IllegalArgumentException("Unsupported itemType: $itemType")
                }
                onNavigateCallback?.invoke(route)
                mapOf("itemType" to itemType, "itemId" to itemId, "route" to route)
            }
            "app.get_capabilities" -> {
                val defaultCurrency = userSettings.defaultCurrencyFlow.first()
                val taxCountry = userSettings.selectedTaxCountryFlow.first()
                val themeMode = userSettings.themeModeFlow.first()
                mapOf(
                    "calculators" to CalculatorRegistry.allCalculators.map { it.key },
                    "supportedTaxCountries" to TaxEngine.SUPPORTED_PRESETS.map { it.country },
                    "supportedCurrenciesCount" to CurrencyRepository.ALL_CURRENCIES.size,
                    "defaultCurrency" to defaultCurrency,
                    "selectedTaxCountry" to taxCountry,
                    "themeMode" to themeMode
                )
            }

            // ----------------------------------------------------------------
            // GROUP 2: CALCULATORS
            // ----------------------------------------------------------------
            "calc.list" -> {
                val favorites = userSettings.favoriteCalculatorsFlow.first()
                mapOf(
                    "calculators" to CalculatorRegistry.allCalculators.map {
                        mapOf(
                            "calculatorId" to it.key,
                            "route" to it.route,
                            "isFavorite" to favorites.contains(it.key)
                        )
                    }
                )
            }
            "calc.get_schema" -> {
                val calcId = args.requireString("calculatorId")
                getCalculatorSchemaDescriptor(calcId)
            }
            "calc.run" -> {
                val calcId = args.requireString("calculatorId")
                @Suppress("UNCHECKED_CAST")
                val inputs = args["inputs"] as? Map<String, Any?> ?: emptyMap()
                val recordInHistory = args.optionalBoolean("recordInHistory") ?: true
                val execution = executeCalculatorEngine(calcId, inputs)
                var historyId: Long? = null
                if (recordInHistory) {
                    historyId = historyDao.insert(
                        CalculationHistory(
                            calculatorType = calcId,
                            calculatorTitle = execution.calculatorTitle,
                            inputsJson = execution.inputsSummary,
                            resultSummary = "${execution.smartResult.primaryLabel}: ${execution.smartResult.primaryResult}",
                            resultJson = execution.smartResult.primaryResult,
                            inputState = execution.serializedInputState
                        )
                    )
                }
                mapOf(
                    "calculatorId" to calcId,
                    "calculatorTitle" to execution.calculatorTitle,
                    "primaryLabel" to execution.smartResult.primaryLabel,
                    "primaryResult" to execution.smartResult.primaryResult,
                    "inputsSummary" to execution.inputsSummary,
                    "inputState" to execution.serializedInputState,
                    "supportingMetrics" to execution.smartResult.supportingMetrics.map {
                        mapOf("label" to it.label, "value" to it.value)
                    },
                    "interpretation" to execution.smartResult.interpretation,
                    "recommendation" to execution.smartResult.recommendation,
                    "historyId" to historyId
                )
            }
            "calc.save" -> {
                val title = args.requireString("title")
                val calcId = args.requireString("calculatorId")
                @Suppress("UNCHECKED_CAST")
                val inputs = args["inputs"] as? Map<String, Any?> ?: emptyMap()
                val currencyContext = args.optionalString("currencyContext")
                    ?: userSettings.defaultCurrencyFlow.first()
                val execution = executeCalculatorEngine(calcId, inputs)
                val savedId = savedCalculationDao.insert(
                    SavedCalculation(
                        title = title,
                        calculatorId = calcId,
                        calculatorTitle = execution.calculatorTitle,
                        inputState = execution.serializedInputState,
                        inputsSummary = execution.inputsSummary,
                        resultState = execution.smartResult.primaryResult,
                        resultSummary = "${execution.smartResult.primaryLabel}: ${execution.smartResult.primaryResult}",
                        currencyContext = currencyContext
                    )
                )
                mapOf(
                    "savedCalculationId" to savedId,
                    "title" to title,
                    "calculatorId" to calcId,
                    "primaryLabel" to execution.smartResult.primaryLabel,
                    "primaryResult" to execution.smartResult.primaryResult,
                    "inputsSummary" to execution.inputsSummary
                )
            }
            "calc.attach_to_plan" -> {
                val planId = args.requireLong("planId")
                val savedCalculationId = args.requireLong("savedCalculationId")
                planRepository.addCalculationReference(planId, savedCalculationId)
                val verified = planRepository.getPlanDetail(planId).first()
                    ?: throw ToolExecutionCodedException(
                        "PERSISTENCE_VERIFICATION_FAILED",
                        "Plan #$planId could not be verified in local Room database after attaching calculation."
                    )
                DexCalcWidgetUpdater.updateAll(context)
                mapOf(
                    "planId" to planId,
                    "savedCalculationId" to savedCalculationId,
                    "attached" to true,
                    "persisted" to true,
                    "itemCount" to verified.items.size
                )
            }

            // ----------------------------------------------------------------
            // GROUP 3: PLANS
            // ----------------------------------------------------------------
            "plan.list" -> {
                val status = args.optionalString("status") ?: "ACTIVE"
                val filter = if (status == "ALL") null else status
                val plans = planRepository.observePlansList(searchQuery = "", statusFilter = filter).first()
                mapOf(
                    "plans" to plans.map {
                        mapOf(
                            "planId" to it.plan.id,
                            "title" to it.plan.title,
                            "type" to it.plan.type,
                            "status" to it.plan.status,
                            "completedActionable" to it.completedActionable,
                            "totalActionable" to it.totalActionable,
                            "progressFraction" to it.progressFraction
                        )
                    }
                )
            }
            "plan.get_detail" -> {
                val planId = args.requireLong("planId")
                val detail = planRepository.getPlanDetail(planId).first()
                    ?: throw IllegalArgumentException("Plan #$planId not found")
                mapOf(
                    "planId" to detail.plan.id,
                    "title" to detail.plan.title,
                    "description" to detail.plan.description,
                    "type" to detail.plan.type,
                    "status" to detail.plan.status,
                    "completedCount" to detail.completedActionable,
                    "totalActionableCount" to detail.totalActionable,
                    "progressFraction" to detail.progressFraction,
                    "items" to detail.items.map { itemWithDetails ->
                        mapOf(
                            "itemId" to itemWithDetails.item.id,
                            "itemType" to itemWithDetails.item.type,
                            "title" to itemWithDetails.item.title,
                            "content" to itemWithDetails.item.body,
                            "isCompleted" to itemWithDetails.item.completed,
                            "dueAt" to itemWithDetails.item.dueDate,
                            "checklistSubItems" to itemWithDetails.checklistItems.map { sub ->
                                mapOf("id" to sub.id, "text" to sub.text, "isChecked" to sub.completed)
                            }
                        )
                    }
                )
            }
            "plan.create" -> {
                val title = args.requireString("title")
                val description = args.optionalString("description") ?: ""
                val type = args.optionalString("type") ?: PlanType.FINANCIAL_PLAN.name
                val planId = planRepository.createPlan(title, description, type)
                val verified = planRepository.getPlanDetail(planId).first()
                    ?: throw ToolExecutionCodedException(
                        "PERSISTENCE_VERIFICATION_FAILED",
                        "Plan #$planId could not be verified in local Room database after creation."
                    )
                DexCalcWidgetUpdater.updateAll(context)
                mapOf(
                    "planId" to verified.plan.id,
                    "title" to verified.plan.title,
                    "description" to verified.plan.description,
                    "type" to verified.plan.type,
                    "status" to verified.plan.status.lowercase(),
                    "completedCount" to verified.completedActionable,
                    "totalCount" to verified.totalActionable,
                    "progressPercent" to (verified.progressFraction * 100.0).toInt(),
                    "persisted" to true
                )
            }
            "plan.rename" -> {
                val planId = args.requireLong("planId")
                val newTitle = args.requireString("newTitle")
                planRepository.renamePlan(planId, newTitle)
                val verified = planRepository.getPlanDetail(planId).first()
                    ?: throw ToolExecutionCodedException(
                        "PERSISTENCE_VERIFICATION_FAILED",
                        "Plan #$planId not found in Room database after rename."
                    )
                if (verified.plan.title != newTitle.trim()) {
                    throw ToolExecutionCodedException(
                        "PERSISTENCE_VERIFICATION_FAILED",
                        "Plan #$planId title rename could not be verified in Room."
                    )
                }
                DexCalcWidgetUpdater.updateAll(context)
                mapOf("planId" to planId, "newTitle" to verified.plan.title, "persisted" to true)
            }
            "plan.add_note" -> {
                val planId = args.requireLong("planId")
                val title = args.requireString("title")
                val body = args.requireString("body")
                val noteId = planRepository.addNote(planId, title, body)
                val verified = planRepository.getPlanDetail(planId).first()
                    ?: throw ToolExecutionCodedException(
                        "PERSISTENCE_VERIFICATION_FAILED",
                        "Plan #$planId not found in Room database after adding note."
                    )
                DexCalcWidgetUpdater.updateAll(context)
                mapOf(
                    "planId" to planId,
                    "noteItemId" to noteId,
                    "title" to title,
                    "added" to true,
                    "persisted" to true,
                    "totalItems" to verified.items.size
                )
            }
            "plan.add_checklist" -> {
                val planId = args.requireLong("planId")
                val title = args.requireString("title")
                val items = (args["items"] as? Collection<*>)?.mapNotNull { it?.toString()?.trim() }?.filter { it.isNotEmpty() }
                    ?: emptyList()
                val checklistId = planRepository.addChecklist(planId, title, items)
                val verified = planRepository.getPlanDetail(planId).first()
                    ?: throw ToolExecutionCodedException(
                        "PERSISTENCE_VERIFICATION_FAILED",
                        "Plan #$planId not found in Room database after adding checklist."
                    )
                val verifiedGroup = verified.items.firstOrNull { it.item.id == checklistId }
                    ?: throw ToolExecutionCodedException(
                        "PERSISTENCE_VERIFICATION_FAILED",
                        "Checklist #$checklistId could not be verified in Room."
                    )
                DexCalcWidgetUpdater.updateAll(context)
                mapOf(
                    "planId" to planId,
                    "checklistId" to checklistId,
                    "title" to title,
                    "itemCount" to verifiedGroup.checklistItems.size,
                    "completedCount" to verified.completedActionable,
                    "totalCount" to verified.totalActionable,
                    "progressPercent" to (verified.progressFraction * 100.0).toInt(),
                    "persisted" to true,
                    "checklistSubItems" to verifiedGroup.checklistItems.map { sub ->
                        mapOf("id" to sub.id, "text" to sub.text, "checked" to sub.completed)
                    }
                )
            }
            "plan.add_checklist_item" -> {
                val planId = args.requireLong("planId")
                val parentId = args.requireLong("parentChecklistItemId")
                val text = args.requireString("text")
                val itemId = planRepository.addChecklistItem(planId, parentId, text)
                val verified = planRepository.getPlanDetail(planId).first()
                    ?: throw ToolExecutionCodedException(
                        "PERSISTENCE_VERIFICATION_FAILED",
                        "Plan #$planId not found in Room database after adding checklist item."
                    )
                DexCalcWidgetUpdater.updateAll(context)
                mapOf(
                    "planId" to planId,
                    "parentChecklistItemId" to parentId,
                    "checklistItemId" to itemId,
                    "text" to text,
                    "completedCount" to verified.completedActionable,
                    "totalCount" to verified.totalActionable,
                    "persisted" to true
                )
            }
            "plan.toggle_checklist_item" -> {
                val checklistItemId = args.requireLong("checklistItemId")
                val planId = args.requireLong("planId")
                val checked = args.requireBoolean("checked")
                planRepository.toggleChecklistItem(checklistItemId, planId, checked)
                val verified = planRepository.getPlanDetail(planId).first()
                    ?: throw ToolExecutionCodedException(
                        "PERSISTENCE_VERIFICATION_FAILED",
                        "Plan #$planId not found in Room database after toggling checklist item."
                    )
                val verifiedSubItem = verified.items
                    .flatMap { it.checklistItems }
                    .firstOrNull { it.id == checklistItemId }
                if (verifiedSubItem != null && verifiedSubItem.completed != checked) {
                    throw ToolExecutionCodedException(
                        "PERSISTENCE_VERIFICATION_FAILED",
                        "Checklist item #$checklistItemId state could not be verified in Room."
                    )
                }
                DexCalcWidgetUpdater.updateAll(context)
                mapOf(
                    "checklistItemId" to checklistItemId,
                    "planId" to planId,
                    "checked" to checked,
                    "isChecked" to checked,
                    "completedCount" to verified.completedActionable,
                    "totalCount" to verified.totalActionable,
                    "progressPercent" to (verified.progressFraction * 100.0).toInt(),
                    "persisted" to true
                )
            }
            "plan.add_task" -> {
                val planId = args.requireLong("planId")
                val title = args.requireString("title")
                val description = args.optionalString("description") ?: ""
                val dueAt = args.optionalLong("dueAtMillis")
                val taskId = planRepository.addTask(planId, title, description, dueAt)
                val verified = planRepository.getPlanDetail(planId).first()
                    ?: throw ToolExecutionCodedException(
                        "PERSISTENCE_VERIFICATION_FAILED",
                        "Plan #$planId not found in Room database after adding task."
                    )
                DexCalcWidgetUpdater.updateAll(context)
                mapOf(
                    "planId" to planId,
                    "taskId" to taskId,
                    "title" to title,
                    "dueAtMillis" to dueAt,
                    "completedCount" to verified.completedActionable,
                    "totalCount" to verified.totalActionable,
                    "progressPercent" to (verified.progressFraction * 100.0).toInt(),
                    "persisted" to true
                )
            }
            "plan.toggle_task" -> {
                val taskId = args.requireLong("taskId")
                val planId = args.requireLong("planId")
                val completed = args.requireBoolean("completed")
                planRepository.toggleTask(taskId, planId, completed)
                val verified = planRepository.getPlanDetail(planId).first()
                    ?: throw ToolExecutionCodedException(
                        "PERSISTENCE_VERIFICATION_FAILED",
                        "Plan #$planId not found in Room database after toggling task."
                    )
                DexCalcWidgetUpdater.updateAll(context)
                mapOf(
                    "taskId" to taskId,
                    "planId" to planId,
                    "completed" to completed,
                    "completedCount" to verified.completedActionable,
                    "totalCount" to verified.totalActionable,
                    "progressPercent" to (verified.progressFraction * 100.0).toInt(),
                    "persisted" to true
                )
            }
            "plan.add_metric" -> {
                val planId = args.requireLong("planId")
                val label = args.requireString("label")
                val value = args.requireString("value")
                val unit = args.optionalString("unit") ?: ""
                val metricId = planRepository.addMetric(planId, label, value, unit)
                val verified = planRepository.getPlanDetail(planId).first()
                    ?: throw ToolExecutionCodedException(
                        "PERSISTENCE_VERIFICATION_FAILED",
                        "Plan #$planId not found in Room database after adding metric."
                    )
                DexCalcWidgetUpdater.updateAll(context)
                mapOf(
                    "planId" to planId,
                    "metricItemId" to metricId,
                    "label" to label,
                    "value" to value,
                    "unit" to unit,
                    "persisted" to true,
                    "totalItems" to verified.items.size
                )
            }
            "plan.archive" -> {
                val planId = args.requireLong("planId")
                val archived = args.requireBoolean("archived")
                val status = if (archived) PlanStatus.ARCHIVED else PlanStatus.ACTIVE
                planRepository.updatePlanStatus(planId, status)
                val verified = planRepository.getPlanDetail(planId).first()
                    ?: throw ToolExecutionCodedException(
                        "PERSISTENCE_VERIFICATION_FAILED",
                        "Plan #$planId not found in Room database after status update."
                    )
                DexCalcWidgetUpdater.updateAll(context)
                mapOf("planId" to planId, "status" to verified.plan.status, "persisted" to true)
            }
            "plan.delete" -> {
                val planId = args.requireLong("planId")
                planRepository.deletePlan(planId)
                val stillExists = planRepository.getPlanDetail(planId).first() != null
                if (stillExists) {
                    throw ToolExecutionCodedException(
                        "PERSISTENCE_VERIFICATION_FAILED",
                        "Plan #$planId could not be deleted from Room database."
                    )
                }
                DexCalcWidgetUpdater.updateAll(context)
                mapOf("deletedPlanId" to planId, "persisted" to true)
            }

            // ----------------------------------------------------------------
            // GROUP 4: HISTORY & SAVED CALCULATIONS
            // ----------------------------------------------------------------
            "history.search" -> {
                val query = args.optionalString("query")?.trim().orEmpty()
                val calcId = args.optionalString("calculatorId")?.trim()
                val favoritesOnly = args.optionalBoolean("favoritesOnly") ?: false
                val limit = (args.optionalInt("limit") ?: 20).coerceIn(1, 100)

                val allHistory = historyDao.getAllHistory().first()
                val filtered = allHistory.filter { item ->
                    val matchesQuery = query.isEmpty() ||
                        item.calculatorTitle.contains(query, true) ||
                        item.inputsJson.contains(query, true) ||
                        item.resultSummary.contains(query, true)
                    val matchesCalc = calcId.isNullOrBlank() || item.calculatorType.equals(calcId, true)
                    val matchesFav = !favoritesOnly || item.isFavorite
                    matchesQuery && matchesCalc && matchesFav
                }.take(limit)

                mapOf(
                    "count" to filtered.size,
                    "items" to filtered.map {
                        mapOf(
                            "id" to it.id,
                            "calculatorType" to it.calculatorType,
                            "calculatorTitle" to it.calculatorTitle,
                            "inputsSummary" to it.inputsJson,
                            "resultSummary" to it.resultSummary,
                            "isFavorite" to it.isFavorite,
                            "timestamp" to it.timestamp
                        )
                    }
                )
            }
            "saved.search" -> {
                val query = args.optionalString("query")?.trim().orEmpty()
                val calcId = args.optionalString("calculatorId")?.trim()
                val list = if (query.isEmpty()) {
                    savedCalculationDao.getAllSaved().first()
                } else {
                    savedCalculationDao.searchSaved(query).first()
                }.filter {
                    calcId.isNullOrBlank() || it.calculatorId.equals(calcId, true)
                }
                mapOf(
                    "count" to list.size,
                    "items" to list.map {
                        mapOf(
                            "savedCalculationId" to it.id,
                            "title" to it.title,
                            "calculatorId" to it.calculatorId,
                            "calculatorTitle" to it.calculatorTitle,
                            "inputsSummary" to it.inputsSummary,
                            "resultSummary" to it.resultSummary,
                            "updatedAt" to it.updatedAt
                        )
                    }
                )
            }
            "saved.get_detail" -> {
                val id = args.requireLong("savedCalculationId")
                val saved = savedCalculationDao.getById(id)
                    ?: throw IllegalArgumentException("SavedCalculation #$id not found")
                val linkedSchedules = calendarRepository.observeEntriesForSavedCalculation(id).first()
                mapOf(
                    "savedCalculationId" to saved.id,
                    "title" to saved.title,
                    "calculatorId" to saved.calculatorId,
                    "calculatorTitle" to saved.calculatorTitle,
                    "inputState" to saved.inputState,
                    "inputsSummary" to saved.inputsSummary,
                    "resultState" to saved.resultState,
                    "resultSummary" to saved.resultSummary,
                    "currencyContext" to saved.currencyContext,
                    "linkedSchedulesCount" to linkedSchedules.size
                )
            }
            "saved.recalculate" -> {
                val id = args.requireLong("savedCalculationId")
                val saved = savedCalculationDao.getById(id)
                    ?: throw IllegalArgumentException("SavedCalculation #$id not found")
                val parsedInputs = parseSavedInputStateToMap(saved.calculatorId, saved.inputState).toMutableMap()
                @Suppress("UNCHECKED_CAST")
                val overrides = args["overrideInputs"] as? Map<String, Any?> ?: emptyMap()
                parsedInputs.putAll(overrides)

                val execution = executeCalculatorEngine(saved.calculatorId, parsedInputs)
                val updateRecord = args.optionalBoolean("updateSavedRecord") ?: false
                if (updateRecord) {
                    savedCalculationDao.update(
                        saved.copy(
                            inputState = execution.serializedInputState,
                            inputsSummary = execution.inputsSummary,
                            resultState = execution.smartResult.primaryResult,
                            resultSummary = "${execution.smartResult.primaryLabel}: ${execution.smartResult.primaryResult}",
                            updatedAt = System.currentTimeMillis()
                        )
                    )
                }
                mapOf(
                    "savedCalculationId" to id,
                    "calculatorId" to saved.calculatorId,
                    "primaryLabel" to execution.smartResult.primaryLabel,
                    "primaryResult" to execution.smartResult.primaryResult,
                    "inputsSummary" to execution.inputsSummary,
                    "updatedRecord" to updateRecord
                )
            }
            "saved.rename" -> {
                val id = args.requireLong("savedCalculationId")
                val newTitle = args.requireString("newTitle")
                savedCalculationDao.rename(id, newTitle)
                mapOf("savedCalculationId" to id, "newTitle" to newTitle)
            }
            "saved.duplicate" -> {
                val id = args.requireLong("savedCalculationId")
                val original = savedCalculationDao.getById(id)
                    ?: throw IllegalArgumentException("SavedCalculation #$id not found")
                val now = System.currentTimeMillis()
                val copyId = savedCalculationDao.insert(
                    original.copy(
                        id = 0,
                        title = "${original.title} Copy",
                        createdAt = now,
                        updatedAt = now
                    )
                )
                mapOf("originalId" to id, "duplicatedSavedCalculationId" to copyId)
            }
            "saved.format_share_text" -> {
                val id = args.requireLong("savedCalculationId")
                val saved = savedCalculationDao.getById(id)
                    ?: throw IllegalArgumentException("SavedCalculation #$id not found")
                val shareText = buildString {
                    appendLine("DexCalc — ${saved.title}")
                    appendLine("Calculator: ${saved.calculatorTitle}")
                    appendLine("Inputs: ${saved.inputsSummary}")
                    appendLine("Result: ${saved.resultSummary}")
                }.trim()
                mapOf("savedCalculationId" to id, "shareText" to shareText)
            }
            "saved.delete" -> {
                val id = args.requireLong("savedCalculationId")
                savedCalculationDao.deleteById(id)
                mapOf("deletedSavedCalculationId" to id)
            }
            "history.delete" -> {
                val clearAll = args.optionalBoolean("clearAll") ?: false
                if (clearAll) {
                    historyDao.clearAll()
                    mapOf("clearedAll" to true)
                } else {
                    val historyId = args.requireLong("historyId")
                    historyDao.deleteById(historyId)
                    mapOf("deletedHistoryId" to historyId)
                }
            }

            // ----------------------------------------------------------------
            // GROUP 5: CALENDAR, REMINDERS & SCHEDULING
            // ----------------------------------------------------------------
            "calendar.list_upcoming" -> {
                val daysAhead = (args.optionalInt("daysAhead") ?: 30).coerceIn(1, 365)
                val typeFilter = args.optionalString("typeFilter")
                val now = System.currentTimeMillis()
                val end = now + (daysAhead.toLong() * 86_400_000L)
                val items = calendarRepository.observeItemsForRange(now - 3600_000L, end).first()
                    .filter { !it.isCompleted && (typeFilter == null || it.type.name.equals(typeFilter, true)) }
                mapOf(
                    "count" to items.size,
                    "items" to items.map {
                        mapOf(
                            "id" to it.id,
                            "title" to it.title,
                            "type" to it.type.name,
                            "startAt" to it.startAt,
                            "allDay" to it.allDay,
                            "recurrence" to it.recurrence,
                            "reminderOffsetMinutes" to it.reminderOffsetMinutes,
                            "amount" to it.amount,
                            "currencyCode" to it.currencyCode,
                            "linkedPlanId" to it.linkedPlanId,
                            "linkedSavedCalculationId" to it.linkedSavedCalculationId
                        )
                    }
                )
            }
            "calendar.search" -> {
                val query = args.requireString("query").trim()
                val typeFilter = args.optionalString("typeFilter")?.let { ScheduleType.fromString(it) }
                val items = calendarRepository.observeAllUnifiedItems().first().filter {
                    val matchesText = it.title.contains(query, true) ||
                        it.description.contains(query, true) ||
                        (it.category?.contains(query, true) == true)
                    val matchesType = typeFilter == null || it.type == typeFilter
                    matchesText && matchesType
                }
                mapOf(
                    "count" to items.size,
                    "items" to items.map {
                        mapOf(
                            "id" to it.id,
                            "title" to it.title,
                            "type" to it.type.name,
                            "startAt" to it.startAt,
                            "isCompleted" to it.isCompleted
                        )
                    }
                )
            }
            "calendar.get_detail" -> {
                val rawId = args.requireString("scheduleId")
                val compoundId = if (rawId.startsWith("schedule_") || rawId.startsWith("plan_task_")) {
                    rawId
                } else {
                    "schedule_$rawId"
                }
                val item = calendarRepository.getCalendarItemById(compoundId)
                    ?: throw IllegalArgumentException("Calendar item '$rawId' not found")
                mapOf(
                    "id" to item.id,
                    "rawId" to item.rawId,
                    "title" to item.title,
                    "description" to item.description,
                    "type" to item.type.name,
                    "startAt" to item.startAt,
                    "endAt" to item.endAt,
                    "allDay" to item.allDay,
                    "recurrence" to item.recurrence,
                    "recurrenceSummary" to formatRecurrenceSummary(
                        recurrence = item.recurrence,
                        interval = item.recurrenceInterval,
                        endAtMillis = item.recurrenceEndAt,
                        startAtMillis = item.startAt
                    ),
                    "reminderOffsetMinutes" to item.reminderOffsetMinutes,
                    "linkedPlanId" to item.linkedPlanId,
                    "linkedSavedCalculationId" to item.linkedSavedCalculationId,
                    "amount" to item.amount,
                    "currencyCode" to item.currencyCode,
                    "isCompleted" to item.isCompleted
                )
            }
            "calendar.create_task" -> createScheduleByType(ScheduleType.TASK, args)
            "calendar.create_reminder" -> createScheduleByType(
                ScheduleType.REMINDER,
                args.toMutableMap().apply {
                    if (this["reminderOffsetMinutes"] == null) {
                        this["reminderOffsetMinutes"] = 0
                    }
                }
            )
            "calendar.create_event" -> createScheduleByType(ScheduleType.EVENT, args)
            "calendar.create_financial_date" -> createScheduleByType(ScheduleType.FINANCIAL_DATE, args)
            "calendar.update_schedule" -> {
                val scheduleId = args.requireLong("scheduleId")
                val existing = scheduleDao.getEntryById(scheduleId)
                    ?: throw IllegalArgumentException("Schedule #$scheduleId not found")
                val newReminderOffset = if (args.containsKey("reminderOffsetMinutes")) {
                    val v = args.optionalInt("reminderOffsetMinutes")
                    if (v != null && v < 0) null else v
                } else {
                    existing.reminderOffsetMinutes
                }
                val newStartAt = args.optionalLong("startAtMillis") ?: existing.startAt
                val newRecurrence = args.optionalString("recurrence") ?: existing.recurrence
                if (newReminderOffset != null && reminderScheduler.isPastNonRecurringTrigger(newStartAt, newRecurrence)) {
                    throw ToolExecutionCodedException(
                        "PAST_TRIGGER_TIME",
                        "Cannot schedule a non-recurring reminder in the past (startAtMillis=$newStartAt)."
                    )
                }
                val updated = existing.copy(
                    title = args.optionalString("title") ?: existing.title,
                    description = args.optionalString("description") ?: existing.description,
                    startAt = newStartAt,
                    recurrence = newRecurrence,
                    amount = args.optionalDouble("amount") ?: existing.amount,
                    reminderOffsetMinutes = newReminderOffset,
                    updatedAt = System.currentTimeMillis()
                )
                calendarRepository.updateScheduleEntry(updated)
                val verified = scheduleDao.getEntryById(scheduleId)
                    ?: throw ToolExecutionCodedException(
                        "PERSISTENCE_VERIFICATION_FAILED",
                        "Schedule #$scheduleId could not be verified in Room after update."
                    )
                val alarmRegistered = if (newReminderOffset != null) {
                    reminderScheduler.isReminderAlarmRegistered(scheduleId)
                } else {
                    false
                }
                DexCalcWidgetUpdater.updateAll(context)
                mapOf(
                    "scheduleId" to scheduleId,
                    "title" to verified.title,
                    "startAt" to verified.startAt,
                    "reminderOffsetMinutes" to verified.reminderOffsetMinutes,
                    "persisted" to true,
                    "alarmRegistered" to alarmRegistered,
                    "notificationsEnabled" to reminderScheduler.isNotificationPermissionGranted(),
                    "exactAlarmsAvailable" to reminderScheduler.canScheduleExactAlarms()
                )
            }
            "calendar.complete_item" -> {
                val rawId = args.requireString("scheduleId")
                val completed = args.requireBoolean("completed")
                if (rawId.startsWith("plan_task_")) {
                    val taskId = rawId.removePrefix("plan_task_").toLong()
                    calendarRepository.togglePlanTaskCompletion(taskId, completed)
                } else {
                    val scheduleId = rawId.removePrefix("schedule_").substringBefore("_").toLong()
                    calendarRepository.toggleScheduleCompletion(scheduleId, completed)
                }
                DexCalcWidgetUpdater.updateAll(context)
                mapOf("scheduleId" to rawId, "completed" to completed)
            }
            "calendar.snooze_reminder" -> {
                val scheduleId = args.requireLong("scheduleId")
                val snoozeMinutes = (args.optionalInt("snoozeMinutes") ?: 15).coerceIn(1, 1440)
                val newTriggerMillis = reminderScheduler.snoozeReminder(scheduleId, snoozeMinutes)
                mapOf(
                    "scheduleId" to scheduleId,
                    "snoozeMinutes" to snoozeMinutes,
                    "triggerAtMillis" to newTriggerMillis
                )
            }
            "calendar.delete_item" -> {
                val rawId = args.requireString("scheduleId")
                if (rawId.startsWith("plan_task_")) {
                    val taskId = rawId.removePrefix("plan_task_").toLong()
                    val existingItem = calendarRepository.getCalendarItemById(rawId)
                    val planId = existingItem?.linkedPlanId ?: 0L
                    planRepository.deleteItem(taskId, planId)
                } else {
                    val scheduleId = rawId.removePrefix("schedule_").substringBefore("_").toLong()
                    calendarRepository.deleteScheduleEntry(scheduleId)
                }
                DexCalcWidgetUpdater.updateAll(context)
                mapOf("deletedScheduleId" to rawId)
            }

            // ----------------------------------------------------------------
            // GROUP 6: SETTINGS, NOTIFICATIONS & WIDGETS
            // ----------------------------------------------------------------
            "settings.get" -> {
                mapOf(
                    "themeMode" to userSettings.themeModeFlow.first(),
                    "defaultCurrency" to userSettings.defaultCurrencyFlow.first(),
                    "selectedTaxCountry" to userSettings.selectedTaxCountryFlow.first(),
                    "numberFormat" to userSettings.numberFormatFlow.first(),
                    "autoSaveCalculations" to userSettings.autoSaveCalculationsFlow.first(),
                    "liveResultPreview" to userSettings.liveResultPreviewFlow.first()
                )
            }
            "settings.set_theme" -> {
                val mode = args.requireString("themeMode").uppercase()
                userSettings.setThemeMode(mode)
                mapOf("themeMode" to mode)
            }
            "settings.set_currency" -> {
                val code = args.requireString("currencyCode").uppercase()
                userSettings.setDefaultCurrency(code)
                mapOf("defaultCurrency" to code)
            }
            "settings.set_tax_country" -> {
                val country = args.requireString("countryName")
                userSettings.setTaxCountry(country)
                mapOf("selectedTaxCountry" to country)
            }
            "device.get_notification_status" -> {
                mapOf(
                    "notificationsEnabled" to reminderScheduler.isNotificationPermissionGranted(),
                    "canScheduleExactAlarms" to reminderScheduler.canScheduleExactAlarms()
                )
            }
            "device.request_notification_permission" -> {
                requestOrOpenNotificationPermission(context)
                mapOf("permissionFlowTriggered" to true)
            }
            "device.refresh_widgets" -> {
                DexCalcWidgetUpdater.updateAll(context)
                mapOf("widgetsRefreshed" to true)
            }
            else -> throw IllegalArgumentException("Unhandled allowlisted toolId: $toolId")
        }
    }

    private suspend fun createScheduleByType(
        type: ScheduleType,
        args: Map<String, Any?>
    ): Map<String, Any?> {
        val title = args.requireString("title")
        val startAt = args.requireLong("startAtMillis")
        val description = args.optionalString("description") ?: ""
        val endAt = args.optionalLong("endAtMillis")
        val allDay = args.optionalBoolean("allDay") ?: false
        val recurrence = args.optionalString("recurrence") ?: "NONE"
        val reminderOffset = args.optionalInt("reminderOffsetMinutes")
        val linkedPlanId = args.optionalLong("linkedPlanId")
        val linkedSavedCalculationId = args.optionalLong("linkedSavedCalculationId")
        val amount = args.optionalDouble("amount")
        val currencyCode = args.optionalString("currencyCode")
        val category = args.optionalString("category")

        if ((reminderOffset != null || type == ScheduleType.REMINDER) &&
            reminderScheduler.isPastNonRecurringTrigger(startAt, recurrence)
        ) {
            throw ToolExecutionCodedException(
                "PAST_TRIGGER_TIME",
                "Cannot schedule a non-recurring reminder in the past (startAtMillis=$startAt)."
            )
        }

        val id = calendarRepository.createScheduleEntry(
            type = type,
            title = title,
            description = description,
            startAt = startAt,
            endAt = endAt,
            allDay = allDay,
            recurrence = recurrence,
            linkedPlanId = linkedPlanId,
            linkedSavedCalculationId = linkedSavedCalculationId,
            amount = amount,
            currencyCode = currencyCode,
            category = category,
            reminderOffsetMinutes = reminderOffset
        )
        val verified = scheduleDao.getEntryById(id)
            ?: throw ToolExecutionCodedException(
                "PERSISTENCE_VERIFICATION_FAILED",
                "Schedule #$id could not be verified in local Room database after creation."
            )
        val alarmRegistered = if (reminderOffset != null) {
            reminderScheduler.isReminderAlarmRegistered(id)
        } else {
            false
        }
        DexCalcWidgetUpdater.updateAll(context)

        return mapOf(
            "scheduleId" to "schedule_$id",
            "numericId" to verified.id,
            "type" to verified.type,
            "title" to verified.title,
            "startAtMillis" to verified.startAt,
            "reminderOffsetMinutes" to verified.reminderOffsetMinutes,
            "persisted" to true,
            "alarmRegistered" to alarmRegistered,
            "notificationsEnabled" to reminderScheduler.isNotificationPermissionGranted(),
            "exactAlarmsAvailable" to reminderScheduler.canScheduleExactAlarms()
        )
    }

    private data class CalculatorExecutionOutput(
        val calculatorTitle: String,
        val smartResult: SmartResult,
        val inputsSummary: String,
        val serializedInputState: String
    )

    private suspend fun executeCalculatorEngine(
        calculatorId: String,
        inputs: Map<String, Any?>
    ): CalculatorExecutionOutput {
        val defaultCurrencyCode = userSettings.defaultCurrencyFlow.first()
        val currencySymbol = inputs.optionalString("currencySymbol")
            ?: CurrencyRepository.ALL_CURRENCIES.find { it.code == defaultCurrencyCode }?.symbol
            ?: "$"

        return when (calculatorId) {
            "CURRENCY" -> {
                val amount = inputs.requireDouble("amount")
                val from = inputs.requireString("fromCurrency").uppercase()
                val to = inputs.requireString("toCurrency").uppercase()
                val res = CurrencyRepository.convertCurrency(amount, from, to)
                CalculatorExecutionOutput(
                    calculatorTitle = "Currency Converter",
                    smartResult = res,
                    inputsSummary = "$amount $from → $to",
                    serializedInputState = "CURRENCY|amount=$amount|from=$from|to=$to"
                )
            }
            "SALARY" -> {
                val gross = inputs.requireDouble("grossAmount")
                val isAnnual = inputs.optionalBoolean("isAnnualInput") ?: false
                val taxPct = inputs.optionalDouble("taxPercentage") ?: 15.0
                val pensionPct = inputs.optionalDouble("pensionPercentage") ?: 8.0
                val bonus = inputs.optionalDouble("bonusAmount") ?: 0.0
                val res = SalaryEngine.calculateSalary(
                    grossAmount = gross,
                    isAnnualInput = isAnnual,
                    taxPercentage = taxPct,
                    pensionPercentage = pensionPct,
                    bonusAmount = bonus,
                    currencySymbol = currencySymbol
                )
                CalculatorExecutionOutput(
                    calculatorTitle = "Salary Calculator",
                    smartResult = res,
                    inputsSummary = "Gross: $currencySymbol$gross ${if (isAnnual) "/yr" else "/mo"}",
                    serializedInputState = "SALARY|gross=$gross|isMonthly=${!isAnnual}|tax=$taxPct|pension=$pensionPct|bonus=$bonus"
                )
            }
            "TAX" -> {
                val grossIncome = inputs.requireDouble("grossIncome")
                val countryName = inputs.optionalString("country") ?: userSettings.selectedTaxCountryFlow.first()
                val profile = TaxEngine.SUPPORTED_PRESETS.firstOrNull {
                    it.country.equals(countryName, true) || it.countryCode.equals(countryName, true)
                } ?: TaxEngine.PRESET_GENERIC
                val filingStatusId = inputs.optionalString("filingStatusId")
                val manualTaxRate = inputs.optionalDouble("manualTaxRate")
                val manualDeduction = inputs.optionalDouble("manualDeduction")
                val res = TaxEngine.calculateTax(
                    grossIncome = grossIncome,
                    profile = profile,
                    selectedFilingStatusId = filingStatusId,
                    manualTaxRate = manualTaxRate,
                    manualDeduction = manualDeduction
                )
                CalculatorExecutionOutput(
                    calculatorTitle = "Tax Calculator",
                    smartResult = res,
                    inputsSummary = "${profile.country} • Gross ${profile.currencySymbol}$grossIncome",
                    serializedInputState = "TAX|country=${profile.country}|gross=$grossIncome|filingStatus=${filingStatusId ?: ""}|rate=${manualTaxRate ?: 20.0}|deduction=${manualDeduction ?: 0.0}"
                )
            }
            "COMPOUND" -> {
                val principal = inputs.requireDouble("principal")
                val annualRate = inputs.optionalDouble("annualRatePercent") ?: 7.0
                val years = (inputs.optionalInt("years") ?: 10).coerceIn(1, 100)
                val frequency = inputs.optionalInt("compoundingFrequency") ?: 12
                val monthlyContribution = inputs.optionalDouble("monthlyContribution") ?: 0.0
                val compoundRes = CompoundInterestEngine.calculateCompoundInterest(
                    principal = principal,
                    annualRatePercent = annualRate,
                    years = years,
                    compoundingFrequency = frequency,
                    monthlyContribution = monthlyContribution,
                    currencySymbol = currencySymbol
                )
                CalculatorExecutionOutput(
                    calculatorTitle = "Compound Interest",
                    smartResult = compoundRes.smartResult,
                    inputsSummary = "$currencySymbol$principal • $years yrs @ $annualRate%",
                    serializedInputState = "COMPOUND|principal=$principal|rate=$annualRate|years=$years|freq=$frequency|monthly=$monthlyContribution"
                )
            }
            "MORTGAGE" -> {
                val homePrice = inputs.requireDouble("homePrice")
                val downPayment = inputs.optionalDouble("downPayment") ?: (homePrice * 0.20)
                val termYears = (inputs.optionalInt("loanTermYears") ?: 30).coerceIn(1, 50)
                val rate = inputs.optionalDouble("annualInterestRatePercent") ?: 6.5
                val propertyTax = inputs.optionalDouble("propertyTaxAnnual") ?: 0.0
                val insurance = inputs.optionalDouble("insuranceAnnual") ?: 0.0
                val hoa = inputs.optionalDouble("hoaMonthly") ?: 0.0
                val pmi = inputs.optionalDouble("pmiRatePercent") ?: 0.75
                val extra = inputs.optionalDouble("extraMonthlyPayment") ?: 0.0
                val res = MortgageEngine.calculateMortgage(
                    homePrice = homePrice,
                    downPayment = downPayment,
                    loanTermYears = termYears,
                    annualInterestRatePercent = rate,
                    propertyTaxAnnual = propertyTax,
                    insuranceAnnual = insurance,
                    hoaMonthly = hoa,
                    pmiRatePercent = pmi,
                    extraMonthlyPayment = extra,
                    currencySymbol = currencySymbol
                )
                CalculatorExecutionOutput(
                    calculatorTitle = "Mortgage Calculator",
                    smartResult = res,
                    inputsSummary = "Home $currencySymbol$homePrice • Down $currencySymbol$downPayment • ${termYears}y @ $rate%",
                    serializedInputState = "MORTGAGE|price=$homePrice|down=$downPayment|term=$termYears|rate=$rate|tax=$propertyTax|ins=$insurance|hoa=$hoa|extra=$extra"
                )
            }
            "LOAN" -> {
                val loanAmount = inputs.requireDouble("loanAmount")
                val rate = inputs.optionalDouble("annualInterestRatePercent") ?: 8.0
                val termYears = inputs.requireDouble("loanTermYears")
                val res = BusinessLoanEngine.calculateLoan(
                    loanAmount = loanAmount,
                    annualInterestRatePercent = rate,
                    loanTermYears = termYears,
                    currencySymbol = currencySymbol
                )
                CalculatorExecutionOutput(
                    calculatorTitle = "Business Loan",
                    smartResult = res,
                    inputsSummary = "Loan $currencySymbol$loanAmount • ${termYears}y @ $rate%",
                    serializedInputState = "LOAN|amount=$loanAmount|rate=$rate|term=$termYears"
                )
            }
            "MARGIN" -> {
                val revenue = inputs.requireDouble("revenue")
                val cost = inputs.requireDouble("cost")
                val res = ProfitMarginEngine.calculateMargin(
                    revenue = revenue,
                    cost = cost,
                    currencySymbol = currencySymbol
                )
                CalculatorExecutionOutput(
                    calculatorTitle = "Profit Margin",
                    smartResult = res,
                    inputsSummary = "Revenue $currencySymbol$revenue • Cost $currencySymbol$cost",
                    serializedInputState = "MARGIN|revenue=$revenue|cost=$cost"
                )
            }
            "ROI" -> {
                val initialInvestment = inputs.requireDouble("initialInvestment")
                val finalReturn = inputs.requireDouble("finalReturn")
                val holdingYears = inputs.optionalDouble("holdingPeriodYears")
                val res = RoiEngine.calculateRoi(
                    initialInvestment = initialInvestment,
                    finalReturn = finalReturn,
                    holdingPeriodYears = holdingYears,
                    currencySymbol = currencySymbol
                )
                CalculatorExecutionOutput(
                    calculatorTitle = "ROI Calculator",
                    smartResult = res,
                    inputsSummary = "Invested $currencySymbol$initialInvestment → Return $currencySymbol$finalReturn",
                    serializedInputState = "ROI|initial=$initialInvestment|final=$finalReturn|years=${holdingYears ?: ""}"
                )
            }
            "BREAKEVEN" -> {
                val fixedCosts = inputs.requireDouble("fixedCosts")
                val variableCost = inputs.requireDouble("variableCostPerUnit")
                val sellingPrice = inputs.requireDouble("sellingPricePerUnit")
                val res = BreakEvenEngine.calculateBreakEven(
                    fixedCosts = fixedCosts,
                    variableCostPerUnit = variableCost,
                    sellingPricePerUnit = sellingPrice,
                    currencySymbol = currencySymbol
                )
                CalculatorExecutionOutput(
                    calculatorTitle = "Break-even",
                    smartResult = res,
                    inputsSummary = "Fixed $currencySymbol$fixedCosts • Price $currencySymbol$sellingPrice / Variable $currencySymbol$variableCost",
                    serializedInputState = "BREAKEVEN|fixed=$fixedCosts|variable=$variableCost|price=$sellingPrice"
                )
            }
            "DISCOUNT" -> {
                val originalPrice = inputs.requireDouble("originalPrice")
                val discountPercent = inputs.requireDouble("discountPercent")
                val res = DiscountEngine.calculateDiscount(
                    originalPrice = originalPrice,
                    discountPercent = discountPercent,
                    currencySymbol = currencySymbol
                )
                CalculatorExecutionOutput(
                    calculatorTitle = "Discount Calculator",
                    smartResult = res,
                    inputsSummary = "$currencySymbol$originalPrice with $discountPercent% off",
                    serializedInputState = "DISCOUNT|price=$originalPrice|discount=$discountPercent"
                )
            }
            "PERCENTAGE" -> {
                val modeStr = inputs.optionalString("mode")?.uppercase() ?: PercentageMode.PERCENT_OF_Y.name
                val mode = PercentageMode.entries.firstOrNull { it.name == modeStr } ?: PercentageMode.PERCENT_OF_Y
                val valX = inputs.requireDouble("valX")
                val valY = inputs.requireDouble("valY")
                val res = PercentageEngine.calculatePercentage(
                    mode = mode,
                    valX = valX,
                    valY = valY,
                    currencySymbol = currencySymbol
                )
                CalculatorExecutionOutput(
                    calculatorTitle = "Percentage Calculator",
                    smartResult = res,
                    inputsSummary = "${mode.name}: X=$valX, Y=$valY",
                    serializedInputState = "PERCENTAGE|mode=${mode.name}|x=$valX|y=$valY"
                )
            }
            else -> throw IllegalArgumentException("Unsupported calculatorId: $calculatorId")
        }
    }

    private fun parseSavedInputStateToMap(calculatorId: String, inputState: String): Map<String, Any?> {
        val rawPairs = inputState.split("|")
            .filter { it.contains("=") }
            .associate {
                val idx = it.indexOf("=")
                it.substring(0, idx) to it.substring(idx + 1)
            }
        return when (calculatorId) {
            "CURRENCY" -> mapOf(
                "amount" to (rawPairs["amount"]?.toDoubleOrNull() ?: 100.0),
                "fromCurrency" to (rawPairs["from"] ?: "USD"),
                "toCurrency" to (rawPairs["to"] ?: "EUR")
            )
            "SALARY" -> mapOf(
                "grossAmount" to (rawPairs["gross"]?.toDoubleOrNull() ?: 6000.0),
                "isAnnualInput" to !(rawPairs["isMonthly"]?.toBooleanStrictOrNull() ?: true),
                "taxPercentage" to (rawPairs["tax"]?.toDoubleOrNull() ?: 15.0),
                "pensionPercentage" to (rawPairs["pension"]?.toDoubleOrNull() ?: 8.0),
                "bonusAmount" to (rawPairs["bonus"]?.toDoubleOrNull() ?: 0.0)
            )
            "TAX" -> mapOf(
                "country" to (rawPairs["country"] ?: "United States"),
                "grossIncome" to (rawPairs["gross"]?.toDoubleOrNull() ?: 75000.0),
                "filingStatusId" to rawPairs["filingStatus"]?.takeIf { it.isNotBlank() },
                "manualTaxRate" to rawPairs["rate"]?.toDoubleOrNull(),
                "manualDeduction" to rawPairs["deduction"]?.toDoubleOrNull()
            )
            "COMPOUND" -> mapOf(
                "principal" to (rawPairs["principal"]?.toDoubleOrNull() ?: 10000.0),
                "annualRatePercent" to (rawPairs["rate"]?.toDoubleOrNull() ?: 7.0),
                "years" to (rawPairs["years"]?.toIntOrNull() ?: 10),
                "compoundingFrequency" to (rawPairs["freq"]?.toIntOrNull() ?: 12),
                "monthlyContribution" to (rawPairs["monthly"]?.toDoubleOrNull() ?: 200.0)
            )
            "MORTGAGE" -> mapOf(
                "homePrice" to (rawPairs["price"]?.toDoubleOrNull() ?: 350000.0),
                "downPayment" to (rawPairs["down"]?.toDoubleOrNull() ?: 70000.0),
                "loanTermYears" to (rawPairs["term"]?.toIntOrNull() ?: 30),
                "annualInterestRatePercent" to (rawPairs["rate"]?.toDoubleOrNull() ?: 6.5),
                "propertyTaxAnnual" to (rawPairs["tax"]?.toDoubleOrNull() ?: 0.0),
                "insuranceAnnual" to (rawPairs["ins"]?.toDoubleOrNull() ?: 0.0),
                "hoaMonthly" to (rawPairs["hoa"]?.toDoubleOrNull() ?: 0.0),
                "extraMonthlyPayment" to (rawPairs["extra"]?.toDoubleOrNull() ?: 0.0)
            )
            "LOAN" -> mapOf(
                "loanAmount" to (rawPairs["amount"]?.toDoubleOrNull() ?: 50000.0),
                "annualInterestRatePercent" to (rawPairs["rate"]?.toDoubleOrNull() ?: 8.5),
                "loanTermYears" to (rawPairs["term"]?.toDoubleOrNull() ?: 5.0)
            )
            "MARGIN" -> mapOf(
                "revenue" to (rawPairs["revenue"]?.toDoubleOrNull() ?: 1000.0),
                "cost" to (rawPairs["cost"]?.toDoubleOrNull() ?: 600.0)
            )
            "ROI" -> mapOf(
                "initialInvestment" to (rawPairs["initial"]?.toDoubleOrNull() ?: 10000.0),
                "finalReturn" to (rawPairs["final"]?.toDoubleOrNull() ?: 15000.0),
                "holdingPeriodYears" to rawPairs["years"]?.toDoubleOrNull()
            )
            "BREAKEVEN" -> mapOf(
                "fixedCosts" to (rawPairs["fixed"]?.toDoubleOrNull() ?: 10000.0),
                "variableCostPerUnit" to (rawPairs["variable"]?.toDoubleOrNull() ?: 20.0),
                "sellingPricePerUnit" to (rawPairs["price"]?.toDoubleOrNull() ?: 50.0)
            )
            "DISCOUNT" -> mapOf(
                "originalPrice" to (rawPairs["price"]?.toDoubleOrNull() ?: 200.0),
                "discountPercent" to (rawPairs["discount"]?.toDoubleOrNull() ?: 20.0)
            )
            "PERCENTAGE" -> mapOf(
                "mode" to (rawPairs["mode"] ?: PercentageMode.PERCENT_OF_Y.name),
                "valX" to (rawPairs["x"]?.toDoubleOrNull() ?: 20.0),
                "valY" to (rawPairs["y"]?.toDoubleOrNull() ?: 150.0)
            )
            else -> emptyMap()
        }
    }

    private fun inputSpecMap(
        key: String,
        label: String,
        type: String,
        required: Boolean,
        min: Double,
        max: Double,
        step: Double,
        defaultValue: Double,
        prefix: String? = null,
        suffix: String? = null
    ): Map<String, Any?> = mapOf(
        "key" to key,
        "label" to label,
        "type" to type,
        "required" to required,
        "min" to min,
        "max" to max,
        "step" to step,
        "defaultValue" to defaultValue,
        "prefix" to prefix,
        "suffix" to suffix
    )

    private fun getCalculatorSchemaDescriptor(calculatorId: String): Map<String, Any?> {
        val requiredParams = when (calculatorId) {
            "CURRENCY" -> listOf("amount", "fromCurrency", "toCurrency")
            "SALARY" -> listOf("grossAmount")
            "TAX" -> listOf("grossIncome")
            "COMPOUND" -> listOf("principal", "years")
            "MORTGAGE" -> listOf("homePrice")
            "LOAN" -> listOf("loanAmount", "loanTermYears")
            "MARGIN" -> listOf("revenue", "cost")
            "ROI" -> listOf("initialInvestment", "finalReturn")
            "BREAKEVEN" -> listOf("fixedCosts", "variableCostPerUnit", "sellingPricePerUnit")
            "DISCOUNT" -> listOf("originalPrice", "discountPercent")
            "PERCENTAGE" -> listOf("valX", "valY")
            else -> emptyList()
        }

        val inputs: List<Map<String, Any?>> = when (calculatorId) {
            "COMPOUND" -> listOf(
                inputSpecMap("principal", "Starting Principal", "currency", true, 0.0, 1_000_000.0, 500.0, 10_000.0, prefix = "$"),
                inputSpecMap("years", "Years", "integer", true, 1.0, 50.0, 1.0, 10.0, suffix = " yrs"),
                inputSpecMap("annualRatePercent", "Annual Return", "percent", false, 0.0, 30.0, 0.25, 7.0, suffix = "%"),
                inputSpecMap("monthlyContribution", "Monthly Contribution", "currency", false, 0.0, 50_000.0, 50.0, 200.0, prefix = "$")
            )
            "MORTGAGE" -> listOf(
                inputSpecMap("homePrice", "Home Price", "currency", true, 10_000.0, 5_000_000.0, 5_000.0, 350_000.0, prefix = "$"),
                inputSpecMap("downPayment", "Down Payment", "currency", false, 0.0, 2_000_000.0, 2_500.0, 70_000.0, prefix = "$"),
                inputSpecMap("loanTermYears", "Loan Term", "integer", false, 1.0, 40.0, 1.0, 30.0, suffix = " yrs"),
                inputSpecMap("annualInterestRatePercent", "Interest Rate", "percent", false, 0.0, 25.0, 0.125, 6.5, suffix = "%"),
                inputSpecMap("propertyTaxAnnual", "Property Tax (Annual)", "currency", false, 0.0, 50_000.0, 100.0, 0.0, prefix = "$"),
                inputSpecMap("insuranceAnnual", "Home Insurance (Annual)", "currency", false, 0.0, 25_000.0, 50.0, 0.0, prefix = "$"),
                inputSpecMap("hoaMonthly", "HOA (Monthly)", "currency", false, 0.0, 5_000.0, 25.0, 0.0, prefix = "$"),
                inputSpecMap("pmiRatePercent", "PMI Rate", "percent", false, 0.0, 5.0, 0.05, 0.5, suffix = "%"),
                inputSpecMap("extraMonthlyPayment", "Extra Monthly Payment", "currency", false, 0.0, 20_000.0, 50.0, 0.0, prefix = "$")
            )
            "LOAN" -> listOf(
                inputSpecMap("loanAmount", "Loan Amount", "currency", true, 1_000.0, 2_000_000.0, 1_000.0, 50_000.0, prefix = "$"),
                inputSpecMap("loanTermYears", "Loan Term", "number", true, 0.5, 30.0, 0.5, 5.0, suffix = " yrs"),
                inputSpecMap("annualInterestRatePercent", "Interest Rate", "percent", false, 0.0, 35.0, 0.25, 8.0, suffix = "%")
            )
            "SALARY" -> listOf(
                inputSpecMap("grossAmount", "Gross Salary", "currency", true, 500.0, 500_000.0, 500.0, 6_000.0, prefix = "$"),
                inputSpecMap("taxPercentage", "Tax Rate", "percent", false, 0.0, 60.0, 0.5, 15.0, suffix = "%"),
                inputSpecMap("pensionPercentage", "Pension / Retirement", "percent", false, 0.0, 40.0, 0.5, 8.0, suffix = "%"),
                inputSpecMap("bonusAmount", "Bonus Amount", "currency", false, 0.0, 100_000.0, 250.0, 0.0, prefix = "$")
            )
            "TAX" -> listOf(
                inputSpecMap("grossIncome", "Gross Income", "currency", true, 1_000.0, 1_000_000.0, 1_000.0, 75_000.0, prefix = "$"),
                inputSpecMap("manualTaxRate", "Manual Tax Rate", "percent", false, 0.0, 60.0, 0.5, 20.0, suffix = "%"),
                inputSpecMap("manualDeduction", "Deductions", "currency", false, 0.0, 200_000.0, 500.0, 0.0, prefix = "$")
            )
            "MARGIN" -> listOf(
                inputSpecMap("revenue", "Revenue", "currency", true, 1.0, 1_000_000.0, 10.0, 1_000.0, prefix = "$"),
                inputSpecMap("cost", "Cost", "currency", true, 0.0, 1_000_000.0, 10.0, 600.0, prefix = "$")
            )
            "ROI" -> listOf(
                inputSpecMap("initialInvestment", "Initial Investment", "currency", true, 100.0, 1_000_000.0, 100.0, 10_000.0, prefix = "$"),
                inputSpecMap("finalReturn", "Final Return", "currency", true, 0.0, 2_000_000.0, 100.0, 15_000.0, prefix = "$"),
                inputSpecMap("holdingPeriodYears", "Holding Period", "number", false, 0.5, 50.0, 0.5, 3.0, suffix = " yrs")
            )
            "BREAKEVEN" -> listOf(
                inputSpecMap("fixedCosts", "Fixed Costs", "currency", true, 100.0, 1_000_000.0, 100.0, 10_000.0, prefix = "$"),
                inputSpecMap("variableCostPerUnit", "Variable Cost / Unit", "currency", true, 0.0, 10_000.0, 1.0, 20.0, prefix = "$"),
                inputSpecMap("sellingPricePerUnit", "Selling Price / Unit", "currency", true, 1.0, 20_000.0, 1.0, 50.0, prefix = "$")
            )
            "DISCOUNT" -> listOf(
                inputSpecMap("originalPrice", "Original Price", "currency", true, 1.0, 100_000.0, 1.0, 200.0, prefix = "$"),
                inputSpecMap("discountPercent", "Discount", "percent", true, 0.0, 99.0, 1.0, 20.0, suffix = "%")
            )
            "PERCENTAGE" -> listOf(
                inputSpecMap("valX", "Percentage (X)", "percent", true, 0.0, 500.0, 1.0, 20.0, suffix = "%"),
                inputSpecMap("valY", "Base Value (Y)", "number", true, 0.0, 1_000_000.0, 10.0, 150.0)
            )
            "CURRENCY" -> listOf(
                inputSpecMap("amount", "Amount", "currency", true, 1.0, 1_000_000.0, 10.0, 100.0, prefix = "$")
            )
            else -> emptyList()
        }

        val fixedInputs: List<Map<String, String>> = when (calculatorId) {
            "COMPOUND" -> listOf(
                mapOf("key" to "compoundingFrequency", "value" to "12"),
                mapOf("key" to "currencySymbol", "value" to "$")
            )
            "MORTGAGE", "LOAN", "MARGIN", "ROI", "BREAKEVEN", "DISCOUNT" -> listOf(
                mapOf("key" to "currencySymbol", "value" to "$")
            )
            "SALARY" -> listOf(
                mapOf("key" to "isAnnualInput", "value" to "false"),
                mapOf("key" to "currencySymbol", "value" to "$")
            )
            "TAX" -> listOf(
                mapOf("key" to "country", "value" to "US"),
                mapOf("key" to "filingStatusId", "value" to "single")
            )
            "PERCENTAGE" -> listOf(
                mapOf("key" to "mode", "value" to "PERCENT_OF_Y"),
                mapOf("key" to "currencySymbol", "value" to "$")
            )
            "CURRENCY" -> listOf(
                mapOf("key" to "fromCurrency", "value" to "USD"),
                mapOf("key" to "toCurrency", "value" to "EUR")
            )
            else -> emptyList()
        }

        return mapOf(
            "calculatorId" to calculatorId,
            "requiredInputs" to requiredParams,
            "inputs" to inputs,
            "fixedInputs" to fixedInputs
        )
    }

    private fun Map<String, Any?>.requireString(key: String): String =
        this[key]?.toString()?.trim()?.takeIf { it.isNotEmpty() }
            ?: throw IllegalArgumentException("Missing required string '$key'")

    private fun Map<String, Any?>.optionalString(key: String): String? =
        this[key]?.toString()?.trim()?.takeIf { it.isNotEmpty() }

    private fun Map<String, Any?>.requireLong(key: String): Long =
        optionalLong(key) ?: throw IllegalArgumentException("Missing required integer '$key'")

    private fun Map<String, Any?>.optionalLong(key: String): Long? = when (val v = this[key]) {
        is Number -> v.toLong()
        is String -> v.trim().toLongOrNull() ?: v.trim().toDoubleOrNull()?.toLong()
        else -> null
    }

    private fun Map<String, Any?>.optionalInt(key: String): Int? = when (val v = this[key]) {
        is Number -> v.toInt()
        is String -> v.trim().toIntOrNull() ?: v.trim().toDoubleOrNull()?.toInt()
        else -> null
    }

    private fun Map<String, Any?>.requireDouble(key: String): Double =
        optionalDouble(key) ?: throw IllegalArgumentException("Missing required number '$key'")

    private fun Map<String, Any?>.optionalDouble(key: String): Double? = when (val v = this[key]) {
        is Number -> v.toDouble()
        is String -> v.replace(",", "").trim().toDoubleOrNull()
        else -> null
    }

    private fun Map<String, Any?>.requireBoolean(key: String): Boolean =
        optionalBoolean(key) ?: throw IllegalArgumentException("Missing required boolean '$key'")

    private fun Map<String, Any?>.optionalBoolean(key: String): Boolean? = when (val v = this[key]) {
        is Boolean -> v
        is String -> v.trim().toBooleanStrictOrNull()
        else -> null
    }
}
