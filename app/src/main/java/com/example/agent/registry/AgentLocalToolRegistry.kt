package com.example.agent.registry

import com.example.agent.model.ToolRiskClassification
import com.example.data.CalculatorRegistry
import com.example.data.currency.CurrencyRepository
import com.example.data.db.PlanType
import com.example.data.db.ScheduleType
import com.example.data.tax.TaxEngine
import com.example.ui.navigation.NavRoutes

/**
 * Capability group classification for DexCalc Agent tools.
 */
enum class AgentCapabilityGroup(val displayName: String) {
    APPLICATION("Application & Navigation"),
    CALCULATORS("Financial Calculators"),
    PLANS("Financial Plans & Checklists"),
    HISTORY_AND_SAVED("History & Saved Calculations"),
    CALENDAR("Calendar, Reminders & Scheduling"),
    SETTINGS_AND_DEVICE("Settings, Notifications & Widgets")
}

/**
 * Android permission requirement for a local tool.
 */
enum class ToolPermissionRequirement {
    NONE,
    POST_NOTIFICATIONS,
    SCHEDULE_EXACT_ALARM
}

/**
 * Schema definition for a single tool parameter.
 */
data class AgentToolParameterSchema(
    val name: String,
    val type: String, // "string" | "number" | "integer" | "boolean" | "array" | "object"
    val required: Boolean,
    val description: String,
    val allowedValues: List<String>? = null,
    val minValue: Double? = null,
    val maxValue: Double? = null
)

/**
 * Complete specification for an allowlisted local Android tool.
 */
data class AgentToolDefinition(
    val toolId: String,
    val group: AgentCapabilityGroup,
    val title: String,
    val description: String,
    val parameters: List<AgentToolParameterSchema>,
    val riskClassification: ToolRiskClassification,
    val permissionRequirement: ToolPermissionRequirement = ToolPermissionRequirement.NONE,
    val isIdempotent: Boolean = true,
    val repositoryOrEngineTarget: String
) {
    val requiresApproval: Boolean
        get() = riskClassification.requiresExplicitUserApproval
}

/**
 * Validation result for incoming [com.example.agent.model.AgentToolRequest] arguments.
 */
sealed class ToolValidationResult {
    object Valid : ToolValidationResult()
    data class UnauthorizedTool(val toolId: String) : ToolValidationResult()
    data class InvalidArguments(val toolId: String, val errors: List<String>) : ToolValidationResult()
}

/**
 * Explicit, Android-owned allowlist of every local tool the DexCalc AI Agent may invoke.
 *
 * Security Invariants:
 * 1. Any toolId not registered in [allToolsById] is rejected with `UnauthorizedTool`.
 * 2. Every required parameter, numeric bound, and enum constraint is validated before execution.
 * 3. Every tool with `DESTRUCTIVE_OR_SENSITIVE` risk classification requires explicit user approval.
 */
object AgentLocalToolRegistry {

    val SUPPORTED_CALCULATOR_IDS = CalculatorRegistry.allCalculators.map { it.key }

    val SUPPORTED_ROUTES = listOf(
        NavRoutes.HOME,
        NavRoutes.CALCULATE,
        NavRoutes.PLANS,
        NavRoutes.CREATE_PLAN,
        NavRoutes.CALENDAR,
        NavRoutes.MY_CALCULATIONS,
        NavRoutes.HISTORY,
        NavRoutes.MORE,
        NavRoutes.LEARN,
        NavRoutes.SETTINGS,
        NavRoutes.WIDGET_MANAGER,
        NavRoutes.HELP_CENTER,
        NavRoutes.FEEDBACK,
        NavRoutes.CALCULATOR_REQUEST,
        NavRoutes.CALC_CURRENCY,
        NavRoutes.CALC_SALARY,
        NavRoutes.CALC_TAX,
        NavRoutes.CALC_COMPOUND,
        NavRoutes.CALC_MORTGAGE,
        NavRoutes.CALC_LOAN,
        NavRoutes.CALC_MARGIN,
        NavRoutes.CALC_ROI,
        NavRoutes.CALC_BREAKEVEN,
        NavRoutes.CALC_DISCOUNT,
        NavRoutes.CALC_PERCENTAGE,
        NavRoutes.AI_AGENT
    )

