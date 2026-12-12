package com.example.agent.coordinator

import com.example.agent.model.AgentEvent
import com.example.agent.model.AgentEventType
import com.example.agent.model.AgentRunStatus
import com.example.agent.model.AgentToolRequest
import java.util.Locale

/**
 * Translates real backend [AgentEvent]s and real local [AgentToolRequest] executions into
 * truthful, concise, human-readable activity labels.
 *
 * Guarantees:
 * - Never fabricates unrelated fake progress steps.
 * - Never emits generic filler such as "Working on that...".
 * - Never exposes raw internal tool IDs (e.g. `calc.run`), JSON arguments, or private reasoning.
 * - Keeps active labels ending cleanly in `…` and completed checklist items free of trailing ellipses.
 * - Never includes failed or cancelled events in the green-checkmark completed step list.
 */
object AgentActivityFormatter {

    const val INITIAL_THINKING_LABEL = "Thinking…"

    private val GENERIC_PLACEHOLDER_LABELS = setOf(
        "working on that...",
        "working on that…",
        "working on that",
        "processing...",
        "processing…",
        "loading...",
        "loading…",
        "please wait...",
        "please wait…"
    )

    private val CALCULATOR_DISPLAY_NAMES = mapOf(
        "SALARY" to "Salary",
        "TAX" to "Tax",
        "COMPOUND" to "Compound Interest",
        "MORTGAGE" to "Mortgage",
        "LOAN" to "Business Loan",
        "MARGIN" to "Profit Margin",
        "ROI" to "ROI",
        "BREAKEVEN" to "Break-Even",
        "DISCOUNT" to "Discount",
        "PERCENTAGE" to "Percentage",
        "CURRENCY" to "Currency"
    )

    private val RAW_TOOL_ID_REGEX = Regex(
        """\b(app|calc|plan|history|saved|calendar|settings|device|server|agent|artifact|memory|skill|tool|web)\.[a-z0-9_]+\b""",
        RegexOption.IGNORE_CASE
    )

    private val INTERNAL_EVENT_NAME_REGEX = Regex(
        """^(route_selected|skill_activated|skill_loaded|server_tool_started|server_tool_completed|tool_validation_failed|tool_started|tool_completed|build_plan_started|build_plan_completed|build_file_started|build_file_completed|block\.completed|awaiting_approval|assistant_delta|usage)$""",
        RegexOption.IGNORE_CASE
    )

    private val PROVIDER_METADATA_REGEX = Regex(
        """\b(resp_[a-z0-9_]+|call_[a-z0-9_]+|gpt-[a-z0-9._-]+|openai|responses_api|prompt_tokens|completion_tokens|total_tokens)\b""",
        RegexOption.IGNORE_CASE
    )

    /** Separates a step title from its explanation inside one persisted step string (keeps Room schema unchanged). */
    const val STEP_DETAIL_SEPARATOR = "\u001F"

    /** Prefix on a step string whose underlying tool call did not complete (shown with a cross instead of a check). */
    const val FAILED_STEP_MARKER = "\u001E"

    fun isFailedStep(step: String): Boolean = step.startsWith(FAILED_STEP_MARKER)

    fun splitStep(step: String): Pair<String, String?> {
        val clean = step.removePrefix(FAILED_STEP_MARKER)
        val index = clean.indexOf(STEP_DETAIL_SEPARATOR)
        if (index < 0) return clean to null
        return clean.substring(0, index) to clean.substring(index + 1).trim().takeIf { it.isNotBlank() }
    }

    /** The explanation of the newest step that has a visible label, for the live thinking row. */
    fun formatActiveDetail(events: List<AgentEvent>): String? {
        val relevant = events.filter {
            it.parsedType != AgentEventType.FAILED &&
                it.parsedType != AgentEventType.CANCELLED &&
                it.parsedType != AgentEventType.COMPLETED &&
                it.parsedType != AgentEventType.UNKNOWN
        }
        for (event in relevant.asReversed()) {
            if (!formatEventLabel(event, forCompletedChecklist = false).isNullOrBlank()) {
                return cleanDetail(event.detail)
            }
        }
        return null
    }

    private fun cleanDetail(raw: String?): String? {
        val text = raw?.trim()?.takeIf { it.isNotBlank() && it.length <= 220 } ?: return null
        if (PROVIDER_METADATA_REGEX.containsMatchIn(text)) return null
        return text
    }

