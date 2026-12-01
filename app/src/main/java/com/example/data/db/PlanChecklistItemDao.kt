package com.example.data.db

import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Dao
interface PlanChecklistItemDao {

    @Query("SELECT * FROM plan_checklist_items WHERE parentItemId = :parentItemId ORDER BY sortOrder ASC, createdAt ASC")
    fun getItemsForParent(parentItemId: Long): Flow<List<PlanChecklistItem>>

    @Query("SELECT * FROM plan_checklist_items WHERE planId = :planId ORDER BY sortOrder ASC, createdAt ASC")
    fun getItemsForPlan(planId: Long): Flow<List<PlanChecklistItem>>

    @Query("SELECT * FROM plan_checklist_items ORDER BY sortOrder ASC, createdAt ASC")
    fun getAllChecklistItems(): Flow<List<PlanChecklistItem>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(item: PlanChecklistItem): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(items: List<PlanChecklistItem>): List<Long>

    @Update
    suspend fun update(item: PlanChecklistItem)

    @Query("UPDATE plan_checklist_items SET completed = :completed, updatedAt = :updatedAt WHERE id = :id")
    suspend fun setCompleted(id: Long, completed: Boolean, updatedAt: Long = System.currentTimeMillis())

    @Query("UPDATE plan_checklist_items SET text = :text, updatedAt = :updatedAt WHERE id = :id")
    suspend fun updateText(id: Long, text: String, updatedAt: Long = System.currentTimeMillis())

    @Query("DELETE FROM plan_checklist_items WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM plan_checklist_items WHERE parentItemId = :parentItemId")
    suspend fun deleteByParentItemId(parentItemId: Long)

    @Query("DELETE FROM plan_checklist_items WHERE planId = :planId")
    suspend fun deleteByPlanId(planId: Long)
}
