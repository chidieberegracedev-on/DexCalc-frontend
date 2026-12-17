package com.example.money.sync

import com.example.money.data.db.MoneyAccountEntity
import com.example.money.data.db.MoneyCategoryEntity
import com.example.money.data.db.MoneyCheckinEntity
import com.example.money.data.db.MoneyDao
import com.example.money.data.db.MoneyGoalContributionEntity
import com.example.money.data.db.MoneyGoalEntity
import com.example.money.data.db.MoneyProfileEntity
import com.example.money.data.db.MoneySubscriptionEntity
import com.example.money.data.db.MoneyTransactionEntity
import com.example.money.data.remote.MoneyRemoteResult
import com.example.money.data.remote.MoneySoftDeletePatchDto
import com.example.money.data.remote.MoneySupabaseRemoteDataSource
import com.example.money.data.remote.MoneySupabaseRemoteDataSource.Companion.PREFER_RETURN_REPRESENTATION
import com.example.money.data.remote.MoneySupabaseRemoteDataSource.Companion.PREFER_UPSERT_REPRESENTATION
import com.example.money.data.remote.toDto
import com.example.money.data.remote.toEntity
import com.example.money.data.repository.MoneyRepository
import com.example.money.domain.MoneyDate
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.ConcurrentHashMap

sealed class MoneySyncStatus {
    object Idle : MoneySyncStatus()
    object LocalOnly : MoneySyncStatus()
    data class Syncing(val pendingCount: Int) : MoneySyncStatus()
    data class Synced(val lastSyncedAtIso: String?, val pendingCount: Int = 0) : MoneySyncStatus()
    data class Offline(val pendingCount: Int) : MoneySyncStatus()
    data class AuthRequired(val reason: String, val pendingCount: Int) : MoneySyncStatus()
    data class Error(val message: String, val pendingCount: Int, val isRetryable: Boolean = true) : MoneySyncStatus()
}

sealed class MoneySyncOutcome {
    data class Success(
        val pushedCount: Int,
        val pulledCount: Int,
        val pendingCount: Int,
        val syncedAtIso: String
    ) : MoneySyncOutcome()

    data class SkippedUnauthenticated(
        val reason: String,
        val isGuest: Boolean,
        val pendingCount: Int
    ) : MoneySyncOutcome()

    data class AuthExpired(
        val reason: String,
        val pendingCount: Int
    ) : MoneySyncOutcome()

    data class Offline(
        val message: String,
        val pendingCount: Int
    ) : MoneySyncOutcome()

    data class Error(
        val message: String,
        val pendingCount: Int,
        val isRetryable: Boolean
    ) : MoneySyncOutcome()
}

/**
 * Offline-first bidirectional synchronization engine between Room (`MoneyDao`) and Supabase
 * PostgREST (`MoneySupabaseRemoteDataSource`).
 *
 * Guarantees:
 * - Guest (`local_user` / `GuestSession`) data never uploads or merges into an authenticated user.
 * - All writes serialize only official Supabase schema columns (`dirty`/`syncedAt` never sent).
 * - FK-safe parent-before-child ordering for both push and pull:
 *   `money_profiles` -> `money_accounts` & `money_categories` -> `money_goals` & `money_subscriptions`
 *   -> `money_transactions` & `money_goal_contributions` & `money_checkins`.
 * - Last-update-wins conflict resolution using chronologically parsed UTC epoch milliseconds.
 * - In-flight local edits during push are preserved (`dirty` stays `true` if `updatedAt` moved).
 * - Server-managed tables (`money_score_snapshots`, `money_insights`, `money_agent_actions`)
 *   are strictly read-only (`GET` only).
 */