    private val COMPLETED_TENSE_EVENT_TYPES = setOf(
        AgentEventType.TOOL_COMPLETED,
        AgentEventType.SERVER_TOOL_COMPLETED,
        AgentEventType.BUILD_PLAN_COMPLETED,
        AgentEventType.BUILD_FILE_COMPLETED,
        AgentEventType.BLOCK_COMPLETED
    )

    /**
     * Resolves the single active live activity label shown next to the sparkle icon while a run is active.
     * Unknown or terminal events never produce misleading "Thinking…" progress rows.
     */
    fun formatActiveLabel(
        events: List<AgentEvent>,
        status: AgentRunStatus,
        streamingAssistantText: String = ""
    ): String {
        if (status == AgentRunStatus.STREAMING_RESPONSE && streamingAssistantText.isNotBlank()) {
            return "Writing your answer…"
        }

        val relevantEvents = events.filter {
            it.parsedType != AgentEventType.FAILED &&
                it.parsedType != AgentEventType.CANCELLED &&
                it.parsedType != AgentEventType.COMPLETED &&
                it.parsedType != AgentEventType.UNKNOWN
        }

        for (event in relevantEvents.asReversed()) {
            val formatted = formatEventLabel(event, forCompletedChecklist = false)
            if (!formatted.isNullOrBlank()) {
                return formatted
            }
        }
        return INITIAL_THINKING_LABEL
    }

    /**
     * Builds the ordered, deduplicated list of concise completed steps shown inside `Thought for Ns ›`.
     * Failed, cancelled, validation-failure, unknown, delta, and generic placeholder steps are never included.
     */
    fun buildCompletedSteps(events: List<AgentEvent>): List<String> {
        val failedRequestIds = events
            .filter {
                (it.parsedType == AgentEventType.FAILED ||
                    it.parsedType == AgentEventType.CANCELLED ||
                    it.parsedType == AgentEventType.TOOL_VALIDATION_FAILED) &&
                    !it.toolRequestId.isNullOrBlank()
            }
            .mapNotNull { it.toolRequestId }
            .toSet()

        val completedRequestIds = events
            .filter {
                (it.parsedType == AgentEventType.TOOL_COMPLETED ||
                    it.parsedType == AgentEventType.SERVER_TOOL_COMPLETED) &&
                    !it.toolRequestId.isNullOrBlank()
            }
            .mapNotNull { it.toolRequestId }
            .toSet()

        val hasBuildPlanCompleted = events.any { it.parsedType == AgentEventType.BUILD_PLAN_COMPLETED }
        val completedFileNames = events
            .filter { it.parsedType == AgentEventType.BUILD_FILE_COMPLETED }
            .mapNotNull { sanitizeFileBaseName(it.fileName)?.lowercase(Locale.US) }
            .toSet()
        val hasAnyBuildFileCompleted = events.any { it.parsedType == AgentEventType.BUILD_FILE_COMPLETED }

        val steps = mutableListOf<String>()
        val seenKeys = mutableSetOf<String>()

        for (event in events) {
            val type = event.parsedType
            if (type == AgentEventType.FAILED ||
                type == AgentEventType.CANCELLED ||
                type == AgentEventType.ASSISTANT_DELTA ||
                type == AgentEventType.AWAITING_APPROVAL ||
                type == AgentEventType.TOOL_VALIDATION_FAILED ||
                type == AgentEventType.UNKNOWN
            ) {
                continue
            }

            val reqId = event.toolRequestId
            if (!reqId.isNullOrBlank() && reqId in failedRequestIds) {
                continue
            }

            // Coalesce started -> completed pairs into a single crisp entry
            if ((type == AgentEventType.TOOL_STARTED || type == AgentEventType.SERVER_TOOL_STARTED) &&
                !reqId.isNullOrBlank() && reqId in completedRequestIds
            ) {
                continue
            }
            if (type == AgentEventType.BUILD_PLAN_STARTED && hasBuildPlanCompleted) {
                continue
            }
            if (type == AgentEventType.BUILD_FILE_STARTED) {
                val baseName = sanitizeFileBaseName(event.fileName)?.lowercase(Locale.US)
                if ((baseName != null && baseName in completedFileNames) ||
                    (baseName == null && hasAnyBuildFileCompleted)
                ) {
                    continue
                }
            }

            // Skip generic top-level "Completed" / "Thinking..." noise if real steps already exist
            if (type == AgentEventType.COMPLETED && steps.isNotEmpty()) {
                continue
            }

            val label = formatEventLabel(event, forCompletedChecklist = true)
                ?.takeIf { it.isNotBlank() }
                ?: continue

            if (isGenericThinkingOrPlaceholder(label)) continue

            val detail = cleanDetail(event.detail)
            // A finished server tool that reported an error code is shown honestly as not completed.
            val didNotComplete = type == AgentEventType.SERVER_TOOL_COMPLETED && !event.errorCode.isNullOrBlank()
            val dedupeKey = (if (didNotComplete) "x|" else "") + label.lowercase(Locale.US) + "|" + (detail?.lowercase(Locale.US) ?: "")
            if (seenKeys.add(dedupeKey)) {
                val text = if (detail != null) label + STEP_DETAIL_SEPARATOR + detail else label
                steps.add(if (didNotComplete) FAILED_STEP_MARKER + text else text)
            }
        }
        return steps
    }