    val allTools: List<AgentToolDefinition> = listOf(
        // ====================================================================
        // GROUP 1 — APPLICATION & NAVIGATION
        // ====================================================================
        AgentToolDefinition(
            toolId = "app.navigate",
            group = AgentCapabilityGroup.APPLICATION,
            title = "Navigate to Screen",
            description = "Navigates the user to an allowlisted DexCalc destination route.",
            parameters = listOf(
                AgentToolParameterSchema(
                    name = "route",
                    type = "string",
                    required = true,
                    description = "Target navigation route.",
                    allowedValues = SUPPORTED_ROUTES
                )
            ),
            riskClassification = ToolRiskClassification.READ_ONLY,
            isIdempotent = true,
            repositoryOrEngineTarget = "MainActivity / NavHostController"
        ),
        AgentToolDefinition(
            toolId = "app.open_calculator",
            group = AgentCapabilityGroup.APPLICATION,
            title = "Open Calculator",
            description = "Opens one of the 11 DexCalc financial calculators, optionally restoring a saved calculation.",
            parameters = listOf(
                AgentToolParameterSchema(
                    name = "calculatorId",
                    type = "string",
                    required = true,
                    description = "Canonical calculator key.",
                    allowedValues = SUPPORTED_CALCULATOR_IDS
                ),
                AgentToolParameterSchema(
                    name = "savedCalculationId",
                    type = "integer",
                    required = false,
                    description = "Optional SavedCalculation ID to pre-populate inputs.",
                    minValue = 1.0
                )
            ),
            riskClassification = ToolRiskClassification.READ_ONLY,
            isIdempotent = true,
            repositoryOrEngineTarget = "CalculatorRegistry + MainViewModel.prepareRecalculate"
        ),
        AgentToolDefinition(
            toolId = "app.search",
            group = AgentCapabilityGroup.APPLICATION,
            title = "Global App Search",
            description = "Searches across calculators, saved calculations, calculation history, plans, and calendar schedules.",
            parameters = listOf(
                AgentToolParameterSchema(
                    name = "query",
                    type = "string",
                    required = true,
                    description = "Non-empty search query string."
                ),
                AgentToolParameterSchema(
                    name = "limit",
                    type = "integer",
                    required = false,
                    description = "Maximum items per category (1 to 50).",
                    minValue = 1.0,
                    maxValue = 50.0
                )
            ),
            riskClassification = ToolRiskClassification.READ_ONLY,
            isIdempotent = true,
            repositoryOrEngineTarget = "CalculatorRegistry + SavedCalculationDao + CalculationHistoryDao + PlanRepository + CalendarRepository"
        ),
        AgentToolDefinition(
            toolId = "app.open_item",
            group = AgentCapabilityGroup.APPLICATION,
            title = "Open Domain Item",
            description = "Navigates directly to a specific Plan, Saved Calculation, or Calendar Schedule detail screen.",
            parameters = listOf(
                AgentToolParameterSchema(
                    name = "itemType",
                    type = "string",
                    required = true,
                    description = "Domain entity type to open.",
                    allowedValues = listOf("PLAN", "SAVED_CALCULATION", "SCHEDULE")
                ),
                AgentToolParameterSchema(
                    name = "itemId",
                    type = "string",
                    required = true,
                    description = "ID of the plan, saved calculation, or schedule entry."
                )
            ),
            riskClassification = ToolRiskClassification.READ_ONLY,
            isIdempotent = true,
            repositoryOrEngineTarget = "NavRoutes (planDetailRoute / savedCalculationDetailRoute / scheduleDetailRoute)"
        ),
        AgentToolDefinition(
            toolId = "app.get_capabilities",
            group = AgentCapabilityGroup.APPLICATION,
            title = "Get App Capabilities & Context",
            description = "Returns supported calculators, supported tax presets, supported currencies, and current user preferences.",
            parameters = emptyList(),
            riskClassification = ToolRiskClassification.READ_ONLY,
            isIdempotent = true,
            repositoryOrEngineTarget = "CalculatorRegistry + TaxEngine + CurrencyRepository + UserSettings"
        ),

        // ====================================================================
        // GROUP 2 — FINANCIAL CALCULATORS (ALL 11 ENGINES)
        // ====================================================================
        AgentToolDefinition(
            toolId = "calc.list",
            group = AgentCapabilityGroup.CALCULATORS,
            title = "List Financial Calculators",
            description = "Lists all 11 DexCalc calculators with keys, routes, categories, and favorite/usage status.",
            parameters = emptyList(),
            riskClassification = ToolRiskClassification.READ_ONLY,
            isIdempotent = true,
            repositoryOrEngineTarget = "CalculatorRegistry.allCalculators"
        ),
        AgentToolDefinition(
            toolId = "calc.get_schema",
            group = AgentCapabilityGroup.CALCULATORS,
            title = "Get Calculator Input Schema",
            description = "Returns the required/optional input parameters, validation rules, and presets for a specific calculator.",
            parameters = listOf(
                AgentToolParameterSchema(
                    name = "calculatorId",
                    type = "string",
                    required = true,
                    description = "Calculator key.",
                    allowedValues = SUPPORTED_CALCULATOR_IDS
                )
            ),
            riskClassification = ToolRiskClassification.READ_ONLY,
            isIdempotent = true,
            repositoryOrEngineTarget = "CalculatorRegistry + Engine Schemas"
        ),
        AgentToolDefinition(
            toolId = "calc.run",
            group = AgentCapabilityGroup.CALCULATORS,
            title = "Run Financial Calculator",
            description = "Executes one of the 11 local DexCalc calculation engines with validated inputs and returns a structured SmartResult.",
            parameters = listOf(
                AgentToolParameterSchema(
                    name = "calculatorId",
                    type = "string",
                    required = true,
                    description = "One of CURRENCY, SALARY, TAX, COMPOUND, MORTGAGE, LOAN, MARGIN, ROI, BREAKEVEN, DISCOUNT, PERCENTAGE.",
                    allowedValues = SUPPORTED_CALCULATOR_IDS
                ),
                AgentToolParameterSchema(
                    name = "inputs",
                    type = "object",
                    required = true,
                    description = "Calculator-specific numeric/string input map."
                ),
                AgentToolParameterSchema(
                    name = "recordInHistory",
                    type = "boolean",
                    required = false,
                    description = "Whether to persist this calculation in CalculationHistoryDao (default true)."
                )
            ),
            riskClassification = ToolRiskClassification.READ_ONLY,
            isIdempotent = true,
            repositoryOrEngineTarget = "SalaryEngine / TaxEngine / CompoundInterestEngine / MortgageEngine / BusinessLoanEngine / ProfitMarginEngine / RoiEngine / BreakEvenEngine / DiscountEngine / PercentageEngine / CurrencyRepository"
        ),
        AgentToolDefinition(
            toolId = "calc.save",
            group = AgentCapabilityGroup.CALCULATORS,
            title = "Save Calculation",
            description = "Runs and saves a calculation result into SavedCalculationDao ('My Calculations').",
            parameters = listOf(
                AgentToolParameterSchema(
                    name = "title",
                    type = "string",
                    required = true,
                    description = "User-friendly title for the saved calculation."
                ),
                AgentToolParameterSchema(
                    name = "calculatorId",
                    type = "string",
                    required = true,
                    description = "Calculator key.",
                    allowedValues = SUPPORTED_CALCULATOR_IDS
                ),
                AgentToolParameterSchema(
                    name = "inputs",
                    type = "object",
                    required = true,
                    description = "Calculator input parameters."
                ),
                AgentToolParameterSchema(
                    name = "currencyContext",
                    type = "string",
                    required = false,
                    description = "ISO currency code or symbol (e.g., USD)."
                )
            ),
            riskClassification = ToolRiskClassification.REVERSIBLE_WRITE,
            isIdempotent = false,
            repositoryOrEngineTarget = "SavedCalculationDao.insert"
        ),
        AgentToolDefinition(
            toolId = "calc.attach_to_plan",
            group = AgentCapabilityGroup.CALCULATORS,
            title = "Attach Calculation to Plan",
            description = "Links an existing SavedCalculation to a financial Plan workspace.",
            parameters = listOf(
                AgentToolParameterSchema(
                    name = "planId",
                    type = "integer",
                    required = true,
                    description = "Target Plan ID.",
                    minValue = 1.0
                ),
                AgentToolParameterSchema(
                    name = "savedCalculationId",
                    type = "integer",
                    required = true,
                    description = "SavedCalculation ID to attach.",
                    minValue = 1.0
                )
            ),
            riskClassification = ToolRiskClassification.REVERSIBLE_WRITE,
            isIdempotent = true,
            repositoryOrEngineTarget = "PlanRepository.addCalculationReference"
        ),

        // ====================================================================
        // GROUP 3 — FINANCIAL PLANS & CHECKLISTS
        // ====================================================================
        AgentToolDefinition(
            toolId = "plan.list",
            group = AgentCapabilityGroup.PLANS,
            title = "List Financial Plans",
            description = "Lists active or archived financial plans with milestone and checklist progress.",
            parameters = listOf(
                AgentToolParameterSchema(
                    name = "status",
                    type = "string",
                    required = false,
                    description = "Optional filter: ACTIVE, ARCHIVED, or ALL.",
                    allowedValues = listOf("ACTIVE", "ARCHIVED", "ALL")
                )
            ),
            riskClassification = ToolRiskClassification.READ_ONLY,
            isIdempotent = true,
            repositoryOrEngineTarget = "PlanRepository.getPlansWithProgress"
        ),
        AgentToolDefinition(
            toolId = "plan.get_detail",
            group = AgentCapabilityGroup.PLANS,
            title = "Get Plan Workspace Detail",
            description = "Retrieves a plan's metadata, notes, tasks, checklists, linked calculations, target metrics, and progress.",
            parameters = listOf(
                AgentToolParameterSchema(
                    name = "planId",
                    type = "integer",
                    required = true,
                    description = "Target Plan ID.",
                    minValue = 1.0
                )
            ),
            riskClassification = ToolRiskClassification.READ_ONLY,
            isIdempotent = true,
            repositoryOrEngineTarget = "PlanRepository.getPlanDetail"
        ),
        AgentToolDefinition(
            toolId = "plan.create",
            group = AgentCapabilityGroup.PLANS,
            title = "Create Financial Plan",
            description = "Creates a new financial plan workspace.",
            parameters = listOf(
                AgentToolParameterSchema(
                    name = "title",
                    type = "string",
                    required = true,
                    description = "Plan title."
                ),
                AgentToolParameterSchema(
                    name = "description",
                    type = "string",
                    required = false,
                    description = "Optional plan summary or goal description."
                ),
                AgentToolParameterSchema(
                    name = "type",
                    type = "string",
                    required = false,
                    description = "Plan type.",
                    allowedValues = PlanType.entries.map { it.name }
                )
            ),
            riskClassification = ToolRiskClassification.REVERSIBLE_WRITE,
            isIdempotent = false,
            repositoryOrEngineTarget = "PlanRepository.createPlan"
        ),
        AgentToolDefinition(
            toolId = "plan.rename",
            group = AgentCapabilityGroup.PLANS,
            title = "Rename Financial Plan",
            description = "Renames an existing financial plan.",
            parameters = listOf(
                AgentToolParameterSchema(
                    name = "planId",
                    type = "integer",
                    required = true,
                    description = "Plan ID.",
                    minValue = 1.0
                ),
                AgentToolParameterSchema(
                    name = "newTitle",
                    type = "string",
                    required = true,
                    description = "Updated non-empty plan title."
                )
            ),
            riskClassification = ToolRiskClassification.REVERSIBLE_WRITE,
            isIdempotent = true,
            repositoryOrEngineTarget = "PlanRepository.renamePlan"
        ),
        AgentToolDefinition(
            toolId = "plan.add_note",
            group = AgentCapabilityGroup.PLANS,
            title = "Add Note to Plan",
            description = "Adds a structured note section to a financial plan.",
            parameters = listOf(
                AgentToolParameterSchema(
                    name = "planId",
                    type = "integer",
                    required = true,
                    description = "Target Plan ID.",
                    minValue = 1.0
                ),
                AgentToolParameterSchema(
                    name = "title",
                    type = "string",
                    required = true,
                    description = "Note heading."
                ),
                AgentToolParameterSchema(
                    name = "body",
                    type = "string",
                    required = true,
                    description = "Note content."
                )
            ),
            riskClassification = ToolRiskClassification.REVERSIBLE_WRITE,
            isIdempotent = false,
            repositoryOrEngineTarget = "PlanRepository.addNote"
        ),
        AgentToolDefinition(
            toolId = "plan.add_checklist",
            group = AgentCapabilityGroup.PLANS,
            title = "Add Checklist to Plan",
            description = "Creates a checklist group inside a plan with initial checklist items.",
            parameters = listOf(
                AgentToolParameterSchema(
                    name = "planId",
                    type = "integer",
                    required = true,
                    description = "Target Plan ID.",
                    minValue = 1.0
                ),
                AgentToolParameterSchema(
                    name = "title",
                    type = "string",
                    required = true,
                    description = "Checklist title."
                ),
                AgentToolParameterSchema(
                    name = "items",
                    type = "array",
                    required = true,
                    description = "List of checklist item strings."
                )
            ),
            riskClassification = ToolRiskClassification.REVERSIBLE_WRITE,
            isIdempotent = false,
            repositoryOrEngineTarget = "PlanRepository.addChecklist"
        ),
        AgentToolDefinition(
            toolId = "plan.add_checklist_item",
            group = AgentCapabilityGroup.PLANS,
            title = "Add Item to Plan Checklist",
            description = "Appends an item to an existing checklist group in a plan.",
            parameters = listOf(
                AgentToolParameterSchema(
                    name = "planId",
                    type = "integer",
                    required = true,
                    description = "Target Plan ID.",
                    minValue = 1.0
                ),
                AgentToolParameterSchema(
                    name = "parentChecklistItemId",
                    type = "integer",
                    required = true,
                    description = "PlanItem ID of the parent CHECKLIST group.",
                    minValue = 1.0
                ),
                AgentToolParameterSchema(
                    name = "text",
                    type = "string",
                    required = true,
                    description = "Checklist sub-item text."
                )
            ),
            riskClassification = ToolRiskClassification.REVERSIBLE_WRITE,
            isIdempotent = false,
            repositoryOrEngineTarget = "PlanRepository.addChecklistItem"
        ),
        AgentToolDefinition(
            toolId = "plan.toggle_checklist_item",
            group = AgentCapabilityGroup.PLANS,
            title = "Toggle Plan Checklist Item",
            description = "Marks a checklist sub-item as checked or unchecked.",
            parameters = listOf(
                AgentToolParameterSchema(
                    name = "checklistItemId",
                    type = "integer",
                    required = true,
                    description = "PlanChecklistItem ID.",
                    minValue = 1.0
                ),
                AgentToolParameterSchema(
                    name = "planId",
                    type = "integer",
                    required = true,
                    description = "Parent Plan ID.",
                    minValue = 1.0
                ),
                AgentToolParameterSchema(
                    name = "checked",
                    type = "boolean",
                    required = true,
                    description = "True to check, false to uncheck."
                )
            ),
            riskClassification = ToolRiskClassification.REVERSIBLE_WRITE,
            isIdempotent = true,
            repositoryOrEngineTarget = "PlanRepository.toggleChecklistItem"
        ),
        AgentToolDefinition(
            toolId = "plan.add_task",
            group = AgentCapabilityGroup.PLANS,
            title = "Add Task / Milestone to Plan",
            description = "Adds an actionable task or milestone to a plan, optionally with a due date.",
            parameters = listOf(
                AgentToolParameterSchema(
                    name = "planId",
                    type = "integer",
                    required = true,
                    description = "Target Plan ID.",
                    minValue = 1.0
                ),
                AgentToolParameterSchema(
                    name = "title",
                    type = "string",
                    required = true,
                    description = "Task title."
                ),
                AgentToolParameterSchema(
                    name = "description",
                    type = "string",
                    required = false,
                    description = "Task description."
                ),
                AgentToolParameterSchema(
                    name = "dueAtMillis",
                    type = "integer",
                    required = false,
                    description = "Optional due timestamp in epoch milliseconds."
                )
            ),
            riskClassification = ToolRiskClassification.REVERSIBLE_WRITE,
            isIdempotent = false,
            repositoryOrEngineTarget = "PlanRepository.addTask"
        ),
        AgentToolDefinition(
            toolId = "plan.toggle_task",
            group = AgentCapabilityGroup.PLANS,
            title = "Toggle Plan Task Completion",
            description = "Marks a plan task/milestone as completed or active.",
            parameters = listOf(
                AgentToolParameterSchema(
                    name = "taskId",
                    type = "integer",
                    required = true,
                    description = "PlanItem ID of the TASK.",
                    minValue = 1.0
                ),
                AgentToolParameterSchema(
                    name = "planId",
                    type = "integer",
                    required = true,
                    description = "Parent Plan ID.",
                    minValue = 1.0
                ),
                AgentToolParameterSchema(
                    name = "completed",
                    type = "boolean",
                    required = true,
                    description = "True if completed, false otherwise."
                )
            ),
            riskClassification = ToolRiskClassification.REVERSIBLE_WRITE,
            isIdempotent = true,
            repositoryOrEngineTarget = "PlanRepository.toggleTask"
        ),
        AgentToolDefinition(
            toolId = "plan.add_metric",
            group = AgentCapabilityGroup.PLANS,
            title = "Add Target Metric to Plan",
            description = "Adds a key financial target metric (label, value, unit) to a plan.",
            parameters = listOf(
                AgentToolParameterSchema(
                    name = "planId",
                    type = "integer",
                    required = true,
                    description = "Target Plan ID.",
                    minValue = 1.0
                ),
                AgentToolParameterSchema(
                    name = "label",
                    type = "string",
                    required = true,
                    description = "Metric label (e.g., Target Down Payment)."
                ),
                AgentToolParameterSchema(
                    name = "value",
                    type = "string",
                    required = true,
                    description = "Metric value (e.g., $60,000)."
                ),
                AgentToolParameterSchema(
                    name = "unit",
                    type = "string",
                    required = false,
                    description = "Optional metric unit or timeframe."
                )
            ),
            riskClassification = ToolRiskClassification.REVERSIBLE_WRITE,
            isIdempotent = false,
            repositoryOrEngineTarget = "PlanRepository.addMetric"
        ),
        AgentToolDefinition(
            toolId = "plan.archive",
            group = AgentCapabilityGroup.PLANS,
            title = "Archive or Unarchive Plan",
            description = "Archives or restores a financial plan.",
            parameters = listOf(
                AgentToolParameterSchema(
                    name = "planId",
                    type = "integer",
                    required = true,
                    description = "Target Plan ID.",
                    minValue = 1.0
                ),
                AgentToolParameterSchema(
                    name = "archived",
                    type = "boolean",
                    required = true,
                    description = "True to archive, false to restore to ACTIVE."
                )
            ),
            riskClassification = ToolRiskClassification.REVERSIBLE_WRITE,
            isIdempotent = true,
            repositoryOrEngineTarget = "PlanRepository.updatePlanStatus"
        ),
        AgentToolDefinition(
            toolId = "plan.delete",
            group = AgentCapabilityGroup.PLANS,
            title = "Delete Financial Plan",
            description = "Permanently deletes a financial plan and its items. Requires explicit user approval.",
            parameters = listOf(
                AgentToolParameterSchema(
                    name = "planId",
                    type = "integer",
                    required = true,
                    description = "Plan ID to delete.",
                    minValue = 1.0
                )
            ),
            riskClassification = ToolRiskClassification.DESTRUCTIVE_OR_SENSITIVE,
            isIdempotent = true,
            repositoryOrEngineTarget = "PlanRepository.deletePlan"
        ),

        // ====================================================================
        // GROUP 4 — HISTORY & SAVED CALCULATIONS
        // ====================================================================
        AgentToolDefinition(
            toolId = "history.search",
            group = AgentCapabilityGroup.HISTORY_AND_SAVED,
            title = "Search Calculation History",
            description = "Searches and filters local calculation history records.",
            parameters = listOf(
                AgentToolParameterSchema(
                    name = "query",
                    type = "string",
                    required = false,
                    description = "Optional search text matching title, inputs, or result."
                ),
                AgentToolParameterSchema(
                    name = "calculatorId",
                    type = "string",
                    required = false,
                    description = "Optional calculator key filter.",
                    allowedValues = SUPPORTED_CALCULATOR_IDS
                ),
                AgentToolParameterSchema(
                    name = "favoritesOnly",
                    type = "boolean",
                    required = false,
                    description = "If true, returns only favorited history entries."
                ),
                AgentToolParameterSchema(
                    name = "limit",
                    type = "integer",
                    required = false,
                    description = "Maximum records to return (default 20).",
                    minValue = 1.0,
                    maxValue = 100.0
                )
            ),
            riskClassification = ToolRiskClassification.READ_ONLY,
            isIdempotent = true,
            repositoryOrEngineTarget = "CalculationHistoryDao"
        ),
        AgentToolDefinition(
            toolId = "saved.search",
            group = AgentCapabilityGroup.HISTORY_AND_SAVED,
            title = "Search Saved Calculations",
            description = "Searches user-saved calculations ('My Calculations').",
            parameters = listOf(
                AgentToolParameterSchema(
                    name = "query",
                    type = "string",
                    required = false,
                    description = "Optional search text matching title, calculatorTitle, inputsSummary, or resultSummary."
                ),
                AgentToolParameterSchema(
                    name = "calculatorId",
                    type = "string",
                    required = false,
                    description = "Optional calculator key filter.",
                    allowedValues = SUPPORTED_CALCULATOR_IDS
                )
            ),
            riskClassification = ToolRiskClassification.READ_ONLY,
            isIdempotent = true,
            repositoryOrEngineTarget = "SavedCalculationDao"
        ),
        AgentToolDefinition(
            toolId = "saved.get_detail",
            group = AgentCapabilityGroup.HISTORY_AND_SAVED,
            title = "Get Saved Calculation Detail",
            description = "Retrieves full details, input state, result state, and linked schedules for a SavedCalculation.",
            parameters = listOf(
                AgentToolParameterSchema(
                    name = "savedCalculationId",
                    type = "integer",
                    required = true,
                    description = "SavedCalculation ID.",
                    minValue = 1.0
                )
            ),
            riskClassification = ToolRiskClassification.READ_ONLY,
            isIdempotent = true,
            repositoryOrEngineTarget = "SavedCalculationDao.getById + CalendarRepository.observeEntriesForSavedCalculation"
        ),
        AgentToolDefinition(
            toolId = "saved.recalculate",
            group = AgentCapabilityGroup.HISTORY_AND_SAVED,
            title = "Recalculate Saved Calculation",
            description = "Re-runs the calculation engine for an existing SavedCalculation with optional input overrides.",
            parameters = listOf(
                AgentToolParameterSchema(
                    name = "savedCalculationId",
                    type = "integer",
                    required = true,
                    description = "SavedCalculation ID.",
                    minValue = 1.0
                ),
                AgentToolParameterSchema(
                    name = "overrideInputs",
                    type = "object",
                    required = false,
                    description = "Optional map of input parameters to override."
                ),
                AgentToolParameterSchema(
                    name = "updateSavedRecord",
                    type = "boolean",
                    required = false,
                    description = "If true, updates the SavedCalculation record with the new result."
                )
            ),
            riskClassification = ToolRiskClassification.REVERSIBLE_WRITE,
            isIdempotent = true,
            repositoryOrEngineTarget = "SavedCalculationDao + Calculator Engines"
        ),
        AgentToolDefinition(
            toolId = "saved.rename",
            group = AgentCapabilityGroup.HISTORY_AND_SAVED,
            title = "Rename Saved Calculation",
            description = "Renames a SavedCalculation record.",
            parameters = listOf(
                AgentToolParameterSchema(
                    name = "savedCalculationId",
                    type = "integer",
                    required = true,
                    description = "SavedCalculation ID.",
                    minValue = 1.0
                ),
                AgentToolParameterSchema(
                    name = "newTitle",
                    type = "string",
                    required = true,
                    description = "New non-empty title."
                )
            ),
            riskClassification = ToolRiskClassification.REVERSIBLE_WRITE,
            isIdempotent = true,
            repositoryOrEngineTarget = "SavedCalculationDao.rename"
        ),
        AgentToolDefinition(
            toolId = "saved.duplicate",
            group = AgentCapabilityGroup.HISTORY_AND_SAVED,
            title = "Duplicate Saved Calculation",
            description = "Creates a duplicate copy of an existing SavedCalculation.",
            parameters = listOf(
                AgentToolParameterSchema(
                    name = "savedCalculationId",
                    type = "integer",
                    required = true,
                    description = "SavedCalculation ID to copy.",
                    minValue = 1.0
                )
            ),
            riskClassification = ToolRiskClassification.REVERSIBLE_WRITE,
            isIdempotent = false,
            repositoryOrEngineTarget = "SavedCalculationDao.insert"
        ),
        AgentToolDefinition(
            toolId = "saved.format_share_text",
            group = AgentCapabilityGroup.HISTORY_AND_SAVED,
            title = "Format Saved Calculation for Copy/Share",
            description = "Formats a SavedCalculation into clean plain text suitable for copying or sharing.",
            parameters = listOf(
                AgentToolParameterSchema(
                    name = "savedCalculationId",
                    type = "integer",
                    required = true,
                    description = "SavedCalculation ID.",
                    minValue = 1.0
                )
            ),
            riskClassification = ToolRiskClassification.READ_ONLY,
            isIdempotent = true,
            repositoryOrEngineTarget = "SavedCalculationDao.getById"
        ),
        AgentToolDefinition(
            toolId = "saved.delete",
            group = AgentCapabilityGroup.HISTORY_AND_SAVED,
            title = "Delete Saved Calculation",
            description = "Permanently deletes a SavedCalculation. Requires explicit user approval.",
            parameters = listOf(
                AgentToolParameterSchema(
                    name = "savedCalculationId",
                    type = "integer",
                    required = true,
                    description = "SavedCalculation ID to delete.",
                    minValue = 1.0
                )
            ),
            riskClassification = ToolRiskClassification.DESTRUCTIVE_OR_SENSITIVE,
            isIdempotent = true,
            repositoryOrEngineTarget = "SavedCalculationDao.deleteById"
        ),
        AgentToolDefinition(
            toolId = "history.delete",
            group = AgentCapabilityGroup.HISTORY_AND_SAVED,
            title = "Delete Calculation History",
            description = "Deletes a specific calculation history item or clears all history. Requires explicit user approval.",
            parameters = listOf(
                AgentToolParameterSchema(
                    name = "historyId",
                    type = "integer",
                    required = false,
                    description = "Specific CalculationHistory ID to delete.",
                    minValue = 1.0
                ),
                AgentToolParameterSchema(
                    name = "clearAll",
                    type = "boolean",
                    required = false,
                    description = "If true, clears all calculation history."
                )
            ),
            riskClassification = ToolRiskClassification.DESTRUCTIVE_OR_SENSITIVE,
            isIdempotent = true,
            repositoryOrEngineTarget = "CalculationHistoryDao.deleteById / clearAll"
        ),

        // ====================================================================
        // GROUP 5 — CALENDAR, REMINDERS & SCHEDULING
        // ====================================================================
        AgentToolDefinition(
            toolId = "calendar.list_upcoming",
            group = AgentCapabilityGroup.CALENDAR,
            title = "List Upcoming Calendar Items",
            description = "Lists upcoming tasks, reminders, events, financial dates, and plan milestones within a horizon.",
            parameters = listOf(
                AgentToolParameterSchema(
                    name = "daysAhead",
                    type = "integer",
                    required = false,
                    description = "Number of days ahead to inspect (1 to 365, default 30).",
                    minValue = 1.0,
                    maxValue = 365.0
                ),
                AgentToolParameterSchema(
                    name = "typeFilter",
                    type = "string",
                    required = false,
                    description = "Optional ScheduleType filter.",
                    allowedValues = ScheduleType.entries.map { it.name }
                )
            ),
            riskClassification = ToolRiskClassification.READ_ONLY,
            isIdempotent = true,
            repositoryOrEngineTarget = "CalendarRepository + RecurrenceResolver"
        ),
        AgentToolDefinition(
            toolId = "calendar.search",
            group = AgentCapabilityGroup.CALENDAR,
            title = "Search Calendar Schedules",
            description = "Searches schedule entries by title, description, or category.",
            parameters = listOf(
                AgentToolParameterSchema(
                    name = "query",
                    type = "string",
                    required = true,
                    description = "Search query string."
                ),
                AgentToolParameterSchema(
                    name = "typeFilter",
                    type = "string",
                    required = false,
                    description = "Optional ScheduleType filter.",
                    allowedValues = ScheduleType.entries.map { it.name }
                )
            ),
            riskClassification = ToolRiskClassification.READ_ONLY,
            isIdempotent = true,
            repositoryOrEngineTarget = "CalendarRepository.observeSearchEntries"
        ),
        AgentToolDefinition(
            toolId = "calendar.get_detail",
            group = AgentCapabilityGroup.CALENDAR,
            title = "Get Calendar Item Detail",
            description = "Gets full schedule details, recurrence rule summary, reminder offset, and linked plan/calculation.",
            parameters = listOf(
                AgentToolParameterSchema(
                    name = "scheduleId",
                    type = "string",
                    required = true,
                    description = "Compound schedule ID (e.g., 'schedule_12' or '12')."
                )
            ),
            riskClassification = ToolRiskClassification.READ_ONLY,
            isIdempotent = true,
            repositoryOrEngineTarget = "CalendarRepository.getCalendarItemById"
        ),
        AgentToolDefinition(
            toolId = "calendar.create_task",
            group = AgentCapabilityGroup.CALENDAR,
            title = "Create Scheduled Task",
            description = "Creates a new TASK in the DexCalc Calendar with optional reminder, recurrence, plan link, or calculation link.",
            parameters = scheduleCreationParameters(),
            riskClassification = ToolRiskClassification.REVERSIBLE_WRITE,
            permissionRequirement = ToolPermissionRequirement.POST_NOTIFICATIONS,
            isIdempotent = false,
            repositoryOrEngineTarget = "CalendarRepository.createScheduleEntry(TASK)"
        ),
        AgentToolDefinition(
            toolId = "calendar.create_reminder",
            group = AgentCapabilityGroup.CALENDAR,
            title = "Create Reminder",
            description = "Creates a new REMINDER in the DexCalc Calendar and schedules an Android alarm notification.",
            parameters = scheduleCreationParameters(),
            riskClassification = ToolRiskClassification.REVERSIBLE_WRITE,
            permissionRequirement = ToolPermissionRequirement.POST_NOTIFICATIONS,
            isIdempotent = false,
            repositoryOrEngineTarget = "CalendarRepository.createScheduleEntry(REMINDER) + AndroidReminderScheduler"
        ),
        AgentToolDefinition(
            toolId = "calendar.create_event",
            group = AgentCapabilityGroup.CALENDAR,
            title = "Create Calendar Event",
            description = "Creates a new EVENT in the DexCalc Calendar with start/end times and optional reminder.",
            parameters = scheduleCreationParameters(),
            riskClassification = ToolRiskClassification.REVERSIBLE_WRITE,
            permissionRequirement = ToolPermissionRequirement.POST_NOTIFICATIONS,
            isIdempotent = false,
            repositoryOrEngineTarget = "CalendarRepository.createScheduleEntry(EVENT)"
        ),
        AgentToolDefinition(
            toolId = "calendar.create_financial_date",
            group = AgentCapabilityGroup.CALENDAR,
            title = "Create Financial Due Date",
            description = "Creates a FINANCIAL_DATE entry (e.g. tax deadline, loan repayment, bill due date) with optional amount and currency.",
            parameters = scheduleCreationParameters(),
            riskClassification = ToolRiskClassification.REVERSIBLE_WRITE,
            permissionRequirement = ToolPermissionRequirement.POST_NOTIFICATIONS,
            isIdempotent = false,
            repositoryOrEngineTarget = "CalendarRepository.createScheduleEntry(FINANCIAL_DATE)"
        ),
        AgentToolDefinition(
            toolId = "calendar.update_schedule",
            group = AgentCapabilityGroup.CALENDAR,
            title = "Update Schedule or Reminder",
            description = "Updates an existing schedule entry's title, start time, recurrence, amount, or reminder offset.",
            parameters = listOf(
                AgentToolParameterSchema(
                    name = "scheduleId",
                    type = "integer",
                    required = true,
                    description = "Numeric ScheduleEntry ID.",
                    minValue = 1.0
                ),
                AgentToolParameterSchema(
                    name = "title",
                    type = "string",
                    required = false,
                    description = "Updated title."
                ),
                AgentToolParameterSchema(
                    name = "description",
                    type = "string",
                    required = false,
                    description = "Updated description."
                ),
                AgentToolParameterSchema(
                    name = "startAtMillis",
                    type = "integer",
                    required = false,
                    description = "Updated start timestamp in epoch milliseconds."
                ),
                AgentToolParameterSchema(
                    name = "reminderOffsetMinutes",
                    type = "integer",
                    required = false,
                    description = "Reminder offset in minutes before startAt (or -1 to disable reminder).",
                    minValue = -1.0,
                    maxValue = 10080.0
                ),
                AgentToolParameterSchema(
                    name = "recurrence",
                    type = "string",
                    required = false,
                    description = "Recurrence rule (NONE, DAILY, WEEKLY, MONTHLY, YEARLY, or CUSTOM:...)."
                ),
                AgentToolParameterSchema(
                    name = "amount",
                    type = "number",
                    required = false,
                    description = "Optional financial amount.",
                    minValue = 0.0
                )
            ),
            riskClassification = ToolRiskClassification.REVERSIBLE_WRITE,
            permissionRequirement = ToolPermissionRequirement.POST_NOTIFICATIONS,
            isIdempotent = true,
            repositoryOrEngineTarget = "CalendarRepository.updateScheduleEntry / updateScheduleReminder"
        ),
        AgentToolDefinition(
            toolId = "calendar.complete_item",
            group = AgentCapabilityGroup.CALENDAR,
            title = "Complete or Reopen Calendar Item",
            description = "Marks a schedule entry or plan task as completed or active.",
            parameters = listOf(
                AgentToolParameterSchema(
                    name = "scheduleId",
                    type = "string",
                    required = true,
                    description = "Schedule ID ('schedule_12', 'plan_task_5', or numeric ID)."
                ),
                AgentToolParameterSchema(
                    name = "completed",
                    type = "boolean",
                    required = true,
                    description = "True to mark completed, false to mark active."
                )
            ),
            riskClassification = ToolRiskClassification.REVERSIBLE_WRITE,
            isIdempotent = true,
            repositoryOrEngineTarget = "CalendarRepository.toggleScheduleCompletion / togglePlanTaskCompletion"
        ),
        AgentToolDefinition(
            toolId = "calendar.snooze_reminder",
            group = AgentCapabilityGroup.CALENDAR,
            title = "Snooze Schedule Reminder",
            description = "Snoozes an active reminder notification for a specified number of minutes.",
            parameters = listOf(
                AgentToolParameterSchema(
                    name = "scheduleId",
                    type = "integer",
                    required = true,
                    description = "Numeric ScheduleEntry ID.",
                    minValue = 1.0
                ),
                AgentToolParameterSchema(
                    name = "snoozeMinutes",
                    type = "integer",
                    required = false,
                    description = "Minutes to snooze (1 to 1440, default 15).",
                    minValue = 1.0,
                    maxValue = 1440.0
                )
            ),
            riskClassification = ToolRiskClassification.REVERSIBLE_WRITE,
            permissionRequirement = ToolPermissionRequirement.POST_NOTIFICATIONS,
            isIdempotent = true,
            repositoryOrEngineTarget = "AndroidReminderScheduler.snoozeReminder"
        ),
        AgentToolDefinition(
            toolId = "calendar.delete_item",
            group = AgentCapabilityGroup.CALENDAR,
            title = "Delete Calendar Item",
            description = "Permanently deletes a schedule entry or plan task and cancels its alarms. Requires explicit user approval.",
            parameters = listOf(
                AgentToolParameterSchema(
                    name = "scheduleId",
                    type = "string",
                    required = true,
                    description = "Schedule ID ('schedule_12', 'plan_task_5', or numeric ID)."
                )
            ),
            riskClassification = ToolRiskClassification.DESTRUCTIVE_OR_SENSITIVE,
            isIdempotent = true,
            repositoryOrEngineTarget = "CalendarRepository.deleteScheduleEntry / deletePlanTask"
        ),

        // ====================================================================
        // GROUP 6 — SETTINGS, NOTIFICATIONS & WIDGETS
        // ====================================================================
        AgentToolDefinition(
            toolId = "settings.get",
            group = AgentCapabilityGroup.SETTINGS_AND_DEVICE,
            title = "Get User Settings & Preferences",
            description = "Reads current theme mode, default currency, selected tax country, number format, and calculator preferences.",
            parameters = emptyList(),
            riskClassification = ToolRiskClassification.READ_ONLY,
            isIdempotent = true,
            repositoryOrEngineTarget = "UserSettings"
        ),
        AgentToolDefinition(
            toolId = "settings.set_theme",
            group = AgentCapabilityGroup.SETTINGS_AND_DEVICE,
            title = "Set App Theme Mode",
            description = "Sets the DexCalc appearance theme to SYSTEM, DARK, or LIGHT.",
            parameters = listOf(
                AgentToolParameterSchema(
                    name = "themeMode",
                    type = "string",
                    required = true,
                    description = "Theme mode.",
                    allowedValues = listOf("SYSTEM", "DARK", "LIGHT")
                )
            ),
            riskClassification = ToolRiskClassification.REVERSIBLE_WRITE,
            isIdempotent = true,
            repositoryOrEngineTarget = "UserSettings.setThemeMode"
        ),
        AgentToolDefinition(
            toolId = "settings.set_currency",
            group = AgentCapabilityGroup.SETTINGS_AND_DEVICE,
            title = "Set Default Currency",
            description = "Updates the user's default ISO-4217 currency code across calculators.",
            parameters = listOf(
                AgentToolParameterSchema(
                    name = "currencyCode",
                    type = "string",
                    required = true,
                    description = "Supported 3-letter ISO-4217 currency code (e.g. USD, EUR, GBP, NGN).",
                    allowedValues = CurrencyRepository.ALL_CURRENCIES.map { it.code }
                )
            ),
            riskClassification = ToolRiskClassification.REVERSIBLE_WRITE,
            isIdempotent = true,
            repositoryOrEngineTarget = "UserSettings.setDefaultCurrency"
        ),
        AgentToolDefinition(
            toolId = "settings.set_tax_country",
            group = AgentCapabilityGroup.SETTINGS_AND_DEVICE,
            title = "Set Default Tax Country",
            description = "Updates the user's selected tax jurisdiction preset.",
            parameters = listOf(
                AgentToolParameterSchema(
                    name = "countryName",
                    type = "string",
                    required = true,
                    description = "Supported tax country preset name.",
                    allowedValues = TaxEngine.SUPPORTED_PRESETS.map { it.country }
                )
            ),
            riskClassification = ToolRiskClassification.REVERSIBLE_WRITE,
            isIdempotent = true,
            repositoryOrEngineTarget = "UserSettings.setTaxCountry"
        ),
        AgentToolDefinition(
            toolId = "device.get_notification_status",
            group = AgentCapabilityGroup.SETTINGS_AND_DEVICE,
            title = "Get Notification & Alarm Status",
            description = "Checks whether Android notifications and exact alarms are enabled for DexCalc.",
            parameters = emptyList(),
            riskClassification = ToolRiskClassification.READ_ONLY,
            isIdempotent = true,
            repositoryOrEngineTarget = "AndroidReminderScheduler / NotificationManagerCompat"
        ),
        AgentToolDefinition(
            toolId = "device.request_notification_permission",
            group = AgentCapabilityGroup.SETTINGS_AND_DEVICE,
            title = "Request Notification Permission or Open Settings",
            description = "Triggers the Android notification permission flow or opens app notification settings.",
            parameters = emptyList(),
            riskClassification = ToolRiskClassification.REVERSIBLE_WRITE,
            permissionRequirement = ToolPermissionRequirement.POST_NOTIFICATIONS,
            isIdempotent = true,
            repositoryOrEngineTarget = "CreateScheduleScreen.requestOrOpenNotificationPermission"
        ),
        AgentToolDefinition(
            toolId = "device.refresh_widgets",
            group = AgentCapabilityGroup.SETTINGS_AND_DEVICE,
            title = "Refresh Home-Screen Widgets",
            description = "Refreshes all placed DexCalc Glance widgets (Upcoming, Today, Goals).",
            parameters = emptyList(),
            riskClassification = ToolRiskClassification.READ_ONLY,
            isIdempotent = true,
            repositoryOrEngineTarget = "DexCalcWidgetUpdater.updateAll"
        )
    )

