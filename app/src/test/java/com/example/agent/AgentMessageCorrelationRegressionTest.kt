package com.example.agent

import android.content.Context
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.agent.auth.AgentAuthSessionState
import com.example.agent.auth.ConfigurableAgentSessionTokenProvider
import com.example.agent.config.AgentConfig
import com.example.agent.coordinator.AgentRunCoordinator
import com.example.agent.executor.AgentToolExecutor
import com.example.agent.model.AgentApproveRequest
import com.example.agent.model.AgentCancelRequest
import com.example.agent.model.AgentContinueRequest
import com.example.agent.model.AgentHealthResponse
import com.example.agent.model.AgentMessage
import com.example.agent.model.AgentMetricItem
import com.example.agent.model.AgentRun
import com.example.agent.model.AgentRunStatus
import com.example.agent.model.AgentSkillsResponse
import com.example.agent.model.AgentStartRequest
import com.example.agent.model.AgentStructuredResponse
import com.example.agent.model.AgentUiBlock
import com.example.agent.network.AgentApiClient
import com.example.agent.network.AgentApiService
import com.example.agent.repository.AgentRepository
import com.example.agent.ui.DexCalcAgentScreen
import com.example.data.db.DexCalcDatabase
import com.example.data.preferences.UserSettings
import com.example.data.repository.CalendarRepository
import com.example.data.repository.PlanRepository
import com.example.reminder.AndroidReminderScheduler
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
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
import java.util.UUID