    /**
     * Produces a human-readable activity label for an allowlisted local [AgentToolRequest]
     * without ever exposing raw tool IDs or sensitive payload data.
     */
    fun describeToolInvocation(
        request: AgentToolRequest,
        isCompleted: Boolean
    ): String {
        val args = request.arguments
        val calcId = (args["calculatorId"] as? String)?.trim()?.uppercase(Locale.US)
        val calcName = calcId?.let { CALCULATOR_DISPLAY_NAMES[it] ?: humanizeToken(it) }

        @Suppress("UNCHECKED_CAST")
        val inputsMap = args["inputs"] as? Map<String, Any?>

        val phrase = when (request.toolId) {
            "calc.get_schema" -> {
                if (calcName != null) {
                    if (isCompleted) "Selected $calcName" else "Choosing $calcName"
                } else {
                    if (isCompleted) "Selected calculator" else "Choosing calculator"
                }
            }
            "calc.list" -> if (isCompleted) "Checked available calculators" else "Checking available calculators"
            "calc.run" -> {
                if (calcId == "COMPOUND" && inputsMap != null) {
                    val periodDesc = describeCompoundPeriods(inputsMap)
                    if (periodDesc != null) {
                        if (isCompleted) "Ran $periodDesc" else "Running $periodDesc"
                    } else {
                        if (isCompleted) "Calculated Compound Interest" else "Running Compound Interest"
                    }
                } else if (calcName != null) {
                    if (isCompleted) "Calculated $calcName" else "Running $calcName"
                } else {
                    if (isCompleted) "Ran calculation" else "Running calculation"
                }
            }
            "calc.save" -> {
                if (calcName != null) {
                    if (isCompleted) "Saved $calcName result" else "Saving $calcName result"
                } else {
                    if (isCompleted) "Saved calculation" else "Saving calculation"
                }
            }
            "calc.attach_to_plan" -> if (isCompleted) "Linked calculation to plan" else "Linking calculation to plan"

            "history.search" -> {
                if (calcName != null) {
                    if (isCompleted) "Read your latest $calcName result" else "Reading your latest $calcName result"
                } else {
                    if (isCompleted) "Checked recent calculations" else "Checking recent calculations"
                }
            }
            "saved.search", "saved.get_detail" -> {
                if (calcName != null) {
                    if (isCompleted) "Read saved $calcName calculation" else "Reading saved $calcName calculation"
                } else {
                    if (isCompleted) "Checked saved calculations" else "Reading your saved calculations"
                }
            }
            "saved.recalculate" -> if (isCompleted) "Recalculated saved figure" else "Recalculating saved figure"
            "saved.rename" -> if (isCompleted) "Renamed saved calculation" else "Renaming saved calculation"
            "saved.duplicate" -> if (isCompleted) "Duplicated saved calculation" else "Duplicating saved calculation"
            "saved.format_share_text" -> if (isCompleted) "Prepared share summary" else "Preparing share summary"

            "plan.list", "plan.get_detail" -> if (isCompleted) "Reviewed your plans" else "Reviewing your plans"
            "plan.create" -> if (isCompleted) "Created plan" else "Creating your plan"
            "plan.rename" -> if (isCompleted) "Renamed plan" else "Renaming plan"
            "plan.add_note" -> if (isCompleted) "Added note to plan" else "Adding note to plan"
            "plan.add_checklist", "plan.add_checklist_item" ->
                if (isCompleted) "Added checklist items" else "Building plan checklist"
            "plan.add_task" -> if (isCompleted) "Added milestone to plan" else "Adding milestone to plan"
            "plan.add_metric" -> if (isCompleted) "Added target metric" else "Adding target metric"
            "plan.toggle_task", "plan.toggle_checklist_item", "plan.archive" ->
                if (isCompleted) "Updated plan progress" else "Updating plan progress"

            "calendar.list_upcoming", "calendar.search", "calendar.get_detail" ->
                if (isCompleted) "Checked upcoming reminders" else "Checking upcoming reminders"
            "calendar.create_reminder", "calendar.create_task", "calendar.create_event", "calendar.create_financial_date" ->
                if (isCompleted) "Scheduled reminder" else "Scheduling reminder"
            "calendar.update_schedule", "calendar.complete_item", "calendar.snooze_reminder" ->
                if (isCompleted) "Updated schedule" else "Updating schedule"

            "settings.get", "settings.set_theme", "settings.set_currency", "settings.set_tax_country" ->
                if (isCompleted) "Checked your settings" else "Checking your settings"
            "device.get_notification_status", "device.request_notification_permission", "device.refresh_widgets" ->
                if (isCompleted) "Checked device status" else "Checking device status"

            "app.search", "app.get_capabilities", "app.navigate", "app.open_calculator", "app.open_item" ->
                if (isCompleted) "Checked workspace context" else "Checking workspace context"

            "plan.delete", "saved.delete", "history.delete", "calendar.delete_item" ->
                if (isCompleted) "Completed confirmed removal" else "Applying confirmed change"

            else -> if (isCompleted) "Completed step" else "Running step"
        }

        return if (isCompleted) stripEllipsis(phrase) else withEllipsis(phrase)
    }

