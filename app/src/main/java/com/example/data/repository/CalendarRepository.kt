package com.example.data.repository

import com.example.data.calendar.*
import com.example.data.db.*
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import java.text.SimpleDateFormat
import java.util.*

class CalendarRepository(
    private val scheduleDao: ScheduleDao,
    private val planItemDao: PlanItemDao,
    private val planDao: PlanDao,
    private val savedCalculationDao: SavedCalculationDao,
    private val reminderScheduler: ReminderScheduler = NoOpReminderScheduler(),
    private val onDataChanged: (() -> Unit)? = null
) {

    /**
     * Unified reactive flow that projects Plan tasks with due dates and standalone schedule entries.
     * Guaranteed single source of truth across the application.
     */
    fun observeAllUnifiedItems(): Flow<List<CalendarItem>> {
        return combine(
            scheduleDao.getAllEntries(),
            planItemDao.getAllPlanItems(),
            planDao.getAllPlans(),
            savedCalculationDao.getAllSaved()
        ) { entries, planItems, plans, savedCalcs ->
            val planMap = plans.associateBy { it.id }
            val savedMap = savedCalcs.associateBy { it.id }

            val projectedPlanTasks: List<CalendarItem> = planItems
                .filter { it.type == PlanItemType.TASK.name && it.dueDate != null }
                .map { task ->
                    CalendarItem(
                        id = "plan_task_${task.id}",
                        rawId = task.id,
                        type = ScheduleType.TASK,
                        source = CalendarItemSource.PLAN_TASK,
                        title = task.title,
                        description = task.body,
                        startAt = task.dueDate!!,
                        endAt = null,
                        allDay = false,
                        isCompleted = task.completed,
                        recurrence = "NONE",
                        linkedPlanId = task.planId,
                        linkedPlanTitle = planMap[task.planId]?.title,
                        linkedPlanItemId = task.id,
                        linkedSavedCalculationId = task.savedCalculationId,
                        linkedSavedCalculationTitle = task.savedCalculationId?.let { savedMap[it]?.title },
                        amount = null,
                        currencyCode = null,
                        category = null,
                        reminderOffsetMinutes = null
                    )
                }

            val scheduleItems: List<CalendarItem> = entries.map { entry ->
                CalendarItem(
                    id = "schedule_${entry.id}",
                    rawId = entry.id,
                    type = ScheduleType.fromString(entry.type),
                    source = CalendarItemSource.SCHEDULE_ENTRY,
                    title = entry.title,
                    description = entry.description,
                    startAt = entry.startAt,
                    endAt = entry.endAt,
                    allDay = entry.allDay,
                    isCompleted = entry.status == ScheduleStatus.COMPLETED.name,
                    recurrence = entry.recurrence,
                    recurrenceInterval = entry.recurrenceInterval,
                    recurrenceEndAt = entry.recurrenceEndAt,
                    recurrenceOccurrences = entry.recurrenceOccurrences,
                    linkedPlanId = entry.linkedPlanId,
                    linkedPlanTitle = entry.linkedPlanId?.let { planMap[it]?.title },
                    linkedPlanItemId = entry.linkedPlanItemId,
                    linkedSavedCalculationId = entry.linkedSavedCalculationId,
                    linkedSavedCalculationTitle = entry.linkedSavedCalculationId?.let { savedMap[it]?.title },
                    amount = entry.amount,
                    currencyCode = entry.currencyCode,
                    category = entry.category,
                    reminderOffsetMinutes = entry.reminderOffsetMinutes
                )
            }

            (scheduleItems + projectedPlanTasks).sortedBy { it.startAt }
        }
    }

    /**
     * Expands recurring items and filters items for the specified time range.
     */
    fun observeItemsForRange(fromMillis: Long, toMillis: Long): Flow<List<CalendarItem>> {
        return observeAllUnifiedItems().map { items ->
            items.flatMap { item ->
                RecurrenceResolver.expandItemForRange(item, fromMillis, toMillis)
            }.sortedBy { it.startAt }
        }
    }

    /**
     * Observes items scheduled on a specific calendar day.
     */
    fun observeSelectedDayItems(dayStartMillis: Long): Flow<List<CalendarItem>> {
        val dayEndMillis = dayStartMillis + 86400_000L - 1L
        return observeItemsForRange(dayStartMillis, dayEndMillis)
    }

    /**
     * Observes grouped agenda items supporting title/description search, type filter, and completion status.
     */
    fun observeAgendaGroups(
        searchQuery: String = "",
        typeFilter: ScheduleType? = null,
        includeCompleted: Boolean = true
    ): Flow<List<AgendaGroup>> {
        val now = System.currentTimeMillis()
        val calendar = Calendar.getInstance()
        val todayStart = getStartOfDay(now)
        val todayEnd = todayStart + 86400_000L - 1L
        val tomorrowStart = todayStart + 86400_000L
        val tomorrowEnd = tomorrowStart + 86400_000L - 1L
        val nextWeekEnd = todayStart + (7 * 86400_000L)

        // Expand across next 90 days for agenda
        val agendaRangeEnd = todayStart + (90 * 86400_000L)

        return observeItemsForRange(todayStart - (30 * 86400_000L), agendaRangeEnd).map { allItems ->
            val filtered = allItems.filter { item ->
                val matchesQuery = if (searchQuery.isBlank()) true else {
                    item.title.contains(searchQuery, ignoreCase = true) ||
                    item.description.contains(searchQuery, ignoreCase = true) ||
                    (item.linkedPlanTitle?.contains(searchQuery, ignoreCase = true) == true) ||
                    (item.linkedSavedCalculationTitle?.contains(searchQuery, ignoreCase = true) == true)
                }
                val matchesType = typeFilter == null || item.type == typeFilter
                val matchesCompleted = includeCompleted || !item.isCompleted
                matchesQuery && matchesType && matchesCompleted
            }

            // Group into chronological sections:
            // 1. TODAY
            // 2. TOMORROW
            // 3. THIS WEEK
            // 4. UPCOMING
            // 5. PAST / COMPLETED
            val todayItems = mutableListOf<CalendarItem>()
            val tomorrowItems = mutableListOf<CalendarItem>()
            val thisWeekItems = mutableListOf<CalendarItem>()
            val upcomingItems = mutableListOf<CalendarItem>()
            val pastItems = mutableListOf<CalendarItem>()

            filtered.forEach { item ->
                when {
                    item.startAt in todayStart..todayEnd -> todayItems.add(item)
                    item.startAt in tomorrowStart..tomorrowEnd -> tomorrowItems.add(item)
                    item.startAt in (tomorrowEnd + 1)..nextWeekEnd -> thisWeekItems.add(item)
                    item.startAt > nextWeekEnd -> upcomingItems.add(item)
                    else -> pastItems.add(item)
                }
            }

            val groups = mutableListOf<AgendaGroup>()
            if (todayItems.isNotEmpty()) {
                groups.add(AgendaGroup(title = "Today", dateMillis = todayStart, items = todayItems))
            }
            if (tomorrowItems.isNotEmpty()) {
                groups.add(AgendaGroup(title = "Tomorrow", dateMillis = tomorrowStart, items = tomorrowItems))
            }
            if (thisWeekItems.isNotEmpty()) {
                groups.add(AgendaGroup(title = "This Week", dateMillis = tomorrowEnd + 1, items = thisWeekItems))
            }
            if (upcomingItems.isNotEmpty()) {
                groups.add(AgendaGroup(title = "Upcoming", dateMillis = nextWeekEnd + 1, items = upcomingItems))
            }
            if (pastItems.isNotEmpty()) {
                groups.add(AgendaGroup(title = "Past & Completed", dateMillis = 0L, items = pastItems))
            }

            groups
        }
    }

    /**
     * Observes a small number of upcoming items for the Home screen Upcoming section.
     */
    fun observeUpcoming(limit: Int = 3): Flow<List<CalendarItem>> {
        val now = System.currentTimeMillis()
        val startOfToday = getStartOfDay(now)
        val thirtyDaysOut = now + (30 * 86400_000L)

        return observeItemsForRange(startOfToday, thirtyDaysOut).map { items ->
            items.filter { !it.isCompleted && it.startAt >= (now - 3600_000L) }
                .take(limit)
        }
    }

    /**
     * Observes items specifically linked to a Plan.
     */
    fun observeEntriesForPlan(planId: Long): Flow<List<CalendarItem>> {
        return observeAllUnifiedItems().map { items ->
            items.filter { it.linkedPlanId == planId }
        }
    }

    /**
     * Observes items specifically linked to a Saved Calculation.
     */
    fun observeEntriesForSavedCalculation(savedCalcId: Long): Flow<List<CalendarItem>> {
        return observeAllUnifiedItems().map { items ->
            items.filter { it.linkedSavedCalculationId == savedCalcId }
        }
    }

    /**
     * Retrieves a single unified CalendarItem by its compound ID ("schedule_12" or "plan_task_4").
     */
    suspend fun getCalendarItemById(compoundId: String): CalendarItem? {
        val parts = compoundId.split("_")
        if (parts.size >= 2) {
            if (compoundId.startsWith("plan_task_")) {
                val taskId = parts[2].toLongOrNull() ?: return null
                val task = planItemDao.getItemById(taskId) ?: return null
                val plan = planDao.getPlanById(task.planId)
                val savedCalc = task.savedCalculationId?.let { savedCalculationDao.getById(it) }
                return CalendarItem(
                    id = compoundId,
                    rawId = task.id,
                    type = ScheduleType.TASK,
                    source = CalendarItemSource.PLAN_TASK,
                    title = task.title,
                    description = task.body,
                    startAt = task.dueDate ?: System.currentTimeMillis(),
                    endAt = null,
                    allDay = false,
                    isCompleted = task.completed,
                    recurrence = "NONE",
                    linkedPlanId = task.planId,
                    linkedPlanTitle = plan?.title,
                    linkedPlanItemId = task.id,
                    linkedSavedCalculationId = task.savedCalculationId,
                    linkedSavedCalculationTitle = savedCalc?.title
                )
            } else if (compoundId.startsWith("schedule_")) {
                val scheduleId = parts[1].toLongOrNull() ?: return null
                val entry = scheduleDao.getEntryById(scheduleId) ?: return null
                val plan = entry.linkedPlanId?.let { planDao.getPlanById(it) }
                val savedCalc = entry.linkedSavedCalculationId?.let { savedCalculationDao.getById(it) }
                return CalendarItem(
                    id = compoundId,
                    rawId = entry.id,
                    type = ScheduleType.fromString(entry.type),
                    source = CalendarItemSource.SCHEDULE_ENTRY,
                    title = entry.title,
                    description = entry.description,
                    startAt = entry.startAt,
                    endAt = entry.endAt,
                    allDay = entry.allDay,
                    isCompleted = entry.status == ScheduleStatus.COMPLETED.name,
                    recurrence = entry.recurrence,
                    recurrenceInterval = entry.recurrenceInterval,
                    recurrenceEndAt = entry.recurrenceEndAt,
                    recurrenceOccurrences = entry.recurrenceOccurrences,
                    linkedPlanId = entry.linkedPlanId,
                    linkedPlanTitle = plan?.title,
                    linkedPlanItemId = entry.linkedPlanItemId,
                    linkedSavedCalculationId = entry.linkedSavedCalculationId,
                    linkedSavedCalculationTitle = savedCalc?.title,
                    amount = entry.amount,
                    currencyCode = entry.currencyCode,
                    category = entry.category,
                    reminderOffsetMinutes = entry.reminderOffsetMinutes
                )
            }
        }
        return null
    }

    // -------------------------------------------------------------
    // MUTATIONS
    // -------------------------------------------------------------

    suspend fun createScheduleEntry(
        type: ScheduleType,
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
        reminderOffsetMinutes: Int? = null
    ): Long {
        val entry = ScheduleEntry(
            type = type.name,
            title = title.trim(),
            description = description.trim(),
            startAt = startAt,
            endAt = endAt,
            allDay = allDay,
            recurrence = recurrence,
            recurrenceInterval = recurrenceInterval,
            recurrenceEndAt = recurrenceEndAt,
            recurrenceOccurrences = recurrenceOccurrences,
            status = ScheduleStatus.ACTIVE.name,
            linkedPlanId = linkedPlanId,
            linkedPlanItemId = linkedPlanItemId,
            linkedSavedCalculationId = linkedSavedCalculationId,
            amount = amount,
            currencyCode = currencyCode,
            category = category?.trim(),
            reminderOffsetMinutes = reminderOffsetMinutes,
            createdAt = System.currentTimeMillis(),
            updatedAt = System.currentTimeMillis()
        )
        val id = scheduleDao.insert(entry)
        reminderScheduler.scheduleReminder(id, startAt, reminderOffsetMinutes)
        onDataChanged?.invoke()
        return id
    }

    suspend fun updateScheduleEntry(entry: ScheduleEntry) {
        scheduleDao.update(entry.copy(updatedAt = System.currentTimeMillis()))
        reminderScheduler.scheduleReminder(entry.id, entry.startAt, entry.reminderOffsetMinutes)
        onDataChanged?.invoke()
    }

    suspend fun updateScheduleReminder(scheduleId: Long, reminderOffsetMinutes: Int?) {
        val entry = scheduleDao.getEntryById(scheduleId) ?: return
        val updated = entry.copy(
            reminderOffsetMinutes = reminderOffsetMinutes,
            updatedAt = System.currentTimeMillis()
        )
        scheduleDao.update(updated)
        if (reminderOffsetMinutes != null) {
            reminderScheduler.scheduleReminder(updated.id, updated.startAt, reminderOffsetMinutes)
        } else {
            reminderScheduler.cancelReminder(updated.id)
        }
        onDataChanged?.invoke()
    }

    suspend fun deleteScheduleEntry(id: Long) {
        reminderScheduler.cancelReminder(id)
        scheduleDao.deleteById(id)
        onDataChanged?.invoke()
    }

    suspend fun toggleScheduleCompletion(id: Long, completed: Boolean) {
        val status = if (completed) ScheduleStatus.COMPLETED.name else ScheduleStatus.ACTIVE.name
        val completedAt = if (completed) System.currentTimeMillis() else null
        scheduleDao.updateStatus(id, status, completedAt)
        if (completed) {
            reminderScheduler.cancelReminder(id)
        } else {
            val entry = scheduleDao.getEntryById(id)
            if (entry != null && entry.reminderOffsetMinutes != null) {
                reminderScheduler.scheduleReminder(entry.id, entry.startAt, entry.reminderOffsetMinutes)
            }
        }
        onDataChanged?.invoke()
    }

    suspend fun togglePlanTaskCompletion(planItemId: Long, completed: Boolean) {
        planItemDao.setCompleted(planItemId, completed)
        onDataChanged?.invoke()
    }

    suspend fun updatePlanTaskDueDate(planItemId: Long, newDueDate: Long) {
        val item = planItemDao.getItemById(planItemId) ?: return
        planItemDao.updateTask(planItemId, item.title, item.body, newDueDate)
        onDataChanged?.invoke()
    }

    suspend fun deletePlanTask(planItemId: Long) {
        val item = planItemDao.getItemById(planItemId) ?: return
        planItemDao.deleteById(planItemId)
        onDataChanged?.invoke()
    }

    private fun getStartOfDay(millis: Long): Long {
        return Calendar.getInstance().apply {
            timeInMillis = millis
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }
}
