package com.example.money.data.remote

import com.example.money.data.db.MoneyAccountEntity
import com.example.money.data.db.MoneyAgentActionEntity
import com.example.money.data.db.MoneyCategoryEntity
import com.example.money.data.db.MoneyCheckinEntity
import com.example.money.data.db.MoneyGoalContributionEntity
import com.example.money.data.db.MoneyGoalEntity
import com.example.money.data.db.MoneyInsightEntity
import com.example.money.data.db.MoneyProfileEntity
import com.example.money.data.db.MoneyScoreSnapshotEntity
import com.example.money.data.db.MoneySubscriptionEntity
import com.example.money.data.db.MoneyTransactionEntity
import com.example.money.domain.MoneyMath
import com.squareup.moshi.JsonAdapter
import com.squareup.moshi.JsonClass
import com.squareup.moshi.JsonReader
import com.squareup.moshi.JsonWriter
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import java.math.BigDecimal

/**
 * Represents a Postgres `jsonb` column that PostgREST returns as either a raw JSON object/array
 * or a serialized JSON string.
 */
data class MoneyJsonbText(val raw: String)

class BigDecimalJsonAdapter : JsonAdapter<BigDecimal>() {
    override fun fromJson(reader: JsonReader): BigDecimal? {
        return when (reader.peek()) {
            JsonReader.Token.NULL -> {
                reader.nextNull<Any?>()
                null
            }
            JsonReader.Token.NUMBER, JsonReader.Token.STRING -> {
                val raw = reader.nextString().trim()
                if (raw.isEmpty()) null else BigDecimal(raw)
            }
            else -> throw IllegalStateException("Expected number or string for BigDecimal, got ${reader.peek()}")
        }
    }

    override fun toJson(writer: JsonWriter, value: BigDecimal?) {
        if (value == null) {
            writer.nullValue()
        } else {
            writer.value(value)
        }
    }
}

class MoneyJsonbTextAdapter(private val moshiProvider: () -> Moshi) : JsonAdapter<MoneyJsonbText>() {
    private val anyAdapter by lazy { moshiProvider().adapter<Any>(Any::class.java) }

    override fun fromJson(reader: JsonReader): MoneyJsonbText? {
        return when (reader.peek()) {
            JsonReader.Token.NULL -> {
                reader.nextNull<Any?>()
                null
            }
            JsonReader.Token.STRING -> MoneyJsonbText(reader.nextString())
            JsonReader.Token.BEGIN_OBJECT, JsonReader.Token.BEGIN_ARRAY -> {
                val raw = reader.readJsonValue() ?: return null
                MoneyJsonbText(anyAdapter.toJson(raw))
            }
            else -> MoneyJsonbText(reader.nextString())
        }
    }

    override fun toJson(writer: JsonWriter, value: MoneyJsonbText?) {
        if (value == null) {
            writer.nullValue()
        } else {
            writer.value(value.raw)
        }
    }
}

object MoneySupabaseJson {
    fun buildMoshi(): Moshi {
        lateinit var built: Moshi
        built = Moshi.Builder()
            .add(BigDecimal::class.java, BigDecimalJsonAdapter())
            .add(MoneyJsonbText::class.java, MoneyJsonbTextAdapter { built })
            .addLast(KotlinJsonAdapterFactory())
            .build()
        return built
    }
}

// -----------------------------------------------------------------------------
// User-managed ledger DTOs (strictly matching Supabase columns; NEVER dirty/synced_at)
// -----------------------------------------------------------------------------

@JsonClass(generateAdapter = true)
data class MoneyProfileDto(
    val user_id: String,
    val currency_code: String = "USD",
    val timezone: String = "UTC",
    val monthly_budget: BigDecimal? = null,
    val onboarding_goals: List<String> = emptyList(),
    val tracking_method: String? = null,
    val onboarding_completed_at: String? = null,
    val tour_completed_at: String? = null,
    val ai_data_access: String = "full",
    val ai_access_decided_at: String? = null,
    val ai_proactive_enabled: Boolean = true,
    val brief_local_hour: Int = 7,
    val created_at: String,
    val updated_at: String
)

@JsonClass(generateAdapter = true)
data class MoneyAccountDto(
    val id: String,
    val user_id: String,
    val name: String,
    val type: String,
    val icon: String = "bank",
    val opening_balance: BigDecimal = MoneyMath.ZERO,
    val sort_order: Int = 0,
    val created_at: String,
    val updated_at: String,
    val deleted_at: String? = null
)

@JsonClass(generateAdapter = true)
data class MoneyCategoryDto(
    val id: String,
    val user_id: String,
    val name: String,
    val icon: String = "star",
    val kind: String,
    val system_key: String? = null,
    val created_at: String,
    val updated_at: String,
    val deleted_at: String? = null
)

