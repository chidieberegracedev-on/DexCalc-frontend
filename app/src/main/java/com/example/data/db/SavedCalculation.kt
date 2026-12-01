package com.example.data.db

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "saved_calculations")
data class SavedCalculation(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val calculatorId: String, // e.g. "TAX", "CURRENCY", "SALARY", "COMPOUND", "MORTGAGE", "LOAN", etc.
    val calculatorTitle: String, // e.g. "Mortgage Calculator"
    val calculatorVersion: Int = 1,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val inputState: String, // Serialized structured input state (e.g. key-value pairs or signature)
    val inputsSummary: String, // Human-readable inputs summary
    val resultState: String, // Primary numerical or formatted result (e.g. "$1,842.52")
    val resultSummary: String, // Full result summary (e.g. "Monthly Payment: $1,842.52")
    val currencyContext: String = "USD",
    val metadata: String = "" // Optional metadata
)
