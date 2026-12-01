package com.example.widget

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.util.Log
import androidx.glance.appwidget.updateAll
import com.example.data.calendar.CalendarItem
import com.example.data.currency.CurrencyRepository
import com.example.data.db.DexCalcDatabase
import com.example.data.db.PlanChecklistItem
import com.example.data.db.PlanItem
import com.example.data.db.PlanItemType
import com.example.data.db.PlanType
import com.example.data.db.ScheduleType
import com.example.data.preferences.UserSettings
import com.example.data.repository.CalendarRepository
import com.example.data.repository.PlanRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

data class UpcomingWidgetDisplayItem(
    val compoundId: String,
    val title: String,
    val meta: String,
    val day: String,
    val mon: String,
    val isToday: Boolean,
    val amountText: String,
    val startAt: Long
)

data class TodayWidgetDisplayItem(
    val compoundId: String,
    val title: String,
    val meta: String,
    val timeText: String,
    val amPmText: String,
    val amountText: String,
    val startAt: Long
)

data class GoalWidgetItem(
    val planId: Long,
    val title: String,
    val typeDisplayName: String,
    val completedActionable: Int,
    val totalActionable: Int,
    val progressPercent: Int,
    val statusSubtitle: String,
    val savedAmountText: String = "",
    val targetAmountText: String = ""
)

data class ChecklistWidgetItem(
    val id: Long,
    val planId: Long,
    val parentItemId: Long,
    val title: String,
    val amountText: String = "",
    val completed: Boolean
)

data class ChecklistWidgetData(
    val planId: Long,
    val planTitle: String,
    val completedCount: Int,
    val totalCount: Int,
    val progressPercent: Int,
    val items: List<ChecklistWidgetItem>
)

object DexCalcWidgetUpdater {

    private const val TAG = "WidgetUpdater"

