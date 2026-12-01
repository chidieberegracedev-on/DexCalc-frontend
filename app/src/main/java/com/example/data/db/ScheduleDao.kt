package com.example.data.db

import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Dao
interface ScheduleDao {

    @Query("SELECT * FROM schedule_entries ORDER BY startAt ASC")
    fun getAllEntries(): Flow<List<ScheduleEntry>>

    @Query("SELECT * FROM schedule_entries WHERE id = :id LIMIT 1")
    suspend fun getEntryById(id: Long): ScheduleEntry?

    @Query("SELECT * FROM schedule_entries WHERE id = :id LIMIT 1")
    fun getEntryFlowById(id: Long): Flow<ScheduleEntry?>

    @Query("SELECT * FROM schedule_entries WHERE status = 'ACTIVE' ORDER BY startAt ASC")
    fun getActiveEntries(): Flow<List<ScheduleEntry>>

    @Query("SELECT * FROM schedule_entries WHERE startAt >= :fromMillis AND startAt <= :toMillis ORDER BY startAt ASC")
    fun getEntriesInRange(fromMillis: Long, toMillis: Long): Flow<List<ScheduleEntry>>

    @Query("SELECT * FROM schedule_entries WHERE (title LIKE '%' || :query || '%' OR description LIKE '%' || :query || '%') ORDER BY startAt ASC")
    fun searchEntries(query: String): Flow<List<ScheduleEntry>>

    @Query("SELECT * FROM schedule_entries WHERE linkedPlanId = :planId ORDER BY startAt ASC")
    fun getEntriesByPlan(planId: Long): Flow<List<ScheduleEntry>>

    @Query("SELECT * FROM schedule_entries WHERE linkedSavedCalculationId = :savedCalcId ORDER BY startAt ASC")
    fun getEntriesBySavedCalculation(savedCalcId: Long): Flow<List<ScheduleEntry>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entry: ScheduleEntry): Long

    @Update
    suspend fun update(entry: ScheduleEntry)

    @Query("UPDATE schedule_entries SET status = :status, completedAt = :completedAt, updatedAt = :updatedAt WHERE id = :id")
    suspend fun updateStatus(id: Long, status: String, completedAt: Long?, updatedAt: Long = System.currentTimeMillis())

    @Query("SELECT * FROM schedule_entries WHERE status = 'ACTIVE' AND reminderOffsetMinutes IS NOT NULL")
    suspend fun getActiveSchedulesWithReminder(): List<ScheduleEntry>

    @Query("SELECT * FROM schedule_entries WHERE status = 'ACTIVE' ORDER BY startAt ASC")
    suspend fun getActiveSchedulesSnapshot(): List<ScheduleEntry>

    @Query("DELETE FROM schedule_entries WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM schedule_entries WHERE linkedPlanId = :planId")
    suspend fun deleteByPlanId(planId: Long)
}
