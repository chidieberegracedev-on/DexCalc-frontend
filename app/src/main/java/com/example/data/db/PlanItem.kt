package com.example.data.db

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "plan_items",
    indices = [
        Index("planId"),
        Index("savedCalculationId")
    ]
)
data class PlanItem(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val planId: Long,
    val type: String, // NOTE, CHECKLIST, TASK, CALCULATION, METRIC
    val title: String = "",
    val body: String = "",
    val sortOrder: Int = 0,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val dueDate: Long? = null,
    val completed: Boolean = false,
    val value: String = "",
    val unit: String = "",
    val savedCalculationId: Long? = null,
    val metadataJson: String = ""
)

enum class PlanItemType(val displayName: String) {
    NOTE("Note"),
    CHECKLIST("Checklist"),
    TASK("Task"),
    CALCULATION("Calculation"),
    METRIC("Metric");

    companion object {
        fun fromString(value: String): PlanItemType {
            return try {
                valueOf(value)
            } catch (e: Exception) {
                NOTE
            }
        }
    }
}
