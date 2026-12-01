package com.example.data.db

import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Dao
interface PlanItemDao {

    @Query("SELECT * FROM plan_items WHERE planId = :planId ORDER BY sortOrder ASC, createdAt ASC")
    fun getItemsForPlan(planId: Long): Flow<List<PlanItem>>

    @Query("SELECT * FROM plan_items ORDER BY sortOrder ASC, createdAt ASC")
    fun getAllPlanItems(): Flow<List<PlanItem>>

    @Query("SELECT * FROM plan_items WHERE id = :id LIMIT 1")
    suspend fun getItemById(id: Long): PlanItem?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(item: PlanItem): Long

    @Update
    suspend fun update(item: PlanItem)

    @Query("UPDATE plan_items SET completed = :completed, updatedAt = :updatedAt WHERE id = :id")
    suspend fun setCompleted(id: Long, completed: Boolean, updatedAt: Long = System.currentTimeMillis())

    @Query("UPDATE plan_items SET title = :title, body = :body, updatedAt = :updatedAt WHERE id = :id")
    suspend fun updateNote(id: Long, title: String, body: String, updatedAt: Long = System.currentTimeMillis())

    @Query("UPDATE plan_items SET title = :title, body = :description, dueDate = :dueDate, updatedAt = :updatedAt WHERE id = :id")
    suspend fun updateTask(id: Long, title: String, description: String, dueDate: Long?, updatedAt: Long = System.currentTimeMillis())

    @Query("UPDATE plan_items SET title = :title, value = :value, unit = :unit, updatedAt = :updatedAt WHERE id = :id")
    suspend fun updateMetric(id: Long, title: String, value: String, unit: String, updatedAt: Long = System.currentTimeMillis())

    @Query("DELETE FROM plan_items WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM plan_items WHERE planId = :planId")
    suspend fun deleteItemsByPlanId(planId: Long)
}