    /**
     * Formats an incoming backend or local [AgentEvent] into safe user-facing copy.
     * Unknown events always return `null` so they are never turned into misleading "Thinking…" entries.
     */
    fun formatEventLabel(
        event: AgentEvent,
        forCompletedChecklist: Boolean
    ): String? {
        val type = event.parsedType
        if (type == AgentEventType.FAILED ||
            type == AgentEventType.CANCELLED ||
            type == AgentEventType.UNKNOWN
        ) {
            return null
        }
        if (type == AgentEventType.TOOL_VALIDATION_FAILED) {
            return if (forCompletedChecklist) null else "Adjusting parameters…"
        }
        if (type == AgentEventType.ASSISTANT_DELTA) {
            return if (forCompletedChecklist) null else "Building the response…"
        }
        if (type == AgentEventType.AWAITING_APPROVAL) {
            return if (forCompletedChecklist) null else "Waiting for approval"
        }

        val isCompletedTense = forCompletedChecklist || type in COMPLETED_TENSE_EVENT_TYPES
        val rawTitle = event.title?.trim().orEmpty()
        val hasRawToolId = rawTitle.contains(RAW_TOOL_ID_REGEX) ||
            (rawTitle.startsWith("Running ") && rawTitle.contains(".")) ||
            (rawTitle.startsWith("Completed ") && rawTitle.contains("."))
        val hasUnsafeMetadata = rawTitle.startsWith("{") ||
            rawTitle.startsWith("[") ||
            rawTitle.contains("\":") ||
            INTERNAL_EVENT_NAME_REGEX.matches(rawTitle) ||
            PROVIDER_METADATA_REGEX.containsMatchIn(rawTitle)

        val candidate = when {
            rawTitle.isBlank() || isGenericThinkingOrPlaceholder(rawTitle) || hasUnsafeMetadata -> {
                fallbackLabelForEvent(event, isCompleted = isCompletedTense)
            }
            hasRawToolId && (type == AgentEventType.SERVER_TOOL_STARTED || type == AgentEventType.SERVER_TOOL_COMPLETED) -> {
                fallbackLabelForEvent(event, isCompleted = isCompletedTense)
            }
            hasRawToolId && !event.toolId.isNullOrBlank() -> {
                describeToolIdOnly(event.toolId, isCompleted = isCompletedTense)
            }
            hasRawToolId -> {
                fallbackLabelForEvent(event, isCompleted = isCompletedTense)
                    ?: sanitizeRawToolTitle(rawTitle, isCompletedTense)
            }
            else -> sanitizeHumanTitle(rawTitle)
        } ?: return null

        if (forCompletedChecklist) {
            if (isGenericThinkingOrPlaceholder(candidate)) return null
            return stripEllipsis(candidate)
        }
        return withEllipsis(candidate)
    }

