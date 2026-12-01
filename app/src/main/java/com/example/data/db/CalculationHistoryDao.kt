package com.example.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface CalculationHistoryDao {

    @Query("SELECT * FROM calculation_history ORDER BY timestamp DESC")
    fun getAllHistory(): Flow<List<CalculationHistory>>

    @Query("SELECT * FROM calculation_history WHERE isFavorite = 1 ORDER BY timestamp DESC")
    fun getFavoriteHistory(): Flow<List<CalculationHistory>>

    @Query("SELECT * FROM calculation_history ORDER BY timestamp DESC LIMIT :limit")
    fun getRecentHistory(limit: Int = 5): Flow<List<CalculationHistory>>

    @Query(
        "SELECT * FROM calculation_history " +
            "WHERE calculatorTitle LIKE '%' || :query || '%' " +
            "OR resultSummary LIKE '%' || :query || '%' " +
            "OR resultJson LIKE '%' || :query || '%' " +
            "OR inputsJson LIKE '%' || :query || '%' " +
            "ORDER BY timestamp DESC"
    )
    fun searchHistory(query: String): Flow<List<CalculationHistory>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(history: CalculationHistory): Long

    @Query("UPDATE calculation_history SET isFavorite = :isFavorite WHERE id = :id")
    suspend fun updateFavorite(id: Long, isFavorite: Boolean)

    @Query("DELETE FROM calculation_history WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM calculation_history WHERE id IN (:ids)")
    suspend fun deleteBatch(ids: List<Long>)

    @Query("DELETE FROM calculation_history")
    suspend fun clearAll()
}