@JsonClass(generateAdapter = true)
data class MoneyTransactionDto(
    val id: String,
    val user_id: String,
    val account_id: String,
    val category_id: String,
    val kind: String,
    val amount: BigDecimal,
    val occurred_on: String,
    val note: String = "",
    val source: String = "manual",
    val subscription_id: String? = null,
    val created_at: String,
    val updated_at: String,
    val deleted_at: String? = null
)

@JsonClass(generateAdapter = true)
data class MoneyGoalDto(
    val id: String,
    val user_id: String,
    val name: String,
    val note: String = "",
    val icon: String = "plane",
    val target_amount: BigDecimal,
    val target_date: String? = null,
    val created_at: String,
    val updated_at: String,
    val deleted_at: String? = null
)

@JsonClass(generateAdapter = true)
data class MoneyGoalContributionDto(
    val id: String,
    val user_id: String,
    val goal_id: String,
    val account_id: String? = null,
    val amount: BigDecimal,
    val occurred_on: String,
    val source: String = "manual",
    val created_at: String,
    val updated_at: String,
    val deleted_at: String? = null
)

@JsonClass(generateAdapter = true)
data class MoneySubscriptionDto(
    val id: String,
    val user_id: String,
    val name: String,
    val amount: BigDecimal,
    val cycle: String,
    val next_due_on: String,
    val last_used_on: String? = null,
    val status: String = "active",
    val cancelled_on: String? = null,
    val category_id: String? = null,
    val account_id: String? = null,
    val created_at: String,
    val updated_at: String,
    val deleted_at: String? = null
)

@JsonClass(generateAdapter = true)
data class MoneyCheckinDto(
    val id: String,
    val user_id: String,
    val question_key: String,
    val answer_key: String,
    val subject_id: String? = null,
    val answered_at: String,
    val created_at: String,
    val updated_at: String,
    val deleted_at: String? = null
)

@JsonClass(generateAdapter = true)
data class MoneySoftDeletePatchDto(
    val deleted_at: String,
    val updated_at: String
)

// -----------------------------------------------------------------------------
// Server-managed read-only tables & views
// -----------------------------------------------------------------------------

@JsonClass(generateAdapter = true)
data class MoneyScoreSnapshotDto(
    val user_id: String,
    val as_of: String,
    val score: Int,
    val confidence: String,
    val components: MoneyJsonbText = MoneyJsonbText("[]"),
    val ruleset_version: Int = 1,
    val created_at: String
)

@JsonClass(generateAdapter = true)
data class MoneyInsightDto(
    val id: String,
    val user_id: String,
    val kind: String,
    val severity: String = "info",
    val title: String,
    val body: String,
    val data: MoneyJsonbText = MoneyJsonbText("{}"),
    val impact_amount: BigDecimal? = null,
    val proposed_action_id: String? = null,
    val dedupe_key: String,
    val generated_for: String,
    val status: String = "new",
    val seen_at: String? = null,
    val expires_at: String? = null,
    val created_at: String
)

@JsonClass(generateAdapter = true)
data class MoneyAgentActionDto(
    val id: String,
    val user_id: String,
    val type: String,
    val title: String,
    val rationale: String = "",
    val payload: MoneyJsonbText = MoneyJsonbText("{}"),
    val status: String = "pending",
    val source_insight_id: String? = null,
    val created_at: String,
    val decided_at: String? = null,
    val applied_at: String? = null,
    val expires_at: String? = null,
    val result: MoneyJsonbText? = null
)

@JsonClass(generateAdapter = true)
data class MoneyAccountBalanceViewDto(
    val account_id: String,
    val user_id: String,
    val name: String,
    val type: String,
    val balance: BigDecimal
)

@JsonClass(generateAdapter = true)
data class MoneyGoalProgressViewDto(
    val goal_id: String,
    val user_id: String,
    val name: String,
    val target_amount: BigDecimal,
    val target_date: String? = null,
    val saved_amount: BigDecimal,
    val progress: BigDecimal
)

// -----------------------------------------------------------------------------
// Entity <-> DTO mapping (Long cents <-> BigDecimal; never Float/Double)
// -----------------------------------------------------------------------------

fun MoneyProfileEntity.toDto(): MoneyProfileDto = MoneyProfileDto(
    user_id = userId,
    currency_code = currencyCode.trim().uppercase().take(3).ifBlank { "USD" },
    timezone = timezone.ifBlank { "UTC" },
    monthly_budget = monthlyBudgetCents?.let { MoneyMath.centsToBigDecimal(it) },
    onboarding_goals = onboardingGoalsCsv.split(",")
        .map { it.trim() }
        .filter { it.isNotEmpty() },
    tracking_method = trackingMethod,
    onboarding_completed_at = onboardingCompletedAt,
    tour_completed_at = tourCompletedAt,
    ai_data_access = aiDataAccess,
    ai_access_decided_at = aiAccessDecidedAt,
    ai_proactive_enabled = aiProactiveEnabled,
    brief_local_hour = briefLocalHour.coerceIn(0, 23),
    created_at = createdAt,
    updated_at = updatedAt
)