    /**
     * Broadcasts update to all placed DexCalc Glance widgets and refreshes their Glance state.
     */
    suspend fun updateAll(context: Context) = withContext(Dispatchers.IO) {
        try {
            runCatching { UpcomingGlanceWidget().updateAll(context) }
            runCatching { TodayGlanceWidget().updateAll(context) }
            runCatching { GoalsGlanceWidget().updateAll(context) }
            runCatching { ChecklistGlanceWidget().updateAll(context) }

            val appWidgetManager = AppWidgetManager.getInstance(context)

            val receivers = listOf(
                ComponentName(context, UpcomingGlanceReceiver::class.java),
                ComponentName(context, TodayGlanceReceiver::class.java),
                ComponentName(context, GoalsGlanceReceiver::class.java),
                ComponentName(context, ChecklistGlanceReceiver::class.java)
            )

            for (component in receivers) {
                val ids = appWidgetManager.getAppWidgetIds(component)
                if (ids.isNotEmpty()) {
                    val intent = Intent(AppWidgetManager.ACTION_APPWIDGET_UPDATE).apply {
                        this.component = component
                        putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, ids)
                    }
                    context.sendBroadcast(intent)
                }
            }

            Log.d(TAG, "Triggered widget updates for all 4 widget receivers")
        } catch (e: Exception) {
            Log.e(TAG, "Error updating widgets", e)
        }
    }

    /**
     * Resolves whether widgets should use the Dark or Light widget palette based on DexCalc's
     * global Appearance/Theme setting ("DARK", "LIGHT", or "SYSTEM").
     */
    suspend fun resolveWidgetIsDark(context: Context): Boolean = withContext(Dispatchers.IO) {
        val mode = runCatching {
            UserSettings(context).themeModeFlow.first()
        }.getOrDefault("SYSTEM")

        when (mode.uppercase(Locale.US)) {
            "DARK" -> true
            "LIGHT" -> false
            else -> {
                val nightMask = context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
                nightMask == Configuration.UI_MODE_NIGHT_YES
            }
        }
    }

    /**
     * Loads the user's Hide Amounts preference for widgets.
     */
    suspend fun loadWidgetHideAmounts(context: Context): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            UserSettings(context).widgetHideAmountsFlow.first()
        }.getOrDefault(false)
    }

    /**
     * Loads the user's default currency symbol.
     */
    suspend fun loadDefaultCurrencySymbol(context: Context): String = withContext(Dispatchers.IO) {
        val code = runCatching {
            UserSettings(context).defaultCurrencyFlow.first()
        }.getOrDefault("USD")
        CurrencyRepository.getCurrencyByCode(code)?.symbol ?: "$"
    }

    /**
     * Returns real placed widget instance counts from AppWidgetManager for all 4 widget types.
     */
    fun getPlacedWidgetCounts(context: Context): Map<String, Int> {
        return try {
            val mgr = AppWidgetManager.getInstance(context)
            mapOf(
                "upcoming" to mgr.getAppWidgetIds(ComponentName(context, UpcomingGlanceReceiver::class.java)).size,
                "today" to mgr.getAppWidgetIds(ComponentName(context, TodayGlanceReceiver::class.java)).size,
                "goals" to mgr.getAppWidgetIds(ComponentName(context, GoalsGlanceReceiver::class.java)).size,
                "checklist" to mgr.getAppWidgetIds(ComponentName(context, ChecklistGlanceReceiver::class.java)).size
            )
        } catch (_: Exception) {
            mapOf("upcoming" to 0, "today" to 0, "goals" to 0, "checklist" to 0)
        }
    }

    /**
     * Loads unified upcoming items (next 30 days) including recurring schedule expansions and plan tasks.
     */
    suspend fun loadUpcomingWidgetItems(
        context: Context,
        now: Long = System.currentTimeMillis(),
        dbOverride: DexCalcDatabase? = null
    ): List<CalendarItem> = withContext(Dispatchers.IO) {
        val db = dbOverride ?: DexCalcDatabase.getDatabase(context)
        val rangeStart = now - 3600_000L
        val rangeEnd = now + (30L * 86400_000L)
        loadCalendarItemsInRange(db, rangeStart, rangeEnd)
    }

    /**
     * Formats upcoming CalendarItems into rich display rows matching the HTML Upcoming widget.
     */
    suspend fun loadUpcomingDisplayItems(
        context: Context,
        now: Long = System.currentTimeMillis(),
        dbOverride: DexCalcDatabase? = null
    ): List<UpcomingWidgetDisplayItem> = withContext(Dispatchers.IO) {
        val items = loadUpcomingWidgetItems(context, now, dbOverride)
        val defaultSymbol = loadDefaultCurrencySymbol(context)
        items.map { formatUpcomingItem(it, now, defaultSymbol) }
    }

    fun formatUpcomingItem(
        item: CalendarItem,
        now: Long = System.currentTimeMillis(),
        defaultCurrencySymbol: String = "$"
    ): UpcomingWidgetDisplayItem {
        val calNow = Calendar.getInstance().apply { timeInMillis = now }
        val calItem = Calendar.getInstance().apply { timeInMillis = item.startAt }

        val isToday = calNow.get(Calendar.YEAR) == calItem.get(Calendar.YEAR) &&
            calNow.get(Calendar.DAY_OF_YEAR) == calItem.get(Calendar.DAY_OF_YEAR)

        val calTomorrow = (calNow.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, 1) }
        val isTomorrow = calTomorrow.get(Calendar.YEAR) == calItem.get(Calendar.YEAR) &&
            calTomorrow.get(Calendar.DAY_OF_YEAR) == calItem.get(Calendar.DAY_OF_YEAR)

        val dayFmt = SimpleDateFormat("d", Locale.US)
        val monFmt = SimpleDateFormat("MMM", Locale.US)
        val timeFmt = SimpleDateFormat("h:mm a", Locale.US)
        val shortDateFmt = SimpleDateFormat("MMM d", Locale.US)

        val dayPart = when {
            isToday -> "Today"
            isTomorrow -> "Tomorrow"
            else -> shortDateFmt.format(Date(item.startAt))
        }
        val timePart = if (item.allDay) "All day" else timeFmt.format(Date(item.startAt))
        val contextPart = item.linkedPlanTitle?.takeIf { it.isNotBlank() }
            ?: item.category?.takeIf { it.isNotBlank() }

        val meta = if (isToday && !item.allDay && contextPart != null) {
            "$dayPart · $timePart · $contextPart"
        } else if (contextPart != null) {
            "$dayPart · $contextPart"
        } else {
            "$dayPart · $timePart"
        }

        val amountText = formatOptionalAmount(item.amount, item.currencyCode, defaultCurrencySymbol)

        return UpcomingWidgetDisplayItem(
            compoundId = item.id,
            title = item.title,
            meta = meta,
            day = dayFmt.format(Date(item.startAt)),
            mon = monFmt.format(Date(item.startAt)).uppercase(Locale.US),
            isToday = isToday,
            amountText = amountText,
            startAt = item.startAt
        )
    }

    /**
     * Loads unified today's agenda items (00:00 to 23:59:59 today) including recurring schedule expansions and plan tasks.
     */
    suspend fun loadTodayWidgetItems(
        context: Context,
        now: Long = System.currentTimeMillis(),
        dbOverride: DexCalcDatabase? = null
    ): List<CalendarItem> = withContext(Dispatchers.IO) {
        val db = dbOverride ?: DexCalcDatabase.getDatabase(context)
        val cal = Calendar.getInstance().apply {
            timeInMillis = now
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val startOfToday = cal.timeInMillis
        val endOfToday = startOfToday + 86400_000L - 1L
        loadCalendarItemsInRange(db, startOfToday, endOfToday)
    }

    /**
     * Formats today's CalendarItems into rich display rows matching the HTML Today widget.
     */
    suspend fun loadTodayDisplayItems(
        context: Context,
        now: Long = System.currentTimeMillis(),
        dbOverride: DexCalcDatabase? = null
    ): List<TodayWidgetDisplayItem> = withContext(Dispatchers.IO) {
        val items = loadTodayWidgetItems(context, now, dbOverride)
        val defaultSymbol = loadDefaultCurrencySymbol(context)
        items.map { formatTodayItem(it, defaultSymbol) }
    }

    fun formatTodayItem(
        item: CalendarItem,
        defaultCurrencySymbol: String = "$"
    ): TodayWidgetDisplayItem {
        val timeFmt = SimpleDateFormat("h:mm", Locale.US)
        val amPmFmt = SimpleDateFormat("a", Locale.US)

        val timeText = if (item.allDay) "All" else timeFmt.format(Date(item.startAt))
        val amPmText = if (item.allDay) "DAY" else amPmFmt.format(Date(item.startAt)).uppercase(Locale.US)

        val typeLabel = when (item.type) {
            ScheduleType.EVENT -> "Event"
            ScheduleType.REMINDER -> "Reminder"
            ScheduleType.FINANCIAL_DATE -> "Due today"
            ScheduleType.TASK -> "Task"
        }
        val contextPart = item.linkedPlanTitle?.takeIf { it.isNotBlank() }
            ?: item.category?.takeIf { it.isNotBlank() }
            ?: item.description.takeIf { it.isNotBlank() }

        val meta = if (contextPart != null) {
            "$typeLabel · $contextPart"
        } else {
            typeLabel
        }

        val amountText = formatOptionalAmount(item.amount, item.currencyCode, defaultCurrencySymbol)

        return TodayWidgetDisplayItem(
            compoundId = item.id,
            title = item.title,
            meta = meta,
            timeText = timeText,
            amPmText = amPmText,
            amountText = amountText,
            startAt = item.startAt
        )
    }

    private fun formatOptionalAmount(
        amount: Double?,
        currencyCode: String?,
        defaultSymbol: String
    ): String {
        if (amount == null || amount <= 0.0) return ""
        val symbol = currencyCode?.let { CurrencyRepository.getCurrencyByCode(it)?.symbol } ?: defaultSymbol
        return if (amount % 1.0 == 0.0) {
            "$symbol${String.format(Locale.US, "%,.0f", amount)}"
        } else {
            "$symbol${String.format(Locale.US, "%,.2f", amount)}"
        }
    }

    private suspend fun loadCalendarItemsInRange(
        db: DexCalcDatabase,
        rangeStart: Long,
        rangeEnd: Long
    ): List<CalendarItem> {
        val calendarRepository = CalendarRepository(
            scheduleDao = db.scheduleDao(),
            planItemDao = db.planItemDao(),
            planDao = db.planDao(),
            savedCalculationDao = db.savedCalculationDao(),
            reminderScheduler = com.example.data.calendar.NoOpReminderScheduler()
        )
        return runCatching {
            calendarRepository.observeItemsForRange(rangeStart, rangeEnd)
                .first()
                .filter { !it.isCompleted }
                .sortedWith(compareBy<CalendarItem> { it.startAt }.thenBy { it.title })
        }.getOrDefault(emptyList())
    }

    /**
     * Loads active plans with human-readable type labels, real milestone/checklist progress,
     * and any associated target/saved amounts from plan metrics or description.
     */
    suspend fun loadGoalsWidgetItems(
        context: Context,
        dbOverride: DexCalcDatabase? = null
    ): List<GoalWidgetItem> = withContext(Dispatchers.IO) {
        val db = dbOverride ?: DexCalcDatabase.getDatabase(context)
        val planRepository = PlanRepository(
            planDao = db.planDao(),
            planItemDao = db.planItemDao(),
            planChecklistItemDao = db.planChecklistItemDao(),
            savedCalculationDao = db.savedCalculationDao()
        )
        val activePlans = runCatching {
            planRepository.observePlansList(searchQuery = "", statusFilter = "ACTIVE").first()
        }.getOrDefault(emptyList())

        val allPlanItems = runCatching {
            db.planItemDao().getAllPlanItems().first()
        }.getOrDefault(emptyList()).groupBy { it.planId }

        val defaultSymbol = loadDefaultCurrencySymbol(context)

        activePlans.map { planWithProgress ->
            val plan = planWithProgress.plan
            val totalActionable = planWithProgress.totalActionable
            val completedActionable = planWithProgress.completedActionable
            val progressPercent = (planWithProgress.progressFraction * 100f).toInt().coerceIn(0, 100)
            val typeDisplay = PlanType.fromString(plan.type).displayName

            val itemsForPlan = allPlanItems[plan.id] ?: emptyList()
            val (savedAmt, targetAmt) = extractPlanAmounts(itemsForPlan, plan.description, progressPercent, defaultSymbol)

            val statusSubtitle = if (totalActionable > 0) {
                "$completedActionable of $totalActionable milestones"
            } else if (planWithProgress.calculationCount > 0) {
                "${planWithProgress.calculationCount} linked calc${if (planWithProgress.calculationCount == 1) "" else "s"}"
            } else {
                "$typeDisplay · Active"
            }

            GoalWidgetItem(
                planId = plan.id,
                title = plan.title,
                typeDisplayName = typeDisplay,
                completedActionable = completedActionable,
                totalActionable = totalActionable,
                progressPercent = progressPercent,
                statusSubtitle = statusSubtitle,
                savedAmountText = savedAmt,
                targetAmountText = targetAmt
            )
        }
    }

    private fun extractPlanAmounts(
        items: List<PlanItem>,
        description: String,
        progressPercent: Int,
        defaultSymbol: String
    ): Pair<String, String> {
        val metrics = items.filter { it.type == PlanItemType.METRIC.name && !it.value.isNullOrBlank() }
        if (metrics.size >= 2) {
            val firstVal = formatMetricValue(metrics[0].value.orEmpty(), metrics[0].unit.orEmpty(), defaultSymbol)
            val secondVal = formatMetricValue(metrics[1].value.orEmpty(), metrics[1].unit.orEmpty(), defaultSymbol)
            if (firstVal.isNotBlank() && secondVal.isNotBlank()) {
                return firstVal to secondVal
            }
        } else if (metrics.size == 1) {
            val targetRaw = metrics[0].value.orEmpty().replace(",", "").trim().toDoubleOrNull()
            val unit = metrics[0].unit.orEmpty()
            val symbol = if (unit.isNotBlank() && unit.length <= 3) {
                CurrencyRepository.getCurrencyByCode(unit)?.symbol ?: defaultSymbol
            } else {
                defaultSymbol
            }
            if (targetRaw != null && targetRaw > 0) {
                val currentVal = targetRaw * (progressPercent / 100.0)
                val savedFormatted = "$symbol${String.format(Locale.US, "%,.0f", currentVal)}"
                val targetFormatted = "$symbol${String.format(Locale.US, "%,.0f", targetRaw)}"
                return savedFormatted to targetFormatted
            }
        }

        // Also check if description contains two currency amounts like "$3,200 of $5,000"
        val currencyRegex = Regex("""([$£€₦¥₹]\s?[\d,]+(?:\.\d{1,2})?)""")
        val matches = currencyRegex.findAll(description).map { it.value.replace(" ", "") }.toList()
        if (matches.size >= 2) {
            return matches[0] to matches[1]
        } else if (matches.size == 1) {
            val num = matches[0].drop(1).replace(",", "").toDoubleOrNull()
            val sym = matches[0].take(1)
            if (num != null && num > 0) {
                val saved = "$sym${String.format(Locale.US, "%,.0f", num * (progressPercent / 100.0))}"
                return saved to matches[0]
            }
        }

        return "" to ""
    }

    private fun formatMetricValue(rawValue: String, unit: String, defaultSymbol: String): String {
        val trimmed = rawValue.trim()
        if (trimmed.isEmpty()) return ""
        if (trimmed.first().let { it == '$' || it == '£' || it == '€' || it == '₦' || it == '¥' || it == '₹' }) {
            return trimmed
        }
        val num = trimmed.replace(",", "").toDoubleOrNull()
        val sym = if (unit.isNotBlank()) {
            CurrencyRepository.getCurrencyByCode(unit)?.symbol ?: defaultSymbol
        } else {
            defaultSymbol
        }
        return if (num != null) {
            "$sym${String.format(Locale.US, "%,.0f", num)}"
        } else {
            trimmed
        }
    }

    /**
     * Loads the active financial plan's checklist items (or actionable plan tasks if no checklist subitems exist)
     * for the Plan Checklist widget.
     */
    suspend fun loadChecklistWidgetData(
        context: Context,
        dbOverride: DexCalcDatabase? = null
    ): ChecklistWidgetData? = withContext(Dispatchers.IO) {
        val db = dbOverride ?: DexCalcDatabase.getDatabase(context)
        val planRepository = PlanRepository(
            planDao = db.planDao(),
            planItemDao = db.planItemDao(),
            planChecklistItemDao = db.planChecklistItemDao(),
            savedCalculationDao = db.savedCalculationDao()
        )
        val activePlans = runCatching {
            planRepository.observePlansList(searchQuery = "", statusFilter = "ACTIVE").first()
        }.getOrDefault(emptyList())

        if (activePlans.isEmpty()) return@withContext null

        val allChecklists = runCatching {
            db.planChecklistItemDao().getAllChecklistItems().first()
        }.getOrDefault(emptyList()).groupBy { it.planId }

        // Prefer the first active plan that has checklist items
        val chosenPlanWithProgress = activePlans.firstOrNull { p ->
            !allChecklists[p.plan.id].isNullOrEmpty()
        } ?: return@withContext null

        val plan = chosenPlanWithProgress.plan
        val rawChecklistItems = (allChecklists[plan.id] ?: emptyList())
            .sortedWith(compareBy<PlanChecklistItem> { it.sortOrder }.thenBy { it.id })

        val mappedItems = rawChecklistItems.map { ch ->
            val (cleanTitle, extractedAmt) = splitChecklistTitleAndAmount(ch.text)
            ChecklistWidgetItem(
                id = ch.id,
                planId = ch.planId,
                parentItemId = ch.parentItemId,
                title = cleanTitle,
                amountText = extractedAmt,
                completed = ch.completed
            )
        }

        val doneCount = mappedItems.count { it.completed }
        val totalCount = mappedItems.size
        val pct = if (totalCount > 0) ((doneCount.toFloat() / totalCount.toFloat()) * 100f).toInt().coerceIn(0, 100) else 0

        ChecklistWidgetData(
            planId = plan.id,
            planTitle = plan.title,
            completedCount = doneCount,
            totalCount = totalCount,
            progressPercent = pct,
            items = mappedItems
        )
    }

    /**
     * Extracts optional trailing or parenthesized currency amount from a checklist item's text
     * (e.g. "Move $1,000 to savings ($1,000)" or "Pay quarterly tax · $1,840") so the widget
     * can display the amount on the right and mask it as •••• when Hide Amounts is enabled.
     */
    fun splitChecklistTitleAndAmount(rawText: String): Pair<String, String> {
        val trimmed = rawText.trim()
        val trailingSepRegex = Regex("""^(.*?)\s*(?:·|-|—|\|)\s*([$£€₦¥₹][\d,]+(?:\.\d{1,2})?)$""")
        trailingSepRegex.matchEntire(trimmed)?.let { m ->
            return m.groupValues[1].trim() to m.groupValues[2].trim()
        }
        val inlineCurrencyRegex = Regex("""([$£€₦¥₹][\d,]+(?:\.\d{1,2})?)""")
        val match = inlineCurrencyRegex.find(trimmed)
        return if (match != null) {
            trimmed to match.value
        } else {
            trimmed to ""
        }
    }

    /**
     * Toggles a real checklist item in Room from the home-screen widget or live widget preview
     * and refreshes all placed widgets.
     */
    suspend fun toggleChecklistItemFromWidget(
        context: Context,
        checklistItemId: Long,
        planId: Long,
        completed: Boolean,
        dbOverride: DexCalcDatabase? = null
    ) = withContext(Dispatchers.IO) {
        val db = dbOverride ?: DexCalcDatabase.getDatabase(context)
        val planRepository = PlanRepository(
            planDao = db.planDao(),
            planItemDao = db.planItemDao(),
            planChecklistItemDao = db.planChecklistItemDao(),
            savedCalculationDao = db.savedCalculationDao()
        )
        planRepository.toggleChecklistItem(checklistItemId, planId, completed)
        if (dbOverride == null) {
            updateAll(context)
        }
    }
}