    val allToolsById: Map<String, AgentToolDefinition> = allTools.associateBy { it.toolId }

    fun getTool(toolId: String): AgentToolDefinition? = allToolsById[toolId]

    fun isAllowlisted(toolId: String): Boolean = allToolsById.containsKey(toolId)

    /**
     * Validates that [toolId] is allowlisted and that [arguments] satisfy all parameter schemas.
     */
    fun validateRequest(toolId: String, arguments: Map<String, Any?>): ToolValidationResult {
        val definition = allToolsById[toolId]
            ?: return ToolValidationResult.UnauthorizedTool(toolId)

        val errors = mutableListOf<String>()

        for (param in definition.parameters) {
            val rawValue = arguments[param.name]
            if (rawValue == null) {
                if (param.required) {
                    errors.add("Missing required parameter '${param.name}'")
                }
                continue
            }

            when (param.type) {
                "string" -> {
                    val str = rawValue.toString().trim()
                    if (param.required && str.isEmpty()) {
                        errors.add("Parameter '${param.name}' must not be blank")
                    }
                    if (param.allowedValues != null && str !in param.allowedValues) {
                        errors.add("Parameter '${param.name}' value '$str' is not in allowed values")
                    }
                }
                "number", "integer" -> {
                    val num = when (rawValue) {
                        is Number -> rawValue.toDouble()
                        is String -> rawValue.toDoubleOrNull()
                        else -> null
                    }
                    if (num == null || num.isNaN() || num.isInfinite()) {
                        errors.add("Parameter '${param.name}' must be a valid ${param.type}")
                    } else {
                        if (param.minValue != null && num < param.minValue) {
                            errors.add("Parameter '${param.name}' ($num) must be >= ${param.minValue}")
                        }
                        if (param.maxValue != null && num > param.maxValue) {
                            errors.add("Parameter '${param.name}' ($num) must be <= ${param.maxValue}")
                        }
                    }
                }
                "boolean" -> {
                    val isBool = rawValue is Boolean ||
                        (rawValue is String && (rawValue.equals("true", true) || rawValue.equals("false", true)))
                    if (!isBool) {
                        errors.add("Parameter '${param.name}' must be a boolean")
                    }
                }
                "array" -> {
                    if (rawValue !is Collection<*> && rawValue !is Array<*>) {
                        errors.add("Parameter '${param.name}' must be an array/list")
                    }
                }
                "object" -> {
                    if (rawValue !is Map<*, *>) {
                        errors.add("Parameter '${param.name}' must be an object/map")
                    }
                }
            }
        }

        // Additional domain-specific validation for calc.run and calc.save
        if ((toolId == "calc.run" || toolId == "calc.save") && errors.isEmpty()) {
            val calcId = arguments["calculatorId"]?.toString()?.trim().orEmpty()
            @Suppress("UNCHECKED_CAST")
            val inputs = arguments["inputs"] as? Map<String, Any?> ?: emptyMap()
            errors.addAll(validateCalculatorInputs(calcId, inputs))
        }

        return if (errors.isEmpty()) {
            ToolValidationResult.Valid
        } else {
            ToolValidationResult.InvalidArguments(toolId, errors)
        }
    }