    private fun fallbackLabelForEvent(event: AgentEvent, isCompleted: Boolean): String? {
        return when (event.parsedType) {
            AgentEventType.PLANNING -> if (isCompleted) null else INITIAL_THINKING_LABEL
            AgentEventType.ROUTE_SELECTED -> {
                when (event.route?.trim()?.lowercase(Locale.US)) {
                    "build", "artifact", "website", "website_build" ->
                        if (isCompleted) "Selected build workflow" else "Preparing build workflow"
                    "analysis", "document", "attachment" ->
                        if (isCompleted) "Selected document analysis" else "Preparing document analysis"
                    else ->
                        if (isCompleted) "Selected approach" else "Routing your request"
                }
            }
            AgentEventType.SKILL_ACTIVATED -> {
                val skill = event.skillId?.trim()?.takeIf { it.isNotBlank() }
                if (skill != null) {
                    val pretty = CALCULATOR_DISPLAY_NAMES[skill.uppercase(Locale.US)]
                        ?: humanizeToken(skill)
                    if (isCompleted) "Activated $pretty" else "Activating $pretty"
                } else {
                    if (isCompleted) "Activated skill" else "Activating skill"
                }
            }
            AgentEventType.SKILL_LOADED -> {
                val skill = event.skillId?.trim()?.takeIf { it.isNotBlank() }
                if (skill != null) {
                    val pretty = CALCULATOR_DISPLAY_NAMES[skill.uppercase(Locale.US)]
                        ?: humanizeToken(skill)
                    if (isCompleted) "Chosen $pretty" else "Choosing $pretty"
                } else {
                    null
                }
            }
            AgentEventType.SERVER_TOOL_STARTED -> {
                if (isCompleted) "Completed analysis" else "Running analysis"
            }
            AgentEventType.SERVER_TOOL_COMPLETED -> "Completed analysis"
            AgentEventType.TOOL_VALIDATION_FAILED -> {
                if (isCompleted) null else "Adjusting parameters"
            }
            AgentEventType.TOOL_STARTED -> {
                event.toolId?.takeIf { it.isNotBlank() }?.let {
                    describeToolIdOnly(it, isCompleted = isCompleted)
                } ?: if (isCompleted) "Completed step" else "Running step"
            }
            AgentEventType.TOOL_COMPLETED -> {
                event.toolId?.takeIf { it.isNotBlank() }?.let {
                    describeToolIdOnly(it, isCompleted = true)
                } ?: "Completed step"
            }
            AgentEventType.BUILD_PLAN_STARTED -> {
                if (isCompleted) "Planned build" else "Planning your build"
            }
            AgentEventType.BUILD_PLAN_COMPLETED -> "Planned build"
            AgentEventType.BUILD_FILE_STARTED -> {
                val fileBase = sanitizeFileBaseName(event.fileName)
                if (fileBase != null) {
                    if (isCompleted) "Generated $fileBase" else "Generating $fileBase"
                } else {
                    if (isCompleted) "Generated files" else "Generating files"
                }
            }
            AgentEventType.BUILD_FILE_COMPLETED -> {
                val fileBase = sanitizeFileBaseName(event.fileName)
                if (fileBase != null) "Generated $fileBase" else "Generated files"
            }
            AgentEventType.BLOCK_COMPLETED -> {
                val prettyBlock = describeBlockType(event.blockType)
                if (prettyBlock != null) {
                    if (isCompleted) "Prepared $prettyBlock" else "Preparing $prettyBlock"
                } else {
                    if (isCompleted) "Prepared response section" else "Preparing response sections"
                }
            }
            AgentEventType.COMPLETED -> if (isCompleted) null else "Building the response…"
            AgentEventType.UNKNOWN,
            AgentEventType.FAILED,
            AgentEventType.CANCELLED,
            AgentEventType.ASSISTANT_DELTA,
            AgentEventType.AWAITING_APPROVAL -> null
        }
    }

