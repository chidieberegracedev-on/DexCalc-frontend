package com.example.data.db

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "calculation_history")
data class CalculationHistory(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val calculatorType: String, // e.g. "TAX", "CURRENCY", "SALARY", "COMPOUND"
    val calculatorTitle: String, // e.g. "Tax Calculator"
    val inputsJson: String, // Human-readable summary of user inputs
    val resultSummary: String, // e.g. "Net Salary: $4,250.00/mo"
    val resultJson: String, // Primary formatted result string
    val timestamp: Long = System.currentTimeMillis(),
    val isFavorite: Boolean = false,
    val inputState: String = "" // Serialized pipe-delimited input signature for Repeat/Restore
)
