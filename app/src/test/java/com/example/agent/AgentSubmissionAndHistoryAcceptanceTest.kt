package com.example.agent

import android.content.Context
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.agent.auth.AgentAuthSessionState
import com.example.agent.auth.ConfigurableAgentSessionTokenProvider
import com.example.agent.config.AgentConfig
import com.example.agent.coordinator.AgentRunCoordinator
import com.example.agent.executor.AgentToolExecutor
import com.example.agent.model.AgentAttachment
import com.example.agent.model.AgentAttachmentUploadStatus
import com.example.agent.model.AgentMessage
import com.example.agent.model.AgentRun
import com.example.agent.model.AgentRunStatus
import com.example.agent.model.AgentStartRequest
import com.example.agent.model.AgentStructuredResponse
import com.example.agent.model.AgentThreadMetadata
import com.example.agent.model.AgentThreadStatusResponse
import com.example.agent.model.AgentThreadsListCursor
import com.example.agent.model.AgentThreadsListResponse
import com.example.agent.network.AgentApiClient
import com.example.agent.repository.AgentRepository
import com.example.agent.ui.AgentChatsHistoryScreen
import com.example.data.db.DexCalcDatabase
import com.example.data.preferences.UserSettings
import com.example.data.repository.CalendarRepository
import com.example.data.repository.PlanRepository
import com.example.reminder.AndroidReminderScheduler
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import retrofit2.Response
import java.io.IOException
import java.net.SocketTimeoutException
import java.util.UUID

