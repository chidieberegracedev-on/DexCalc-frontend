package com.example.data.db

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "plan_checklist_items",
    indices = [
        Index("planId"),
        Index("parentItemId")
    ]
)
data class PlanChecklistItem(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val planId: Long,
    val parentItemId: Long,
    val text: String,
    val completed: Boolean = false,
    val sortOrder: Int = 0,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)