fun MoneyProfileDto.toEntity(syncedAt: String, dirty: Boolean = false): MoneyProfileEntity = MoneyProfileEntity(
    userId = user_id,
    currencyCode = currency_code.trim().uppercase().take(3).ifBlank { "USD" },
    timezone = timezone.ifBlank { "UTC" },
    monthlyBudgetCents = monthly_budget?.let { MoneyMath.bigDecimalToCents(it) },
    onboardingGoalsCsv = onboarding_goals.joinToString(",") { it.trim() },
    trackingMethod = tracking_method,
    onboardingCompletedAt = onboarding_completed_at,
    tourCompletedAt = tour_completed_at,
    aiDataAccess = ai_data_access,
    aiAccessDecidedAt = ai_access_decided_at,
    aiProactiveEnabled = ai_proactive_enabled,
    briefLocalHour = brief_local_hour.coerceIn(0, 23),
    createdAt = created_at,
    updatedAt = updated_at,
    dirty = dirty,
    syncedAt = syncedAt
)

fun MoneyAccountEntity.toDto(): MoneyAccountDto = MoneyAccountDto(
    id = id,
    user_id = userId,
    name = name.trim().take(60),
    type = type,
    icon = icon,
    opening_balance = MoneyMath.centsToBigDecimal(openingBalanceCents),
    sort_order = sortOrder,
    created_at = createdAt,
    updated_at = updatedAt,
    deleted_at = deletedAt
)

fun MoneyAccountDto.toEntity(syncedAt: String, dirty: Boolean = false): MoneyAccountEntity = MoneyAccountEntity(
    id = id,
    userId = user_id,
    name = name,
    type = type,
    icon = icon,
    openingBalanceCents = MoneyMath.bigDecimalToCents(opening_balance),
    sortOrder = sort_order,
    createdAt = created_at,
    updatedAt = updated_at,
    deletedAt = deleted_at,
    dirty = dirty,
    syncedAt = syncedAt
)

fun MoneyCategoryEntity.toDto(): MoneyCategoryDto = MoneyCategoryDto(
    id = id,
    user_id = userId,
    name = name.trim().take(40),
    icon = icon,
    kind = kind,
    system_key = systemKey,
    created_at = createdAt,
    updated_at = updatedAt,
    deleted_at = deletedAt
)

fun MoneyCategoryDto.toEntity(syncedAt: String, dirty: Boolean = false): MoneyCategoryEntity = MoneyCategoryEntity(
    id = id,
    userId = user_id,
    name = name,
    icon = icon,
    kind = kind,
    systemKey = system_key,
    createdAt = created_at,
    updatedAt = updated_at,
    deletedAt = deleted_at,
    dirty = dirty,
    syncedAt = syncedAt
)

fun MoneyTransactionEntity.toDto(): MoneyTransactionDto = MoneyTransactionDto(
    id = id,
    user_id = userId,
    account_id = accountId,
    category_id = categoryId,
    kind = kind,
    amount = MoneyMath.centsToBigDecimal(amountCents),
    occurred_on = occurredOn,
    note = note.trim().take(200),
    source = source,
    subscription_id = subscriptionId,
    created_at = createdAt,
    updated_at = updatedAt,
    deleted_at = deletedAt
)

fun MoneyTransactionDto.toEntity(syncedAt: String, dirty: Boolean = false): MoneyTransactionEntity = MoneyTransactionEntity(
    id = id,
    userId = user_id,
    accountId = account_id,
    categoryId = category_id,
    kind = kind,
    amountCents = MoneyMath.bigDecimalToCents(amount),
    occurredOn = occurred_on,
    note = note,
    source = source,
    subscriptionId = subscription_id,
    createdAt = created_at,
    updatedAt = updated_at,
    deletedAt = deleted_at,
    dirty = dirty,
    syncedAt = syncedAt
)

fun MoneyGoalEntity.toDto(): MoneyGoalDto = MoneyGoalDto(
    id = id,
    user_id = userId,
    name = name.trim().take(60),
    note = note,
    icon = icon,
    target_amount = MoneyMath.centsToBigDecimal(targetAmountCents),
    target_date = targetDate,
    created_at = createdAt,
    updated_at = updatedAt,
    deleted_at = deletedAt
)