/**
 * End-to-end acceptance tests for DexCalc AI Chat message submission, idempotent retry,
 * canonical thread identity, HTTP 409 reconciliation, and conversation history loading/opening/error preservation.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w412dp-h915dp-xxhdpi")
class AgentSubmissionAndHistoryAcceptanceTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private lateinit var context: Context
    private lateinit var db: DexCalcDatabase
    private lateinit var toolExecutor: AgentToolExecutor

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences(ConfigurableAgentSessionTokenProvider.PREFS_NAME, Context.MODE_PRIVATE)
            .edit().clear().commit()
        context.getSharedPreferences(AgentRepository.SNAPSHOT_PREFS_NAME, Context.MODE_PRIVATE)
            .edit().clear().commit()

        db = Room.inMemoryDatabaseBuilder(context, DexCalcDatabase::class.java)
            .allowMainThreadQueries()
            .build()

        val planRepository = PlanRepository(
            db.planDao(),
            db.planItemDao(),
            db.planChecklistItemDao(),
            db.savedCalculationDao()
        )
        val reminderScheduler = AndroidReminderScheduler(context)
        val calendarRepository = CalendarRepository(
            scheduleDao = db.scheduleDao(),
            planItemDao = db.planItemDao(),
            planDao = db.planDao(),
            savedCalculationDao = db.savedCalculationDao(),
            reminderScheduler = reminderScheduler
        )
        toolExecutor = AgentToolExecutor(
            context = context,
            historyDao = db.historyDao(),
            savedCalculationDao = db.savedCalculationDao(),
            scheduleDao = db.scheduleDao(),
            planRepository = planRepository,
            calendarRepository = calendarRepository,
            userSettings = UserSettings(context),
            reminderScheduler = reminderScheduler
        )
    }

    @After
    fun tearDown() {
        db.close()
    }

    private fun createTokenProvider(userId: String = "user-acceptance-1"): ConfigurableAgentSessionTokenProvider {
        return ConfigurableAgentSessionTokenProvider(
            initialState = AgentAuthSessionState.AuthenticatedUser(
                userId = userId,
                email = "acceptance@dexcalc.app",
                accessToken = "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9.acceptance_jwt.sig",
                refreshToken = "refresh-token",
                expiresAtEpochMillis = System.currentTimeMillis() + 3_600_000L
            ),
            context = context
        )
    }

    private fun buildHarness(
        apiService: BaseFakeAgentApiService,
        userId: String = "user-acceptance-1"
    ): Triple<AgentApiClient, AgentRepository, AgentRunCoordinator> {
        val tokenProvider = createTokenProvider(userId)
        val apiClient = AgentApiClient(
            config = AgentConfig(maxIdempotentGetRetries = 0),
            tokenProvider = tokenProvider,
            apiServiceOverride = apiService
        )
        val repository = AgentRepository(
            apiClient = apiClient,
            appContext = context,
            agentChatDao = db.agentChatDao()
        )
        val coordinator = AgentRunCoordinator(
            repository = repository,
            toolExecutor = toolExecutor,
            pollIntervalMillis = 10L
        )
        return Triple(apiClient, repository, coordinator)
    }

    private fun assertValidUuid(value: String?) {
        assertNotNull("Expected non-null UUID", value)
        assertTrue("Expected valid UUID, got: $value", runCatching { UUID.fromString(value) }.isSuccess)
    }

    // -------------------------------------------------------------------------
    // Acceptance Test 1: Start a new chat and send "hi" -> succeeds
    // -------------------------------------------------------------------------
    @Test
    fun acceptance01_startNewChatSendHiSucceedsAndSavesServerThreadId() = runBlocking {
        val capturedRequests = mutableListOf<AgentStartRequest>()
        val serverThreadId = "11111111-1111-4111-8111-111111111111"

        val fakeApi = object : BaseFakeAgentApiService() {
            override suspend fun startRun(
                request: AgentStartRequest,
                headers: Map<String, String>
            ): Response<AgentRun> {
                capturedRequests.add(request)
                return Response.success(
                    AgentRun(
                        ok = true,
                        runId = "run-hi-1",
                        threadId = serverThreadId,
                        status = "completed",
                        userMessageId = "msg-user-1",
                        userSeq = 1L,
                        clientMessageId = request.clientMessageId,
                        assistantMessageId = "msg-asst-1",
                        assistantSeq = 2L,
                        assistantMessageStatus = "completed",
                        threadTitle = "Quick greeting",
                        structuredResponse = AgentStructuredResponse(summaryText = "Hello! How can I help?")
                    )
                )
            }
        }

        val (_, repository, coordinator) = buildHarness(fakeApi)
        coordinator.startNewConversation()
        coordinator.startRun("hi")

        assertEquals(1, capturedRequests.size)
        val req = capturedRequests.first()
        assertEquals("hi", req.prompt)
        assertNull("New chat must let server create threadId", req.threadId)
        assertValidUuid(req.clientMessageId)

        val state = coordinator.state.value
        assertEquals(AgentRunStatus.COMPLETED, state.status)
        assertEquals(serverThreadId, state.conversationId)
        assertEquals(2, state.messages.size)
        assertEquals(1L, state.messages[0].seq)
        assertEquals(2L, state.messages[1].seq)
        assertNull("Pending submission must clear after confirmed completion", repository.restorePendingSubmission())
    }

    // -------------------------------------------------------------------------
    // Acceptance Test 2: Send a second, different message -> fresh clientMessageId, same thread
    // -------------------------------------------------------------------------
    @Test
    fun acceptance02_sendSecondDifferentMessageUsesFreshClientMessageIdInSameThread() = runBlocking {
        val capturedRequests = mutableListOf<AgentStartRequest>()
        val serverThreadId = "22222222-2222-4222-8222-222222222222"
        var seqCounter = 0L

        val fakeApi = object : BaseFakeAgentApiService() {
            override suspend fun startRun(
                request: AgentStartRequest,
                headers: Map<String, String>
            ): Response<AgentRun> {
                capturedRequests.add(request)
                val uSeq = ++seqCounter
                val aSeq = ++seqCounter
                return Response.success(
                    AgentRun(
                        ok = true,
                        runId = "run-turn-${capturedRequests.size}",
                        threadId = serverThreadId,
                        status = "completed",
                        userMessageId = "u-$uSeq",
                        userSeq = uSeq,
                        clientMessageId = request.clientMessageId,
                        assistantMessageId = "a-$aSeq",
                        assistantSeq = aSeq,
                        assistantMessageStatus = "completed",
                        structuredResponse = AgentStructuredResponse(summaryText = "Reply #${capturedRequests.size}")
                    )
                )
            }
        }

        val (_, _, coordinator) = buildHarness(fakeApi)
        coordinator.startRun("hi")
        coordinator.startRun("what is 15% of 240?")

        assertEquals(2, capturedRequests.size)
        assertValidUuid(capturedRequests[0].clientMessageId)
        assertValidUuid(capturedRequests[1].clientMessageId)
        assertNotEquals(
            "Every new user message must receive a distinct UUID clientMessageId",
            capturedRequests[0].clientMessageId,
            capturedRequests[1].clientMessageId
        )
        assertNull(capturedRequests[0].threadId)
        assertEquals(
            "Second message must reuse the canonical server threadId",
            serverThreadId,
            capturedRequests[1].threadId
        )
        assertEquals(listOf(1L, 2L, 3L, 4L), coordinator.state.value.messages.map { it.seq })
    }

    // -------------------------------------------------------------------------
    // Acceptance Test 3: Simulate timeout and retry same submission -> no duplicates
    // -------------------------------------------------------------------------
    @Test
    fun acceptance03_timeoutThenRetryReusesExactOriginalSubmissionAcrossRestartWithoutDuplicates() = runBlocking {
        val capturedRequests = mutableListOf<AgentStartRequest>()
        val serverRecoveredThreadId = "33333333-3333-4333-8333-333333333333"
        var attempt = 0

        val fakeApi = object : BaseFakeAgentApiService() {
            override suspend fun startRun(
                request: AgentStartRequest,
                headers: Map<String, String>
            ): Response<AgentRun> {
                capturedRequests.add(request)
                attempt++
                if (attempt == 1) {
                    throw SocketTimeoutException("Simulated timeout on /start")
                }
                return Response.success(
                    AgentRun(
                        ok = true,
                        runId = "run-recovered-1",
                        threadId = serverRecoveredThreadId,
                        status = "completed",
                        userMessageId = "u-1",
                        userSeq = 1L,
                        clientMessageId = request.clientMessageId,
                        assistantMessageId = "a-2",
                        assistantSeq = 2L,
                        assistantMessageStatus = "completed",
                        threadTitle = "Recovered chat",
                        structuredResponse = AgentStructuredResponse(summaryText = "Recovered reply")
                    )
                )
            }
        }

        val att = AgentAttachment(
            id = "att-local-1",
            name = "invoice.pdf",
            mimeType = "application/pdf",
            remoteAttachmentId = "att-server-uuid-999",
            uploadStatus = AgentAttachmentUploadStatus.READY.wireValue
        )

        val (_, repository1, coordinator1) = buildHarness(fakeApi)
        coordinator1.startRun("analyze this invoice", attachments = listOf(att))

        assertEquals(AgentRunStatus.FAILED, coordinator1.state.value.status)
        assertEquals("NETWORK_TIMEOUT", coordinator1.state.value.errorCode)
        assertEquals(1, capturedRequests.size)
        val firstReq = capturedRequests[0]
        assertValidUuid(firstReq.clientMessageId)

        // Verify pending submission was persisted before retry
        val persisted = repository1.restorePendingSubmission()
        assertNotNull("Pending submission must persist after timeout", persisted)
        assertEquals(firstReq.clientMessageId, persisted?.clientMessageId)
        assertEquals("analyze this invoice", persisted?.rawPrompt)
        assertEquals(listOf("att-server-uuid-999"), persisted?.attachmentIds)

        // Recreate coordinator (simulating ViewModel/process recreation) and retry
        val (_, repository2, coordinator2) = buildHarness(fakeApi)
        coordinator2.retryLastOperation()

        assertEquals(2, capturedRequests.size)
        val retryReq = capturedRequests[1]
        assertEquals("Retry must reuse exact original clientMessageId", firstReq.clientMessageId, retryReq.clientMessageId)
        assertEquals("Retry must reuse exact original prompt", firstReq.prompt, retryReq.prompt)
        assertEquals("Retry must reuse exact original attachmentIds", firstReq.attachmentIds, retryReq.attachmentIds)
        assertNull("Retry after timeout on new chat must not invent a client threadId", retryReq.threadId)

        assertEquals(AgentRunStatus.COMPLETED, coordinator2.state.value.status)
        assertEquals(serverRecoveredThreadId, coordinator2.state.value.conversationId)
        assertEquals("No duplicate user messages", 1, coordinator2.state.value.messages.count { it.role == "user" })
        assertEquals("No duplicate assistant messages", 1, coordinator2.state.value.messages.count { it.role == "assistant" })
        assertNull("Pending submission must clear after successful retry", repository2.restorePendingSubmission())
    }

    // -------------------------------------------------------------------------
    // Acceptance Test 4: Open History -> existing conversations load (incl. ISO-8601 timestamps!)
    // -------------------------------------------------------------------------
    @Test
    fun acceptance04_openHistoryParsesLiveIsoTimestampsAndLoadsThreads() = runBlocking {
        // Verify exact live backend wire payload with ISO-8601 strings for createdAt, updatedAt, AND nullable lastMessageAt
        val wireJson = """
            {
              "ok": true,
              "mode": "threads",
              "threads": [
                {
                  "id": "44444444-4444-4444-8444-444444444444",
                  "title": "Mortgage Comparison",
                  "createdAt": "2026-11-28T10:00:00.000Z",
                  "updatedAt": "2026-11-28T12:30:00.000Z",
                  "lastMessageAt": "2026-11-28T12:30:00.000Z"
                },
                {
                  "id": "55555555-5555-4555-8555-555555555555",
                  "title": "Tax Bracket Check",
                  "createdAt": "2026-11-27T08:00:00.000Z",
                  "updatedAt": "2026-11-27T09:15:00.000Z",
                  "lastMessageAt": null
                }
              ],
              "hasMore": true,
              "nextCursor": {
                "beforeUpdatedAt": "2026-11-27T09:15:00.000Z",
                "beforeId": "55555555-5555-4555-8555-555555555555"
              },
              "serverTime": "2026-11-28T13:00:00.000Z"
            }
        """.trimIndent()

        var startCalls = 0
        var requestedMode: String? = null
        var requestedLimit: Int? = null
        lateinit var apiClientRef: AgentApiClient

        val fakeApi = object : BaseFakeAgentApiService() {
            override suspend fun startRun(
                request: AgentStartRequest,
                headers: Map<String, String>
            ): Response<AgentRun> {
                startCalls++
                throw AssertionError("History load must NEVER call /start")
            }

            override suspend fun getThreadsV12(
                mode: String,
                limit: Int,
                beforeUpdatedAt: String?,
                beforeId: String?,
                headers: Map<String, String>
            ): Response<AgentThreadsListResponse> {
                requestedMode = mode
                requestedLimit = limit
                val parsed = apiClientRef.moshi.adapter(AgentThreadsListResponse::class.java).fromJson(wireJson)!!
                return Response.success(parsed)
            }
        }

        val (apiClient, _, coordinator) = buildHarness(fakeApi)
        apiClientRef = apiClient

        val synced = coordinator.syncAccountThreads()
        assertTrue("History sync must succeed with ISO-8601 wire JSON", synced)
        assertEquals(0, startCalls)
        assertEquals("threads", requestedMode)
        assertEquals(30, requestedLimit)

        val state = coordinator.state.value
        assertFalse(state.isRefreshingAccountThreads)
        assertNull(state.accountThreadsErrorMessage)
        assertTrue(state.hasMoreAccountThreads)
        assertEquals("55555555-5555-4555-8555-555555555555", state.nextAccountThreadsCursor?.beforeId)
        assertEquals(2, state.conversationHistory.size)
        assertEquals("Mortgage Comparison", state.conversationHistory[0].title)
        assertEquals("Tax Bracket Check", state.conversationHistory[1].title)
        assertTrue(state.conversationHistory[0].updatedAt > state.conversationHistory[1].updatedAt)
    }

    // -------------------------------------------------------------------------
    // Acceptance Test 5: Select older conversation -> afterSeq=0, seq order, no /start
    // -------------------------------------------------------------------------
    @Test
    fun acceptance05_selectOlderConversationLoadsMessagesWithAfterSeqZeroAndNeverCallsStart() = runBlocking {
        val threadId = "66666666-6666-4666-8666-666666666666"
        var startCalls = 0
        val requestedAfterSeqs = mutableListOf<Long?>()

        val fakeApi = object : BaseFakeAgentApiService() {
            override suspend fun startRun(
                request: AgentStartRequest,
                headers: Map<String, String>
            ): Response<AgentRun> {
                startCalls++
                throw AssertionError("Opening a thread must NEVER call /start")
            }

            override suspend fun getThreadMessagesV12(
                mode: String,
                threadId: String,
                afterSeq: Long?,
                limit: Int,
                beforeCreatedAt: String?,
                beforeId: String?,
                headers: Map<String, String>
            ): Response<AgentThreadStatusResponse> {
                assertEquals("messages", mode)
                assertEquals(100, limit)
                requestedAfterSeqs.add(afterSeq)
                return when (afterSeq) {
                    0L -> Response.success(
                        AgentThreadStatusResponse(
                            ok = true,
                            mode = "messages",
                            threadId = threadId,
                            thread = AgentThreadMetadata(id = threadId, title = "Old Retirement Plan"),
                            messages = listOf(
                                // Deliberately reversed timestamps to prove strict server seq ordering
                                AgentMessage(id = "m2", role = "assistant", content = "Answer 1", createdAt = 1000L, seq = 2L),
                                AgentMessage(id = "m1", role = "user", content = "Question 1", createdAt = 5000L, seq = 1L)
                            ),
                            hasMore = true,
                            nextAfterSeq = 2L
                        )
                    )
                    2L -> Response.success(
                        AgentThreadStatusResponse(
                            ok = true,
                            mode = "messages",
                            threadId = threadId,
                            messages = listOf(
                                AgentMessage(id = "m3", role = "user", content = "Follow-up", createdAt = 2000L, seq = 3L),
                                AgentMessage(id = "m4", role = "assistant", content = "Answer 2", createdAt = 1500L, seq = 4L)
                            ),
                            hasMore = false,
                            nextAfterSeq = 4L
                        )
                    )
                    else -> Response.success(
                        AgentThreadStatusResponse(ok = true, mode = "messages", threadId = threadId, messages = emptyList(), hasMore = false)
                    )
                }
            }
        }

        val (_, _, coordinator) = buildHarness(fakeApi)
        coordinator.openAndSyncConversationThread(threadId)

        assertEquals(0, startCalls)
        assertEquals(listOf(0L, 2L), requestedAfterSeqs)
        assertEquals(threadId, coordinator.state.value.conversationId)
        assertEquals("Old Retirement Plan", coordinator.state.value.activeThreadTitle)
        assertEquals(listOf(1L, 2L, 3L, 4L), coordinator.state.value.messages.map { it.seq })
        assertEquals(listOf("Question 1", "Answer 1", "Follow-up", "Answer 2"), coordinator.state.value.messages.map { it.content })
    }

    // -------------------------------------------------------------------------
    // Acceptance Test 6: Close and reopen app -> history still loads from server & cache
    // -------------------------------------------------------------------------
    @Test
    fun acceptance06_closeAndReopenAppHydratesCacheAndReloadsHistoryFromServer() = runBlocking {
        val threadId = "77777777-7777-4777-8777-777777777777"
        var threadsRequests = 0

        val fakeApi = object : BaseFakeAgentApiService() {
            override suspend fun getThreadsV12(
                mode: String,
                limit: Int,
                beforeUpdatedAt: String?,
                beforeId: String?,
                headers: Map<String, String>
            ): Response<AgentThreadsListResponse> {
                threadsRequests++
                return Response.success(
                    AgentThreadsListResponse(
                        ok = true,
                        mode = "threads",
                        threads = listOf(
                            AgentThreadMetadata(
                                id = threadId,
                                title = "Budget Review",
                                createdAt = 1_700_000_000_000L,
                                updatedAt = 1_700_000_050_000L,
                                lastMessageAt = 1_700_000_050_000L
                            )
                        ),
                        hasMore = false
                    )
                )
            }
        }

        // First app session
        val (_, _, coordinatorSession1) = buildHarness(fakeApi)
        assertTrue(coordinatorSession1.syncAccountThreads())
        assertEquals(1, coordinatorSession1.state.value.conversationHistory.size)

        // Simulate app close & reopen with brand-new Repository + Coordinator backed by same Room DB & SharedPreferences
        val (_, _, coordinatorSession2) = buildHarness(fakeApi)
        coordinatorSession2.hydrateFromLocalCache()
        assertEquals(
            "Local cache must hydrate immediately on reopen before network completes",
            1,
            coordinatorSession2.state.value.conversationHistory.size
        )
        assertTrue(coordinatorSession2.syncAccountThreads())
        assertEquals(2, threadsRequests)
        assertEquals("Budget Review", coordinatorSession2.state.value.conversationHistory.first().title)
    }

    // -------------------------------------------------------------------------
    // Acceptance Test 7: Send several messages in sequence -> server seq numbers are correct
    // -------------------------------------------------------------------------
    @Test
    fun acceptance07_sendSeveralMessagesInSequenceMaintainsMonotonicServerSeq() = runBlocking {
        val threadId = "88888888-8888-4888-8888-888888888888"
        val sentIds = mutableSetOf<String>()
        var seq = 0L

        val fakeApi = object : BaseFakeAgentApiService() {
            override suspend fun startRun(
                request: AgentStartRequest,
                headers: Map<String, String>
            ): Response<AgentRun> {
                assertTrue("Duplicate clientMessageId sent!", sentIds.add(request.clientMessageId))
                val uSeq = ++seq
                val aSeq = ++seq
                return Response.success(
                    AgentRun(
                        ok = true,
                        runId = "run-seq-$uSeq",
                        threadId = threadId,
                        status = "completed",
                        userMessageId = "u-$uSeq",
                        userSeq = uSeq,
                        clientMessageId = request.clientMessageId,
                        assistantMessageId = "a-$aSeq",
                        assistantSeq = aSeq,
                        assistantMessageStatus = "completed",
                        structuredResponse = AgentStructuredResponse(summaryText = "Reply for ${request.prompt}")
                    )
                )
            }
        }

        val (_, _, coordinator) = buildHarness(fakeApi)
        listOf("msg one", "msg two", "msg three", "msg four").forEach { prompt ->
            coordinator.startRun(prompt)
        }

        assertEquals(4, sentIds.size)
        assertEquals(threadId, coordinator.state.value.conversationId)
        assertEquals(listOf(1L, 2L, 3L, 4L, 5L, 6L, 7L, 8L), coordinator.state.value.messages.map { it.seq })
        assertEquals(4, coordinator.state.value.messages.count { it.role == "user" })
        assertEquals(4, coordinator.state.value.messages.count { it.role == "assistant" })
    }

    // -------------------------------------------------------------------------
    // Acceptance Test 8: Failed history request -> preserves local list + shows Retry (never empty state)
    // -------------------------------------------------------------------------
    @Test
    fun acceptance08a_failedHistoryRefreshPreservesCachedThreadsAndShowsRetryBanner() {
        var shouldFail = false
        var retryTappedCount = 0

        val fakeApi = object : BaseFakeAgentApiService() {
            override suspend fun getThreadsV12(
                mode: String,
                limit: Int,
                beforeUpdatedAt: String?,
                beforeId: String?,
                headers: Map<String, String>
            ): Response<AgentThreadsListResponse> {
                if (shouldFail) {
                    throw IOException("Offline")
                }
                return Response.success(
                    AgentThreadsListResponse(
                        ok = true,
                        mode = "threads",
                        threads = listOf(
                            AgentThreadMetadata(
                                id = "99999999-9999-4999-8999-999999999999",
                                title = "Cached Savings Plan",
                                createdAt = 1_700_000_000_000L,
                                updatedAt = 1_700_000_050_000L,
                                lastMessageAt = 1_700_000_050_000L
                            )
                        )
                    )
                )
            }
        }

        val (_, _, coordinator) = buildHarness(fakeApi)
        runBlocking {
            assertTrue(coordinator.syncAccountThreads())
            shouldFail = true
            assertFalse(coordinator.syncAccountThreads())
        }

        assertEquals("Local cache must remain intact after failed refresh", 1, coordinator.state.value.conversationHistory.size)
        assertNotNull("History error message must be surfaced", coordinator.state.value.accountThreadsErrorMessage)

        composeTestRule.setContent {
            val state by coordinator.state.collectAsState()
            AgentChatsHistoryScreen(
                threads = state.conversationHistory,
                isRefreshingThreads = state.isRefreshingAccountThreads,
                historyErrorMessage = state.accountThreadsErrorMessage,
                onRetryHistory = { retryTappedCount++ },
                onBackClick = {},
                onSelectThread = {},
                onNewChatClick = {}
            )
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithText("Cached Savings Plan").assertIsDisplayed()
        composeTestRule.onNodeWithTag("agent_chats_error_banner").assertIsDisplayed()
        composeTestRule.onNodeWithTag("agent_chats_retry_btn").assertIsDisplayed().performClick()
        assertEquals(1, retryTappedCount)
    }

    @Test
    fun acceptance08b_failedHistoryWithEmptyCacheShowsErrorRetryAndNeverEmptyState() {
        var retryTappedCount = 0
        val fakeApi = object : BaseFakeAgentApiService() {
            override suspend fun getThreadsV12(
                mode: String,
                limit: Int,
                beforeUpdatedAt: String?,
                beforeId: String?,
                headers: Map<String, String>
            ): Response<AgentThreadsListResponse> {
                throw IOException("Network unreachable")
            }
        }

        val (_, _, coordinator) = buildHarness(fakeApi)
        runBlocking {
            assertFalse(coordinator.syncAccountThreads())
        }
        assertNotNull(coordinator.state.value.accountThreadsErrorMessage)

        composeTestRule.setContent {
            val state by coordinator.state.collectAsState()
            AgentChatsHistoryScreen(
                threads = state.conversationHistory,
                isRefreshingThreads = state.isRefreshingAccountThreads,
                historyErrorMessage = state.accountThreadsErrorMessage,
                onRetryHistory = { retryTappedCount++ },
                onBackClick = {},
                onSelectThread = {},
                onNewChatClick = {}
            )
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("agent_chats_error_state").assertIsDisplayed()
        composeTestRule.onNodeWithTag("agent_chats_retry_btn").assertIsDisplayed().performClick()
        composeTestRule.onNodeWithTag("agent_chats_empty_state").assertDoesNotExist()
        assertEquals(1, retryTappedCount)
    }

    // -------------------------------------------------------------------------
    // Extra Contract Verification: 409 RUN_IN_PROGRESS reconciles active run instead of duplicating /start
    // -------------------------------------------------------------------------
    @Test
    fun acceptance09_http409RunInProgressPollsActiveRunInsteadOfCreatingDuplicateSubmission() = runBlocking {
        val threadId = "aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa"
        var startCalls = 0
        var statusPolls = 0

        val fakeApi = object : BaseFakeAgentApiService() {
            override suspend fun startRun(
                request: AgentStartRequest,
                headers: Map<String, String>
            ): Response<AgentRun> {
                startCalls++
                val body = """{"ok":false,"error":{"code":"RUN_IN_PROGRESS","message":"Run already in progress","runId":"run-active-409","threadId":"$threadId"}}"""
                return Response.error(409, body.toResponseBody("application/json".toMediaType()))
            }

            override suspend fun getRunStatus(
                runId: String,
                headers: Map<String, String>
            ): Response<AgentRun> {
                statusPolls++
                assertEquals("run-active-409", runId)
                return Response.success(
                    AgentRun(
                        ok = true,
                        runId = runId,
                        threadId = threadId,
                        status = "completed",
                        assistantMessageId = "asst-409-done",
                        assistantSeq = 2L,
                        structuredResponse = AgentStructuredResponse(summaryText = "Reconciled active run reply")
                    )
                )
            }
        }

        val (_, _, coordinator) = buildHarness(fakeApi)
        coordinator.startRun("check status", conversationId = threadId)

        assertEquals("409 RUN_IN_PROGRESS must NOT send a second /start", 1, startCalls)
        assertEquals("409 RUN_IN_PROGRESS must poll the active runId", 1, statusPolls)
        assertEquals(AgentRunStatus.COMPLETED, coordinator.state.value.status)
        assertEquals("Reconciled active run reply", coordinator.state.value.structuredResponse?.summaryText)
    }

    // -------------------------------------------------------------------------
    // Audit Verification Test 1: Fresh clientMessageId for every new message
    // -------------------------------------------------------------------------
    @Test
    fun auditTest01_freshClientMessageIdForEveryNewMessage() = runBlocking {
        val capturedRequests = mutableListOf<AgentStartRequest>()
        val serverThreadId = "a1111111-1111-4111-8111-111111111111"
        var seqCounter = 0L

        val fakeApi = object : BaseFakeAgentApiService() {
            override suspend fun startRun(
                request: AgentStartRequest,
                headers: Map<String, String>
            ): Response<AgentRun> {
                capturedRequests.add(request)
                val uSeq = ++seqCounter
                val aSeq = ++seqCounter
                return Response.success(
                    AgentRun(
                        ok = true,
                        runId = "run-audit1-${capturedRequests.size}",
                        threadId = serverThreadId,
                        status = "completed",
                        userMessageId = "u-$uSeq",
                        userSeq = uSeq,
                        clientMessageId = request.clientMessageId,
                        assistantMessageId = "a-$aSeq",
                        assistantSeq = aSeq,
                        assistantMessageStatus = "completed",
                        structuredResponse = AgentStructuredResponse(summaryText = "Answer ${capturedRequests.size}")
                    )
                )
            }
        }

        val (_, repository, coordinator) = buildHarness(fakeApi)
        coordinator.startNewConversation()
        coordinator.startRun("Message one")
        coordinator.startRun("Message two")
        coordinator.startRun("Message three")

        assertEquals(3, capturedRequests.size)
        val ids = capturedRequests.map { it.clientMessageId }
        ids.forEach { assertValidUuid(it) }
        assertEquals("Every new message must have a distinct UUID clientMessageId", 3, ids.toSet().size)
        assertNull("First message in new chat must have null threadId", capturedRequests[0].threadId)
        assertEquals(serverThreadId, capturedRequests[1].threadId)
        assertEquals(serverThreadId, capturedRequests[2].threadId)
        assertNull("No pending submission may remain after completion", repository.restorePendingSubmission())
    }

    // -------------------------------------------------------------------------
    // Audit Verification Test 2: Same clientMessageId and original request payload
    // on retry before server acceptance (preserving initialRequestThreadId)
    // -------------------------------------------------------------------------
    @Test
    fun auditTest02_sameClientMessageIdAndOriginalRequestPayloadOnRetryBeforeServerAcceptance() = runBlocking {
        val capturedRequests = mutableListOf<AgentStartRequest>()
        val serverThreadId = "a2222222-2222-4222-8222-222222222222"
        var attempt = 0

        val fakeApi = object : BaseFakeAgentApiService() {
            override suspend fun startRun(
                request: AgentStartRequest,
                headers: Map<String, String>
            ): Response<AgentRun> {
                capturedRequests.add(request)
                attempt++
                if (attempt == 1) {
                    throw SocketTimeoutException("Timeout before server acceptance")
                }
                return Response.success(
                    AgentRun(
                        ok = true,
                        runId = "run-audit2-ok",
                        threadId = serverThreadId,
                        status = "completed",
                        userMessageId = "u-audit2-1",
                        userSeq = 1L,
                        clientMessageId = request.clientMessageId,
                        assistantMessageId = "a-audit2-2",
                        assistantSeq = 2L,
                        assistantMessageStatus = "completed",
                        structuredResponse = AgentStructuredResponse(summaryText = "Retry succeeded")
                    )
                )
            }
        }

        val readyAttachment = AgentAttachment(
            id = "att-local-audit2",
            name = "receipt.png",
            mimeType = "image/png",
            remoteAttachmentId = "att-srv-audit2-1",
            uploadStatus = AgentAttachmentUploadStatus.READY.wireValue
        )

        val (_, repository, coordinator) = buildHarness(fakeApi)
        coordinator.startNewConversation()
        coordinator.startRun("Calculate tax from receipt", attachments = listOf(readyAttachment))

        assertEquals(AgentRunStatus.FAILED, coordinator.state.value.status)
        val pending = repository.restorePendingSubmission()
        assertNotNull("Pending submission must persist before server acceptance", pending)
        assertFalse("startAcceptedByServer must be false when /start timed out", pending!!.startAcceptedByServer)
        assertNull("initialRequestThreadId must remain null for a new chat", pending.initialRequestThreadId)

        // Retry the failed submission
        coordinator.retryLastOperation()

        assertEquals(2, capturedRequests.size)
        val firstReq = capturedRequests[0]
        val retryReq = capturedRequests[1]
        assertEquals("Retry must reuse the exact same clientMessageId", firstReq.clientMessageId, retryReq.clientMessageId)
        assertEquals("Retry must reuse the exact same prompt", firstReq.prompt, retryReq.prompt)
        assertEquals("Retry must reuse the exact same attachmentIds", firstReq.attachmentIds, retryReq.attachmentIds)
        assertEquals("Retry must preserve the original request threadId", firstReq.threadId, retryReq.threadId)
        assertEquals(AgentRunStatus.COMPLETED, coordinator.state.value.status)
        assertNull("Pending submission must be cleared after successful retry", repository.restorePendingSubmission())
    }

    // -------------------------------------------------------------------------
    // Audit Verification Test 3: No reuse of an accepted clientMessageId after execution failure
    // -------------------------------------------------------------------------
    @Test
    fun auditTest03_noReuseOfAcceptedClientMessageIdAfterExecutionFailure() = runBlocking {
        val capturedRequests = mutableListOf<AgentStartRequest>()
        val serverThreadId = "a3333333-3333-4333-8333-333333333333"
        var startCallCount = 0

        val fakeApi = object : BaseFakeAgentApiService() {
            override suspend fun startRun(
                request: AgentStartRequest,
                headers: Map<String, String>
            ): Response<AgentRun> {
                capturedRequests.add(request)
                startCallCount++
                return if (startCallCount == 1) {
                    // Server ACCEPTS /start (HTTP 200) and consumes request.clientMessageId
                    Response.success(
                        AgentRun(
                            ok = true,
                            runId = "run-audit3-1",
                            threadId = serverThreadId,
                            status = "planning",
                            userMessageId = "u-audit3-1",
                            userSeq = 1L,
                            clientMessageId = request.clientMessageId,
                            assistantMessageId = "a-audit3-1",
                            assistantSeq = 2L,
                            assistantMessageStatus = "running"
                        )
                    )
                } else {
                    // Retry after run failure must send a fresh clientMessageId in the confirmed threadId
                    Response.success(
                        AgentRun(
                            ok = true,
                            runId = "run-audit3-2",
                            threadId = serverThreadId,
                            status = "completed",
                            userMessageId = "u-audit3-2",
                            userSeq = 3L,
                            clientMessageId = request.clientMessageId,
                            assistantMessageId = "a-audit3-2",
                            assistantSeq = 4L,
                            assistantMessageStatus = "completed",
                            structuredResponse = AgentStructuredResponse(summaryText = "Completed on new run")
                        )
                    )
                }
            }

            override suspend fun getRunStatus(
                runId: String,
                headers: Map<String, String>
            ): Response<AgentRun> {
                // First run fails during backend execution after /start succeeded
                return Response.success(
                    AgentRun(
                        ok = true,
                        runId = runId,
                        threadId = serverThreadId,
                        status = "failed",
                        userMessageId = "u-audit3-1",
                        userSeq = 1L,
                        assistantMessageId = "a-audit3-1",
                        assistantSeq = 2L,
                        assistantMessageStatus = "failed",
                        errorMessage = "Model execution failed"
                    )
                )
            }
        }

        val (_, _, coordinator) = buildHarness(fakeApi)
        coordinator.startNewConversation()
        coordinator.startRun("Compute compound interest")

        assertEquals(AgentRunStatus.FAILED, coordinator.state.value.status)
        assertEquals(1, capturedRequests.size)
        val consumedClientMessageId = capturedRequests[0].clientMessageId

        // User taps Retry after the accepted run failed during polling
        coordinator.retryLastOperation()

        assertEquals(2, capturedRequests.size)
        val retryRequest = capturedRequests[1]
        assertValidUuid(retryRequest.clientMessageId)
        assertNotEquals(
            "Consumed clientMessageId from accepted /start must NEVER be reused on post-acceptance retry",
            consumedClientMessageId,
            retryRequest.clientMessageId
        )
        assertEquals(
            "Post-acceptance retry must target the confirmed server threadId",
            serverThreadId,
            retryRequest.threadId
        )
        assertEquals("Compute compound interest", retryRequest.prompt)
        assertEquals(AgentRunStatus.COMPLETED, coordinator.state.value.status)
        assertEquals(
            "Retry must reuse the single user bubble without duplicating user messages",
            1,
            coordinator.state.value.messages.count { it.role == "user" }
        )
        assertEquals(
            "Completed retry must have exactly one assistant message",
            1,
            coordinator.state.value.messages.count { it.role == "assistant" }
        )
    }

    // -------------------------------------------------------------------------
    // Audit Verification Test 4: First message creates and promotes exactly one thread
    // -------------------------------------------------------------------------
    @Test
    fun auditTest04_firstMessageCreatesAndPromotesExactlyOneThreadWithoutOrphanDrafts() = runBlocking {
        val serverThreadId = "a4444444-4444-4444-8444-444444444444"

        val fakeApi = object : BaseFakeAgentApiService() {
            override suspend fun startRun(
                request: AgentStartRequest,
                headers: Map<String, String>
            ): Response<AgentRun> {
                return Response.success(
                    AgentRun(
                        ok = true,
                        runId = "run-audit4-1",
                        threadId = serverThreadId,
                        status = "completed",
                        userMessageId = "u-audit4-1",
                        userSeq = 1L,
                        clientMessageId = request.clientMessageId,
                        assistantMessageId = "a-audit4-2",
                        assistantSeq = 2L,
                        assistantMessageStatus = "completed",
                        threadTitle = "Loan Amortization",
                        structuredResponse = AgentStructuredResponse(summaryText = "Amortization schedule ready.")
                    )
                )
            }
        }

        val (_, repository, coordinator) = buildHarness(fakeApi)
        coordinator.startNewConversation()
        coordinator.startRun("Build loan amortization schedule")
        coordinator.persistCurrentThreadToRoom()

        val roomThreads = repository.loadAllThreadsFromRoom()
        assertEquals("Exactly one thread must exist in Room after first message", 1, roomThreads.size)
        assertEquals(serverThreadId, roomThreads.first().conversationId)
        assertTrue(
            "Zero local_draft_* threads may remain in Room",
            roomThreads.none { it.conversationId.startsWith("local_draft_") }
        )
        val historyThreads = coordinator.state.value.conversationHistory
        assertEquals("Exactly one thread must exist in conversationHistory", 1, historyThreads.size)
        assertEquals(serverThreadId, historyThreads.first().conversationId)
    }

    // -------------------------------------------------------------------------
    // Audit Verification Test 5: Follow-up messages preserve threadId after navigation
    // -------------------------------------------------------------------------
    @Test
    fun auditTest05_followUpMessagesPreserveThreadIdAfterNavigationAndForegroundRecovery() = runBlocking {
        val threadA = "a5555555-1111-4111-8111-111111111111"
        val threadB = "a5555555-2222-4222-8222-222222222222"
        val capturedRequests = mutableListOf<AgentStartRequest>()

        val fakeApi = object : BaseFakeAgentApiService() {
            override suspend fun startRun(
                request: AgentStartRequest,
                headers: Map<String, String>
            ): Response<AgentRun> {
                capturedRequests.add(request)
                val targetThread = request.threadId ?: threadA
                return Response.success(
                    AgentRun(
                        ok = true,
                        runId = "run-audit5-${capturedRequests.size}",
                        threadId = targetThread,
                        status = "completed",
                        userMessageId = "u-audit5-${capturedRequests.size}",
                        userSeq = 3L,
                        clientMessageId = request.clientMessageId,
                        assistantMessageId = "a-audit5-${capturedRequests.size}",
                        assistantSeq = 4L,
                        assistantMessageStatus = "completed",
                        structuredResponse = AgentStructuredResponse(summaryText = "Reply in $targetThread")
                    )
                )
            }

            override suspend fun getThreadMessagesV12(
                mode: String,
                threadId: String,
                afterSeq: Long?,
                limit: Int,
                beforeCreatedAt: String?,
                beforeId: String?,
                headers: Map<String, String>
            ): Response<AgentThreadStatusResponse> {
                return Response.success(
                    AgentThreadStatusResponse(
                        ok = true,
                        mode = "messages",
                        threadId = threadId,
                        thread = AgentThreadMetadata(
                            id = threadId,
                            title = "Thread B",
                            createdAt = 1_700_000_000_000L,
                            updatedAt = 1_700_000_010_000L,
                            lastMessageAt = 1_700_000_010_000L
                        ),
                        messages = listOf(
                            AgentMessage(id = "b-u1", serverMessageId = "b-u1", seq = 1L, role = "user", content = "Hello B", status = "completed"),
                            AgentMessage(id = "b-a2", serverMessageId = "b-a2", seq = 2L, role = "assistant", content = "Hi from B", status = "completed")
                        )
                    )
                )
            }
        }

        val (_, _, coordinator) = buildHarness(fakeApi)
        // 1. Complete a run in Thread A
        coordinator.startNewConversation()
        coordinator.startRun("Start Thread A")
        assertEquals(threadA, coordinator.state.value.conversationId)

        // 2. Navigate to Thread B from history and simulate foreground recovery check
        coordinator.openAndSyncConversationThread(threadB)
        coordinator.recoverPendingOperation()
        assertEquals("Foreground recovery must not revert active thread to Thread A", threadB, coordinator.state.value.conversationId)

        // 3. Send follow-up message in Thread B
        coordinator.startRun("Follow up in Thread B")
        assertEquals(2, capturedRequests.size)
        assertEquals("Follow-up message must preserve Thread B's threadId", threadB, capturedRequests[1].threadId)
        assertEquals(threadB, coordinator.state.value.conversationId)
    }

    // -------------------------------------------------------------------------
    // Audit Verification Test 6: Opening history clears stale pending submissions
    // -------------------------------------------------------------------------
    @Test
    fun auditTest06_openingHistoryClearsStalePendingSubmissions() = runBlocking {
        val threadA = "a6666666-1111-4111-8111-111111111111"
        val threadB = "a6666666-2222-4222-8222-222222222222"
        val capturedRequests = mutableListOf<AgentStartRequest>()
        var failNextStart = true

        val fakeApi = object : BaseFakeAgentApiService() {
            override suspend fun startRun(
                request: AgentStartRequest,
                headers: Map<String, String>
            ): Response<AgentRun> {
                capturedRequests.add(request)
                if (failNextStart) {
                    throw SocketTimeoutException("Simulated timeout in Thread A")
                }
                return Response.success(
                    AgentRun(
                        ok = true,
                        runId = "run-audit6-b",
                        threadId = request.threadId ?: threadB,
                        status = "completed",
                        userMessageId = "u-b-3",
                        userSeq = 3L,
                        clientMessageId = request.clientMessageId,
                        assistantMessageId = "a-b-4",
                        assistantSeq = 4L,
                        assistantMessageStatus = "completed",
                        structuredResponse = AgentStructuredResponse(summaryText = "Reply in Thread B")
                    )
                )
            }

            override suspend fun getThreadMessagesV12(
                mode: String,
                threadId: String,
                afterSeq: Long?,
                limit: Int,
                beforeCreatedAt: String?,
                beforeId: String?,
                headers: Map<String, String>
            ): Response<AgentThreadStatusResponse> {
                return Response.success(
                    AgentThreadStatusResponse(
                        ok = true,
                        mode = "messages",
                        threadId = threadId,
                        thread = AgentThreadMetadata(
                            id = threadId,
                            title = "History Thread B",
                            createdAt = 1_700_000_000_000L,
                            updatedAt = 1_700_000_010_000L,
                            lastMessageAt = 1_700_000_010_000L
                        ),
                        messages = listOf(
                            AgentMessage(id = "b-1", serverMessageId = "b-1", seq = 1L, role = "user", content = "Existing B prompt", status = "completed"),
                            AgentMessage(id = "b-2", serverMessageId = "b-2", seq = 2L, role = "assistant", content = "Existing B answer", status = "completed")
                        )
                    )
                )
            }
        }

        val (_, repository, coordinator) = buildHarness(fakeApi)
        // 1. Fail a message in Thread A so a pending submission is persisted
        coordinator.startRun("Failed message in Thread A", conversationId = threadA)
        assertNotNull("Pending submission must exist after timeout in Thread A", repository.restorePendingSubmission())
        val staleClientId = capturedRequests.first().clientMessageId

        // 2. Open Thread B from History
        coordinator.openAndSyncConversationThread(threadB)
        assertNull("Opening a history thread must clear stale pending submissions", repository.restorePendingSubmission())
        assertEquals("Opening a history thread must never call /start", 1, capturedRequests.size)

        // 3. Send a new message in Thread B
        failNextStart = false
        coordinator.startRun("Fresh message in Thread B")
        assertEquals(2, capturedRequests.size)
        assertEquals(threadB, capturedRequests[1].threadId)
        assertNotEquals("Thread B message must not reuse Thread A's stale clientMessageId", staleClientId, capturedRequests[1].clientMessageId)
    }

    // -------------------------------------------------------------------------
    // Audit Verification Test 7: One user message and one assistant message per run
    // across /start, polling, and Room persistence, ordered strictly by seq
    // -------------------------------------------------------------------------
    @Test
    fun auditTest07_oneUserMessageAndOneAssistantMessagePerRunOrderedBySeq() = runBlocking {
        val serverThreadId = "a7777777-7777-4777-8777-777777777777"
        var pollCount = 0
        lateinit var coordinator: AgentRunCoordinator
        val assistantRowsObservedAtPoll = mutableListOf<List<AgentMessage>>()

        val fakeApi = object : BaseFakeAgentApiService() {
            override suspend fun startRun(
                request: AgentStartRequest,
                headers: Map<String, String>
            ): Response<AgentRun> {
                return Response.success(
                    AgentRun(
                        ok = true,
                        runId = "run-audit7-1",
                        threadId = serverThreadId,
                        status = "planning",
                        userMessageId = "srv-user-101",
                        userSeq = 1L,
                        clientMessageId = request.clientMessageId,
                        assistantMessageId = "srv-asst-102",
                        assistantSeq = 2L,
                        assistantMessageStatus = "running"
                    )
                )
            }

            override suspend fun getRunStatus(
                runId: String,
                headers: Map<String, String>
            ): Response<AgentRun> {
                pollCount++
                assistantRowsObservedAtPoll.add(
                    coordinator.state.value.messages.filter { it.role == "assistant" }
                )
                return if (pollCount == 1) {
                    Response.success(
                        AgentRun(
                            ok = true,
                            runId = runId,
                            threadId = serverThreadId,
                            status = "in_progress",
                            userMessageId = "srv-user-101",
                            userSeq = 1L,
                            assistantMessageId = "srv-asst-102",
                            assistantSeq = 2L,
                            assistantMessageStatus = "running",
                            outputText = "Calculating..."
                        )
                    )
                } else {
                    Response.success(
                        AgentRun(
                            ok = true,
                            runId = runId,
                            threadId = serverThreadId,
                            status = "completed",
                            userMessageId = "srv-user-101",
                            userSeq = 1L,
                            assistantMessageId = "srv-asst-102",
                            assistantSeq = 2L,
                            assistantMessageStatus = "completed",
                            structuredResponse = AgentStructuredResponse(summaryText = "Final calculated answer.")
                        )
                    )
                }
            }
        }

        val (_, repository, builtCoordinator) = buildHarness(fakeApi)
        coordinator = builtCoordinator
        coordinator.startNewConversation()
        coordinator.startRun("What is 25 * 48?")

        assertTrue(
            "The /start assistant placeholder must already exist before the first /status response",
            assistantRowsObservedAtPoll.firstOrNull().orEmpty().any {
                it.id == "srv-asst-102" && it.seq == 2L && it.status == "running"
            }
        )
        val inMemoryMessages = coordinator.state.value.messages
        assertEquals("In-memory state must have exactly 2 messages (1 user + 1 assistant)", 2, inMemoryMessages.size)
        val userMsg = inMemoryMessages[0]
        val asstMsg = inMemoryMessages[1]
        assertEquals("user", userMsg.role)
        assertEquals("srv-user-101", userMsg.id)
        assertEquals("srv-user-101", userMsg.serverMessageId)
        assertValidUuid(userMsg.clientMessageId)
        assertEquals("stableUiKey must stay pinned to clientMessageId", userMsg.clientMessageId, userMsg.stableUiKey)
        assertEquals(1L, userMsg.seq)

        assertEquals("assistant", asstMsg.role)
        assertEquals("srv-asst-102", asstMsg.id)
        assertEquals("srv-asst-102", asstMsg.serverMessageId)
        assertEquals(2L, asstMsg.seq)

        val roomThreads = repository.loadAllThreadsFromRoom()
        assertEquals(1, roomThreads.size)
        val roomMessages = roomThreads.first().messages
        assertEquals("Room must persist exactly 2 messages (1 user + 1 assistant)", 2, roomMessages.size)
        assertEquals(listOf("srv-user-101", "srv-asst-102"), roomMessages.map { it.id })
        assertEquals(listOf(1L, 2L), roomMessages.map { it.seq })
    }

    // -------------------------------------------------------------------------
    // Audit Verification Test 8: Cross-device synchronization works after
    // late authentication token hydration for the same accountId
    // -------------------------------------------------------------------------
    @Test
    fun auditTest08_crossDeviceSynchronizationWorksAfterLateAuthTokenHydration() = runBlocking {
        val accountId = "user-late-hydration-8"
        val remoteThreadId = "a8888888-8888-4888-8888-888888888888"
        var threadsSyncCalls = 0

        val fakeApi = object : BaseFakeAgentApiService() {
            override suspend fun getThreadsV12(
                mode: String,
                limit: Int,
                beforeUpdatedAt: String?,
                beforeId: String?,
                headers: Map<String, String>
            ): Response<AgentThreadsListResponse> {
                threadsSyncCalls++
                return Response.success(
                    AgentThreadsListResponse(
                        ok = true,
                        mode = "threads",
                        threads = listOf(
                            AgentThreadMetadata(
                                id = remoteThreadId,
                                title = "Synced From Another Device",
                                createdAt = 1_700_000_000_000L,
                                updatedAt = 1_700_000_090_000L,
                                lastMessageAt = 1_700_000_090_000L
                            )
                        )
                    )
                )
            }
        }

        // Start with an expired/unauthenticated session for accountId
        val tokenProvider = ConfigurableAgentSessionTokenProvider(
            initialState = AgentAuthSessionState.Expired(
                previousUserId = accountId,
                reason = "Token pending refresh"
            ),
            context = context
        )
        val apiClient = AgentApiClient(
            config = AgentConfig(maxIdempotentGetRetries = 0),
            tokenProvider = tokenProvider,
            apiServiceOverride = fakeApi
        )
        val repository = AgentRepository(
            apiClient = apiClient,
            appContext = context,
            agentChatDao = db.agentChatDao()
        )
        val coordinator = AgentRunCoordinator(
            repository = repository,
            toolExecutor = toolExecutor,
            pollIntervalMillis = 10L
        )

        assertFalse("Initially unauthenticated before token refresh", repository.isAuthenticatedCrossDeviceAccount())
        assertEquals(0, coordinator.state.value.conversationHistory.size)

        // Hydrate valid authenticated token for the same accountId
        tokenProvider.updateSession(
            AgentAuthSessionState.AuthenticatedUser(
                userId = accountId,
                email = "late@dexcalc.app",
                accessToken = "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9.late_jwt.sig",
                refreshToken = "refresh-late",
                expiresAtEpochMillis = System.currentTimeMillis() + 3_600_000L
            )
        )
        assertTrue("Account must now be authenticated for cross-device sync", repository.isAuthenticatedCrossDeviceAccount())

        // Notify coordinator of session change for the same accountId
        coordinator.onAccountSessionChanged(
            newAccountUserId = repository.currentAccountUserId(),
            isAuthenticatedAccount = repository.isAuthenticatedCrossDeviceAccount()
        )

        assertEquals("Late token hydration must trigger cross-device threads sync", 1, threadsSyncCalls)
        assertEquals(1, coordinator.state.value.conversationHistory.size)
        assertEquals(remoteThreadId, coordinator.state.value.conversationHistory.first().conversationId)
        assertEquals("Synced From Another Device", coordinator.state.value.conversationHistory.first().title)
    }
}