class MoneySyncEngine(
    private val dao: MoneyDao,
    private val remote: MoneySupabaseRemoteDataSource,
    private val metadataStore: MoneySyncMetadataStore,
    private val nowProvider: () -> String = { MoneyDate.nowUtcIso() }
) {

    suspend fun syncUser(userId: String): MoneySyncOutcome {
        if (userId.isBlank() || userId == MoneyRepository.LOCAL_USER_ID || userId.startsWith("guest:")) {
            val pending = dao.countPendingDirty(userId)
            return MoneySyncOutcome.SkippedUnauthenticated(
                reason = "Guest mode stays on this device",
                isGuest = true,
                pendingCount = pending
            )
        }

        val userMutex = userMutexes.getOrPut(userId) { Mutex() }
        return userMutex.withLock {
            runSynchronizationLocked(userId)
        }
    }

    private suspend fun runSynchronizationLocked(userId: String): MoneySyncOutcome {
        var pushed = 0
        var pulled = 0
        val syncNow = nowProvider()

        // ---------------------------------------------------------------------
        // Phase A: Push dirty local rows in strict FK parent-before-child order
        // ---------------------------------------------------------------------
        val pushProfileRes = pushDirtyProfiles(userId, syncNow)
        if (pushProfileRes !is StepResult.Ok) return pushProfileRes.toOutcome(dao.countPendingDirty(userId))
        pushed += pushProfileRes.count

        // Identify any clean unsynced parents (e.g. starter Cash or Food) referenced by dirty children
        val dirtyTransactions = dao.getDirtyTransactions(userId)
        val dirtySubscriptions = dao.getDirtySubscriptions(userId)
        val dirtyContributions = dao.getDirtyGoalContributions(userId)

        val referencedAccountIds = buildSet {
            dirtyTransactions.forEach { add(it.accountId) }
            dirtySubscriptions.mapNotNullTo(this) { it.accountId }
            dirtyContributions.mapNotNullTo(this) { it.accountId }
        }
        val referencedCategoryIds = buildSet {
            dirtyTransactions.forEach { add(it.categoryId) }
            dirtySubscriptions.mapNotNullTo(this) { it.categoryId }
        }
        val referencedGoalIds = dirtyContributions.map { it.goalId }.toSet()
        val referencedSubIds = dirtyTransactions.mapNotNull { it.subscriptionId }.toSet()

        // If this device has never pulled accounts/categories yet (cursor == null) and the user
        // has local edits/onboarding activity, check if the cloud account is brand-new (empty)
        // vs already initialized on another device.
        val hasLocalActivity = dao.getDirtyProfiles(userId).isNotEmpty() ||
            dao.getDirtyAccounts(userId).isNotEmpty() ||
            dao.getDirtyCategories(userId).isNotEmpty() ||
            dao.getDirtyGoals(userId).isNotEmpty() ||
            dao.getDirtySubscriptions(userId).isNotEmpty() ||
            dirtyTransactions.isNotEmpty() ||
            dirtyContributions.isNotEmpty() ||
            dao.getDirtyCheckins(userId).isNotEmpty()

        val shouldBootstrapStarterAccounts = hasLocalActivity &&
            metadataStore.getTableCursor(userId, TABLE_ACCOUNTS) == null &&
            when (val probe = isRemoteAccountsEmpty(userId)) {
                is RemoteProbe.Ok -> probe.isEmpty
                is RemoteProbe.Fail -> return probe.step.toOutcome(dao.countPendingDirty(userId))
            }

        val shouldBootstrapStarterCategories = hasLocalActivity &&
            metadataStore.getTableCursor(userId, TABLE_CATEGORIES) == null &&
            when (val probe = isRemoteCategoriesEmpty(userId)) {
                is RemoteProbe.Ok -> probe.isEmpty
                is RemoteProbe.Fail -> return probe.step.toOutcome(dao.countPendingDirty(userId))
            }

        val pushAccountsRes = pushDirtyAccounts(
            userId = userId,
            referencedParentIds = referencedAccountIds,
            includeAllUnsyncedStarter = shouldBootstrapStarterAccounts,
            syncNow = syncNow
        )
        if (pushAccountsRes !is StepResult.Ok) return pushAccountsRes.toOutcome(dao.countPendingDirty(userId))
        pushed += pushAccountsRes.count

        val pushCategoriesRes = pushDirtyCategories(
            userId = userId,
            referencedCategoryIds = referencedCategoryIds,
            includeAllUnsyncedStarter = shouldBootstrapStarterCategories,
            syncNow = syncNow
        )
        if (pushCategoriesRes !is StepResult.Ok) return pushCategoriesRes.toOutcome(dao.countPendingDirty(userId))
        pushed += pushCategoriesRes.count

        val pushGoalsRes = pushDirtyGoals(userId, referencedGoalIds, syncNow)
        if (pushGoalsRes !is StepResult.Ok) return pushGoalsRes.toOutcome(dao.countPendingDirty(userId))
        pushed += pushGoalsRes.count

        val pushSubsRes = pushDirtySubscriptions(userId, referencedSubIds, syncNow)
        if (pushSubsRes !is StepResult.Ok) return pushSubsRes.toOutcome(dao.countPendingDirty(userId))
        pushed += pushSubsRes.count

        val pushTxRes = pushDirtyTransactions(userId, syncNow)
        if (pushTxRes !is StepResult.Ok) return pushTxRes.toOutcome(dao.countPendingDirty(userId))
        pushed += pushTxRes.count

        val pushContribRes = pushDirtyGoalContributions(userId, syncNow)
        if (pushContribRes !is StepResult.Ok) return pushContribRes.toOutcome(dao.countPendingDirty(userId))
        pushed += pushContribRes.count

        val pushCheckinRes = pushDirtyCheckins(userId, syncNow)
        if (pushCheckinRes !is StepResult.Ok) return pushCheckinRes.toOutcome(dao.countPendingDirty(userId))
        pushed += pushCheckinRes.count

        // ---------------------------------------------------------------------
        // Phase B: Pull remote changes with per-table updated_at cursors
        // ---------------------------------------------------------------------
        val pullProfileRes = pullProfiles(userId, syncNow)
        if (pullProfileRes !is StepResult.Ok) return pullProfileRes.toOutcome(dao.countPendingDirty(userId))
        pulled += pullProfileRes.count

        val pullAccountRes = pullAccounts(userId, syncNow)
        if (pullAccountRes !is StepResult.Ok) return pullAccountRes.toOutcome(dao.countPendingDirty(userId))
        pulled += pullAccountRes.count

        val pullCategoryRes = pullCategories(userId, syncNow)
        if (pullCategoryRes !is StepResult.Ok) return pullCategoryRes.toOutcome(dao.countPendingDirty(userId))
        pulled += pullCategoryRes.count

        val pullGoalRes = pullGoals(userId, syncNow)
        if (pullGoalRes !is StepResult.Ok) return pullGoalRes.toOutcome(dao.countPendingDirty(userId))
        pulled += pullGoalRes.count

        val pullSubRes = pullSubscriptions(userId, syncNow)
        if (pullSubRes !is StepResult.Ok) return pullSubRes.toOutcome(dao.countPendingDirty(userId))
        pulled += pullSubRes.count

        val pullTxRes = pullTransactions(userId, syncNow)
        if (pullTxRes !is StepResult.Ok) return pullTxRes.toOutcome(dao.countPendingDirty(userId))
        pulled += pullTxRes.count

        val pullContribRes = pullGoalContributions(userId, syncNow)
        if (pullContribRes !is StepResult.Ok) return pullContribRes.toOutcome(dao.countPendingDirty(userId))
        pulled += pullContribRes.count

        val pullCheckinRes = pullCheckins(userId, syncNow)
        if (pullCheckinRes !is StepResult.Ok) return pullCheckinRes.toOutcome(dao.countPendingDirty(userId))
        pulled += pullCheckinRes.count

        // ---------------------------------------------------------------------
        // Phase C: Read-only pull of server-managed tables
        // ---------------------------------------------------------------------
        val pullScoresRes = pullLatestScoreSnapshot(userId)
        if (pullScoresRes !is StepResult.Ok) return pullScoresRes.toOutcome(dao.countPendingDirty(userId))
        pulled += pullScoresRes.count

        val pullInsightsRes = pullNewInsights(userId)
        if (pullInsightsRes !is StepResult.Ok) return pullInsightsRes.toOutcome(dao.countPendingDirty(userId))
        pulled += pullInsightsRes.count

        val pullActionsRes = pullPendingActions(userId)
        if (pullActionsRes !is StepResult.Ok) return pullActionsRes.toOutcome(dao.countPendingDirty(userId))
        pulled += pullActionsRes.count

        val remainingPending = dao.countPendingDirty(userId)
        val completedIso = nowProvider()
        metadataStore.setLastSyncedAt(userId, completedIso)
        return MoneySyncOutcome.Success(
            pushedCount = pushed,
            pulledCount = pulled,
            pendingCount = remainingPending,
            syncedAtIso = completedIso
        )
    }

    // =========================================================================
    // Push Helpers
    // =========================================================================

    private suspend fun pushDirtyProfiles(userId: String, syncNow: String): StepResult {
        val dirty = dao.getDirtyProfiles(userId)
        if (dirty.isEmpty()) return StepResult.Ok(0)
        val dtos = dirty.map { it.toDto() }
        return when (val res = remote.executeAuthenticated(
            expectedUserId = userId,
            preferHeader = PREFER_UPSERT_REPRESENTATION,
            isWrite = true
        ) { api, headers, _ ->
            api.upsertProfiles(headers = headers, body = dtos)
        }) {
            is MoneyRemoteResult.Success -> {
                val serverById = res.data.associateBy { it.user_id }
                dao.runInTransaction {
                    dirty.forEach { pushed ->
                        val latest = dao.getProfile(pushed.userId)
                        if (latest == null || latest.updatedAt == pushed.updatedAt) {
                            val server = serverById[pushed.userId]
                            val merged = server?.toEntity(syncedAt = syncNow, dirty = false)
                                ?: pushed.copy(dirty = false, syncedAt = syncNow)
                            dao.upsertProfile(merged)
                        }
                    }
                }
                StepResult.Ok(dirty.size)
            }
            else -> res.toFailureStep()
        }
    }

    private suspend fun pushDirtyAccounts(
        userId: String,
        referencedParentIds: Set<String>,
        includeAllUnsyncedStarter: Boolean,
        syncNow: String
    ): StepResult {
        val all = dao.getAllAccountsForUser(userId)
        val toPush = all.filter {
            it.dirty || (it.syncedAt == null && (includeAllUnsyncedStarter || referencedParentIds.contains(it.id)))
        }
        if (toPush.isEmpty()) return StepResult.Ok(0)
        val toUpsert = toPush.filter { it.deletedAt == null || it.syncedAt == null }
        val toPatchDelete = toPush.filter { it.deletedAt != null && it.syncedAt != null }

        if (toUpsert.isNotEmpty()) {
            for (batch in toUpsert.chunked(BATCH_SIZE)) {
                val dtos = batch.map { it.toDto() }
                val res = remote.executeAuthenticated(
                    expectedUserId = userId,
                    preferHeader = PREFER_UPSERT_REPRESENTATION,
                    isWrite = true
                ) { api, headers, _ ->
                    api.upsertAccounts(headers = headers, body = dtos)
                }
                if (res !is MoneyRemoteResult.Success) return res.toFailureStep()
                val serverById = res.data.associateBy { it.id }
                dao.runInTransaction {
                    batch.forEach { pushed ->
                        val latest = dao.getAccountById(pushed.id)
                        if (latest == null || latest.updatedAt == pushed.updatedAt) {
                            val server = serverById[pushed.id]
                            dao.upsertAccount(
                                server?.toEntity(syncedAt = syncNow, dirty = false)
                                    ?: pushed.copy(dirty = false, syncedAt = syncNow)
                            )
                        }
                    }
                }
            }
        }

        for (deleted in toPatchDelete) {
            val res = remote.executeAuthenticated(
                expectedUserId = userId,
                preferHeader = PREFER_RETURN_REPRESENTATION,
                isWrite = true
            ) { api, headers, userFilter ->
                api.patchAccountSoftDelete(
                    headers = headers,
                    idFilter = "eq.${deleted.id}",
                    userIdFilter = userFilter,
                    body = MoneySoftDeletePatchDto(
                        deleted_at = deleted.deletedAt ?: syncNow,
                        updated_at = deleted.updatedAt
                    )
                )
            }
            if (res !is MoneyRemoteResult.Success) return res.toFailureStep()
            val server = res.data.firstOrNull()
            if (server == null) {
                val fallback = remote.executeAuthenticated(
                    expectedUserId = userId,
                    preferHeader = PREFER_UPSERT_REPRESENTATION,
                    isWrite = true
                ) { api, headers, _ ->
                    api.upsertAccounts(headers = headers, body = listOf(deleted.toDto()))
                }
                if (fallback !is MoneyRemoteResult.Success) return fallback.toFailureStep()
                reconcileAccountPushAck(deleted, fallback.data.firstOrNull(), syncNow)
            } else {
                reconcileAccountPushAck(deleted, server, syncNow)
            }
        }
        return StepResult.Ok(toPush.size)
    }

    private suspend fun reconcileAccountPushAck(
        pushed: MoneyAccountEntity,
        server: com.example.money.data.remote.MoneyAccountDto?,
        syncNow: String
    ) {
        dao.runInTransaction {
            val latest = dao.getAccountById(pushed.id)
            if (latest == null || latest.updatedAt == pushed.updatedAt) {
                dao.upsertAccount(
                    server?.toEntity(syncedAt = syncNow, dirty = false)
                        ?: pushed.copy(dirty = false, syncedAt = syncNow)
                )
            }
        }
    }

    private suspend fun pushDirtyCategories(
        userId: String,
        referencedCategoryIds: Set<String>,
        includeAllUnsyncedStarter: Boolean,
        syncNow: String
    ): StepResult {
        val all = dao.getAllCategoriesForUser(userId)
        val toPush = all.filter {
            it.dirty || (it.syncedAt == null && (includeAllUnsyncedStarter || referencedCategoryIds.contains(it.id)))
        }
        if (toPush.isEmpty()) return StepResult.Ok(0)
        val toUpsert = toPush.filter { it.deletedAt == null || it.syncedAt == null }
        val toPatchDelete = toPush.filter { it.deletedAt != null && it.syncedAt != null }

        if (toUpsert.isNotEmpty()) {
            for (batch in toUpsert.chunked(BATCH_SIZE)) {
                val dtos = batch.map { it.toDto() }
                val res = remote.executeAuthenticated(
                    expectedUserId = userId,
                    preferHeader = PREFER_UPSERT_REPRESENTATION,
                    isWrite = true
                ) { api, headers, _ ->
                    api.upsertCategories(headers = headers, body = dtos)
                }
                if (res !is MoneyRemoteResult.Success) return res.toFailureStep()
                val serverById = res.data.associateBy { it.id }
                dao.runInTransaction {
                    batch.forEach { pushed ->
                        val latest = dao.getCategoryById(pushed.id)
                        if (latest == null || latest.updatedAt == pushed.updatedAt) {
                            val server = serverById[pushed.id]
                            dao.upsertCategory(
                                server?.toEntity(syncedAt = syncNow, dirty = false)
                                    ?: pushed.copy(dirty = false, syncedAt = syncNow)
                            )
                        }
                    }
                }
            }
        }

        for (deleted in toPatchDelete) {
            val res = remote.executeAuthenticated(
                expectedUserId = userId,
                preferHeader = PREFER_RETURN_REPRESENTATION,
                isWrite = true
            ) { api, headers, userFilter ->
                api.patchCategorySoftDelete(
                    headers = headers,
                    idFilter = "eq.${deleted.id}",
                    userIdFilter = userFilter,
                    body = MoneySoftDeletePatchDto(
                        deleted_at = deleted.deletedAt ?: syncNow,
                        updated_at = deleted.updatedAt
                    )
                )
            }
            if (res !is MoneyRemoteResult.Success) return res.toFailureStep()
            val server = res.data.firstOrNull()
            if (server == null) {
                val fallback = remote.executeAuthenticated(
                    expectedUserId = userId,
                    preferHeader = PREFER_UPSERT_REPRESENTATION,
                    isWrite = true
                ) { api, headers, _ ->
                    api.upsertCategories(headers = headers, body = listOf(deleted.toDto()))
                }
                if (fallback !is MoneyRemoteResult.Success) return fallback.toFailureStep()
                reconcileCategoryPushAck(deleted, fallback.data.firstOrNull(), syncNow)
            } else {
                reconcileCategoryPushAck(deleted, server, syncNow)
            }
        }
        return StepResult.Ok(toPush.size)
    }

    private suspend fun reconcileCategoryPushAck(
        pushed: MoneyCategoryEntity,
        server: com.example.money.data.remote.MoneyCategoryDto?,
        syncNow: String
    ) {
        dao.runInTransaction {
            val latest = dao.getCategoryById(pushed.id)
            if (latest == null || latest.updatedAt == pushed.updatedAt) {
                dao.upsertCategory(
                    server?.toEntity(syncedAt = syncNow, dirty = false)
                        ?: pushed.copy(dirty = false, syncedAt = syncNow)
                )
            }
        }
    }

    private suspend fun pushDirtyGoals(
        userId: String,
        referencedGoalIds: Set<String>,
        syncNow: String
    ): StepResult {
        val all = dao.getAllGoalsForUser(userId)
        val toPush = all.filter {
            it.dirty || (it.syncedAt == null && referencedGoalIds.contains(it.id))
        }
        if (toPush.isEmpty()) return StepResult.Ok(0)
        val toUpsert = toPush.filter { it.deletedAt == null || it.syncedAt == null }
        val toPatchDelete = toPush.filter { it.deletedAt != null && it.syncedAt != null }

        if (toUpsert.isNotEmpty()) {
            for (batch in toUpsert.chunked(BATCH_SIZE)) {
                val res = remote.executeAuthenticated(
                    expectedUserId = userId,
                    preferHeader = PREFER_UPSERT_REPRESENTATION,
                    isWrite = true
                ) { api, headers, _ ->
                    api.upsertGoals(headers = headers, body = batch.map { it.toDto() })
                }
                if (res !is MoneyRemoteResult.Success) return res.toFailureStep()
                val serverById = res.data.associateBy { it.id }
                dao.runInTransaction {
                    batch.forEach { pushed ->
                        val latest = dao.getGoalById(pushed.id)
                        if (latest == null || latest.updatedAt == pushed.updatedAt) {
                            dao.upsertGoal(
                                serverById[pushed.id]?.toEntity(syncedAt = syncNow, dirty = false)
                                    ?: pushed.copy(dirty = false, syncedAt = syncNow)
                            )
                        }
                    }
                }
            }
        }

        for (deleted in toPatchDelete) {
            val res = remote.executeAuthenticated(
                expectedUserId = userId,
                preferHeader = PREFER_RETURN_REPRESENTATION,
                isWrite = true
            ) { api, headers, userFilter ->
                api.patchGoalSoftDelete(
                    headers = headers,
                    idFilter = "eq.${deleted.id}",
                    userIdFilter = userFilter,
                    body = MoneySoftDeletePatchDto(
                        deleted_at = deleted.deletedAt ?: syncNow,
                        updated_at = deleted.updatedAt
                    )
                )
            }
            if (res !is MoneyRemoteResult.Success) return res.toFailureStep()
            val server = res.data.firstOrNull()
            if (server == null) {
                val fallback = remote.executeAuthenticated(
                    expectedUserId = userId,
                    preferHeader = PREFER_UPSERT_REPRESENTATION,
                    isWrite = true
                ) { api, headers, _ ->
                    api.upsertGoals(headers = headers, body = listOf(deleted.toDto()))
                }
                if (fallback !is MoneyRemoteResult.Success) return fallback.toFailureStep()
                reconcileGoalPushAck(deleted, fallback.data.firstOrNull(), syncNow)
            } else {
                reconcileGoalPushAck(deleted, server, syncNow)
            }
        }
        return StepResult.Ok(toPush.size)
    }

    private suspend fun reconcileGoalPushAck(
        pushed: MoneyGoalEntity,
        server: com.example.money.data.remote.MoneyGoalDto?,
        syncNow: String
    ) {
        dao.runInTransaction {
            val latest = dao.getGoalById(pushed.id)
            if (latest == null || latest.updatedAt == pushed.updatedAt) {
                dao.upsertGoal(
                    server?.toEntity(syncedAt = syncNow, dirty = false)
                        ?: pushed.copy(dirty = false, syncedAt = syncNow)
                )
            }
        }
    }

    private suspend fun pushDirtySubscriptions(
        userId: String,
        referencedSubIds: Set<String>,
        syncNow: String
    ): StepResult {
        val all = dao.getAllSubscriptionsForUser(userId)
        val toPush = all.filter {
            it.dirty || (it.syncedAt == null && referencedSubIds.contains(it.id))
        }
        if (toPush.isEmpty()) return StepResult.Ok(0)
        val toUpsert = toPush.filter { it.deletedAt == null || it.syncedAt == null }
        val toPatchDelete = toPush.filter { it.deletedAt != null && it.syncedAt != null }

        if (toUpsert.isNotEmpty()) {
            for (batch in toUpsert.chunked(BATCH_SIZE)) {
                val res = remote.executeAuthenticated(
                    expectedUserId = userId,
                    preferHeader = PREFER_UPSERT_REPRESENTATION,
                    isWrite = true
                ) { api, headers, _ ->
                    api.upsertSubscriptions(headers = headers, body = batch.map { it.toDto() })
                }
                if (res !is MoneyRemoteResult.Success) return res.toFailureStep()
                val serverById = res.data.associateBy { it.id }
                dao.runInTransaction {
                    batch.forEach { pushed ->
                        val latest = dao.getSubscriptionById(pushed.id)
                        if (latest == null || latest.updatedAt == pushed.updatedAt) {
                            dao.upsertSubscription(
                                serverById[pushed.id]?.toEntity(syncedAt = syncNow, dirty = false)
                                    ?: pushed.copy(dirty = false, syncedAt = syncNow)
                            )
                        }
                    }
                }
            }
        }

        for (deleted in toPatchDelete) {
            val res = remote.executeAuthenticated(
                expectedUserId = userId,
                preferHeader = PREFER_RETURN_REPRESENTATION,
                isWrite = true
            ) { api, headers, userFilter ->
                api.patchSubscriptionSoftDelete(
                    headers = headers,
                    idFilter = "eq.${deleted.id}",
                    userIdFilter = userFilter,
                    body = MoneySoftDeletePatchDto(
                        deleted_at = deleted.deletedAt ?: syncNow,
                        updated_at = deleted.updatedAt
                    )
                )
            }
            if (res !is MoneyRemoteResult.Success) return res.toFailureStep()
            val server = res.data.firstOrNull()
            if (server == null) {
                val fallback = remote.executeAuthenticated(
                    expectedUserId = userId,
                    preferHeader = PREFER_UPSERT_REPRESENTATION,
                    isWrite = true
                ) { api, headers, _ ->
                    api.upsertSubscriptions(headers = headers, body = listOf(deleted.toDto()))
                }
                if (fallback !is MoneyRemoteResult.Success) return fallback.toFailureStep()
                reconcileSubPushAck(deleted, fallback.data.firstOrNull(), syncNow)
            } else {
                reconcileSubPushAck(deleted, server, syncNow)
            }
        }
        return StepResult.Ok(toPush.size)
    }

    private suspend fun reconcileSubPushAck(
        pushed: MoneySubscriptionEntity,
        server: com.example.money.data.remote.MoneySubscriptionDto?,
        syncNow: String
    ) {
        dao.runInTransaction {
            val latest = dao.getSubscriptionById(pushed.id)
            if (latest == null || latest.updatedAt == pushed.updatedAt) {
                dao.upsertSubscription(
                    server?.toEntity(syncedAt = syncNow, dirty = false)
                        ?: pushed.copy(dirty = false, syncedAt = syncNow)
                )
            }
        }
    }

    private suspend fun pushDirtyTransactions(userId: String, syncNow: String): StepResult {
        val dirty = dao.getDirtyTransactions(userId)
        if (dirty.isEmpty()) return StepResult.Ok(0)
        val toUpsert = dirty.filter { it.deletedAt == null || it.syncedAt == null }
        val toPatchDelete = dirty.filter { it.deletedAt != null && it.syncedAt != null }

        if (toUpsert.isNotEmpty()) {
            for (batch in toUpsert.chunked(BATCH_SIZE)) {
                val res = remote.executeAuthenticated(
                    expectedUserId = userId,
                    preferHeader = PREFER_UPSERT_REPRESENTATION,
                    isWrite = true
                ) { api, headers, _ ->
                    api.upsertTransactions(headers = headers, body = batch.map { it.toDto() })
                }
                if (res !is MoneyRemoteResult.Success) return res.toFailureStep()
                val serverById = res.data.associateBy { it.id }
                dao.runInTransaction {
                    batch.forEach { pushed ->
                        val latest = dao.getTransactionById(pushed.id)
                        if (latest == null || latest.updatedAt == pushed.updatedAt) {
                            dao.upsertTransaction(
                                serverById[pushed.id]?.toEntity(syncedAt = syncNow, dirty = false)
                                    ?: pushed.copy(dirty = false, syncedAt = syncNow)
                            )
                        }
                    }
                }
            }
        }

        for (deleted in toPatchDelete) {
            val res = remote.executeAuthenticated(
                expectedUserId = userId,
                preferHeader = PREFER_RETURN_REPRESENTATION,
                isWrite = true
            ) { api, headers, userFilter ->
                api.patchTransactionSoftDelete(
                    headers = headers,
                    idFilter = "eq.${deleted.id}",
                    userIdFilter = userFilter,
                    body = MoneySoftDeletePatchDto(
                        deleted_at = deleted.deletedAt ?: syncNow,
                        updated_at = deleted.updatedAt
                    )
                )
            }
            if (res !is MoneyRemoteResult.Success) return res.toFailureStep()
            val server = res.data.firstOrNull()
            if (server == null) {
                val fallback = remote.executeAuthenticated(
                    expectedUserId = userId,
                    preferHeader = PREFER_UPSERT_REPRESENTATION,
                    isWrite = true
                ) { api, headers, _ ->
                    api.upsertTransactions(headers = headers, body = listOf(deleted.toDto()))
                }
                if (fallback !is MoneyRemoteResult.Success) return fallback.toFailureStep()
                reconcileTransactionPushAck(deleted, fallback.data.firstOrNull(), syncNow)
            } else {
                reconcileTransactionPushAck(deleted, server, syncNow)
            }
        }
        return StepResult.Ok(dirty.size)
    }

    private suspend fun reconcileTransactionPushAck(
        pushed: MoneyTransactionEntity,
        server: com.example.money.data.remote.MoneyTransactionDto?,
        syncNow: String
    ) {
        dao.runInTransaction {
            val latest = dao.getTransactionById(pushed.id)
            if (latest == null || latest.updatedAt == pushed.updatedAt) {
                dao.upsertTransaction(
                    server?.toEntity(syncedAt = syncNow, dirty = false)
                        ?: pushed.copy(dirty = false, syncedAt = syncNow)
                )
            }
        }
    }

    private suspend fun pushDirtyGoalContributions(userId: String, syncNow: String): StepResult {
        val dirty = dao.getDirtyGoalContributions(userId)
        if (dirty.isEmpty()) return StepResult.Ok(0)
        val toUpsert = dirty.filter { it.deletedAt == null || it.syncedAt == null }
        val toPatchDelete = dirty.filter { it.deletedAt != null && it.syncedAt != null }

        if (toUpsert.isNotEmpty()) {
            for (batch in toUpsert.chunked(BATCH_SIZE)) {
                val res = remote.executeAuthenticated(
                    expectedUserId = userId,
                    preferHeader = PREFER_UPSERT_REPRESENTATION,
                    isWrite = true
                ) { api, headers, _ ->
                    api.upsertGoalContributions(headers = headers, body = batch.map { it.toDto() })
                }
                if (res !is MoneyRemoteResult.Success) return res.toFailureStep()
                val serverById = res.data.associateBy { it.id }
                dao.runInTransaction {
                    batch.forEach { pushed ->
                        val latest = dao.getGoalContributionById(pushed.id)
                        if (latest == null || latest.updatedAt == pushed.updatedAt) {
                            dao.upsertGoalContribution(
                                serverById[pushed.id]?.toEntity(syncedAt = syncNow, dirty = false)
                                    ?: pushed.copy(dirty = false, syncedAt = syncNow)
                            )
                        }
                    }
                }
            }
        }

        for (deleted in toPatchDelete) {
            val res = remote.executeAuthenticated(
                expectedUserId = userId,
                preferHeader = PREFER_RETURN_REPRESENTATION,
                isWrite = true
            ) { api, headers, userFilter ->
                api.patchGoalContributionSoftDelete(
                    headers = headers,
                    idFilter = "eq.${deleted.id}",
                    userIdFilter = userFilter,
                    body = MoneySoftDeletePatchDto(
                        deleted_at = deleted.deletedAt ?: syncNow,
                        updated_at = deleted.updatedAt
                    )
                )
            }
            if (res !is MoneyRemoteResult.Success) return res.toFailureStep()
            val server = res.data.firstOrNull()
            if (server == null) {
                val fallback = remote.executeAuthenticated(
                    expectedUserId = userId,
                    preferHeader = PREFER_UPSERT_REPRESENTATION,
                    isWrite = true
                ) { api, headers, _ ->
                    api.upsertGoalContributions(headers = headers, body = listOf(deleted.toDto()))
                }
                if (fallback !is MoneyRemoteResult.Success) return fallback.toFailureStep()
                reconcileContributionPushAck(deleted, fallback.data.firstOrNull(), syncNow)
            } else {
                reconcileContributionPushAck(deleted, server, syncNow)
            }
        }
        return StepResult.Ok(dirty.size)
    }

    private suspend fun reconcileContributionPushAck(
        pushed: MoneyGoalContributionEntity,
        server: com.example.money.data.remote.MoneyGoalContributionDto?,
        syncNow: String
    ) {
        dao.runInTransaction {
            val latest = dao.getGoalContributionById(pushed.id)
            if (latest == null || latest.updatedAt == pushed.updatedAt) {
                dao.upsertGoalContribution(
                    server?.toEntity(syncedAt = syncNow, dirty = false)
                        ?: pushed.copy(dirty = false, syncedAt = syncNow)
                )
            }
        }
    }

    private suspend fun pushDirtyCheckins(userId: String, syncNow: String): StepResult {
        val dirty = dao.getDirtyCheckins(userId)
        if (dirty.isEmpty()) return StepResult.Ok(0)
        val toUpsert = dirty.filter { it.deletedAt == null || it.syncedAt == null }
        val toPatchDelete = dirty.filter { it.deletedAt != null && it.syncedAt != null }

        if (toUpsert.isNotEmpty()) {
            for (batch in toUpsert.chunked(BATCH_SIZE)) {
                val res = remote.executeAuthenticated(
                    expectedUserId = userId,
                    preferHeader = PREFER_UPSERT_REPRESENTATION,
                    isWrite = true
                ) { api, headers, _ ->
                    api.upsertCheckins(headers = headers, body = batch.map { it.toDto() })
                }
                if (res !is MoneyRemoteResult.Success) return res.toFailureStep()
                val serverById = res.data.associateBy { it.id }
                dao.runInTransaction {
                    batch.forEach { pushed ->
                        val latest = dao.getCheckinById(pushed.id)
                        if (latest == null || latest.updatedAt == pushed.updatedAt) {
                            dao.upsertCheckin(
                                serverById[pushed.id]?.toEntity(syncedAt = syncNow, dirty = false)
                                    ?: pushed.copy(dirty = false, syncedAt = syncNow)
                            )
                        }
                    }
                }
            }
        }

        for (deleted in toPatchDelete) {
            val res = remote.executeAuthenticated(
                expectedUserId = userId,
                preferHeader = PREFER_RETURN_REPRESENTATION,
                isWrite = true
            ) { api, headers, userFilter ->
                api.patchCheckinSoftDelete(
                    headers = headers,
                    idFilter = "eq.${deleted.id}",
                    userIdFilter = userFilter,
                    body = MoneySoftDeletePatchDto(
                        deleted_at = deleted.deletedAt ?: syncNow,
                        updated_at = deleted.updatedAt
                    )
                )
            }
            if (res !is MoneyRemoteResult.Success) return res.toFailureStep()
            val server = res.data.firstOrNull()
            if (server == null) {
                val fallback = remote.executeAuthenticated(
                    expectedUserId = userId,
                    preferHeader = PREFER_UPSERT_REPRESENTATION,
                    isWrite = true
                ) { api, headers, _ ->
                    api.upsertCheckins(headers = headers, body = listOf(deleted.toDto()))
                }
                if (fallback !is MoneyRemoteResult.Success) return fallback.toFailureStep()
                reconcileCheckinPushAck(deleted, fallback.data.firstOrNull(), syncNow)
            } else {
                reconcileCheckinPushAck(deleted, server, syncNow)
            }
        }
        return StepResult.Ok(dirty.size)
    }

    private suspend fun reconcileCheckinPushAck(
        pushed: MoneyCheckinEntity,
        server: com.example.money.data.remote.MoneyCheckinDto?,
        syncNow: String
    ) {
        dao.runInTransaction {
            val latest = dao.getCheckinById(pushed.id)
            if (latest == null || latest.updatedAt == pushed.updatedAt) {
                dao.upsertCheckin(
                    server?.toEntity(syncedAt = syncNow, dirty = false)
                        ?: pushed.copy(dirty = false, syncedAt = syncNow)
                )
            }
        }
    }

    // =========================================================================
    // Pull Helpers (Cursor-based incremental pulls + LWW reconciliation)
    // =========================================================================

    private suspend fun pullProfiles(userId: String, syncNow: String): StepResult {
        val cursor = metadataStore.getTableCursor(userId, TABLE_PROFILES)
        val res = remote.executeAuthenticated(expectedUserId = userId) { api, headers, userFilter ->
            api.getProfile(
                headers = headers,
                userIdFilter = userFilter,
                updatedAtFilter = cursor?.let { "gt.$it" }
            )
        }
        if (res !is MoneyRemoteResult.Success) return res.toFailureStep()
        val rows = res.data.filter { it.user_id == userId }
        if (rows.isEmpty()) return StepResult.Ok(0)

        dao.runInTransaction {
            for (dto in rows) {
                val local = dao.getProfile(userId)
                val accept = shouldAcceptRemote(
                    localDirty = local?.dirty == true,
                    localSyncedAt = local?.syncedAt,
                    localUpdatedAt = local?.updatedAt,
                    remoteUpdatedAt = dto.updated_at
                )
                if (accept) {
                    dao.upsertProfile(dto.toEntity(syncedAt = syncNow, dirty = false))
                }
            }
        }
        maxTimestamp(rows.map { it.updated_at })?.let {
            metadataStore.setTableCursor(userId, TABLE_PROFILES, it)
        }
        return StepResult.Ok(rows.size)
    }

    private suspend fun pullAccounts(userId: String, syncNow: String): StepResult {
        val cursor = metadataStore.getTableCursor(userId, TABLE_ACCOUNTS)
        var offset = 0
        var total = 0
        var maxCursor: String? = null
        val remoteIds = HashSet<String>()

        while (true) {
            val res = remote.executeAuthenticated(expectedUserId = userId) { api, headers, userFilter ->
                api.getAccounts(
                    headers = headers,
                    userIdFilter = userFilter,
                    updatedAtFilter = cursor?.let { "gt.$it" },
                    limit = PAGE_SIZE,
                    offset = offset
                )
            }
            if (res !is MoneyRemoteResult.Success) return res.toFailureStep()
            val page = res.data.filter { it.user_id == userId }
            if (page.isEmpty()) break

            remoteIds.addAll(page.map { it.id })
            dao.runInTransaction {
                val accepted = mutableListOf<MoneyAccountEntity>()
                for (dto in page) {
                    val local = dao.getAccountById(dto.id)
                    if (shouldAcceptRemote(local?.dirty == true, local?.syncedAt, local?.updatedAt, dto.updated_at)) {
                        accepted.add(dto.toEntity(syncedAt = syncNow, dirty = false))
                    }
                }
                if (accepted.isNotEmpty()) {
                    dao.upsertAccounts(accepted)
                }
            }
            total += page.size
            maxCursor = maxTimestamp(listOfNotNull(maxCursor) + page.map { it.updated_at })
            if (page.size < PAGE_SIZE) break
            offset += PAGE_SIZE
        }

        if (remoteIds.isNotEmpty()) {
            pruneUnreferencedStarterAccounts(userId, remoteIds)
        }
        if (maxCursor != null) {
            metadataStore.setTableCursor(userId, TABLE_ACCOUNTS, maxCursor)
        }
        return StepResult.Ok(total)
    }

    private suspend fun pullCategories(userId: String, syncNow: String): StepResult {
        val cursor = metadataStore.getTableCursor(userId, TABLE_CATEGORIES)
        var offset = 0
        var total = 0
        var maxCursor: String? = null
        val remoteIds = HashSet<String>()

        while (true) {
            val res = remote.executeAuthenticated(expectedUserId = userId) { api, headers, userFilter ->
                api.getCategories(
                    headers = headers,
                    userIdFilter = userFilter,
                    updatedAtFilter = cursor?.let { "gt.$it" },
                    limit = PAGE_SIZE,
                    offset = offset
                )
            }
            if (res !is MoneyRemoteResult.Success) return res.toFailureStep()
            val page = res.data.filter { it.user_id == userId }
            if (page.isEmpty()) break

            remoteIds.addAll(page.map { it.id })
            dao.runInTransaction {
                val accepted = mutableListOf<MoneyCategoryEntity>()
                for (dto in page) {
                    val local = dao.getCategoryById(dto.id)
                    if (shouldAcceptRemote(local?.dirty == true, local?.syncedAt, local?.updatedAt, dto.updated_at)) {
                        accepted.add(dto.toEntity(syncedAt = syncNow, dirty = false))
                    }
                }
                if (accepted.isNotEmpty()) {
                    dao.upsertCategories(accepted)
                }
            }
            total += page.size
            maxCursor = maxTimestamp(listOfNotNull(maxCursor) + page.map { it.updated_at })
            if (page.size < PAGE_SIZE) break
            offset += PAGE_SIZE
        }

        if (remoteIds.isNotEmpty()) {
            pruneUnreferencedStarterCategories(userId, remoteIds)
        }
        if (maxCursor != null) {
            metadataStore.setTableCursor(userId, TABLE_CATEGORIES, maxCursor)
        }
        return StepResult.Ok(total)
    }

    private suspend fun pullGoals(userId: String, syncNow: String): StepResult {
        val cursor = metadataStore.getTableCursor(userId, TABLE_GOALS)
        var offset = 0
        var total = 0
        var maxCursor: String? = null

        while (true) {
            val res = remote.executeAuthenticated(expectedUserId = userId) { api, headers, userFilter ->
                api.getGoals(
                    headers = headers,
                    userIdFilter = userFilter,
                    updatedAtFilter = cursor?.let { "gt.$it" },
                    limit = PAGE_SIZE,
                    offset = offset
                )
            }
            if (res !is MoneyRemoteResult.Success) return res.toFailureStep()
            val page = res.data.filter { it.user_id == userId }
            if (page.isEmpty()) break

            dao.runInTransaction {
                val accepted = mutableListOf<MoneyGoalEntity>()
                for (dto in page) {
                    val local = dao.getGoalById(dto.id)
                    if (shouldAcceptRemote(local?.dirty == true, local?.syncedAt, local?.updatedAt, dto.updated_at)) {
                        accepted.add(dto.toEntity(syncedAt = syncNow, dirty = false))
                    }
                }
                if (accepted.isNotEmpty()) {
                    dao.upsertGoals(accepted)
                }
            }
            total += page.size
            maxCursor = maxTimestamp(listOfNotNull(maxCursor) + page.map { it.updated_at })
            if (page.size < PAGE_SIZE) break
            offset += PAGE_SIZE
        }
        if (maxCursor != null) {
            metadataStore.setTableCursor(userId, TABLE_GOALS, maxCursor)
        }
        return StepResult.Ok(total)
    }

    private suspend fun pullSubscriptions(userId: String, syncNow: String): StepResult {
        val cursor = metadataStore.getTableCursor(userId, TABLE_SUBSCRIPTIONS)
        var offset = 0
        var total = 0
        var maxCursor: String? = null

        while (true) {
            val res = remote.executeAuthenticated(expectedUserId = userId) { api, headers, userFilter ->
                api.getSubscriptions(
                    headers = headers,
                    userIdFilter = userFilter,
                    updatedAtFilter = cursor?.let { "gt.$it" },
                    limit = PAGE_SIZE,
                    offset = offset
                )
            }
            if (res !is MoneyRemoteResult.Success) return res.toFailureStep()
            val page = res.data.filter { it.user_id == userId }
            if (page.isEmpty()) break

            dao.runInTransaction {
                val accepted = mutableListOf<MoneySubscriptionEntity>()
                for (dto in page) {
                    val local = dao.getSubscriptionById(dto.id)
                    if (shouldAcceptRemote(local?.dirty == true, local?.syncedAt, local?.updatedAt, dto.updated_at)) {
                        accepted.add(dto.toEntity(syncedAt = syncNow, dirty = false))
                    }
                }
                if (accepted.isNotEmpty()) {
                    dao.upsertSubscriptions(accepted)
                }
            }
            total += page.size
            maxCursor = maxTimestamp(listOfNotNull(maxCursor) + page.map { it.updated_at })
            if (page.size < PAGE_SIZE) break
            offset += PAGE_SIZE
        }
        if (maxCursor != null) {
            metadataStore.setTableCursor(userId, TABLE_SUBSCRIPTIONS, maxCursor)
        }
        return StepResult.Ok(total)
    }

    private suspend fun pullTransactions(userId: String, syncNow: String): StepResult {
        val cursor = metadataStore.getTableCursor(userId, TABLE_TRANSACTIONS)
        var offset = 0
        var total = 0
        var maxCursor: String? = null

        while (true) {
            val res = remote.executeAuthenticated(expectedUserId = userId) { api, headers, userFilter ->
                api.getTransactions(
                    headers = headers,
                    userIdFilter = userFilter,
                    updatedAtFilter = cursor?.let { "gt.$it" },
                    limit = PAGE_SIZE,
                    offset = offset
                )
            }
            if (res !is MoneyRemoteResult.Success) return res.toFailureStep()
            val page = res.data.filter { it.user_id == userId }
            if (page.isEmpty()) break

            dao.runInTransaction {
                val accepted = mutableListOf<MoneyTransactionEntity>()
                for (dto in page) {
                    val local = dao.getTransactionById(dto.id)
                    if (shouldAcceptRemote(local?.dirty == true, local?.syncedAt, local?.updatedAt, dto.updated_at)) {
                        accepted.add(dto.toEntity(syncedAt = syncNow, dirty = false))
                    }
                }
                if (accepted.isNotEmpty()) {
                    dao.upsertTransactions(accepted)
                }
            }
            total += page.size
            maxCursor = maxTimestamp(listOfNotNull(maxCursor) + page.map { it.updated_at })
            if (page.size < PAGE_SIZE) break
            offset += PAGE_SIZE
        }
        if (maxCursor != null) {
            metadataStore.setTableCursor(userId, TABLE_TRANSACTIONS, maxCursor)
        }
        return StepResult.Ok(total)
    }

    private suspend fun pullGoalContributions(userId: String, syncNow: String): StepResult {
        val cursor = metadataStore.getTableCursor(userId, TABLE_GOAL_CONTRIBUTIONS)
        var offset = 0
        var total = 0
        var maxCursor: String? = null

        while (true) {
            val res = remote.executeAuthenticated(expectedUserId = userId) { api, headers, userFilter ->
                api.getGoalContributions(
                    headers = headers,
                    userIdFilter = userFilter,
                    updatedAtFilter = cursor?.let { "gt.$it" },
                    limit = PAGE_SIZE,
                    offset = offset
                )
            }
            if (res !is MoneyRemoteResult.Success) return res.toFailureStep()
            val page = res.data.filter { it.user_id == userId }
            if (page.isEmpty()) break

            dao.runInTransaction {
                val accepted = mutableListOf<MoneyGoalContributionEntity>()
                for (dto in page) {
                    val local = dao.getGoalContributionById(dto.id)
                    if (shouldAcceptRemote(local?.dirty == true, local?.syncedAt, local?.updatedAt, dto.updated_at)) {
                        accepted.add(dto.toEntity(syncedAt = syncNow, dirty = false))
                    }
                }
                if (accepted.isNotEmpty()) {
                    dao.upsertGoalContributions(accepted)
                }
            }
            total += page.size
            maxCursor = maxTimestamp(listOfNotNull(maxCursor) + page.map { it.updated_at })
            if (page.size < PAGE_SIZE) break
            offset += PAGE_SIZE
        }
        if (maxCursor != null) {
            metadataStore.setTableCursor(userId, TABLE_GOAL_CONTRIBUTIONS, maxCursor)
        }
        return StepResult.Ok(total)
    }

    private suspend fun pullCheckins(userId: String, syncNow: String): StepResult {
        val cursor = metadataStore.getTableCursor(userId, TABLE_CHECKINS)
        var offset = 0
        var total = 0
        var maxCursor: String? = null

        while (true) {
            val res = remote.executeAuthenticated(expectedUserId = userId) { api, headers, userFilter ->
                api.getCheckins(
                    headers = headers,
                    userIdFilter = userFilter,
                    updatedAtFilter = cursor?.let { "gt.$it" },
                    limit = PAGE_SIZE,
                    offset = offset
                )
            }
            if (res !is MoneyRemoteResult.Success) return res.toFailureStep()
            val page = res.data.filter { it.user_id == userId }
            if (page.isEmpty()) break

            dao.runInTransaction {
                val accepted = mutableListOf<MoneyCheckinEntity>()
                for (dto in page) {
                    val local = dao.getCheckinById(dto.id)
                    if (shouldAcceptRemote(local?.dirty == true, local?.syncedAt, local?.updatedAt, dto.updated_at)) {
                        accepted.add(dto.toEntity(syncedAt = syncNow, dirty = false))
                    }
                }
                if (accepted.isNotEmpty()) {
                    dao.upsertCheckins(accepted)
                }
            }
            total += page.size
            maxCursor = maxTimestamp(listOfNotNull(maxCursor) + page.map { it.updated_at })
            if (page.size < PAGE_SIZE) break
            offset += PAGE_SIZE
        }
        if (maxCursor != null) {
            metadataStore.setTableCursor(userId, TABLE_CHECKINS, maxCursor)
        }
        return StepResult.Ok(total)
    }

    // =========================================================================
    // Phase C: Server-Managed Read-Only Tables
    // =========================================================================

    private suspend fun pullLatestScoreSnapshot(userId: String): StepResult {
        val res = remote.executeAuthenticated(expectedUserId = userId) { api, headers, userFilter ->
            api.getLatestScoreSnapshot(headers = headers, userIdFilter = userFilter)
        }
        if (res !is MoneyRemoteResult.Success) return res.toFailureStep()
        val rows = res.data.filter { it.user_id == userId }.map { it.toEntity() }
        if (rows.isNotEmpty()) {
            dao.upsertScoreSnapshots(rows)
        }
        return StepResult.Ok(rows.size)
    }

    private suspend fun pullNewInsights(userId: String): StepResult {
        val res = remote.executeAuthenticated(expectedUserId = userId) { api, headers, userFilter ->
            api.getNewInsights(headers = headers, userIdFilter = userFilter)
        }
        if (res !is MoneyRemoteResult.Success) return res.toFailureStep()
        val rows = res.data.filter { it.user_id == userId }.map { it.toEntity() }
        dao.reconcileActiveInsights(userId, rows)
        return StepResult.Ok(rows.size)
    }

    private suspend fun pullPendingActions(userId: String): StepResult {
        val res = remote.executeAuthenticated(expectedUserId = userId) { api, headers, userFilter ->
            api.getPendingAgentActions(headers = headers, userIdFilter = userFilter)
        }
        if (res !is MoneyRemoteResult.Success) return res.toFailureStep()
        val rows = res.data.filter { it.user_id == userId }.map { it.toEntity() }
        dao.reconcilePendingAgentActions(userId, rows)
        return StepResult.Ok(rows.size)
    }

    // =========================================================================
    // Reconciliation Helpers
    // =========================================================================

    private suspend fun pruneUnreferencedStarterAccounts(userId: String, remoteIds: Set<String>) {
        val localAccounts = dao.getAllAccountsForUser(userId)
        val referencedIds = buildSet {
            dao.getAllTransactionsForUser(userId).forEach { add(it.accountId) }
            dao.getAllSubscriptionsForUser(userId).mapNotNullTo(this) { it.accountId }
            dao.getAllGoalContributionsForUser(userId).mapNotNullTo(this) { it.accountId }
        }
        val stalePlaceholderIds = localAccounts
            .filter { !it.dirty && it.syncedAt == null && !remoteIds.contains(it.id) && !referencedIds.contains(it.id) }
            .map { it.id }
        if (stalePlaceholderIds.isNotEmpty()) {
            dao.deleteUnsyncedStarterAccounts(userId, stalePlaceholderIds)
        }
    }

    private suspend fun pruneUnreferencedStarterCategories(userId: String, remoteIds: Set<String>) {
        val localCategories = dao.getAllCategoriesForUser(userId)
        val referencedIds = buildSet {
            dao.getAllTransactionsForUser(userId).forEach { add(it.categoryId) }
            dao.getAllSubscriptionsForUser(userId).mapNotNullTo(this) { it.categoryId }
        }
        val stalePlaceholderIds = localCategories
            .filter { !it.dirty && it.syncedAt == null && !remoteIds.contains(it.id) && !referencedIds.contains(it.id) }
            .map { it.id }
        if (stalePlaceholderIds.isNotEmpty()) {
            dao.deleteUnsyncedStarterCategories(userId, stalePlaceholderIds)
        }
    }

    private suspend fun isRemoteAccountsEmpty(userId: String): RemoteProbe {
        val res = remote.executeAuthenticated(expectedUserId = userId) { api, headers, userFilter ->
            api.getAccounts(
                headers = headers,
                userIdFilter = userFilter,
                updatedAtFilter = null,
                limit = 1,
                offset = 0
            )
        }
        return when (res) {
            is MoneyRemoteResult.Success -> RemoteProbe.Ok(res.data.none { it.user_id == userId })
            else -> RemoteProbe.Fail(res.toFailureStep())
        }
    }

    private suspend fun isRemoteCategoriesEmpty(userId: String): RemoteProbe {
        val res = remote.executeAuthenticated(expectedUserId = userId) { api, headers, userFilter ->
            api.getCategories(
                headers = headers,
                userIdFilter = userFilter,
                updatedAtFilter = null,
                limit = 1,
                offset = 0
            )
        }
        return when (res) {
            is MoneyRemoteResult.Success -> RemoteProbe.Ok(res.data.none { it.user_id == userId })
            else -> RemoteProbe.Fail(res.toFailureStep())
        }
    }

    private sealed class RemoteProbe {
        data class Ok(val isEmpty: Boolean) : RemoteProbe()
        data class Fail(val step: StepResult) : RemoteProbe()
    }

    private sealed class StepResult {
        data class Ok(val count: Int) : StepResult()
        data class Auth(val reason: String, val isGuest: Boolean) : StepResult()
        data class Offline(val message: String) : StepResult()
        data class Err(val message: String, val isRetryable: Boolean) : StepResult()

        fun toOutcome(pendingCount: Int): MoneySyncOutcome = when (this) {
            is Ok -> error("Ok step cannot map to failure outcome")
            is Auth -> if (isGuest) {
                MoneySyncOutcome.SkippedUnauthenticated(reason, isGuest = true, pendingCount = pendingCount)
            } else {
                MoneySyncOutcome.AuthExpired(reason, pendingCount = pendingCount)
            }
            is Offline -> MoneySyncOutcome.Offline(message, pendingCount = pendingCount)
            is Err -> MoneySyncOutcome.Error(message, pendingCount = pendingCount, isRetryable = isRetryable)
        }
    }

    private fun <T> MoneyRemoteResult<T>.toFailureStep(): StepResult = when (this) {
        is MoneyRemoteResult.Success -> error("Success is not a failure")
        is MoneyRemoteResult.AuthRequired -> StepResult.Auth(reason, isGuest)
        is MoneyRemoteResult.Offline -> StepResult.Offline(message)
        is MoneyRemoteResult.ServerError -> StepResult.Err(
            message = message,
            isRetryable = httpCode == 0 || httpCode == 408 || httpCode == 429 || httpCode >= 500
        )
    }

    companion object {
        private const val BATCH_SIZE = 50
        private const val PAGE_SIZE = 200

        const val TABLE_PROFILES = "money_profiles"
        const val TABLE_ACCOUNTS = "money_accounts"
        const val TABLE_CATEGORIES = "money_categories"
        const val TABLE_GOALS = "money_goals"
        const val TABLE_SUBSCRIPTIONS = "money_subscriptions"
        const val TABLE_TRANSACTIONS = "money_transactions"
        const val TABLE_GOAL_CONTRIBUTIONS = "money_goal_contributions"
        const val TABLE_CHECKINS = "money_checkins"

        private val userMutexes = ConcurrentHashMap<String, Mutex>()

        /**
         * Determines whether a pulled remote record should overwrite the local Room record.
         * - Missing local row -> accept remote.
         * - Clean local row (`localDirty == false`) -> accept remote if local was never synced (e.g. fresh seed)
         *   or `remoteUpdatedAt >= localUpdatedAt`.
         * - Dirty local row (`localDirty == true`) -> accept remote ONLY if `remoteUpdatedAt` is strictly
         *   later than `localUpdatedAt` (LWW). Otherwise retain the dirty local edit so it pushes cleanly.
         */
        fun shouldAcceptRemote(
            localDirty: Boolean,
            localSyncedAt: String?,
            localUpdatedAt: String?,
            remoteUpdatedAt: String
        ): Boolean {
            if (localUpdatedAt == null) return true
            if (!localDirty) {
                if (localSyncedAt == null) return true
                return MoneyDate.compareUtcIso(remoteUpdatedAt, localUpdatedAt) >= 0
            }
            return MoneyDate.compareUtcIso(remoteUpdatedAt, localUpdatedAt) > 0
        }

        internal fun maxTimestamp(timestamps: List<String>): String? {
            return timestamps.maxWithOrNull { a, b -> MoneyDate.compareUtcIso(a, b) }
        }
    }
}
