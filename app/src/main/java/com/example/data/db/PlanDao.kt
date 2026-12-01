package com.example.data.db

import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Dao
interface PlanDao {

    @Query("SELECT * FROM plans WHERE status = :status ORDER BY updatedAt DESC")
    fun getPlansByStatus(status: String): Flow<List<Plan>>

    @Query("SELECT * FROM plans ORDER BY updatedAt DESC")
    fun getAllPlans(): Flow<List<Plan>>

    @Query("SELECT * FROM plans WHERE id = :id LIMIT 1")
    suspend fun getPlanById(id: Long): Plan?

    @Query("SELECT * FROM plans WHERE id = :id LIMIT 1")
    fun getPlanFlowById(id: Long): Flow<Plan?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(plan: Plan): Long

    @Update
    suspend fun update(plan: Plan)

    @Query("UPDATE plans SET title = :title, updatedAt = :updatedAt WHERE id = :id")
    suspend fun rename(id: Long, title: String, updatedAt: Long = System.currentTimeMillis())

    @Query("UPDATE plans SET status = :status, updatedAt = :updatedAt WHERE id = :id")
    suspend fun updateStatus(id: Long, status: String, updatedAt: Long = System.currentTimeMillis())

    @Query("DELETE FROM plans WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("""
        SELECT * FROM plans 
        WHERE title LIKE '%' || :query || '%' 
           OR description LIKE '%' || :query || '%' 
           OR type LIKE '%' || :query || '%'
        ORDER BY updatedAt DESC
    """)
    fun searchPlans(query: String): Flow<List<Plan>>
}
