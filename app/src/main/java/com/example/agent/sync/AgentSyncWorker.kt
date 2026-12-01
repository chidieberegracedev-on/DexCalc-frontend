package com.example.agent.sync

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
import com.example.agent.auth.ConfigurableAgentSessionTokenProvider
import com.example.agent.config.AgentConfig
import com.example.agent.model.AgentConversationThread
import com.example.agent.model.AgentRunStatus
import com.example.agent.network.AgentApiClient
import com.example.agent.network.AgentApiResult
import com.example.agent.repository.AgentRepository
import com.example.data.db.DexCalcDatabase
import java.util.concurrent.TimeUnit

/**
 * WorkManager background worker responsible for:
 * 1. Refreshing cross-device account conversations (`GET /api/v1/agent/status?threads=1&limit=50`) into Room
 *    once network connectivity is available.
 * 2. Polling any persisted non-terminal runs in `agent_active_runs` (`GET /api/v1/agent/status?runId=<id>`)
 *    without creating duplicate `/start` requests, and reconciling completed thread history into Room so
 *    re-opening the app renders the finished response (e.g., website or PDF artifact) immediately.
 */
class AgentSyncWorker(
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

        val db = DexCalcDatabase.getDatabase(applicationContext)
        val apiClient = AgentApiClient(config = config, tokenProvider = tokenProvider)
        val repository = AgentRepository(
            apiClient = apiClient,
            appContext = applicationContext,
            agentChatDao = db.agentChatDao()
        )

        var shouldRetry = false

        // 1. Cross-device account thread discovery for authenticated accounts
        if (repository.isAuthenticatedCrossDeviceAccount()) {
            when (val syncResult = repository.syncAccountThreadsToRoom(limit = 30)) {
                is AgentApiResult.Success -> {
                    Log.d(TAG, "Synced ${syncResult.data.threads.size} account threads in background.")
                }
                is AgentApiResult.NetworkError -> {
                    shouldRetry = true
                }
                is AgentApiResult.HttpError,
                is AgentApiResult.UnauthorizedSessionExpired -> {
                    // Do not delete local Room cache; let next foreground/auth cycle refresh.
                }
            }
        }

        // 2. Recover any persisted active runs from Room
        val activeRuns = repository.loadActiveRunsFromRoom()
        for (activeRun in activeRuns) {
            when (val pollResult = repository.pollRunStatus(activeRun.runId)) {
                is AgentApiResult.Success -> {
                    val run = pollResult.data.normalized()
                    val status = run.parsedStatus
                    val resolvedThreadId = AgentRepository.sanitizeServerConversationId(run.effectiveConversationId)
                        ?: AgentRepository.sanitizeServerConversationId(activeRun.threadId)

                    if (status == AgentRunStatus.COMPLETED ||
                        status == AgentRunStatus.FAILED ||
                        status == AgentRunStatus.CANCELLED
                    ) {
                        repository.clearActiveRunFromRoom(activeRun.runId)
                        if (!resolvedThreadId.isNullOrBlank()) {
                            refreshThreadIntoRoom(
                                repository = repository,
                                threadId = resolvedThreadId,
                                serverTitle = run.effectiveThreadTitle
                            )
                        }
                    } else {
                        // Still running on backend — update checkpoint and retry with WorkManager backoff
                        repository.saveActiveRunToRoom(
                            runId = run.runId.ifBlank { activeRun.runId },
                            threadId = resolvedThreadId,
                            clientMessageId = activeRun.clientMessageId,
                            interactionId = run.interactionId ?: activeRun.interactionId,
                            prompt = activeRun.prompt,
                            status = run.status
                        )
                        shouldRetry = true
                    }
                }
                is AgentApiResult.NetworkError -> {
                    // Transient network/timeout error must NEVER mark active run failed
                    shouldRetry = true
                }
                is AgentApiResult.HttpError -> {
                    if (pollResult.httpCode == 404 || pollResult.httpCode == 410) {
                        repository.clearActiveRunFromRoom(activeRun.runId)
                    } else if (pollResult.httpCode >= 500 || pollResult.httpCode == 429 || pollResult.httpCode == 408) {
                        shouldRetry = true
                    }
                }
                is AgentApiResult.UnauthorizedSessionExpired -> {
                    // Preserve active run record until user re-authenticates
                }
            }
        }

        return if (shouldRetry) Result.retry() else Result.success()
    }

    private suspend fun refreshThreadIntoRoom(
        repository: AgentRepository,
        threadId: String,
        serverTitle: String?
    ) {
        repository.withThreadSyncLock(threadId) {
            val cached = repository.loadThreadFromRoom(threadId)
            val remote = repository.fetchThreadHistoryStatus(threadId = threadId, limit = 50)
            if (remote is AgentApiResult.Success) {
                val data = remote.data
                val mergedMessages = AgentRepository.mergeAndSortThreadMessages(
                    localMessages = cached?.thread?.messages.orEmpty(),
                    serverMessages = data.messages
                )
                val resolvedTitle = data.thread?.effectiveTitle
                    ?: serverTitle?.takeIf { it.isNotBlank() }
                    ?: cached?.thread?.title?.takeIf { it.isNotBlank() }
                    ?: "Conversation"
                val hasServerTitle = !data.thread?.effectiveTitle.isNullOrBlank() ||
                    !serverTitle.isNullOrBlank() ||
                    (cached?.thread?.hasServerTitle == true)
                val lastAssistant = mergedMessages.lastOrNull { it.role == "assistant" }
                val updatedThread = AgentConversationThread(
                    conversationId = threadId,
                    title = resolvedTitle,
                    hasServerTitle = hasServerTitle,
                    subtitle = lastAssistant?.content?.take(120) ?: cached?.thread?.subtitle.orEmpty(),
                    isIncognito = data.thread?.effectiveIsIncognito ?: (cached?.thread?.isIncognito == true),
                    messages = mergedMessages,
                    interactionId = data.thread?.lastInteractionId ?: cached?.thread?.interactionId,
                    runId = lastAssistant?.turnRunId ?: cached?.thread?.runId,
                    createdAt = cached?.thread?.createdAt ?: System.currentTimeMillis(),
                    updatedAt = System.currentTimeMillis(),
                    structuredResponse = lastAssistant?.effectiveStructuredResponse
                        ?: cached?.thread?.structuredResponse,
                    elapsedSeconds = cached?.thread?.elapsedSeconds
                )
                if (!updatedThread.isIncognito) {
                    repository.saveThreadToRoom(
                        thread = updatedThread,
                        hasMore = data.hasMore,
                        nextCursor = data.nextCursor,
                        lastSyncedAt = System.currentTimeMillis()
                    )
                }
            }
        }
    }

    companion object {
        private const val TAG = "AgentSyncWorker"
    }
}

/**
 * Schedules deferred WorkManager synchronization and active-run recovery when network connectivity
 * is available. Uses `ExistingWorkPolicy.KEEP` to coalesce duplicate requests safely.
 */
object AgentSyncScheduler {
    const val UNIQUE_SYNC_WORK_NAME = "dexcalc_agent_sync_and_recovery"

    fun enqueueConnectedSync(context: Context) {
        runCatching {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()
            val request = OneTimeWorkRequestBuilder<AgentSyncWorker>()
                .setConstraints(constraints)
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15, TimeUnit.SECONDS)
                .build()
            WorkManager.getInstance(context.applicationContext).enqueueUniqueWork(
                UNIQUE_SYNC_WORK_NAME,
                ExistingWorkPolicy.KEEP,
                request
            )
        }
    }
}