    /**
     * Validates calculator-specific inputs against each engine's domain constraints.
     */
    fun validateCalculatorInputs(calculatorId: String, inputs: Map<String, Any?>): List<String> {
        val errors = mutableListOf<String>()
        fun num(key: String): Double? {
            val v = inputs[key] ?: return null
            return when (v) {
                is Number -> v.toDouble()
                is String -> v.replace(",", "").trim().toDoubleOrNull()
                else -> null
            }
        }

        when (calculatorId) {
            "CURRENCY" -> {
                val amount = num("amount")
                val from = inputs["fromCurrency"]?.toString()?.trim()?.uppercase().orEmpty()
                val to = inputs["toCurrency"]?.toString()?.trim()?.uppercase().orEmpty()
                if (amount == null || amount < 0.0) errors.add("CURRENCY 'amount' must be >= 0")
                if (from.length != 3) errors.add("CURRENCY 'fromCurrency' must be a 3-letter ISO code")
                if (to.length != 3) errors.add("CURRENCY 'toCurrency' must be a 3-letter ISO code")
            }
            "SALARY" -> {
                val gross = num("grossAmount")
                val tax = num("taxPercentage") ?: 0.0
                val pension = num("pensionPercentage") ?: 0.0
                if (gross == null || gross <= 0.0) errors.add("SALARY 'grossAmount' must be > 0")
                if (tax < 0.0 || tax > 100.0) errors.add("SALARY 'taxPercentage' must be between 0 and 100")
                if (pension < 0.0 || pension > 100.0) errors.add("SALARY 'pensionPercentage' must be between 0 and 100")
            }
            "TAX" -> {
                val gross = num("grossIncome")
                if (gross == null || gross <= 0.0) errors.add("TAX 'grossIncome' must be > 0")
                val country = inputs["country"]?.toString()?.trim()
                if (!country.isNullOrBlank()) {
                    val supported = TaxEngine.SUPPORTED_PRESETS.any {
                        it.country.equals(country, ignoreCase = true) ||
                            it.countryCode.equals(country, ignoreCase = true)
                    }
                    if (!supported) {
                        errors.add("TAX 'country' ('$country') is not in supported presets (${TaxEngine.SUPPORTED_PRESETS.joinToString { it.country }})")
                    }
                }
            }
            "COMPOUND" -> {
                val principal = num("principal")
                val years = num("years")
                if (principal == null || principal < 0.0) errors.add("COMPOUND 'principal' must be >= 0")
                if (years == null || years < 1.0 || years > 100.0) errors.add("COMPOUND 'years' must be between 1 and 100")
            }
            "MORTGAGE" -> {
                val homePrice = num("homePrice")
                val downPayment = num("downPayment") ?: 0.0
                val termYears = num("loanTermYears") ?: 30.0
                if (homePrice == null || homePrice <= 0.0) errors.add("MORTGAGE 'homePrice' must be > 0")
                if (homePrice != null && downPayment >= homePrice) errors.add("MORTGAGE 'downPayment' must be less than 'homePrice'")
                if (termYears <= 0.0 || termYears > 50.0) errors.add("MORTGAGE 'loanTermYears' must be between 1 and 50")
            }
            "LOAN" -> {
                val loanAmount = num("loanAmount")
                val termYears = num("loanTermYears")
                if (loanAmount == null || loanAmount <= 0.0) errors.add("LOAN 'loanAmount' must be > 0")
                if (termYears == null || termYears <= 0.0) errors.add("LOAN 'loanTermYears' must be > 0")
            }
            "MARGIN" -> {
                val revenue = num("revenue")
                val cost = num("cost")
                if (revenue == null || revenue <= 0.0) errors.add("MARGIN 'revenue' must be > 0")
                if (cost == null || cost < 0.0) errors.add("MARGIN 'cost' must be >= 0")
            }
            "ROI" -> {
                val initialInvestment = num("initialInvestment")
                val finalReturn = num("finalReturn")
                if (initialInvestment == null || initialInvestment <= 0.0) errors.add("ROI 'initialInvestment' must be > 0")
                if (finalReturn == null || finalReturn < 0.0) errors.add("ROI 'finalReturn' must be >= 0")
            }
            "BREAKEVEN" -> {
                val fixedCosts = num("fixedCosts")
                val variableCost = num("variableCostPerUnit")
                val sellingPrice = num("sellingPricePerUnit")
                if (fixedCosts == null || fixedCosts < 0.0) errors.add("BREAKEVEN 'fixedCosts' must be >= 0")
                if (variableCost == null || variableCost < 0.0) errors.add("BREAKEVEN 'variableCostPerUnit' must be >= 0")
                if (sellingPrice == null || sellingPrice <= 0.0) errors.add("BREAKEVEN 'sellingPricePerUnit' must be > 0")
                if (variableCost != null && sellingPrice != null && sellingPrice <= variableCost) {
                    errors.add("BREAKEVEN 'sellingPricePerUnit' must be strictly greater than 'variableCostPerUnit'")
                }
            }
            "DISCOUNT" -> {
                val originalPrice = num("originalPrice")
                val discountPercent = num("discountPercent")
                if (originalPrice == null || originalPrice <= 0.0) errors.add("DISCOUNT 'originalPrice' must be > 0")
                if (discountPercent == null || discountPercent < 0.0 || discountPercent > 100.0) {
                    errors.add("DISCOUNT 'discountPercent' must be between 0 and 100")
                }
            }
            "PERCENTAGE" -> {
                val valX = num("valX")
                val valY = num("valY")
                if (valX == null) errors.add("PERCENTAGE 'valX' is required")
                if (valY == null) errors.add("PERCENTAGE 'valY' is required")
            }
        }
        return errors
    }

