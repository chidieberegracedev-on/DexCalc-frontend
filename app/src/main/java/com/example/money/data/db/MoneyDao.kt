package com.example.money.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface MoneyDao {

    // -------- Profiles --------
    @Query("SELECT * FROM money_profiles WHERE user_id = :userId LIMIT 1")
    fun observeProfile(userId: String): Flow<MoneyProfileEntity?>

    @Query("SELECT * FROM money_profiles WHERE user_id = :userId LIMIT 1")
    suspend fun getProfile(userId: String): MoneyProfileEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertProfile(profile: MoneyProfileEntity)

    // -------- Accounts --------
    @Query("SELECT * FROM money_accounts WHERE user_id = :userId AND deleted_at IS NULL ORDER BY sort_order ASC, created_at ASC")
    fun observeActiveAccounts(userId: String): Flow<List<MoneyAccountEntity>>

    @Query("SELECT * FROM money_accounts WHERE user_id = :userId AND deleted_at IS NULL ORDER BY sort_order ASC, created_at ASC")
    suspend fun getActiveAccounts(userId: String): List<MoneyAccountEntity>

    @Query("SELECT * FROM money_accounts WHERE id = :id LIMIT 1")
    suspend fun getAccountById(id: String): MoneyAccountEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAccount(account: MoneyAccountEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAccounts(accounts: List<MoneyAccountEntity>)

    // -------- Categories --------
    @Query("SELECT * FROM money_categories WHERE user_id = :userId AND deleted_at IS NULL ORDER BY created_at ASC")
    fun observeActiveCategories(userId: String): Flow<List<MoneyCategoryEntity>>

    @Query("SELECT * FROM money_categories WHERE user_id = :userId AND deleted_at IS NULL ORDER BY created_at ASC")
    suspend fun getActiveCategories(userId: String): List<MoneyCategoryEntity>

    @Query("SELECT * FROM money_categories WHERE id = :id LIMIT 1")
    suspend fun getCategoryById(id: String): MoneyCategoryEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCategory(category: MoneyCategoryEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCategories(categories: List<MoneyCategoryEntity>)

    // -------- Transactions --------
    @Query("SELECT * FROM money_transactions WHERE user_id = :userId AND deleted_at IS NULL ORDER BY occurred_on DESC, created_at DESC, id DESC")
    fun observeActiveTransactions(userId: String): Flow<List<MoneyTransactionEntity>>

    @Query("SELECT * FROM money_transactions WHERE user_id = :userId AND deleted_at IS NULL ORDER BY occurred_on DESC, created_at DESC, id DESC")
    suspend fun getActiveTransactions(userId: String): List<MoneyTransactionEntity>

    @Query("SELECT * FROM money_transactions WHERE id = :id LIMIT 1")
    suspend fun getTransactionById(id: String): MoneyTransactionEntity?

    @Query("SELECT COUNT(*) FROM money_transactions WHERE user_id = :userId AND account_id = :accountId AND deleted_at IS NULL")
    suspend fun countTransactionsForAccount(userId: String, accountId: String): Int

    @Query("SELECT COUNT(*) FROM money_transactions WHERE user_id = :userId AND category_id = :categoryId AND deleted_at IS NULL")
    suspend fun countTransactionsForCategory(userId: String, categoryId: String): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertTransaction(tx: MoneyTransactionEntity)

    // -------- Goals & Contributions --------
    @Query("SELECT * FROM money_goals WHERE user_id = :userId AND deleted_at IS NULL ORDER BY created_at ASC")
    fun observeActiveGoals(userId: String): Flow<List<MoneyGoalEntity>>

    @Query("SELECT * FROM money_goals WHERE id = :id LIMIT 1")
    suspend fun getGoalById(id: String): MoneyGoalEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertGoal(goal: MoneyGoalEntity)

    @Query("SELECT * FROM money_goal_contributions WHERE user_id = :userId AND deleted_at IS NULL ORDER BY occurred_on DESC, created_at DESC")
    fun observeActiveGoalContributions(userId: String): Flow<List<MoneyGoalContributionEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertGoalContribution(contribution: MoneyGoalContributionEntity)

    // -------- Subscriptions --------
    @Query("SELECT * FROM money_subscriptions WHERE user_id = :userId AND deleted_at IS NULL ORDER BY next_due_on ASC")
    fun observeSubscriptions(userId: String): Flow<List<MoneySubscriptionEntity>>

    @Query("SELECT * FROM money_subscriptions WHERE user_id = :userId AND deleted_at IS NULL AND status = 'active' ORDER BY next_due_on ASC")
    suspend fun getActiveSubscriptions(userId: String): List<MoneySubscriptionEntity>

    @Query("SELECT * FROM money_subscriptions WHERE id = :id LIMIT 1")
    suspend fun getSubscriptionById(id: String): MoneySubscriptionEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSubscription(sub: MoneySubscriptionEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSubscriptions(subs: List<MoneySubscriptionEntity>)

    // -------- Check-ins --------
    @Query("SELECT * FROM money_checkins WHERE user_id = :userId AND deleted_at IS NULL ORDER BY answered_at DESC")
    fun observeCheckins(userId: String): Flow<List<MoneyCheckinEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCheckin(checkin: MoneyCheckinEntity)

    // -------- Server-managed read-only tables (Phase 3 / Wallet Badge readiness) --------
    @Query("SELECT * FROM money_score_snapshots WHERE user_id = :userId ORDER BY as_of DESC LIMIT 1")
    fun observeLatestScoreSnapshot(userId: String): Flow<MoneyScoreSnapshotEntity?>

    @Query("SELECT * FROM money_score_snapshots WHERE user_id = :userId ORDER BY as_of DESC LIMIT 1")
    suspend fun getLatestScoreSnapshot(userId: String): MoneyScoreSnapshotEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertScoreSnapshots(snapshots: List<MoneyScoreSnapshotEntity>)

    @Query("SELECT * FROM money_insights WHERE user_id = :userId AND status = 'new' ORDER BY created_at DESC")
    fun observeNewInsights(userId: String): Flow<List<MoneyInsightEntity>>

    @Query("SELECT * FROM money_insights WHERE user_id = :userId")
    suspend fun getAllInsightsForUser(userId: String): List<MoneyInsightEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertInsights(insights: List<MoneyInsightEntity>)

    @Query("DELETE FROM money_insights WHERE user_id = :userId AND status = 'new' AND id NOT IN (:activeIds)")
    suspend fun deleteStaleNewInsightsNotIn(userId: String, activeIds: List<String>)

    @Query("DELETE FROM money_insights WHERE user_id = :userId AND status = 'new'")
    suspend fun deleteAllNewInsightsForUser(userId: String)

    @Query("SELECT * FROM money_agent_actions WHERE user_id = :userId AND status = 'pending' ORDER BY created_at DESC")
    fun observePendingActions(userId: String): Flow<List<MoneyAgentActionEntity>>

    @Query("SELECT * FROM money_agent_actions WHERE user_id = :userId")
    suspend fun getAllActionsForUser(userId: String): List<MoneyAgentActionEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAgentActions(actions: List<MoneyAgentActionEntity>)

    @Query("DELETE FROM money_agent_actions WHERE user_id = :userId AND status = 'pending' AND id NOT IN (:activeIds)")
    suspend fun deleteStalePendingActionsNotIn(userId: String, activeIds: List<String>)

    @Query("DELETE FROM money_agent_actions WHERE user_id = :userId AND status = 'pending'")
    suspend fun deleteAllPendingActionsForUser(userId: String)

    // -------- Sync Queries (include soft-deleted rows where dirty = 1) --------
    @Query("SELECT * FROM money_profiles WHERE user_id = :userId AND dirty = 1")
    suspend fun getDirtyProfiles(userId: String): List<MoneyProfileEntity>

    @Query("SELECT * FROM money_accounts WHERE user_id = :userId AND dirty = 1 ORDER BY sort_order ASC, created_at ASC")
    suspend fun getDirtyAccounts(userId: String): List<MoneyAccountEntity>

    @Query("SELECT * FROM money_accounts WHERE user_id = :userId ORDER BY sort_order ASC, created_at ASC")
    suspend fun getAllAccountsForUser(userId: String): List<MoneyAccountEntity>

    @Query("SELECT * FROM money_categories WHERE user_id = :userId AND dirty = 1 ORDER BY created_at ASC")
    suspend fun getDirtyCategories(userId: String): List<MoneyCategoryEntity>

    @Query("SELECT * FROM money_categories WHERE user_id = :userId ORDER BY created_at ASC")
    suspend fun getAllCategoriesForUser(userId: String): List<MoneyCategoryEntity>

    @Query("SELECT * FROM money_goals WHERE user_id = :userId AND dirty = 1 ORDER BY created_at ASC")
    suspend fun getDirtyGoals(userId: String): List<MoneyGoalEntity>

    @Query("SELECT * FROM money_goals WHERE user_id = :userId ORDER BY created_at ASC")
    suspend fun getAllGoalsForUser(userId: String): List<MoneyGoalEntity>

    @Query("SELECT * FROM money_subscriptions WHERE user_id = :userId AND dirty = 1 ORDER BY created_at ASC")
    suspend fun getDirtySubscriptions(userId: String): List<MoneySubscriptionEntity>

    @Query("SELECT * FROM money_subscriptions WHERE user_id = :userId ORDER BY created_at ASC")
    suspend fun getAllSubscriptionsForUser(userId: String): List<MoneySubscriptionEntity>

    @Query("SELECT * FROM money_transactions WHERE user_id = :userId AND dirty = 1 ORDER BY created_at ASC")
    suspend fun getDirtyTransactions(userId: String): List<MoneyTransactionEntity>

    @Query("SELECT * FROM money_transactions WHERE user_id = :userId")
    suspend fun getAllTransactionsForUser(userId: String): List<MoneyTransactionEntity>

    @Query("SELECT * FROM money_goal_contributions WHERE user_id = :userId AND dirty = 1 ORDER BY created_at ASC")
    suspend fun getDirtyGoalContributions(userId: String): List<MoneyGoalContributionEntity>

    @Query("SELECT * FROM money_goal_contributions WHERE user_id = :userId")
    suspend fun getAllGoalContributionsForUser(userId: String): List<MoneyGoalContributionEntity>

    @Query("SELECT * FROM money_goal_contributions WHERE id = :id LIMIT 1")
    suspend fun getGoalContributionById(id: String): MoneyGoalContributionEntity?

    @Query("SELECT * FROM money_checkins WHERE user_id = :userId AND dirty = 1 ORDER BY created_at ASC")
    suspend fun getDirtyCheckins(userId: String): List<MoneyCheckinEntity>

    @Query("SELECT * FROM money_checkins WHERE id = :id LIMIT 1")
    suspend fun getCheckinById(id: String): MoneyCheckinEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertTransactions(transactions: List<MoneyTransactionEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertGoals(goals: List<MoneyGoalEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertGoalContributions(contributions: List<MoneyGoalContributionEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCheckins(checkins: List<MoneyCheckinEntity>)

    @Query("DELETE FROM money_accounts WHERE user_id = :userId AND id IN (:ids) AND dirty = 0 AND synced_at IS NULL")
    suspend fun deleteUnsyncedStarterAccounts(userId: String, ids: List<String>)

    @Query("DELETE FROM money_categories WHERE user_id = :userId AND id IN (:ids) AND dirty = 0 AND synced_at IS NULL")
    suspend fun deleteUnsyncedStarterCategories(userId: String, ids: List<String>)

    @Query(
        """
        SELECT
            (SELECT COUNT(*) FROM money_profiles WHERE user_id = :userId AND dirty = 1) +
            (SELECT COUNT(*) FROM money_accounts WHERE user_id = :userId AND dirty = 1) +
            (SELECT COUNT(*) FROM money_categories WHERE user_id = :userId AND dirty = 1) +
            (SELECT COUNT(*) FROM money_transactions WHERE user_id = :userId AND dirty = 1) +
            (SELECT COUNT(*) FROM money_goals WHERE user_id = :userId AND dirty = 1) +
            (SELECT COUNT(*) FROM money_goal_contributions WHERE user_id = :userId AND dirty = 1) +
            (SELECT COUNT(*) FROM money_subscriptions WHERE user_id = :userId AND dirty = 1) +
            (SELECT COUNT(*) FROM money_checkins WHERE user_id = :userId AND dirty = 1)
        """
    )
    fun observePendingDirtyCount(userId: String): Flow<Int>

    @Query(
        """
        SELECT
            (SELECT COUNT(*) FROM money_profiles WHERE user_id = :userId AND dirty = 1) +
            (SELECT COUNT(*) FROM money_accounts WHERE user_id = :userId AND dirty = 1) +
            (SELECT COUNT(*) FROM money_categories WHERE user_id = :userId AND dirty = 1) +
            (SELECT COUNT(*) FROM money_transactions WHERE user_id = :userId AND dirty = 1) +
            (SELECT COUNT(*) FROM money_goals WHERE user_id = :userId AND dirty = 1) +
            (SELECT COUNT(*) FROM money_goal_contributions WHERE user_id = :userId AND dirty = 1) +
            (SELECT COUNT(*) FROM money_subscriptions WHERE user_id = :userId AND dirty = 1) +
            (SELECT COUNT(*) FROM money_checkins WHERE user_id = :userId AND dirty = 1)
        """
    )
    suspend fun countPendingDirty(userId: String): Int

    @Transaction
    suspend fun reconcileActiveInsights(userId: String, remoteNewInsights: List<MoneyInsightEntity>) {
        if (remoteNewInsights.isEmpty()) {
            deleteAllNewInsightsForUser(userId)
        } else {
            upsertInsights(remoteNewInsights)
            deleteStaleNewInsightsNotIn(userId, remoteNewInsights.map { it.id })
        }
    }

    @Transaction
    suspend fun reconcilePendingAgentActions(userId: String, remotePendingActions: List<MoneyAgentActionEntity>) {
        if (remotePendingActions.isEmpty()) {
            deleteAllPendingActionsForUser(userId)
        } else {
            upsertAgentActions(remotePendingActions)
            deleteStalePendingActionsNotIn(userId, remotePendingActions.map { it.id })
        }
    }

    @Transaction
    suspend fun runInTransaction(block: suspend () -> Unit) {
        block()
    }

    // -------- Starter seeding --------
    @Transaction
    suspend fun seedStarterDefaultsIfNeeded(
        profile: MoneyProfileEntity,
        defaultAccount: MoneyAccountEntity,
        defaultCategories: List<MoneyCategoryEntity>
    ) {
        if (getProfile(profile.userId) == null) {
            upsertProfile(profile)
        }
        if (getAccountById(defaultAccount.id) == null && getAllAccountsForUser(profile.userId).isEmpty()) {
            upsertAccount(defaultAccount)
        }
        if (getAllCategoriesForUser(profile.userId).isEmpty()) {
            upsertCategories(defaultCategories)
        }
    }
}