    private fun describeBlockType(rawBlockType: String?): String? {
        return when (rawBlockType?.trim()?.lowercase(Locale.US)) {
            "website", "website_preview", "web_preview", "site", "html_preview" -> "website preview"
            "file_artifact", "download", "file", "file_download" -> "downloadable file"
            "bundle", "zip_bundle", "project_bundle" -> "project bundle"
            "chart", "line", "bar", "scatter", "area", "donut" -> "chart"
            "table" -> "table"
            "calculation_card", "calculation", "interactive_calculator" -> "calculation"
            "metrics" -> "key metrics"
            "plan_preview" -> "plan preview"
            "schedule_preview" -> "schedule preview"
            "checklist" -> "checklist"
            "document_summary" -> "document summary"
            else -> null
        }
    }

    private fun sanitizeFileBaseName(raw: String?): String? {
        val clean = raw?.trim()?.replace('\\', '/')?.substringAfterLast('/')?.trim()
            ?.takeIf { it.isNotBlank() && it.length <= 48 && !it.startsWith("{") && !it.startsWith("[") }
            ?: return null
        return clean
    }

    private fun describeToolIdOnly(toolId: String, isCompleted: Boolean): String {
        return describeToolInvocation(
            AgentToolRequest(requestId = "fmt", toolId = toolId, arguments = emptyMap()),
            isCompleted = isCompleted
        )
    }

    private fun describeCompoundPeriods(inputs: Map<String, Any?>): String? {
        val years = (inputs["years"] as? Number)?.toDouble() ?: return null
        val freq = (inputs["compoundingFrequency"] as? Number)?.toInt() ?: 12
        val totalPeriods = kotlin.math.round(years * freq).toInt()
        if (totalPeriods <= 0) return null
        return when (freq) {
            12 -> "$totalPeriods monthly periods"
            4 -> "$totalPeriods quarterly periods"
            1 -> "$totalPeriods annual periods"
            else -> "$totalPeriods compounding periods"
        }
    }

    private fun sanitizeRawToolTitle(rawTitle: String, forCompleted: Boolean): String {
        val stripped = rawTitle
            .replace(RAW_TOOL_ID_REGEX, "")
            .replace(Regex("\\s{2,}"), " ")
            .trim()
        return if (stripped.length >= 4 && !stripped.equals("Running", true) && !stripped.equals("Completed", true)) {
            if (forCompleted) stripEllipsis(stripped) else withEllipsis(stripped)
        } else {
            if (forCompleted) "Completed financial check" else "Checking your data"
        }
    }

    private fun sanitizeHumanTitle(rawTitle: String): String? {
        // Guard against leaking stack traces, JSON blobs, provider metadata, or long internal prompts
        val trimmed = rawTitle.trim()
        if (trimmed.isEmpty()) return null
        if (trimmed.startsWith("{") || trimmed.startsWith("[")) return null
        if (PROVIDER_METADATA_REGEX.containsMatchIn(trimmed)) return null
        return if (trimmed.length > 72) trimmed.take(69).trimEnd() + "…" else trimmed
    }

    private fun isGenericThinkingOrPlaceholder(text: String): Boolean {
        val lower = stripEllipsis(text).lowercase(Locale.US)
        return lower == "thinking" ||
            lower == "response ready" ||
            lower in GENERIC_PLACEHOLDER_LABELS ||
            text.trim().lowercase(Locale.US) in GENERIC_PLACEHOLDER_LABELS
    }

    private fun withEllipsis(text: String): String {
        val clean = stripEllipsis(text)
        return if (clean.isEmpty()) INITIAL_THINKING_LABEL else "$clean…"
    }

    private fun stripEllipsis(text: String): String {
        return text.trim().trimEnd('…').removeSuffix("...").trim()
    }

    private fun humanizeToken(raw: String): String {
        return raw.replace('_', ' ')
            .replace('-', ' ')
            .trim()
            .split(Regex("\\s+"))
            .filter { it.isNotEmpty() }
            .joinToString(" ") { word ->
                word.lowercase(Locale.US).replaceFirstChar { ch ->
                    if (ch.isLowerCase()) ch.titlecase(Locale.US) else ch.toString()
                }
            }
    }
}