    private fun scheduleCreationParameters(): List<AgentToolParameterSchema> = listOf(
        AgentToolParameterSchema(
            name = "title",
            type = "string",
            required = true,
            description = "Schedule entry title."
        ),
        AgentToolParameterSchema(
            name = "startAtMillis",
            type = "integer",
            required = true,
            description = "Start timestamp in epoch milliseconds.",
            minValue = 1.0
        ),
        AgentToolParameterSchema(
            name = "description",
            type = "string",
            required = false,
            description = "Optional notes or description."
        ),
        AgentToolParameterSchema(
            name = "endAtMillis",
            type = "integer",
            required = false,
            description = "Optional end timestamp in epoch milliseconds."
        ),
        AgentToolParameterSchema(
            name = "allDay",
            type = "boolean",
            required = false,
            description = "Whether the schedule is an all-day item."
        ),
        AgentToolParameterSchema(
            name = "recurrence",
            type = "string",
            required = false,
            description = "Recurrence rule (NONE, DAILY, WEEKLY, MONTHLY, YEARLY, or CUSTOM:...)."
        ),
        AgentToolParameterSchema(
            name = "reminderOffsetMinutes",
            type = "integer",
            required = false,
            description = "Minutes before startAtMillis to trigger notification (e.g., 0, 5, 15, 30, 60, 1440).",
            minValue = 0.0,
            maxValue = 10080.0
        ),
        AgentToolParameterSchema(
            name = "linkedPlanId",
            type = "integer",
            required = false,
            description = "Optional linked Plan ID.",
            minValue = 1.0
        ),
        AgentToolParameterSchema(
            name = "linkedSavedCalculationId",
            type = "integer",
            required = false,
            description = "Optional linked SavedCalculation ID.",
            minValue = 1.0
        ),
        AgentToolParameterSchema(
            name = "amount",
            type = "number",
            required = false,
            description = "Optional financial amount associated with this schedule.",
            minValue = 0.0
        ),
        AgentToolParameterSchema(
            name = "currencyCode",
            type = "string",
            required = false,
            description = "Optional currency symbol or ISO code."
        ),
        AgentToolParameterSchema(
            name = "category",
            type = "string",
            required = false,
            description = "Optional financial category label."
        )
    )
}
