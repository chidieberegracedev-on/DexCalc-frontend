package com.example.data.repository

import com.example.data.db.*
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine

data class PlanWithProgress(
    val plan: Plan,
    val totalActionable: Int,
    val completedActionable: Int,
    val progressFraction: Float,
    val progressSummary: String,
    val hasActionable: Boolean,
    val calculationCount: Int = 0,
    val noteCount: Int = 0,
    val metricCount: Int = 0
)

data class PlanItemWithDetails(
    val item: PlanItem,
    val checklistItems: List<PlanChecklistItem> = emptyList(),
    val savedCalculation: SavedCalculation? = null
)

data class PlanDetailData(
    val plan: Plan,
    val items: List<PlanItemWithDetails>,
    val totalActionable: Int,
    val completedActionable: Int,
    val progressFraction: Float,
    val progressSummary: String,
    val hasActionable: Boolean
)

class PlanRepository(
    private val planDao: PlanDao,
    private val planItemDao: PlanItemDao,
    private val planChecklistItemDao: PlanChecklistItemDao,
    private val savedCalculationDao: SavedCalculationDao
) {

    fun observePlansList(searchQuery: String = "", statusFilter: String? = null): Flow<List<PlanWithProgress>> {
        val baseFlow = if (searchQuery.isNotBlank()) {
            planDao.searchPlans(searchQuery)
        } else if (statusFilter != null) {
            planDao.getPlansByStatus(statusFilter)
        } else {
            planDao.getAllPlans()
        }

        return combine(
            baseFlow,
            planItemDao.getAllPlanItems(),
            planChecklistItemDao.getAllChecklistItems()
        ) { plans, allItems, allChecklists ->
            val itemsByPlan = allItems.groupBy { it.planId }
            val checklistsByPlan = allChecklists.groupBy { it.planId }

            plans.map { plan ->
                val items = itemsByPlan[plan.id] ?: emptyList()
                val checklists = checklistsByPlan[plan.id] ?: emptyList()

                var totalTasks = 0
                var completedTasks = 0
                var calcCount = 0
                var noteCount = 0
                var metricCount = 0

                items.forEach { item ->
                    when (item.type) {
                        PlanItemType.TASK.name -> {
                            totalTasks++
                            if (item.completed) completedTasks++
                        }
                        PlanItemType.CALCULATION.name -> calcCount++
                        PlanItemType.NOTE.name -> noteCount++
                        PlanItemType.METRIC.name -> metricCount++
                    }
                }

                val totalChecklist = checklists.size
                val completedChecklist = checklists.count { it.completed }

                val totalActionable = totalTasks + totalChecklist
                val completedActionable = completedTasks + completedChecklist
                val progressFraction = if (totalActionable > 0) completedActionable.toFloat() / totalActionable.toFloat() else 0f
                val progressSummary = if (totalActionable > 0) "$completedActionable of $totalActionable complete" else ""

                PlanWithProgress(
                    plan = plan,
                    totalActionable = totalActionable,
                    completedActionable = completedActionable,
                    progressFraction = progressFraction,
                    progressSummary = progressSummary,
                    hasActionable = totalActionable > 0,
                    calculationCount = calcCount,
                    noteCount = noteCount,
                    metricCount = metricCount
                )
            }
        }
    }

    fun getPlanDetail(planId: Long): Flow<PlanDetailData?> {
        return combine(
            planDao.getPlanFlowById(planId),
            planItemDao.getItemsForPlan(planId),
            planChecklistItemDao.getItemsForPlan(planId),
            savedCalculationDao.getAllSaved()
        ) { plan, items, checklists, savedCalcs ->
            if (plan == null) return@combine null

            val savedMap = savedCalcs.associateBy { it.id }
            val checklistsByParent = checklists.groupBy { it.parentItemId }

            var totalTasks = 0
            var completedTasks = 0
            var totalChecklist = 0
            var completedChecklist = 0

            val itemsWithDetails = items.map { item ->
                when (item.type) {
                    PlanItemType.TASK.name -> {
                        totalTasks++
                        if (item.completed) completedTasks++
                        PlanItemWithDetails(item = item)
                    }
                    PlanItemType.CHECKLIST.name -> {
                        val subItems = checklistsByParent[item.id] ?: emptyList()
                        subItems.forEach { ch ->
                            totalChecklist++
                            if (ch.completed) completedChecklist++
                        }
                        PlanItemWithDetails(item = item, checklistItems = subItems)
                    }
                    PlanItemType.CALCULATION.name -> {
                        val calc = item.savedCalculationId?.let { savedMap[it] }
                        PlanItemWithDetails(item = item, savedCalculation = calc)
                    }
                    else -> {
                        PlanItemWithDetails(item = item)
                    }
                }
            }

            val totalActionable = totalTasks + totalChecklist
            val completedActionable = completedTasks + completedChecklist
            val progressFraction = if (totalActionable > 0) completedActionable.toFloat() / totalActionable.toFloat() else 0f
            val progressSummary = if (totalActionable > 0) "$completedActionable of $totalActionable complete" else ""

            PlanDetailData(
                plan = plan,
                items = itemsWithDetails,
                totalActionable = totalActionable,
                completedActionable = completedActionable,
                progressFraction = progressFraction,
                progressSummary = progressSummary,
                hasActionable = totalActionable > 0
            )
        }
    }

    suspend fun getPlanById(id: Long): Plan? = planDao.getPlanById(id)

    suspend fun createPlan(
        title: String,
        description: String = "",
        type: String = PlanType.FINANCIAL_PLAN.name
    ): Long {
        val plan = Plan(
            title = title.trim(),
            description = description.trim(),
            type = type,
            status = PlanStatus.ACTIVE.name,
            createdAt = System.currentTimeMillis(),
            updatedAt = System.currentTimeMillis()
        )
        return planDao.insert(plan)
    }

    suspend fun renamePlan(id: Long, newTitle: String) {
        planDao.rename(id, newTitle.trim())
    }

    suspend fun updatePlanStatus(id: Long, status: PlanStatus) {
        planDao.updateStatus(id, status.name)
    }

    suspend fun deletePlan(id: Long) {
        // Delete plan checklist items and items, leaving SavedCalculations intact
        planChecklistItemDao.deleteByPlanId(id)
        planItemDao.deleteItemsByPlanId(id)
        planDao.deleteById(id)
    }

    // --- Content Items ---

    suspend fun addNote(planId: Long, title: String, body: String): Long {
        val item = PlanItem(
            planId = planId,
            type = PlanItemType.NOTE.name,
            title = title.trim(),
            body = body.trim(),
            createdAt = System.currentTimeMillis(),
            updatedAt = System.currentTimeMillis()
        )
        val id = planItemDao.insert(item)
        planDao.rename(planId, getPlanById(planId)?.title ?: "", System.currentTimeMillis())
        return id
    }

    suspend fun updateNote(itemId: Long, planId: Long, title: String, body: String) {
        planItemDao.updateNote(itemId, title.trim(), body.trim())
        planDao.rename(planId, getPlanById(planId)?.title ?: "", System.currentTimeMillis())
    }

    suspend fun addChecklist(planId: Long, title: String, initialItems: List<String>): Long {
        val parentItem = PlanItem(
            planId = planId,
            type = PlanItemType.CHECKLIST.name,
            title = title.trim(),
            createdAt = System.currentTimeMillis(),
            updatedAt = System.currentTimeMillis()
        )
        val parentId = planItemDao.insert(parentItem)

        if (initialItems.isNotEmpty()) {
            val checklistEntities = initialItems.mapIndexed { index, text ->
                PlanChecklistItem(
                    planId = planId,
                    parentItemId = parentId,
                    text = text.trim(),
                    completed = false,
                    sortOrder = index,
                    createdAt = System.currentTimeMillis(),
                    updatedAt = System.currentTimeMillis()
                )
            }
            planChecklistItemDao.insertAll(checklistEntities)
        }
        planDao.rename(planId, getPlanById(planId)?.title ?: "", System.currentTimeMillis())
        return parentId
    }

    suspend fun addChecklistItem(planId: Long, parentItemId: Long, text: String): Long {
        val item = PlanChecklistItem(
            planId = planId,
            parentItemId = parentItemId,
            text = text.trim(),
            completed = false,
            createdAt = System.currentTimeMillis(),
            updatedAt = System.currentTimeMillis()
        )
        val id = planChecklistItemDao.insert(item)
        planDao.rename(planId, getPlanById(planId)?.title ?: "", System.currentTimeMillis())
        return id
    }

    suspend fun toggleChecklistItem(checklistId: Long, planId: Long, completed: Boolean) {
        planChecklistItemDao.setCompleted(checklistId, completed)
        planDao.rename(planId, getPlanById(planId)?.title ?: "", System.currentTimeMillis())
    }

    suspend fun deleteChecklistItem(checklistId: Long, planId: Long) {
        planChecklistItemDao.deleteById(checklistId)
        planDao.rename(planId, getPlanById(planId)?.title ?: "", System.currentTimeMillis())
    }

    suspend fun addTask(
        planId: Long,
        title: String,
        description: String = "",
        dueDate: Long? = null
    ): Long {
        val item = PlanItem(
            planId = planId,
            type = PlanItemType.TASK.name,
            title = title.trim(),
            body = description.trim(),
            dueDate = dueDate,
            completed = false,
            createdAt = System.currentTimeMillis(),
            updatedAt = System.currentTimeMillis()
        )
        val id = planItemDao.insert(item)
        planDao.rename(planId, getPlanById(planId)?.title ?: "", System.currentTimeMillis())
        return id
    }

    suspend fun toggleTask(taskId: Long, planId: Long, completed: Boolean) {
        planItemDao.setCompleted(taskId, completed)
        planDao.rename(planId, getPlanById(planId)?.title ?: "", System.currentTimeMillis())
    }

    suspend fun updateTask(
        taskId: Long,
        planId: Long,
        title: String,
        description: String,
        dueDate: Long?
    ) {
        planItemDao.updateTask(taskId, title.trim(), description.trim(), dueDate)
        planDao.rename(planId, getPlanById(planId)?.title ?: "", System.currentTimeMillis())
    }

    suspend fun addCalculationReference(planId: Long, savedCalculationId: Long): Long {
        val item = PlanItem(
            planId = planId,
            type = PlanItemType.CALCULATION.name,
            savedCalculationId = savedCalculationId,
            createdAt = System.currentTimeMillis(),
            updatedAt = System.currentTimeMillis()
        )
        val id = planItemDao.insert(item)
        planDao.rename(planId, getPlanById(planId)?.title ?: "", System.currentTimeMillis())
        return id
    }

    suspend fun addMetric(
        planId: Long,
        label: String,
        value: String,
        unit: String = ""
    ): Long {
        val item = PlanItem(
            planId = planId,
            type = PlanItemType.METRIC.name,
            title = label.trim(),
            value = value.trim(),
            unit = unit.trim(),
            createdAt = System.currentTimeMillis(),
            updatedAt = System.currentTimeMillis()
        )
        val id = planItemDao.insert(item)
        planDao.rename(planId, getPlanById(planId)?.title ?: "", System.currentTimeMillis())
        return id
    }

    suspend fun updateMetric(
        itemId: Long,
        planId: Long,
        label: String,
        value: String,
        unit: String
    ) {
        planItemDao.updateMetric(itemId, label.trim(), value.trim(), unit.trim())
        planDao.rename(planId, getPlanById(planId)?.title ?: "", System.currentTimeMillis())
    }

    suspend fun deleteItem(itemId: Long, planId: Long) {
        planChecklistItemDao.deleteByParentItemId(itemId)
        planItemDao.deleteById(itemId)
        planDao.rename(planId, getPlanById(planId)?.title ?: "", System.currentTimeMillis())
    }
}