fun MoneyGoalDto.toEntity(syncedAt: String, dirty: Boolean = false): MoneyGoalEntity = MoneyGoalEntity(
    id = id,
    userId = user_id,
    name = name,
    note = note,
    icon = icon,
    targetAmountCents = MoneyMath.bigDecimalToCents(target_amount),
    targetDate = target_date,
    createdAt = created_at,
    updatedAt = updated_at,
    deletedAt = deleted_at,
    dirty = dirty,
    syncedAt = syncedAt
)

fun MoneyGoalContributionEntity.toDto(): MoneyGoalContributionDto = MoneyGoalContributionDto(
    id = id,
    user_id = userId,
    goal_id = goalId,
    account_id = accountId,
    amount = MoneyMath.centsToBigDecimal(amountCents),
    occurred_on = occurredOn,
    source = source,
    created_at = createdAt,
    updated_at = updatedAt,
    deleted_at = deletedAt
)

fun MoneyGoalContributionDto.toEntity(syncedAt: String, dirty: Boolean = false): MoneyGoalContributionEntity =
    MoneyGoalContributionEntity(
        id = id,
        userId = user_id,
        goalId = goal_id,
        accountId = account_id,
        amountCents = MoneyMath.bigDecimalToCents(amount),
        occurredOn = occurred_on,
        source = source,
        createdAt = created_at,
        updatedAt = updated_at,
        deletedAt = deleted_at,
        dirty = dirty,
        syncedAt = syncedAt
    )

fun MoneySubscriptionEntity.toDto(): MoneySubscriptionDto = MoneySubscriptionDto(
    id = id,
    user_id = userId,
    name = name.trim().take(60),
    amount = MoneyMath.centsToBigDecimal(amountCents),
    cycle = cycle,
    next_due_on = nextDueOn,
    last_used_on = lastUsedOn,
    status = status,
    cancelled_on = cancelledOn,
    category_id = categoryId,
    account_id = accountId,
    created_at = createdAt,
    updated_at = updatedAt,
    deleted_at = deletedAt
)

fun MoneySubscriptionDto.toEntity(syncedAt: String, dirty: Boolean = false): MoneySubscriptionEntity =
    MoneySubscriptionEntity(
        id = id,
        userId = user_id,
        name = name,
        amountCents = MoneyMath.bigDecimalToCents(amount),
        cycle = cycle,
        nextDueOn = next_due_on,
        lastUsedOn = last_used_on,
        status = status,
        cancelledOn = cancelled_on,
        categoryId = category_id,
        accountId = account_id,
        createdAt = created_at,
        updatedAt = updated_at,
        deletedAt = deleted_at,
        dirty = dirty,
        syncedAt = syncedAt
    )

fun MoneyCheckinEntity.toDto(): MoneyCheckinDto = MoneyCheckinDto(
    id = id,
    user_id = userId,
    question_key = questionKey,
    answer_key = answerKey,
    subject_id = subjectId,
    answered_at = answeredAt,
    created_at = createdAt,
    updated_at = updatedAt,
    deleted_at = deletedAt
)

fun MoneyCheckinDto.toEntity(syncedAt: String, dirty: Boolean = false): MoneyCheckinEntity = MoneyCheckinEntity(
    id = id,
    userId = user_id,
    questionKey = question_key,
    answerKey = answer_key,
    subjectId = subject_id,
    answeredAt = answered_at,
    createdAt = created_at,
    updatedAt = updated_at,
    deletedAt = deleted_at,
    dirty = dirty,
    syncedAt = syncedAt
)

fun MoneyScoreSnapshotDto.toEntity(): MoneyScoreSnapshotEntity = MoneyScoreSnapshotEntity(
    userId = user_id,
    asOf = as_of,
    score = score,
    confidence = confidence,
    componentsJson = components.raw,
    rulesetVersion = ruleset_version,
    createdAt = created_at
)

fun MoneyInsightDto.toEntity(): MoneyInsightEntity = MoneyInsightEntity(
    id = id,
    userId = user_id,
    kind = kind,
    severity = severity,
    title = title,
    body = body,
    dataJson = data.raw,
    impactAmountCents = impact_amount?.let { MoneyMath.bigDecimalToCents(it) },
    proposedActionId = proposed_action_id,
    dedupeKey = dedupe_key,
    generatedFor = generated_for,
    status = status,
    seenAt = seen_at,
    expiresAt = expires_at,
    createdAt = created_at
)

fun MoneyAgentActionDto.toEntity(): MoneyAgentActionEntity = MoneyAgentActionEntity(
    id = id,
    userId = user_id,
    type = type,
    title = title,
    rationale = rationale,
    payloadJson = payload.raw,
    status = status,
    sourceInsightId = source_insight_id,
    createdAt = created_at,
    decidedAt = decided_at,
    appliedAt = applied_at,
    expiresAt = expires_at,
    resultJson = result?.raw
)
