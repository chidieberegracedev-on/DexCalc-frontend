package com.example.money.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Room entities strictly matching the live Supabase schema (`money_manager_schema.sql` and
 * `DEXCALC_MONEY_MANAGER_ANDROID_API_CONTRACT.md`).
 *
 * All monetary columns are stored in integer cents (`Long`) and converted to/from `BigDecimal` in
 * the domain/repository layers. Room-only sync metadata (`dirty`, `synced_at`) is excluded from
 * Supabase serialization.
 */

@Entity(tableName = "money_profiles")
data class MoneyProfileEntity(
    @PrimaryKey
    @ColumnInfo(name = "user_id")
    val userId: String,
    @ColumnInfo(name = "currency_code")
    val currencyCode: String = "USD",
    @ColumnInfo(name = "timezone")
    val timezone: String = "UTC",
    @ColumnInfo(name = "monthly_budget_cents")
    val monthlyBudgetCents: Long? = null,
    @ColumnInfo(name = "onboarding_goals")
    val onboardingGoalsCsv: String = "",
    @ColumnInfo(name = "tracking_method")
    val trackingMethod: String? = null,
    @ColumnInfo(name = "onboarding_completed_at")
    val onboardingCompletedAt: String? = null,
    @ColumnInfo(name = "tour_completed_at")
    val tourCompletedAt: String? = null,
    @ColumnInfo(name = "ai_data_access")
    val aiDataAccess: String = "full",
    @ColumnInfo(name = "ai_access_decided_at")
    val aiAccessDecidedAt: String? = null,
    @ColumnInfo(name = "ai_proactive_enabled")
    val aiProactiveEnabled: Boolean = true,
    @ColumnInfo(name = "brief_local_hour")
    val briefLocalHour: Int = 7,
    @ColumnInfo(name = "created_at")
    val createdAt: String,
    @ColumnInfo(name = "updated_at")
    val updatedAt: String,
    @ColumnInfo(name = "dirty")
    val dirty: Boolean = false,
    @ColumnInfo(name = "synced_at")
    val syncedAt: String? = null
)

@Entity(
    tableName = "money_accounts",
    indices = [
        Index(value = ["user_id", "updated_at"], name = "index_money_accounts_user_id_updated_at")
    ]
)
data class MoneyAccountEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,
    @ColumnInfo(name = "user_id")
    val userId: String,
    @ColumnInfo(name = "name")
    val name: String,
    @ColumnInfo(name = "type")
    val type: String,
    @ColumnInfo(name = "icon")
    val icon: String = "bank",
    @ColumnInfo(name = "opening_balance_cents")
    val openingBalanceCents: Long = 0L,
    @ColumnInfo(name = "sort_order")
    val sortOrder: Int = 0,
    @ColumnInfo(name = "created_at")
    val createdAt: String,
    @ColumnInfo(name = "updated_at")
    val updatedAt: String,
    @ColumnInfo(name = "deleted_at")
    val deletedAt: String? = null,
    @ColumnInfo(name = "dirty")
    val dirty: Boolean = false,
    @ColumnInfo(name = "synced_at")
    val syncedAt: String? = null
)

@Entity(
    tableName = "money_categories",
    indices = [
        Index(value = ["user_id", "updated_at"], name = "index_money_categories_user_id_updated_at")
    ]
)
data class MoneyCategoryEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,
    @ColumnInfo(name = "user_id")
    val userId: String,
    @ColumnInfo(name = "name")
    val name: String,
    @ColumnInfo(name = "icon")
    val icon: String = "star",
    @ColumnInfo(name = "kind")
    val kind: String,
    @ColumnInfo(name = "system_key")
    val systemKey: String? = null,
    @ColumnInfo(name = "created_at")
    val createdAt: String,
    @ColumnInfo(name = "updated_at")
    val updatedAt: String,
    @ColumnInfo(name = "deleted_at")
    val deletedAt: String? = null,
    @ColumnInfo(name = "dirty")
    val dirty: Boolean = false,
    @ColumnInfo(name = "synced_at")
    val syncedAt: String? = null
)