/**
 * Regression test suite for DexCalc Agent message correlation, stale response isolation,
 * idempotency conflict handling, and single-render deduplication.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w412dp-h915dp-xxhdpi")
class AgentMessageCorrelationRegressionTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private lateinit var context: Context
    private lateinit var db: DexCalcDatabase
    private lateinit var toolExecutor: AgentToolExecutor
    private val moshi: Moshi = Moshi.Builder()
        .addLast(KotlinJsonAdapterFactory())
        .build()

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
        val calendarRepository = CalendarRepository(
            scheduleDao = db.scheduleDao(),
            planItemDao = db.planItemDao(),
            planDao = db.planDao(),
            savedCalculationDao = db.savedCalculationDao(),
            reminderScheduler = AndroidReminderScheduler(context)
        )
        toolExecutor = AgentToolExecutor(
            context = context,
            historyDao = db.historyDao(),
            savedCalculationDao = db.savedCalculationDao(),
            scheduleDao = db.scheduleDao(),
            planRepository = planRepository,
            calendarRepository = calendarRepository,
            userSettings = UserSettings(context)
        )
    }

    @After
    fun teardown() {
        db.close()
    }

    // 1. Two consecutive messages receive different valid UUID clientMessageIds (and keep them immutable)
    @Test
    fun test01_twoConsecutiveMessagesReceiveDistinctValidUuidClientMessageIds() = runBlocking {
        val capturedClientMessageIds = mutableListOf<String>()
        var turn = 0

        val coordinator = buildCoordinator(
            onStart = { req, _ ->
                turn++
                val cid = req.clientMessageId
                assertNotNull("clientMessageId must be present on /start", cid)
                capturedClientMessageIds.add(cid!!)
                Response.success(
                    AgentRun(
                        ok = true,
                        runId = "run_uuid_$turn",
                        threadId = "thread_uuid_1",
                        interactionId = "int_uuid_$turn",
                        status = "completed",
                        messages = listOf(
                            AgentMessage(id = "db_u_$turn", role = "user", content = req.prompt, clientMessageId = cid)
                        ),
                        structuredResponse = AgentStructuredResponse(summaryText = "Answer $turn")
                    )
                )
            }
        )

        coordinator.startRun("What is 10% of 500?")
        coordinator.startRun("What is 20% of 500?")

        assertEquals(2, capturedClientMessageIds.size)
        val id1 = capturedClientMessageIds[0]
        val id2 = capturedClientMessageIds[1]
        // Both must be valid canonical UUIDs and strictly distinct
        assertEquals(id1, UUID.fromString(id1).toString())
        assertEquals(id2, UUID.fromString(id2).toString())
        assertNotEquals("Consecutive messages must never reuse clientMessageId", id1, id2)

        val userMessages = coordinator.state.value.messages.filter { it.role == "user" }
        assertEquals(2, userMessages.size)
        // Server DB IDs must be stored separately without clobbering immutable clientMessageId
        assertEquals(id1, userMessages[0].clientMessageId)
        assertEquals("db_u_1", userMessages[0].serverMessageId)
        assertEquals(id2, userMessages[1].clientMessageId)
        assertEquals("db_u_2", userMessages[1].serverMessageId)
    }

    // 2. A retry of one message retains its original clientMessageId, avoids duplicates, and new msg gets fresh UUID
    @Test
    fun test02_retryRetainsOriginalClientMessageIdAndAvoidsDuplicateBubblesOrStaleAnswers() = runBlocking {
        val capturedRequests = mutableListOf<AgentStartRequest>()
        var failTurn2Once = true
        var startCall = 0

        val coordinator = buildCoordinator(
            onStart = { req, _ ->
                startCall++
                capturedRequests.add(req)
                when (startCall) {
                    1 -> Response.success(
                        AgentRun(
                            ok = true,
                            runId = "run_retry_t1",
                            threadId = "thread_retry_1",
                            interactionId = "int_retry_t1",
                            status = "completed",
                            messages = listOf(
                                AgentMessage(id = "db_u1", role = "user", content = req.prompt, clientMessageId = req.clientMessageId)
                            ),
                            structuredResponse = AgentStructuredResponse(summaryText = "Turn 1 settled answer")
                        )
                    )
                    2 -> {
                        if (failTurn2Once) {
                            failTurn2Once = false
                            throw IOException("Network dropped before response")
                        }
                        error("Unexpected call")
                    }
                    3 -> Response.success(
                        AgentRun(
                            ok = true,
                            runId = "run_retry_t2",
                            threadId = "thread_retry_1",
                            interactionId = "int_retry_t2",
                            status = "completed",
                            messages = listOf(
                                AgentMessage(id = "db_u1", role = "user", content = "Turn 1 prompt"),
                                AgentMessage(id = "db_a1", role = "assistant", content = "Turn 1 settled answer"),
                                AgentMessage(id = "db_u2", role = "user", content = req.prompt, clientMessageId = req.clientMessageId)
                            ),
                            structuredResponse = AgentStructuredResponse(summaryText = "Turn 2 retried answer")
                        )
                    )
                    else -> Response.success(
                        AgentRun(
                            ok = true,
                            runId = "run_retry_t3",
                            threadId = "thread_retry_1",
                            interactionId = "int_retry_t3",
                            status = "completed",
                            messages = listOf(
                                AgentMessage(id = "db_u1", role = "user", content = "Turn 1 prompt"),
                                AgentMessage(id = "db_a1", role = "assistant", content = "Turn 1 settled answer"),
                                AgentMessage(id = "db_u2", role = "user", content = "Turn 2 prompt"),
                                AgentMessage(id = "db_a2", role = "assistant", content = "Turn 2 retried answer"),
                                AgentMessage(id = "db_u3", role = "user", content = req.prompt, clientMessageId = req.clientMessageId)
                            ),
                            structuredResponse = AgentStructuredResponse(summaryText = "Turn 3 fresh answer")
                        )
                    )
                }
            }
        )

        // Turn 1 succeeds
        coordinator.startRun("Turn 1 prompt")
        assertEquals(AgentRunStatus.COMPLETED, coordinator.state.value.status)

        // Turn 2 fails with network error — must NOT display Turn 1's answer as Turn 2's response
        coordinator.startRun("Turn 2 prompt")
        assertEquals(AgentRunStatus.FAILED, coordinator.state.value.status)
        assertTrue(coordinator.state.value.isOfflineError)
        assertNull("Failed run must clear active structuredResponse", coordinator.state.value.structuredResponse)
        assertEquals(2, coordinator.state.value.messages.count { it.role == "user" })
        assertEquals(1, coordinator.state.value.messages.count { it.role == "assistant" })

        val turn2OriginalClientId = capturedRequests[1].clientMessageId
        assertNotNull(turn2OriginalClientId)
        assertEquals(turn2OriginalClientId, coordinator.state.value.activeClientMessageId)

        // Retry Turn 2 — MUST reuse exact original clientMessageId and NOT create a duplicate user message
        coordinator.retryLastOperation()
        assertEquals(AgentRunStatus.COMPLETED, coordinator.state.value.status)
        assertEquals(3, capturedRequests.size)
        assertEquals(
            "Retry of failed submission must retain exact original clientMessageId",
            turn2OriginalClientId,
            capturedRequests[2].clientMessageId
        )
        assertEquals(2, coordinator.state.value.messages.count { it.role == "user" })
        assertEquals(2, coordinator.state.value.messages.count { it.role == "assistant" })
        assertEquals("Turn 2 retried answer", coordinator.state.value.messages.last { it.role == "assistant" }.structuredResponse?.summaryText)

        // Turn 3 genuinely new message — MUST get a brand-new UUID
        coordinator.startRun("Turn 3 prompt")
        assertEquals(4, capturedRequests.size)
        val turn3ClientId = capturedRequests[3].clientMessageId
        assertNotNull(turn3ClientId)
        assertNotEquals(turn2OriginalClientId, turn3ClientId)
        assertNotEquals(capturedRequests[0].clientMessageId, turn3ClientId)
        assertEquals(3, coordinator.state.value.messages.count { it.role == "user" })
        assertEquals(3, coordinator.state.value.messages.count { it.role == "assistant" })
    }

    // 2b. Retry after network drop during /status polling resumes exact runId without a second /start or duplicate polling
    @Test
    fun test02b_retryAfterPollingNetworkFailureResumesExactRunIdWithoutDuplicateStartOrBubble() = runBlocking {
        var startCount = 0
        val polledRunIds = mutableListOf<String>()
        var shouldFailPoll = true

        val coordinator = buildCoordinator(
            pollIntervalMs = 2L,
            maxConsecutivePollNetworkFailures = 1,
            onStart = { req, _ ->
                startCount++
                Response.success(
                    AgentRun(
                        ok = true,
                        runId = "run_poll_resume_42",
                        threadId = "thread_poll_resume",
                        status = "in_progress",
                        messages = listOf(
                            AgentMessage(id = "db_u_pr", role = "user", content = req.prompt, clientMessageId = req.clientMessageId)
                        )
                    )
                )
            },
            onStatus = { runId, _ ->
                polledRunIds.add(runId)
                if (shouldFailPoll) {
                    throw IOException("Connection reset during status poll")
                }
                Response.success(
                    AgentRun(
                        ok = true,
                        runId = runId,
                        threadId = "thread_poll_resume",
                        status = "completed",
                        messages = listOf(
                            AgentMessage(id = "db_u_pr", role = "user", content = "Calculate mortgage")
                        ),
                        structuredResponse = AgentStructuredResponse(summaryText = "Monthly payment is **$2,140**.")
                    )
                )
            }
        )

        coordinator.startRun("Calculate mortgage")
        assertEquals(AgentRunStatus.FAILED, coordinator.state.value.status)
        assertTrue(coordinator.state.value.isOfflineError)
        assertEquals("run_poll_resume_42", coordinator.state.value.activeRunId)
        assertEquals(1, startCount)
        val pollsBeforeRetry = polledRunIds.size
        assertTrue(pollsBeforeRetry >= 1)

        shouldFailPoll = false
        coordinator.retryLastOperation()
        assertEquals(AgentRunStatus.COMPLETED, coordinator.state.value.status)
        assertEquals("Retrying after polling failure should resume polling rather than re-sending /start", 1, startCount)
        assertEquals(pollsBeforeRetry + 1, polledRunIds.size)
        assertTrue(polledRunIds.all { it == "run_poll_resume_42" })
        assertEquals(1, coordinator.state.value.messages.count { it.role == "user" })
        assertEquals(1, coordinator.state.value.messages.count { it.role == "assistant" })
        assertEquals("Monthly payment is **$2,140**.", coordinator.state.value.structuredResponse?.summaryText)
    }

    // 3a. HTTP 409 IDEMPOTENCY_KEY_REUSED_WITH_DIFFERENT_REQUEST surfaces error + diagnostics and never replays old answer
    @Test
    fun test03a_http409IdempotencyConflictSurfacesClearErrorAndNeverDisplaysPreviousAnswer() {
        val capturedIds = mutableListOf<String>()
        var call = 0

        val coordinator = buildCoordinator(
            onStart = { req, _ ->
                call++
                capturedIds.add(req.clientMessageId.orEmpty())
                when (call) {
                    1 -> Response.success(
                        AgentRun(
                            ok = true,
                            runId = "run_409_t1",
                            threadId = "thread_409",
                            status = "completed",
                            structuredResponse = AgentStructuredResponse(summaryText = "Previous Turn 1 answer")
                        )
                    )
                    2 -> Response.error(
                        409,
                        """{"ok":false,"error":{"code":"IDEMPOTENCY_KEY_REUSED_WITH_DIFFERENT_REQUEST","message":"clientMessageId was already used for a different request payload."}}"""
                            .toResponseBody("application/json".toMediaType())
                    )
                    else -> Response.success(
                        AgentRun(
                            ok = true,
                            runId = "run_409_t2_recovered",
                            threadId = "thread_409",
                            status = "completed",
                            structuredResponse = AgentStructuredResponse(summaryText = "Fresh Turn 2 answer after conflict")
                        )
                    )
                }
            }
        )

        composeTestRule.setContent {
            val scope = androidx.compose.runtime.rememberCoroutineScope()
            val state by coordinator.state.collectAsState()
            DexCalcAgentScreen(
                state = state,
                sessionState = AgentAuthSessionState.Unauthenticated,
                backendHealth = null,
                currentRoute = "ai_agent",
                onBackClick = {},
                onSendPrompt = { prompt, atts ->
                    scope.launch { coordinator.startRun(prompt, attachments = atts) }
                },
                onRetry = { scope.launch { coordinator.retryLastOperation() } },
                onCancelRun = { scope.launch { coordinator.cancelActiveRun() } },
                onStartNewConversation = { coordinator.startNewConversation() },
                onApproveRequest = { _, _ -> },
                onExecuteToolRequest = {},
                onNavigateTo = {}
            )
        }

        // Turn 1 succeeds
        composeTestRule.onNodeWithTag("agent_prompt_input").performTextInput("First prompt")
        composeTestRule.onNodeWithTag("agent_send_button").performClick()
        composeTestRule.waitUntil(timeoutMillis = 3_000L) {
            coordinator.state.value.status == AgentRunStatus.COMPLETED
        }
        composeTestRule.waitForIdle()

        // Turn 2 receives HTTP 409 IDEMPOTENCY_KEY_REUSED_WITH_DIFFERENT_REQUEST
        composeTestRule.onNodeWithTag("agent_prompt_input").performTextInput("Second different prompt")
        composeTestRule.onNodeWithTag("agent_send_button").performClick()
        composeTestRule.waitUntil(timeoutMillis = 3_000L) {
            coordinator.state.value.status == AgentRunStatus.FAILED
        }
        composeTestRule.waitForIdle()

        val failedState = coordinator.state.value
        assertEquals(AgentRunCoordinator.ERROR_CODE_IDEMPOTENCY_CONFLICT, failedState.errorCode)
        assertEquals(409, failedState.diagnostics.lastHttpStatusCode)
        assertEquals(AgentRunCoordinator.ERROR_CODE_IDEMPOTENCY_CONFLICT, failedState.diagnostics.lastErrorCode)
        assertEquals(
            "clientMessageId was already used for a different request payload.",
            failedState.diagnostics.lastErrorMessage
        )
        assertNull("Failed 409 run must never show previous structuredResponse", failedState.structuredResponse)
        assertNull("Failed 409 run must clear activeRunId", failedState.activeRunId)
        assertEquals("Turn 1 answer must NOT be duplicated onto Turn 2", 1, failedState.messages.count { it.role == "assistant" })
        assertEquals(2, failedState.messages.count { it.role == "user" })

        // UI displays the Request conflict card and backend error message
        composeTestRule.onNodeWithText("Request conflict").assertIsDisplayed()
        composeTestRule.onNodeWithText("clientMessageId was already used for a different request payload.").assertIsDisplayed()
        composeTestRule.onAllNodesWithText("Previous Turn 1 answer").assertCountEquals(1)

        // Tapping Retry after 409 allocates a fresh UUID and recovers without duplicating the user bubble
        composeTestRule.onNodeWithTag("agent_retry_button").performClick()
        composeTestRule.waitUntil(timeoutMillis = 3_000L) {
            coordinator.state.value.status == AgentRunStatus.COMPLETED
        }
        composeTestRule.waitForIdle()

        assertEquals(3, capturedIds.size)
        assertNotEquals("Retry after 409 conflict must mint a fresh UUID", capturedIds[1], capturedIds[2])
        assertEquals(2, coordinator.state.value.messages.count { it.role == "user" })
        assertEquals(2, coordinator.state.value.messages.count { it.role == "assistant" })
        composeTestRule.onNodeWithText("Fresh Turn 2 answer after conflict").assertIsDisplayed()
    }

    // 3b. Reusing a previous clientMessageId (or replaying a previous runId) for a different prompt CANNOT display the previous answer
    @Test
    fun test03b_reusingClientMessageIdForDifferentMessageCannotDisplayPreviousAnswer() = runBlocking {
        var firstClientId = ""
        val coordinator = buildCoordinator(
            onStart = { req, _ ->
                if (firstClientId.isEmpty()) {
                    firstClientId = req.clientMessageId.orEmpty()
                    Response.success(
                        AgentRun(
                            ok = true,
                            runId = "run_reused_id_1",
                            threadId = "thread_reused_id",
                            status = "completed",
                            structuredResponse = AgentStructuredResponse(summaryText = "Turn 1 private answer: $5,000")
                        )
                    )
                } else {
                    // Simulate a buggy backend silently replaying Turn 1's completed runId/answer for a different message
                    Response.success(
                        AgentRun(
                            ok = true,
                            runId = "run_reused_id_1",
                            threadId = "thread_reused_id",
                            status = "completed",
                            structuredResponse = AgentStructuredResponse(summaryText = "Turn 1 private answer: $5,000")
                        )
                    )
                }
            }
        )

        coordinator.startRun("First question about savings")
        assertEquals(AgentRunStatus.COMPLETED, coordinator.state.value.status)
        assertTrue(firstClientId.isNotBlank())

        // Even if a caller forcefully passes Turn 1's clientMessageId for a different prompt,
        // coordinator must refuse to display Turn 1's replayed answer
        coordinator.startRun(
            prompt = "Completely different mortgage question",
            reuseClientMessageId = firstClientId
        )

        val state = coordinator.state.value
        assertEquals(AgentRunStatus.FAILED, state.status)
        assertEquals(AgentRunCoordinator.ERROR_CODE_IDEMPOTENCY_CONFLICT, state.errorCode)
        assertNull(state.structuredResponse)
        assertEquals(1, state.messages.count { it.role == "assistant" })
        assertEquals("Turn 1 private answer: $5,000", state.messages.first { it.role == "assistant" }.structuredResponse?.summaryText)
    }

    // 4. Status polling uses the exact runId returned for each message and ignores mismatched runId responses
    @Test
    fun test04_statusPollingUsesExactRunIdPerMessageAndIgnoresMismatchedRunIdResponses() = runBlocking {
        val polledRunIds = mutableListOf<String>()
        var turn = 0
        var pollCallsForTurn2 = 0

        val coordinator = buildCoordinator(
            pollIntervalMs = 2L,
            onStart = { req, _ ->
                turn++
                Response.success(
                    AgentRun(
                        ok = true,
                        runId = "run_poll_turn_$turn",
                        threadId = "thread_poll_exact",
                        interactionId = "int_poll_turn_$turn",
                        status = "in_progress",
                        messages = listOf(
                            AgentMessage(id = "db_u_poll_$turn", role = "user", content = req.prompt, clientMessageId = req.clientMessageId)
                        )
                    )
                )
            },
            onStatus = { runId, _ ->
                polledRunIds.add(runId)
                if (runId == "run_poll_turn_1") {
                    Response.success(
                        AgentRun(
                            ok = true,
                            runId = "run_poll_turn_1",
                            threadId = "thread_poll_exact",
                            status = "completed",
                            structuredResponse = AgentStructuredResponse(summaryText = "Polled answer for message 1")
                        )
                    )
                } else {
                    pollCallsForTurn2++
                    if (pollCallsForTurn2 == 1) {
                        // First poll returns a stale/mismatched runId from Turn 1 -> MUST be ignored!
                        Response.success(
                            AgentRun(
                                ok = true,
                                runId = "run_poll_turn_1",
                                threadId = "thread_poll_exact",
                                status = "completed",
                                structuredResponse = AgentStructuredResponse(summaryText = "WRONG STALE TURN 1 ANSWER")
                            )
                        )
                    } else {
                        // Second poll returns the exact Turn 2 runId -> accepted!
                        Response.success(
                            AgentRun(
                                ok = true,
                                runId = "run_poll_turn_2",
                                threadId = "thread_poll_exact",
                                status = "completed",
                                structuredResponse = AgentStructuredResponse(summaryText = "Polled answer for message 2")
                            )
                        )
                    }
                }
            }
        )

        coordinator.startRun("First polled question")
        assertEquals(AgentRunStatus.COMPLETED, coordinator.state.value.status)
        assertEquals("run_poll_turn_1", coordinator.state.value.activeRunId)
        assertEquals("run_poll_turn_1", coordinator.state.value.diagnostics.lastPolledRunId)

        coordinator.startRun("Second polled question")
        assertEquals(AgentRunStatus.COMPLETED, coordinator.state.value.status)
        assertEquals("run_poll_turn_2", coordinator.state.value.activeRunId)
        assertEquals("run_poll_turn_2", coordinator.state.value.diagnostics.lastPolledRunId)

        // Exact runIds polled in sequence: Turn 1 polled run_poll_turn_1, Turn 2 polled run_poll_turn_2 (never run_poll_turn_1)
        assertEquals(listOf("run_poll_turn_1", "run_poll_turn_2", "run_poll_turn_2"), polledRunIds)
        assertTrue(
            "Mismatched runId poll response must be counted as ignored",
            coordinator.state.value.diagnostics.ignoredStaleResponsesCount >= 1
        )

        val assistantAnswers = coordinator.state.value.messages
            .filter { it.role == "assistant" }
            .map { it.structuredResponse?.summaryText }
        assertEquals(
            listOf("Polled answer for message 1", "Polled answer for message 2"),
            assistantAnswers
        )
        assertFalse(
            "Mismatched Turn 1 response must never appear in Turn 2 messages",
            assistantAnswers.any { it == "WRONG STALE TURN 1 ANSWER" }
        )
    }

    // 5. A previous run's delayed completion cannot overwrite a newer message's response
    @Test
    fun test05_previousRunDelayedCompletionCannotOverwriteNewerMessageResponse() = runBlocking {
        val turn1PollGate = CompletableDeferred<Unit>()
        val turn1PollStarted = CompletableDeferred<Unit>()
        var turn = 0

        val coordinator = buildCoordinator(
            pollIntervalMs = 2L,
            onStart = { req, _ ->
                turn++
                if (turn == 1) {
                    Response.success(
                        AgentRun(
                            ok = true,
                            runId = "run_slow_1",
                            threadId = "thread_race",
                            status = "in_progress",
                            messages = listOf(
                                AgentMessage(id = "db_u_race_1", role = "user", content = req.prompt, clientMessageId = req.clientMessageId)
                            )
                        )
                    )
                } else {
                    Response.success(
                        AgentRun(
                            ok = true,
                            runId = "run_fast_2",
                            threadId = "thread_race",
                            status = "completed",
                            messages = listOf(
                                AgentMessage(id = "db_u_race_1", role = "user", content = "Slow first question"),
                                AgentMessage(id = "db_u_race_2", role = "user", content = req.prompt, clientMessageId = req.clientMessageId)
                            ),
                            structuredResponse = AgentStructuredResponse(summaryText = "Correct answer for newer message 2")
                        )
                    )
                }
            },
            onStatus = { runId, _ ->
                if (runId == "run_slow_1") {
                    turn1PollStarted.complete(Unit)
                    turn1PollGate.await()
                    Response.success(
                        AgentRun(
                            ok = true,
                            runId = "run_slow_1",
                            threadId = "thread_race",
                            status = "completed",
                            structuredResponse = AgentStructuredResponse(summaryText = "OBSOLETE LATE TURN 1 ANSWER")
                        )
                    )
                } else {
                    Response.success(AgentRun(ok = true, runId = runId, status = "completed"))
                }
            }
        )

        // Start Turn 1 and wait until its status poll is actively suspended in flight
        val turn1Job = async { coordinator.startRun("Slow first question") }
        turn1PollStarted.await()

        // Cancel Turn 1 (marking it superseded) and submit Turn 2 while Turn 1's network poll is still pending
        coordinator.cancelActiveRun()
        coordinator.startRun("Fast newer question")

        assertEquals(AgentRunStatus.COMPLETED, coordinator.state.value.status)
        assertEquals("run_fast_2", coordinator.state.value.activeRunId)
        assertEquals("Correct answer for newer message 2", coordinator.state.value.structuredResponse?.summaryText)

        // Now release Turn 1's late/delayed poll completion!
        turn1PollGate.complete(Unit)
        turn1Job.await()

        // Turn 2's response and active run state MUST remain completely untouched
        assertEquals(AgentRunStatus.COMPLETED, coordinator.state.value.status)
        assertEquals("run_fast_2", coordinator.state.value.activeRunId)
        assertEquals("Correct answer for newer message 2", coordinator.state.value.structuredResponse?.summaryText)
        assertTrue(coordinator.state.value.diagnostics.ignoredStaleResponsesCount >= 1)

        val assistantTexts = coordinator.state.value.messages
            .filter { it.role == "assistant" }
            .map { it.structuredResponse?.summaryText ?: it.content }
        assertEquals(listOf("Correct answer for newer message 2"), assistantTexts)
    }

    // 6. structuredResponse and its legacy `assistant` alias (and /start + /status delivery) render ONLY ONCE
    @Test
    fun test06_structuredResponseAndAssistantAliasRenderOnlyOnce() {
        val rawBackendJson = """
            {
              "ok": true,
              "runId": "run_alias_dedupe",
              "threadId": "thread_alias_dedupe",
              "interactionId": "int_alias_dedupe",
              "status": "completed",
              "messages": [
                { "id": "db_u_alias", "role": "user", "content": "Show my ROI" }
              ],
              "structuredResponse": {
                "summaryText": "Your projected ROI is **18.4%** annually.",
                "blocks": [
                  {
                    "id": "blk_roi_metric",
                    "type": "metrics",
                    "metrics": [
                      { "label": "Annual ROI", "value": "18.4%" }
                    ]
                  }
                ]
              },
              "assistant": {
                "summaryText": "Your projected ROI is **18.4%** annually.",
                "blocks": [
                  {
                    "id": "blk_roi_metric",
                    "type": "metrics",
                    "metrics": [
                      { "label": "Annual ROI", "value": "18.4%" }
                    ]
                  }
                ]
              }
            }
        """.trimIndent()

        val parsedRun = requireNotNull(moshi.adapter(AgentRun::class.java).fromJson(rawBackendJson))
        assertNotNull("structuredResponse should parse", parsedRun.structuredResponse)
        assertNotNull("legacy assistant alias should parse", parsedRun.assistant)

        var pollCalled = false
        val coordinator = buildCoordinator(
            pollIntervalMs = 2L,
            onStart = { _, _ ->
                // First return in_progress WITH structuredResponse + assistant alias to simulate partial/early delivery
                Response.success(
                    parsedRun.copy(status = "in_progress")
                )
            },
            onStatus = { _, _ ->
                pollCalled = true
                // Then return completed WITH BOTH structuredResponse and assistant alias
                Response.success(parsedRun)
            }
        )

        composeTestRule.setContent {
            val scope = androidx.compose.runtime.rememberCoroutineScope()
            val state by coordinator.state.collectAsState()
            DexCalcAgentScreen(
                state = state,
                sessionState = AgentAuthSessionState.Unauthenticated,
                backendHealth = null,
                currentRoute = "ai_agent",
                onBackClick = {},
                onSendPrompt = { prompt, atts ->
                    scope.launch { coordinator.startRun(prompt, attachments = atts) }
                },
                onRetry = {},
                onCancelRun = {},
                onStartNewConversation = {},
                onApproveRequest = { _, _ -> },
                onExecuteToolRequest = {},
                onNavigateTo = {}
            )
        }

        composeTestRule.onNodeWithTag("agent_prompt_input").performTextInput("Show my ROI")
        composeTestRule.onNodeWithTag("agent_send_button").performClick()
        composeTestRule.waitUntil(timeoutMillis = 3_000L) {
            coordinator.state.value.status == AgentRunStatus.COMPLETED
        }
        composeTestRule.waitForIdle()

        assertTrue(pollCalled)
        assertEquals(1, coordinator.state.value.messages.count { it.role == "user" })
        assertEquals(1, coordinator.state.value.messages.count { it.role == "assistant" })
        // Rendered strictly once in Compose UI — neither structuredResponse+assistant nor start+status duplicates it
        composeTestRule.onAllNodesWithTag("agent_structured_response").assertCountEquals(1)
        composeTestRule.onAllNodesWithText("18.4%").assertCountEquals(1)
    }

    // 7. Two consecutive messages in the same conversation both receive their own correct answers (no one-message-behind lag)
    @Test
    fun test07_twoConsecutiveMessagesInSameConversationReceiveTheirOwnCorrectAnswers() {
        var turn = 0
        val coordinator = buildCoordinator(
            onStart = { req, _ ->
                turn++
                if (turn == 1) {
                    // Phases 0-6 backend contract: messages[] excludes current assistant reply; answer is in structuredResponse + assistant
                    val answer1 = AgentStructuredResponse(
                        summaryText = "Answer 1: 15% of $200 is **$30.00**.",
                        blocks = listOf(
                            AgentUiBlock(
                                id = "blk_t1",
                                type = "metrics",
                                metrics = listOf(AgentMetricItem(label = "Result 1", value = "$30.00"))
                            )
                        )
                    )
                    Response.success(
                        AgentRun(
                            ok = true,
                            runId = "run_conv_turn_1",
                            threadId = "thread_two_turns",
                            interactionId = "int_conv_1",
                            status = "completed",
                            messages = listOf(
                                AgentMessage(id = "db_u1", role = "user", content = req.prompt, clientMessageId = req.clientMessageId)
                            ),
                            structuredResponse = answer1,
                            assistant = answer1
                        )
                    )
                } else {
                    // Turn 2: backend returns historical [db_u1, db_a1, db_u2] (excluding Turn 2's assistant message)
                    // and returns Turn 2's answer in structuredResponse + assistant alias
                    assertEquals("thread_two_turns", req.conversationId)
                    val answer2 = AgentStructuredResponse(
                        summaryText = "Answer 2: 25% of $400 is **$100.00**.",
                        blocks = listOf(
                            AgentUiBlock(
                                id = "blk_t2",
                                type = "metrics",
                                metrics = listOf(AgentMetricItem(label = "Result 2", value = "$100.00"))
                            )
                        )
                    )
                    Response.success(
                        AgentRun(
                            ok = true,
                            runId = "run_conv_turn_2",
                            threadId = "thread_two_turns",
                            interactionId = "int_conv_2",
                            status = "completed",
                            messages = listOf(
                                AgentMessage(id = "db_u1", role = "user", content = "What is 15% of 200?"),
                                AgentMessage(id = "db_a1", role = "assistant", content = "Answer 1: 15% of $200 is **$30.00**."),
                                AgentMessage(id = "db_u2", role = "user", content = req.prompt, clientMessageId = req.clientMessageId)
                            ),
                            structuredResponse = answer2,
                            assistant = answer2
                        )
                    )
                }
            }
        )

        composeTestRule.setContent {
            val scope = androidx.compose.runtime.rememberCoroutineScope()
            val state by coordinator.state.collectAsState()
            DexCalcAgentScreen(
                state = state,
                sessionState = AgentAuthSessionState.Unauthenticated,
                backendHealth = null,
                currentRoute = "ai_agent",
                onBackClick = {},
                onSendPrompt = { prompt, atts ->
                    scope.launch { coordinator.startRun(prompt, attachments = atts) }
                },
                onRetry = {},
                onCancelRun = {},
                onStartNewConversation = {},
                onApproveRequest = { _, _ -> },
                onExecuteToolRequest = {},
                onNavigateTo = {}
            )
        }

        // Send Message 1
        composeTestRule.onNodeWithTag("agent_prompt_input").performTextInput("What is 15% of 200?")
        composeTestRule.onNodeWithTag("agent_send_button").performClick()
        composeTestRule.waitUntil(timeoutMillis = 3_000L) {
            coordinator.state.value.status == AgentRunStatus.COMPLETED &&
                coordinator.state.value.activeRunId == "run_conv_turn_1"
        }
        composeTestRule.waitForIdle()

        assertEquals(2, coordinator.state.value.messages.size)
        composeTestRule.onAllNodesWithText("$30.00").assertCountEquals(1)

        // Send Message 2 in the exact same conversation
        composeTestRule.onNodeWithTag("agent_prompt_input").performTextInput("What is 25% of 400?")
        composeTestRule.onNodeWithTag("agent_send_button").performClick()
        composeTestRule.waitUntil(timeoutMillis = 3_000L) {
            coordinator.state.value.status == AgentRunStatus.COMPLETED &&
                coordinator.state.value.activeRunId == "run_conv_turn_2"
        }
        composeTestRule.waitForIdle()

        val msgs = coordinator.state.value.messages
        assertEquals("Conversation must have [U1, A1, U2, A2]", 4, msgs.size)
        assertEquals(listOf("user", "assistant", "user", "assistant"), msgs.map { it.role })
        assertEquals("What is 15% of 200?", msgs[0].content)
        assertEquals("Answer 1: 15% of $200 is **$30.00**.", msgs[1].structuredResponse?.summaryText)
        assertEquals("run_conv_turn_1", msgs[1].turnRunId)
        assertEquals("What is 25% of 400?", msgs[2].content)
        assertEquals("Answer 2: 25% of $400 is **$100.00**.", msgs[3].structuredResponse?.summaryText)
        assertEquals("run_conv_turn_2", msgs[3].turnRunId)

        // Both structured responses rendered exactly once each in UI (no duplicate, no one-message-behind lag)
        composeTestRule.onAllNodesWithTag("agent_structured_response").assertCountEquals(2)
        composeTestRule.onAllNodesWithText("$30.00").assertCountEquals(1)
        composeTestRule.onAllNodesWithText("$100.00").assertCountEquals(1)
    }

    private fun buildCoordinator(
        monotonicClock: () -> Long = { android.os.SystemClock.elapsedRealtime() },
        pollIntervalMs: Long = 5L,
        maxConsecutivePollNetworkFailures: Int = Int.MAX_VALUE,
        onStart: suspend (AgentStartRequest, Map<String, String>) -> Response<AgentRun>,
        onContinue: suspend (AgentContinueRequest, Map<String, String>) -> Response<AgentRun> = { req, _ ->
            Response.success(AgentRun(ok = true, runId = req.runId, status = "completed"))
        },
        onApprove: suspend (AgentApproveRequest, Map<String, String>) -> Response<AgentRun> = { req, _ ->
            Response.success(AgentRun(ok = true, runId = req.runId, status = "completed"))
        },
        onStatus: suspend (String, Map<String, String>) -> Response<AgentRun> = { runId, _ ->
            Response.success(AgentRun(ok = true, runId = runId, status = "completed"))
        }
    ): AgentRunCoordinator {
        val tokenProvider = ConfigurableAgentSessionTokenProvider(
            initialState = AgentAuthSessionState.AuthenticatedUser(
                userId = "user_corr_test",
                email = "corr@dexcalc.app",
                accessToken = "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9.valid_jwt.sig",
                refreshToken = "refresh_valid",
                expiresAtEpochMillis = System.currentTimeMillis() + 3_600_000L
            ),
            context = context
        )
        val service = object : BaseFakeAgentApiService() {
            override suspend fun getHealth(headers: Map<String, String>) =
                Response.success(AgentHealthResponse(ok = true, status = "ok", environment = "production"))
            override suspend fun getSkills(headers: Map<String, String>) =
                Response.success(AgentSkillsResponse(ok = true))
            override suspend fun startRun(request: AgentStartRequest, headers: Map<String, String>) =
                onStart(request, headers)
            override suspend fun continueRun(request: AgentContinueRequest, headers: Map<String, String>) =
                onContinue(request, headers)
            override suspend fun approveAction(request: AgentApproveRequest, headers: Map<String, String>) =
                onApprove(request, headers)
            override suspend fun cancelRun(request: AgentCancelRequest, headers: Map<String, String>) =
                Response.success(AgentRun(ok = true, runId = request.runId, status = "cancelled"))
            override suspend fun getRunStatus(runId: String, headers: Map<String, String>) =
                onStatus(runId, headers)
        }
        val apiClient = AgentApiClient(
            config = AgentConfig(),
            tokenProvider = tokenProvider,
            apiServiceOverride = service
        )
        val repository = AgentRepository(apiClient = apiClient, context = context)
        return AgentRunCoordinator(
            repository = repository,
            toolExecutor = toolExecutor,
            monotonicClockMillis = monotonicClock,
            pollIntervalMillis = pollIntervalMs,
            maxConsecutivePollNetworkFailures = maxConsecutivePollNetworkFailures
        )
    }
}
