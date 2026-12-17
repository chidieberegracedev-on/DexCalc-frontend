package com.example.money.data.repository

import com.example.money.data.db.MoneyAccountEntity
import com.example.money.data.db.MoneyCategoryEntity
import com.example.money.data.db.MoneyCheckinEntity
import com.example.money.data.db.MoneyDao
import com.example.money.data.db.MoneyGoalContributionEntity
import com.example.money.data.db.MoneyGoalEntity
import com.example.money.data.db.MoneyProfileEntity
import com.example.money.data.db.MoneySubscriptionEntity
import com.example.money.data.db.MoneyTransactionEntity
import com.example.money.domain.MoneyCalculations
import com.example.money.domain.MoneyCurrencies
import com.example.money.domain.MoneyDate
import com.example.money.domain.MoneyMath
import com.example.money.domain.MoneyOnboardingCatalog
import com.example.money.domain.MoneyWorkspaceData
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import java.math.BigDecimal
import java.util.TimeZone

sealed class MoneyMutationResult {
    data class Success(val message: String) : MoneyMutationResult()
    data class Error(val message: String) : MoneyMutationResult()
}

class MoneyRepository(
    private val dao: MoneyDao
) {
    /**
     * Phase 3 blocking gate helper: ledger data must NEVER sync or be read by AI before the user
     * confirms the AI Data Access notice and chooses a non-'off' tier.
     */
    fun isAiDataAccessPermitted(profile: MoneyProfileEntity?): Boolean =
        profile != null && !profile.aiAccessDecidedAt.isNullOrBlank() && profile.aiDataAccess != "off"

    suspend fun ensureStarterData(userId: String, defaultCurrencyCode: String = "USD") {
        val now = MoneyDate.nowUtcIso()
        val today = MoneyDate.todayIso()
        val profile = MoneyProfileEntity(
            userId = userId,
            currencyCode = defaultCurrencyCode.uppercase(),
            timezone = TimeZone.getDefault().id,
            monthlyBudgetCents = null,
            onboardingGoalsCsv = "",
            trackingMethod = null,
            onboardingCompletedAt = null,
            tourCompletedAt = null,
            aiDataAccess = "full",
            aiAccessDecidedAt = null,
            aiProactiveEnabled = true,
            briefLocalHour = 7,
            createdAt = now,
            updatedAt = now,
            dirty = false,
            syncedAt = null
        )
        val defaultAccount = MoneyAccountEntity(
            id = MoneyMath.newUuid(),
            userId = userId,
            name = "Cash",
            type = "cash",
            icon = "coin",
            openingBalanceCents = 0L,
            sortOrder = 0,
            createdAt = now,
            updatedAt = now,
            deletedAt = null,
            dirty = false,
            syncedAt = null
        )
        val defaultCategories = starterCategories(userId, now)
        dao.seedStarterDefaultsIfNeeded(profile, defaultAccount, defaultCategories)
        rollDueSubscriptionsIfNeeded(userId, today, now)
    }

    fun observePendingDirtyCount(userId: String): Flow<Int> = dao.observePendingDirtyCount(userId)

    suspend fun countPendingDirty(userId: String): Int = dao.countPendingDirty(userId)

    private suspend fun rollDueSubscriptionsIfNeeded(userId: String, todayIso: String, nowIso: String) {
        val activeSubs = dao.getActiveSubscriptions(userId)
        val updated = activeSubs.mapNotNull { sub ->
            val rolled = MoneyDate.rollSubscriptionDueDate(sub.nextDueOn, sub.cycle, todayIso)
            if (rolled != sub.nextDueOn) {
                sub.copy(nextDueOn = rolled, updatedAt = nowIso, dirty = true)
            } else {
                null
            }
        }
        if (updated.isNotEmpty()) {
            dao.upsertSubscriptions(updated)
        }
    }

    fun observeWorkspaceData(userId: String): Flow<MoneyWorkspaceData> {
        val firstFlow = combine(
            dao.observeProfile(userId),
            dao.observeActiveAccounts(userId),
            dao.observeActiveCategories(userId),
            dao.observeActiveTransactions(userId),
            dao.observeActiveGoals(userId)
        ) { profile, accounts, categories, transactions, goals ->
            FirstSlice(profile, accounts, categories, transactions, goals)
        }
        val secondFlow = combine(
            dao.observeActiveGoalContributions(userId),
            dao.observeSubscriptions(userId),
            dao.observeCheckins(userId),
            dao.observeLatestScoreSnapshot(userId),
            dao.observeNewInsights(userId)
        ) { contributions, subscriptions, checkins, latestScore, insights ->
            SecondSlice(contributions, subscriptions, checkins, latestScore, insights)
        }
        return combine(
            firstFlow,
            secondFlow,
            dao.observePendingActions(userId)
        ) { first, second, actions ->
            MoneyWorkspaceData(
                userId = userId,
                profile = first.profile,
                accounts = first.accounts,
                categories = first.categories,
                transactions = first.transactions,
                goals = first.goals,
                goalContributions = second.contributions,
                subscriptions = second.subscriptions,
                checkins = second.checkins,
                latestScore = second.latestScore,
                insights = second.insights,
                pendingActions = actions
            )
        }
    }

    /**
     * Emits `true` ONLY when actionable items exist (pending agent actions, unread non-expired
     * important insights, or flagged rarely-used subscriptions). Never emits a permanent dot for
     * brand-new users.
     */
    fun observeHasActionableItems(userId: String): Flow<Boolean> = combine(
        dao.observePendingActions(userId),
        dao.observeNewInsights(userId),
        dao.observeSubscriptions(userId)
    ) { actions, insights, subscriptions ->
        val nowIso = MoneyDate.nowUtcIso()
        val todayIso = MoneyDate.todayIso()
        val hasPendingAction = actions.any { it.expiresAt == null || it.expiresAt > nowIso }
        val hasUnreadInsight = insights.any { it.expiresAt == null || it.expiresAt > nowIso }
        val hasFlaggedSub = MoneyCalculations.computeSubscriptionSummaries(subscriptions, todayIso)
            .any { it.isFlagged }
        hasPendingAction || hasUnreadInsight || hasFlaggedSub
    }

    // -------- Onboarding & Settings --------

    suspend fun saveOnboardingStep3Setup(
        userId: String,
        goalKeys: List<String>,
        trackingMethod: String?,
        currencyCode: String,
        startingBalanceCents: Long,
        monthlyBudgetCents: Long?
    ) {
        val now = MoneyDate.nowUtcIso()
        val existing = dao.getProfile(userId) ?: MoneyProfileEntity(
            userId = userId,
            createdAt = now,
            updatedAt = now
        )
        dao.upsertProfile(
            existing.copy(
                currencyCode = currencyCode,
                onboardingGoalsCsv = goalKeys.joinToString(","),
                trackingMethod = trackingMethod,
                monthlyBudgetCents = monthlyBudgetCents?.takeIf { it > 0L },
                updatedAt = now,
                dirty = true
            )
        )

        val accounts = dao.getActiveAccounts(userId)
        val firstAccount = accounts.firstOrNull()
        if (firstAccount != null) {
            dao.upsertAccount(
                firstAccount.copy(
                    openingBalanceCents = startingBalanceCents,
                    updatedAt = now,
                    dirty = true
                )
            )
        }

        val currentCategories = dao.getActiveCategories(userId)
        val toInsert = mutableListOf<MoneyCategoryEntity>()
        if (goalKeys.contains("debt") && currentCategories.none {
                it.systemKey == "debt" || it.name.equals("Debt", ignoreCase = true)
            }
        ) {
            toInsert.add(
                MoneyCategoryEntity(
                    id = MoneyMath.newUuid(),
                    userId = userId,
                    name = "Debt",
                    icon = "bank",
                    kind = "expense",
                    systemKey = "debt",
                    createdAt = now,
                    updatedAt = now,
                    dirty = true
                )
            )
        }
        if (goalKeys.contains("biz") && currentCategories.none {
                it.systemKey == "business_costs" || it.name.equals("Business costs", ignoreCase = true)
            }
        ) {
            toInsert.add(
                MoneyCategoryEntity(
                    id = MoneyMath.newUuid(),
                    userId = userId,
                    name = "Business costs",
                    icon = "wrench",
                    kind = "expense",
                    systemKey = "business_costs",
                    createdAt = now,
                    updatedAt = now,
                    dirty = true
                )
            )
        }
        if (toInsert.isNotEmpty()) {
            dao.upsertCategories(toInsert)
        }
    }

    suspend fun completeOnboardingWithAiConsent(userId: String, aiDataAccess: String) {
        val now = MoneyDate.nowUtcIso()
        val existing = dao.getProfile(userId) ?: MoneyProfileEntity(
            userId = userId,
            createdAt = now,
            updatedAt = now
        )
        dao.upsertProfile(
            existing.copy(
                onboardingCompletedAt = existing.onboardingCompletedAt ?: now,
                aiDataAccess = aiDataAccess,
                aiAccessDecidedAt = now,
                updatedAt = now,
                dirty = true
            )
        )
    }

    suspend fun skipOnboarding(userId: String) {
        val now = MoneyDate.nowUtcIso()
        val existing = dao.getProfile(userId) ?: MoneyProfileEntity(
            userId = userId,
            createdAt = now,
            updatedAt = now
        )
        dao.upsertProfile(
            existing.copy(
                onboardingCompletedAt = existing.onboardingCompletedAt ?: now,
                tourCompletedAt = existing.tourCompletedAt ?: now,
                updatedAt = now,
                dirty = true
            )
        )
    }

    suspend fun markTourCompleted(userId: String) {
        val now = MoneyDate.nowUtcIso()
        val existing = dao.getProfile(userId) ?: MoneyProfileEntity(
            userId = userId,
            createdAt = now,
            updatedAt = now
        )
        dao.upsertProfile(
            existing.copy(
                tourCompletedAt = now,
                updatedAt = now,
                dirty = true
            )
        )
    }

    suspend fun updateCurrency(userId: String, currencyCode: String) {
        val now = MoneyDate.nowUtcIso()
        val existing = dao.getProfile(userId) ?: MoneyProfileEntity(
            userId = userId,
            createdAt = now,
            updatedAt = now
        )
        dao.upsertProfile(
            existing.copy(
                currencyCode = currencyCode,
                updatedAt = now,
                dirty = true
            )
        )
    }

    suspend fun updateMonthlyBudget(userId: String, budgetCents: Long?) {
        val now = MoneyDate.nowUtcIso()
        val existing = dao.getProfile(userId) ?: MoneyProfileEntity(
            userId = userId,
            createdAt = now,
            updatedAt = now
        )
        dao.upsertProfile(
            existing.copy(
                monthlyBudgetCents = budgetCents?.takeIf { it > 0L },
                updatedAt = now,
                dirty = true
            )
        )
    }

    suspend fun updateAiDataAccess(userId: String, tier: String) {
        val now = MoneyDate.nowUtcIso()
        val existing = dao.getProfile(userId) ?: MoneyProfileEntity(
            userId = userId,
            createdAt = now,
            updatedAt = now
        )
        dao.upsertProfile(
            existing.copy(
                aiDataAccess = tier,
                aiAccessDecidedAt = now,
                updatedAt = now,
                dirty = true
            )
        )
    }

    // -------- Transactions --------

    suspend fun saveTransaction(
        userId: String,
        existingId: String?,
        accountId: String,
        categoryId: String,
        kind: String,
        amountCents: Long,
        occurredOn: String,
        note: String
    ): MoneyMutationResult {
        if (amountCents <= 0L || categoryId.isBlank() || accountId.isBlank()) {
            return MoneyMutationResult.Error("Enter an amount and choose a category")
        }
        val now = MoneyDate.nowUtcIso()
        val existing = existingId?.let { dao.getTransactionById(it) }
        val cleanDate = if (MoneyDate.isValidIsoDate(occurredOn)) occurredOn else MoneyDate.todayIso()
        val entity = MoneyTransactionEntity(
            id = existing?.id ?: MoneyMath.newUuid(),
            userId = userId,
            accountId = accountId,
            categoryId = categoryId,
            kind = kind,
            amountCents = amountCents,
            occurredOn = cleanDate,
            note = note.trim().take(200),
            source = existing?.source ?: "manual",
            subscriptionId = existing?.subscriptionId,
            createdAt = existing?.createdAt ?: now,
            updatedAt = now,
            deletedAt = null,
            dirty = true,
            syncedAt = existing?.syncedAt
        )
        dao.upsertTransaction(entity)
        val toast = when {
            existing != null -> "Changes saved"
            kind == "income" -> "Income added"
            else -> "Expense added"
        }
        return MoneyMutationResult.Success(toast)
    }

    suspend fun softDeleteTransaction(txId: String): MoneyMutationResult {
        val existing = dao.getTransactionById(txId)
            ?: return MoneyMutationResult.Error("Transaction not found")
        val now = MoneyDate.nowUtcIso()
        dao.upsertTransaction(existing.copy(deletedAt = now, updatedAt = now, dirty = true))
        return MoneyMutationResult.Success("Transaction deleted")
    }

    // -------- Accounts --------

    suspend fun saveAccount(
        userId: String,
        existingId: String?,
        name: String,
        type: String,
        openingBalanceCents: Long
    ): MoneyMutationResult {
        val cleanName = name.trim().take(60)
        if (cleanName.isEmpty()) {
            return MoneyMutationResult.Error("Give it a name")
        }
        val now = MoneyDate.nowUtcIso()
        val existing = existingId?.let { dao.getAccountById(it) }
        val nextSortOrder = existing?.sortOrder ?: dao.getActiveAccounts(userId).size
        val entity = MoneyAccountEntity(
            id = existing?.id ?: MoneyMath.newUuid(),
            userId = userId,
            name = cleanName,
            type = type,
            icon = MoneyOnboardingCatalog.iconForAccountType(type),
            openingBalanceCents = openingBalanceCents,
            sortOrder = nextSortOrder,
            createdAt = existing?.createdAt ?: now,
            updatedAt = now,
            deletedAt = null,
            dirty = true,
            syncedAt = existing?.syncedAt
        )
        dao.upsertAccount(entity)
        return MoneyMutationResult.Success("Account saved")
    }

    suspend fun softDeleteAccount(userId: String, accountId: String): MoneyMutationResult {
        val txCount = dao.countTransactionsForAccount(userId, accountId)
        if (txCount > 0) {
            return MoneyMutationResult.Error("Move its transactions first")
        }
        val activeAccounts = dao.getActiveAccounts(userId)
        if (activeAccounts.size < 2) {
            return MoneyMutationResult.Error("Keep at least one account")
        }
        val existing = dao.getAccountById(accountId)
            ?: return MoneyMutationResult.Error("Account not found")
        val now = MoneyDate.nowUtcIso()
        dao.upsertAccount(existing.copy(deletedAt = now, updatedAt = now, dirty = true))
        return MoneyMutationResult.Success("Account deleted")
    }

    // -------- Categories --------

    suspend fun saveCategory(
        userId: String,
        existingId: String?,
        name: String,
        icon: String,
        kind: String
    ): MoneyMutationResult {
        val cleanName = name.trim().take(40)
        if (cleanName.isEmpty()) {
            return MoneyMutationResult.Error("Give it a name first")
        }
        val now = MoneyDate.nowUtcIso()
        val existing = existingId?.let { dao.getCategoryById(it) }
        val entity = MoneyCategoryEntity(
            id = existing?.id ?: MoneyMath.newUuid(),
            userId = userId,
            name = cleanName,
            icon = icon,
            kind = existing?.kind ?: kind,
            systemKey = existing?.systemKey,
            createdAt = existing?.createdAt ?: now,
            updatedAt = now,
            deletedAt = null,
            dirty = true,
            syncedAt = existing?.syncedAt
        )
        dao.upsertCategory(entity)
        return MoneyMutationResult.Success("Category saved")
    }

    suspend fun softDeleteCategory(userId: String, categoryId: String): MoneyMutationResult {
        val txCount = dao.countTransactionsForCategory(userId, categoryId)
        if (txCount > 0) {
            return MoneyMutationResult.Error("Move its transactions first")
        }
        val existing = dao.getCategoryById(categoryId)
            ?: return MoneyMutationResult.Error("Category not found")
        val now = MoneyDate.nowUtcIso()
        dao.upsertCategory(existing.copy(deletedAt = now, updatedAt = now, dirty = true))
        return MoneyMutationResult.Success("Category deleted")
    }

    // -------- Goals & Contributions --------

    suspend fun saveGoal(
        userId: String,
        existingId: String?,
        name: String,
        note: String,
        icon: String,
        targetAmountCents: Long,
        targetDate: String?
    ): MoneyMutationResult {
        val cleanName = name.trim().take(60)
        if (cleanName.isEmpty() || targetAmountCents <= 0L) {
            return MoneyMutationResult.Error("Add a name and target")
        }
        val now = MoneyDate.nowUtcIso()
        val existing = existingId?.let { dao.getGoalById(it) }
        val cleanTargetDate = targetDate?.trim()?.takeIf { MoneyDate.isValidIsoDate(it) }
        val entity = MoneyGoalEntity(
            id = existing?.id ?: MoneyMath.newUuid(),
            userId = userId,
            name = cleanName,
            note = note.trim(),
            icon = icon,
            targetAmountCents = targetAmountCents,
            targetDate = cleanTargetDate,
            createdAt = existing?.createdAt ?: now,
            updatedAt = now,
            deletedAt = null,
            dirty = true,
            syncedAt = existing?.syncedAt
        )
        dao.upsertGoal(entity)
        return MoneyMutationResult.Success("Goal saved")
    }

    suspend fun addGoalContribution(
        userId: String,
        goalId: String,
        amountCents: Long,
        accountId: String?,
        currencyCode: String,
        currentSavedCents: Long,
        targetAmountCents: Long
    ): MoneyMutationResult {
        if (amountCents <= 0L) {
            return MoneyMutationResult.Error("Amount must be positive")
        }
        val now = MoneyDate.nowUtcIso()
        val today = MoneyDate.todayIso()
        val contribution = MoneyGoalContributionEntity(
            id = MoneyMath.newUuid(),
            userId = userId,
            goalId = goalId,
            accountId = accountId?.takeIf { it.isNotBlank() },
            amountCents = amountCents,
            occurredOn = today,
            source = "manual",
            createdAt = now,
            updatedAt = now,
            deletedAt = null,
            dirty = true,
            syncedAt = null
        )
        dao.upsertGoalContribution(contribution)
        val newSaved = currentSavedCents + amountCents
        val addedText = MoneyCurrencies.format(MoneyMath.centsToBigDecimal(amountCents), currencyCode, 0)
        val message = if (targetAmountCents > 0L && newSaved >= targetAmountCents) {
            "Goal reached. Well done"
        } else {
            "Added $addedText"
        }
        return MoneyMutationResult.Success(message)
    }

    suspend fun softDeleteGoal(goalId: String): MoneyMutationResult {
        val existing = dao.getGoalById(goalId)
            ?: return MoneyMutationResult.Error("Goal not found")
        val now = MoneyDate.nowUtcIso()
        dao.upsertGoal(existing.copy(deletedAt = now, updatedAt = now, dirty = true))
        return MoneyMutationResult.Success("Goal deleted")
    }

    // -------- Subscriptions --------

    suspend fun saveSubscription(
        userId: String,
        existingId: String?,
        name: String,
        amountCents: Long,
        cycle: String,
        nextDueOn: String,
        usedDaysAgo: Int
    ): MoneyMutationResult {
        val cleanName = name.trim().take(60)
        if (cleanName.isEmpty() || amountCents <= 0L) {
            return MoneyMutationResult.Error("Add a name and amount")
        }
        val now = MoneyDate.nowUtcIso()
        val today = MoneyDate.todayIso()
        val existing = existingId?.let { dao.getSubscriptionById(it) }
        val cleanNextDue = MoneyDate.rollSubscriptionDueDate(
            nextDueOn = if (MoneyDate.isValidIsoDate(nextDueOn)) nextDueOn else MoneyDate.addDays(today, 7),
            cycle = cycle,
            todayIso = today
        )
        val lastUsedOn = MoneyDate.isoDaysAgo(usedDaysAgo.coerceAtLeast(0), today)
        val entity = MoneySubscriptionEntity(
            id = existing?.id ?: MoneyMath.newUuid(),
            userId = userId,
            name = cleanName,
            amountCents = amountCents,
            cycle = cycle.lowercase(),
            nextDueOn = cleanNextDue,
            lastUsedOn = lastUsedOn,
            status = existing?.status ?: "active",
            cancelledOn = existing?.cancelledOn,
            categoryId = existing?.categoryId,
            accountId = existing?.accountId,
            createdAt = existing?.createdAt ?: now,
            updatedAt = now,
            deletedAt = null,
            dirty = true,
            syncedAt = existing?.syncedAt
        )
        dao.upsertSubscription(entity)
        return MoneyMutationResult.Success("Subscription saved")
    }

    suspend fun keepSubscription(subscriptionId: String): MoneyMutationResult {
        val existing = dao.getSubscriptionById(subscriptionId)
            ?: return MoneyMutationResult.Error("Subscription not found")
        val now = MoneyDate.nowUtcIso()
        val today = MoneyDate.todayIso()
        dao.upsertSubscription(
            existing.copy(
                lastUsedOn = MoneyDate.isoDaysAgo(3, today),
                updatedAt = now,
                dirty = true
            )
        )
        return MoneyMutationResult.Success("Kept. Marked as in use")
    }

    suspend fun cancelSubscription(subscriptionId: String, currencyCode: String): MoneyMutationResult {
        val existing = dao.getSubscriptionById(subscriptionId)
            ?: return MoneyMutationResult.Error("Subscription not found")
        val now = MoneyDate.nowUtcIso()
        val today = MoneyDate.todayIso()
        dao.upsertSubscription(
            existing.copy(
                status = "cancelled",
                cancelledOn = today,
                updatedAt = now,
                dirty = true
            )
        )
        val yearly = MoneyMath.subscriptionYearly(
            MoneyMath.centsToBigDecimal(existing.amountCents),
            existing.cycle
        )
        val savedLabel = MoneyCurrencies.format(yearly, currencyCode, 0)
        return MoneyMutationResult.Success("Marked cancelled. Saves $savedLabel a year")
    }

    suspend fun softDeleteSubscription(subscriptionId: String): MoneyMutationResult {
        val existing = dao.getSubscriptionById(subscriptionId)
            ?: return MoneyMutationResult.Error("Subscription not found")
        val now = MoneyDate.nowUtcIso()
        dao.upsertSubscription(existing.copy(deletedAt = now, updatedAt = now, dirty = true))
        return MoneyMutationResult.Success("Subscription removed")
    }

    // -------- Check-ins --------

    suspend fun recordCheckinAnswer(
        userId: String,
        questionKey: String,
        answerKey: String,
        subjectId: String?,
        usedDaysOverride: Int?
    ) {
        val now = MoneyDate.nowUtcIso()
        val today = MoneyDate.todayIso()
        dao.upsertCheckin(
            MoneyCheckinEntity(
                id = MoneyMath.newUuid(),
                userId = userId,
                questionKey = questionKey,
                answerKey = answerKey,
                subjectId = subjectId,
                answeredAt = now,
                createdAt = now,
                updatedAt = now,
                deletedAt = null,
                dirty = true,
                syncedAt = null
            )
        )
        if (questionKey == "subscription_use" && subjectId != null && usedDaysOverride != null) {
            val sub = dao.getSubscriptionById(subjectId)
            if (sub != null) {
                dao.upsertSubscription(
                    sub.copy(
                        lastUsedOn = MoneyDate.isoDaysAgo(usedDaysOverride, today),
                        updatedAt = now,
                        dirty = true
                    )
                )
            }
        }
    }

    private fun starterCategories(userId: String, nowIso: String): List<MoneyCategoryEntity> {
        val specs = listOf(
            Triple("Food", "food", "expense"),
            Triple("Transport", "car", "expense"),
            Triple("Bills", "bolt", "expense"),
            Triple("Shopping", "bag", "expense"),
            Triple("Health", "heart", "expense"),
            Triple("Fun", "star", "expense"),
            Triple("Salary", "case", "income"),
            Triple("Business", "coin", "income"),
            Triple("Gifts", "gift", "income")
        )
        return specs.map { (name, icon, kind) ->
            MoneyCategoryEntity(
                id = MoneyMath.newUuid(),
                userId = userId,
                name = name,
                icon = icon,
                kind = kind,
                systemKey = null,
                createdAt = nowIso,
                updatedAt = nowIso,
                deletedAt = null,
                dirty = false,
                syncedAt = null
            )
        }
    }

    private data class FirstSlice(
        val profile: MoneyProfileEntity?,
        val accounts: List<MoneyAccountEntity>,
        val categories: List<MoneyCategoryEntity>,
        val transactions: List<MoneyTransactionEntity>,
        val goals: List<MoneyGoalEntity>
    )

    private data class SecondSlice(
        val contributions: List<MoneyGoalContributionEntity>,
        val subscriptions: List<MoneySubscriptionEntity>,
        val checkins: List<MoneyCheckinEntity>,
        val latestScore: com.example.money.data.db.MoneyScoreSnapshotEntity?,
        val insights: List<com.example.money.data.db.MoneyInsightEntity>
    )

    companion object {
        const val LOCAL_USER_ID = "local_user"
    }
}