@Entity(
    tableName = "money_transactions",
    indices = [
        Index(value = ["user_id", "occurred_on"], name = "index_money_transactions_user_id_occurred_on"),
        Index(value = ["user_id", "category_id", "occurred_on"], name = "index_money_transactions_user_id_category_id_occurred_on"),
        Index(value = ["user_id", "account_id"], name = "index_money_transactions_user_id_account_id"),
        Index(value = ["user_id", "updated_at"], name = "index_money_transactions_user_id_updated_at")
    ]
)
data class MoneyTransactionEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,
    @ColumnInfo(name = "user_id")
    val userId: String,
    @ColumnInfo(name = "account_id")
    val accountId: String,
    @ColumnInfo(name = "category_id")
    val categoryId: String,
    @ColumnInfo(name = "kind")
    val kind: String,
    @ColumnInfo(name = "amount_cents")
    val amountCents: Long,
    @ColumnInfo(name = "occurred_on")
    val occurredOn: String,
    @ColumnInfo(name = "note")
    val note: String = "",
    @ColumnInfo(name = "source")
    val source: String = "manual",
    @ColumnInfo(name = "subscription_id")
    val subscriptionId: String? = null,
    @ColumnInfo(name = "created_at")
    val createdAt: String,
    @ColumnInfo(name = "updated_at")
    val updatedAt: String,
    @ColumnInfo(name = "deleted_at")
    val deletedAt: String? = null,
    @ColumnInfo(name = "dirty")
    val dirty: Boolean = false,
    @ColumnInfo(name = "synced_at")
    val syncedAt: String? = null
)

@Entity(
    tableName = "money_goals",
    indices = [
        Index(value = ["user_id", "updated_at"], name = "index_money_goals_user_id_updated_at")
    ]
)
data class MoneyGoalEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,
    @ColumnInfo(name = "user_id")
    val userId: String,
    @ColumnInfo(name = "name")
    val name: String,
    @ColumnInfo(name = "note")
    val note: String = "",
    @ColumnInfo(name = "icon")
    val icon: String = "plane",
    @ColumnInfo(name = "target_amount_cents")
    val targetAmountCents: Long,
    @ColumnInfo(name = "target_date")
    val targetDate: String? = null,
    @ColumnInfo(name = "created_at")
    val createdAt: String,
    @ColumnInfo(name = "updated_at")
    val updatedAt: String,
    @ColumnInfo(name = "deleted_at")
    val deletedAt: String? = null,
    @ColumnInfo(name = "dirty")
    val dirty: Boolean = false,
    @ColumnInfo(name = "synced_at")
    val syncedAt: String? = null
)

@Entity(
    tableName = "money_goal_contributions",
    indices = [
        Index(value = ["goal_id"], name = "index_money_goal_contributions_goal_id"),
        Index(value = ["user_id", "updated_at"], name = "index_money_goal_contributions_user_id_updated_at")
    ]
)
data class MoneyGoalContributionEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,
    @ColumnInfo(name = "user_id")
    val userId: String,
    @ColumnInfo(name = "goal_id")
    val goalId: String,
    @ColumnInfo(name = "account_id")
    val accountId: String? = null,
    @ColumnInfo(name = "amount_cents")
    val amountCents: Long,
    @ColumnInfo(name = "occurred_on")
    val occurredOn: String,
    @ColumnInfo(name = "source")
    val source: String = "manual",
    @ColumnInfo(name = "created_at")
    val createdAt: String,
    @ColumnInfo(name = "updated_at")
    val updatedAt: String,
    @ColumnInfo(name = "deleted_at")
    val deletedAt: String? = null,
    @ColumnInfo(name = "dirty")
    val dirty: Boolean = false,
    @ColumnInfo(name = "synced_at")
    val syncedAt: String? = null
)

@Entity(
    tableName = "money_subscriptions",
    indices = [
        Index(value = ["user_id", "next_due_on"], name = "index_money_subscriptions_user_id_next_due_on"),
        Index(value = ["user_id", "updated_at"], name = "index_money_subscriptions_user_id_updated_at")
    ]
)
data class MoneySubscriptionEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,
    @ColumnInfo(name = "user_id")
    val userId: String,
    @ColumnInfo(name = "name")
    val name: String,
    @ColumnInfo(name = "amount_cents")
    val amountCents: Long,
    @ColumnInfo(name = "cycle")
    val cycle: String,
    @ColumnInfo(name = "next_due_on")
    val nextDueOn: String,
    @ColumnInfo(name = "last_used_on")
    val lastUsedOn: String? = null,
    @ColumnInfo(name = "status")
    val status: String = "active",
    @ColumnInfo(name = "cancelled_on")
    val cancelledOn: String? = null,
    @ColumnInfo(name = "category_id")
    val categoryId: String? = null,
    @ColumnInfo(name = "account_id")
    val accountId: String? = null,
    @ColumnInfo(name = "created_at")
    val createdAt: String,
    @ColumnInfo(name = "updated_at")
    val updatedAt: String,
    @ColumnInfo(name = "deleted_at")
    val deletedAt: String? = null,
    @ColumnInfo(name = "dirty")
    val dirty: Boolean = false,
    @ColumnInfo(name = "synced_at")
    val syncedAt: String? = null
)

