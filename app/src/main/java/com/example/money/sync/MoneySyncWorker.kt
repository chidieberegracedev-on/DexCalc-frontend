package com.example.money.sync

import android.content.Context
import android.util.Log
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.agent.auth.AgentAuthSessionState
import com.example.agent.auth.ConfigurableAgentSessionTokenProvider
import com.example.agent.config.AgentConfig
import com.example.data.db.DexCalcDatabase
import com.example.money.data.remote.MoneySupabaseRemoteDataSource
import java.util.concurrent.TimeUnit

/**
 * Background WorkManager synchronization worker for Money Manager.
 * Runs only when an authenticated Supabase user session is active; keeps guest records local-only.
 * Completely independent from [com.example.agent.sync.AgentSyncWorker].
 */
class MoneySyncWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val config = AgentConfig()
        val tokenProvider = ConfigurableAgentSessionTokenProvider(
            context = applicationContext,
            config = config
        )
        tokenProvider.restorePersistedSession()

        val session = tokenProvider.sessionState.value
        val authUserId = when (session) {
            is AgentAuthSessionState.AuthenticatedUser -> session.userId.takeIf { it.isNotBlank() }
            is AgentAuthSessionState.Expired -> session.previousUserId?.takeIf { it.isNotBlank() }
            else -> null
        } ?: return Result.success()

        // Ensure expired token can refresh before syncing
        if (session is AgentAuthSessionState.Expired) {
            tokenProvider.getValidBearerToken() ?: return Result.success()
        }

        val db = DexCalcDatabase.getDatabase(applicationContext)
        val remote = MoneySupabaseRemoteDataSource(config = config, tokenProvider = tokenProvider)
        val metadataStore = MoneySyncMetadataStore(applicationContext)
        val engine = MoneySyncEngine(
            dao = db.moneyDao(),
            remote = remote,
            metadataStore = metadataStore
        )

        return when (val outcome = engine.syncUser(authUserId)) {
            is MoneySyncOutcome.Success -> {
                Log.d(TAG, "Money sync complete: pushed=${outcome.pushedCount} pulled=${outcome.pulledCount}")
                Result.success()
            }
            is MoneySyncOutcome.Offline -> Result.retry()
            is MoneySyncOutcome.Error -> if (outcome.isRetryable) Result.retry() else Result.success()
            is MoneySyncOutcome.AuthExpired,
            is MoneySyncOutcome.SkippedUnauthenticated -> Result.success()
        }
    }

    companion object {
        private const val TAG = "MoneySyncWorker"
    }
}

object MoneySyncScheduler {
    const val UNIQUE_MONEY_SYNC_WORK_NAME = "dexcalc_money_manager_sync"

    fun enqueueConnectedSync(context: Context) {
        runCatching {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()
            val request = OneTimeWorkRequestBuilder<MoneySyncWorker>()
                .setConstraints(constraints)
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15, TimeUnit.SECONDS)
                .build()
            WorkManager.getInstance(context.applicationContext).enqueueUniqueWork(
                UNIQUE_MONEY_SYNC_WORK_NAME,
                ExistingWorkPolicy.KEEP,
                request
            )
        }
    }
}
