package com.example.data.db

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "plans")
data class Plan(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val description: String = "",
    val type: String = PlanType.FINANCIAL_PLAN.name,
    val status: String = PlanStatus.ACTIVE.name,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val sortOrder: Int = 0
)

enum class PlanStatus {
    ACTIVE,
    ARCHIVED
}

enum class PlanType(val displayName: String, val defaultIconName: String) {
    FINANCIAL_PLAN("Financial Plan", "account_balance_wallet"),
    TAX_PLAN("Tax Plan", "receipt_long"),
    SAVINGS_PLAN("Savings Plan", "savings"),
    DEBT_PAYOFF("Debt Payoff", "credit_card_off"),
    MONTHLY_BUDGET("Monthly Budget", "pie_chart"),
    BUSINESS_PLAN("Business Plan", "business_center"),
    CUSTOM("Custom Plan", "assignment");

    companion object {
        fun fromString(value: String): PlanType {
            return try {
                valueOf(value)
            } catch (e: Exception) {
                FINANCIAL_PLAN
            }
        }
    }
}