@Entity(
    tableName = "money_checkins",
    indices = [
        Index(value = ["user_id", "updated_at"], name = "index_money_checkins_user_id_updated_at")
    ]
)
data class MoneyCheckinEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,
    @ColumnInfo(name = "user_id")
    val userId: String,
    @ColumnInfo(name = "question_key")
    val questionKey: String,
    @ColumnInfo(name = "answer_key")
    val answerKey: String,
    @ColumnInfo(name = "subject_id")
    val subjectId: String? = null,
    @ColumnInfo(name = "answered_at")
    val answeredAt: String,
    @ColumnInfo(name = "created_at")
    val createdAt: String,
    @ColumnInfo(name = "updated_at")
    val updatedAt: String,
    @ColumnInfo(name = "deleted_at")
    val deletedAt: String? = null,
    @ColumnInfo(name = "dirty")
    val dirty: Boolean = false,
    @ColumnInfo(name = "synced_at")
    val syncedAt: String? = null
)

@Entity(
    tableName = "money_score_snapshots",
    primaryKeys = ["user_id", "as_of"]
)
data class MoneyScoreSnapshotEntity(
    @ColumnInfo(name = "user_id")
    val userId: String,
    @ColumnInfo(name = "as_of")
    val asOf: String,
    @ColumnInfo(name = "score")
    val score: Int,
    @ColumnInfo(name = "confidence")
    val confidence: String,
    @ColumnInfo(name = "components")
    val componentsJson: String,
    @ColumnInfo(name = "ruleset_version")
    val rulesetVersion: Int,
    @ColumnInfo(name = "created_at")
    val createdAt: String
)

@Entity(
    tableName = "money_insights",
    indices = [
        Index(value = ["user_id", "status", "generated_for"], name = "index_money_insights_user_id_status_generated_for"),
        Index(value = ["user_id", "dedupe_key"], unique = true, name = "index_money_insights_user_id_dedupe_key")
    ]
)
data class MoneyInsightEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,
    @ColumnInfo(name = "user_id")
    val userId: String,
    @ColumnInfo(name = "kind")
    val kind: String,
    @ColumnInfo(name = "severity")
    val severity: String = "info",
    @ColumnInfo(name = "title")
    val title: String,
    @ColumnInfo(name = "body")
    val body: String,
    @ColumnInfo(name = "data")
    val dataJson: String = "{}",
    @ColumnInfo(name = "impact_amount_cents")
    val impactAmountCents: Long? = null,
    @ColumnInfo(name = "proposed_action_id")
    val proposedActionId: String? = null,
    @ColumnInfo(name = "dedupe_key")
    val dedupeKey: String,
    @ColumnInfo(name = "generated_for")
    val generatedFor: String,
    @ColumnInfo(name = "status")
    val status: String = "new",
    @ColumnInfo(name = "seen_at")
    val seenAt: String? = null,
    @ColumnInfo(name = "expires_at")
    val expiresAt: String? = null,
    @ColumnInfo(name = "created_at")
    val createdAt: String
)

@Entity(
    tableName = "money_agent_actions",
    indices = [
        Index(value = ["user_id", "status", "created_at"], name = "index_money_agent_actions_user_id_status_created_at")
    ]
)
data class MoneyAgentActionEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,
    @ColumnInfo(name = "user_id")
    val userId: String,
    @ColumnInfo(name = "type")
    val type: String,
    @ColumnInfo(name = "title")
    val title: String,
    @ColumnInfo(name = "rationale")
    val rationale: String = "",
    @ColumnInfo(name = "payload")
    val payloadJson: String,
    @ColumnInfo(name = "status")
    val status: String = "pending",
    @ColumnInfo(name = "source_insight_id")
    val sourceInsightId: String? = null,
    @ColumnInfo(name = "created_at")
    val createdAt: String,
    @ColumnInfo(name = "decided_at")
    val decidedAt: String? = null,
    @ColumnInfo(name = "applied_at")
    val appliedAt: String? = null,
    @ColumnInfo(name = "expires_at")
    val expiresAt: String? = null,
    @ColumnInfo(name = "result")
    val resultJson: String? = null
)
