package com.example.data.db

import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Dao
interface SavedCalculationDao {

    @Query("SELECT * FROM saved_calculations ORDER BY updatedAt DESC")
    fun getAllSaved(): Flow<List<SavedCalculation>>

    @Query("SELECT * FROM saved_calculations WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): SavedCalculation?

    @Query("SELECT * FROM saved_calculations ORDER BY updatedAt DESC LIMIT :limit")
    fun getRecentSaved(limit: Int = 5): Flow<List<SavedCalculation>>

    @Query("SELECT * FROM saved_calculations WHERE title LIKE '%' || :query || '%' OR calculatorTitle LIKE '%' || :query || '%' ORDER BY updatedAt DESC")
    fun searchSaved(query: String): Flow<List<SavedCalculation>>

    @Query("SELECT * FROM saved_calculations WHERE calculatorId = :calculatorId ORDER BY updatedAt DESC")
    fun getByCalculatorId(calculatorId: String): Flow<List<SavedCalculation>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(savedCalculation: SavedCalculation): Long

    @Update
    suspend fun update(savedCalculation: SavedCalculation)

    @Query("UPDATE saved_calculations SET title = :newTitle, updatedAt = :updatedAt WHERE id = :id")
    suspend fun rename(id: Long, newTitle: String, updatedAt: Long = System.currentTimeMillis())

    @Query("DELETE FROM saved_calculations WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM saved_calculations WHERE id IN (:ids)")
    suspend fun deleteBatch(ids: List<Long>)

    @Query("DELETE FROM saved_calculations")
    suspend fun clearAll()
}
