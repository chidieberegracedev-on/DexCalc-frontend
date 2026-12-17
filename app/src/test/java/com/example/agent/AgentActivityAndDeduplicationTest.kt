package com.example.agent

import android.content.Context
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.filter
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.agent.auth.AgentAuthSessionState
import com.example.agent.auth.ConfigurableAgentSessionTokenProvider
import com.example.agent.config.AgentConfig
import com.example.agent.coordinator.AgentActivityFormatter
import com.example.agent.coordinator.AgentRunCoordinator
import com.example.agent.executor.AgentToolExecutor
import com.example.agent.model.AgentApproveRequest
import com.example.agent.model.AgentCancelRequest
import com.example.agent.model.AgentContinueRequest
import com.example.agent.model.AgentEvent
import com.example.agent.model.AgentHealthResponse
import com.example.agent.model.AgentMessage
import com.example.agent.model.AgentMetricItem
import com.example.agent.model.AgentRun
import com.example.agent.model.AgentRunStatus
import com.example.agent.model.AgentSkillsResponse
import com.example.agent.model.AgentStartRequest
import com.example.agent.model.AgentStructuredResponse
import com.example.agent.model.AgentToolRequest
import com.example.agent.model.AgentUiBlock
import com.example.agent.network.AgentApiClient
import com.example.agent.network.AgentApiService
import com.example.agent.repository.AgentRepository
import com.example.agent.ui.AgentProgressTimeline
import com.example.agent.ui.DexCalcAgentScreen
import com.example.data.db.DexCalcDatabase
import com.example.data.preferences.UserSettings
import com.example.data.repository.CalendarRepository
import com.example.data.repository.PlanRepository
import com.example.reminder.AndroidReminderScheduler
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import retrofit2.Response
import java.io.IOException

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w412dp-h915dp-xxhdpi")
class AgentActivityAndDeduplicationTest {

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

    // 1. Single user message bubble + Reconciliation with differing server ID
    @Test
    fun test01_singleUserMessageBubbleEvenWhenBackendReturnsDifferentUserMessageId() = runBlocking {
        val coordinator = buildCoordinator(
            onStart = { _, _ ->
                Response.success(
                    AgentRun(
                        ok = true,
                        runId = "run_single_u1",
                        conversationId = "conv_single_u1",
                        status = "completed",
                        messages = listOf(
                            AgentMessage(id = "server_user_id_99", role = "user", content = "Project my savings"),
                            AgentMessage(id = "server_asst_id_99", role = "assistant", content = "Here is your savings summary.")
                        ),
                        structuredResponse = AgentStructuredResponse(
                            summaryText = "Your balance reaches **$120,000**."
                        )
                    )
                )
            }
        )

        coordinator.startRun("Project my savings")

        val userMessages = coordinator.state.value.messages.filter { it.role == "user" }
        val assistantMessages = coordinator.state.value.messages.filter { it.role == "assistant" }
        assertEquals("Exactly 1 user message must exist", 1, userMessages.size)
        assertEquals("Exactly 1 assistant message must exist", 1, assistantMessages.size)
        assertEquals("Project my savings", userMessages.first().content)
        assertTrue(userMessages.first().id.startsWith("msg_user_"))
    }

    // 2. Rapid repeated tap prevention for in-flight submission
    @Test
    fun test02_rapidRepeatedTapWhileInFlightDoesNotDuplicateSubmission() = runBlocking {
        val gate = CompletableDeferred<Unit>()
        var startInvocationCount = 0
        val coordinator = buildCoordinator(
            onStart = { _, _ ->
                startInvocationCount++
                gate.await()
                Response.success(
                    AgentRun(
                        ok = true,
                        runId = "run_dbl_tap",
                        status = "completed",
                        structuredResponse = AgentStructuredResponse(summaryText = "Done")
                    )
                )
            }
        )

        val firstJob = async { coordinator.startRun("work") }
        delay(20)
        // Simulate rapid duplicate tap while first run is in flight
        val secondJob = async { coordinator.startRun("work") }
        delay(20)
        gate.complete(Unit)
        firstJob.await()
        secondJob.await()

        assertEquals("Rapid double-tap must call /start only once", 1, startInvocationCount)
        assertEquals(1, coordinator.state.value.messages.count { it.role == "user" })
    }

    // 3. Two separate intentional submissions with identical text produce 2 distinct user messages
    @Test
    fun test03_separateIntentionalSubmissionsWithIdenticalTextAreBothPreserved() = runBlocking {
        var callNumber = 0
        val coordinator = buildCoordinator(
            onStart = { _, _ ->
                callNumber++
                Response.success(
                    AgentRun(
                        ok = true,
                        runId = "run_repeat_$callNumber",
                        conversationId = "conv_repeat",
                        status = "completed",
                        messages = listOf(
                            AgentMessage(id = "srv_u_$callNumber", role = "user", content = "work"),
                            AgentMessage(id = "srv_a_$callNumber", role = "assistant", content = "Result #$callNumber")
                        ),
                        structuredResponse = AgentStructuredResponse(summaryText = "Result #$callNumber")
                    )
                )
            }
        )

        coordinator.startRun("work")
        coordinator.startRun("work")

        val userMessages = coordinator.state.value.messages.filter { it.role == "user" }
        val assistantMessages = coordinator.state.value.messages.filter { it.role == "assistant" }
        assertEquals("Both intentional submissions must be preserved", 2, userMessages.size)
        assertEquals("Both assistant answers must be preserved", 2, assistantMessages.size)
        assertNotEquals(userMessages[0].id, userMessages[1].id)
    }

    // 4. Multi-turn isolation: Turn 1 structuredResponse does NOT bleed into Turn 2
    @Test
    fun test04_multiTurnStartClearsPreviousTurnStructuredResponseAndEvents() = runBlocking {
        var turn = 0
        val secondGate = CompletableDeferred<Unit>()
        val coordinator = buildCoordinator(
            onStart = { _, _ ->
                turn++
                if (turn == 1) {
                    Response.success(
                        AgentRun(
                            ok = true,
                            runId = "run_t1",
                            conversationId = "conv_mt",
                            status = "completed",
                            events = listOf(AgentEvent(id = "e_t1", type = "tool_completed", title = "Read Salary history")),
                            structuredResponse = AgentStructuredResponse(summaryText = "Turn 1 answer")
                        )
                    )
                } else {
                    secondGate.await()
                    Response.success(
                        AgentRun(
                            ok = true,
                            runId = "run_t2",
                            conversationId = "conv_mt",
                            status = "completed",
                            events = listOf(AgentEvent(id = "e_t2", type = "tool_completed", title = "Checked Tax rules")),
                            structuredResponse = AgentStructuredResponse(summaryText = "Turn 2 answer")
                        )
                    )
                }
            }
        )

        coordinator.startRun("First question")
        assertEquals("Turn 1 answer", coordinator.state.value.structuredResponse?.summaryText)

        val turn2Job = async { coordinator.startRun("Second question") }
        delay(20)
        // While turn 2 is in flight, Turn 1's active events & structuredResponse must not pollute active turn state
        assertNull(coordinator.state.value.structuredResponse)
        assertTrue(coordinator.state.value.events.isEmpty())
        assertEquals(AgentRunStatus.PLANNING, coordinator.state.value.status)

        secondGate.complete(Unit)
        turn2Job.await()

        assertEquals(4, coordinator.state.value.messages.size)
        val assistantMsgs = coordinator.state.value.messages.filter { it.role == "assistant" }
        assertEquals("Turn 1 answer", assistantMsgs[0].structuredResponse?.summaryText)
        assertEquals("Turn 2 answer", assistantMsgs[1].structuredResponse?.summaryText)
        assertEquals(listOf("Read Salary history"), assistantMsgs[0].completedSteps)
        assertEquals(listOf("Checked Tax rules"), assistantMsgs[1].completedSteps)
    }

    // 5. Initial "Thinking…" state never falls back to "Working on that..."
    @Test
    fun test05_initialThinkingLabelNeverShowsWorkingOnThat() {
        val label = AgentActivityFormatter.formatActiveLabel(
            events = emptyList(),
            status = AgentRunStatus.PLANNING
        )
        assertEquals("Thinking…", label)

        val suppressedPlaceholder = AgentActivityFormatter.formatActiveLabel(
            events = listOf(AgentEvent(id = "e_placeholder", type = "planning", title = "Working on that...")),
            status = AgentRunStatus.PLANNING
        )
        assertEquals("Thinking…", suppressedPlaceholder)
    }

    // 6. Contextual activity formatting hides raw tool IDs & builds crisp compound period labels
    @Test
    fun test06_contextualActivityFormatterTranslatesToolsWithoutExposingRawToolIds() {
        val historyReq = AgentToolRequest(
            requestId = "req_h",
            toolId = "history.search",
            arguments = mapOf("calculatorId" to "SALARY")
        )
        assertEquals("Reading your latest Salary result…", AgentActivityFormatter.describeToolInvocation(historyReq, isCompleted = false))
        assertEquals("Read your latest Salary result", AgentActivityFormatter.describeToolInvocation(historyReq, isCompleted = true))

        val compoundReq = AgentToolRequest(
            requestId = "req_c",
            toolId = "calc.run",
            arguments = mapOf(
                "calculatorId" to "COMPOUND",
                "inputs" to mapOf("principal" to 12000.0, "years" to 10, "compoundingFrequency" to 12)
            )
        )
        assertEquals("Running 120 monthly periods…", AgentActivityFormatter.describeToolInvocation(compoundReq, isCompleted = false))
        assertEquals("Ran 120 monthly periods", AgentActivityFormatter.describeToolInvocation(compoundReq, isCompleted = true))

        // Backend raw tool ID event sanitization
        val leakedEvent = AgentEvent(
            id = "e_raw",
            type = "tool_started",
            toolId = "calc.run",
            title = "Running calc.run with inputs"
        )
        val formatted = AgentActivityFormatter.formatEventLabel(leakedEvent, forCompletedChecklist = false)
        assertFalse("Must never expose raw calc.run ID", formatted.orEmpty().contains("calc.run"))
    }

    // 7. Polling non-terminal asynchronous backend status updates live events & monotonic duration
    @Test
    fun test07_nonTerminalBackendRunPollsUntilCompletionAndRecordsMonotonicDuration() = runBlocking {
        var nowMs = 10_000L
        var pollCount = 0
        val coordinator = buildCoordinator(
            monotonicClock = { nowMs },
            pollIntervalMs = 1L,
            onStart = { _, _ ->
                nowMs += 1_500L
                Response.success(
                    AgentRun(
                        ok = true,
                        runId = "run_async_poll",
                        conversationId = "conv_async",
                        status = "planning",
                        events = listOf(
                            AgentEvent(id = "ep_1", runId = "run_async_poll", type = "skill_loaded", skillId = "compound", title = "Choosing Compound Interest")
                        )
                    )
                )
            },
            onStatus = { runId, _ ->
                pollCount++
                if (pollCount == 1) {
                    nowMs += 1_500L
                    Response.success(
                        AgentRun(
                            ok = true,
                            runId = runId,
                            conversationId = "conv_async",
                            status = "in_progress",
                            events = listOf(
                                AgentEvent(id = "ep_2", runId = runId, type = "tool_started", toolId = "calc.run", title = "Running 120 monthly periods")
                            )
                        )
                    )
                } else {
                    nowMs += 2_000L // Total monotonic elapsed = 5,000ms -> 5s
                    Response.success(
                        AgentRun(
                            ok = true,
                            runId = runId,
                            conversationId = "conv_async",
                            status = "completed",
                            events = listOf(
                                AgentEvent(id = "ep_3", runId = runId, type = "tool_completed", title = "Building the projection")
                            ),
                            structuredResponse = AgentStructuredResponse(summaryText = "Your 10-year projection is **$225,840**.")
                        )
                    )
                }
            }
        )

        coordinator.startRun("work")

        assertEquals(2, pollCount)
        assertEquals(AgentRunStatus.COMPLETED, coordinator.state.value.status)
        assertEquals(5, coordinator.state.value.elapsedSeconds)
        assertEquals(
            listOf("Choosing Compound Interest", "Running 120 monthly periods", "Building the projection"),
            coordinator.state.value.messages.last { it.role == "assistant" }.completedSteps
        )
    }

    // 8. Immediate cancellation stops active run even before runId is assigned & never shows green checkmarks
    @Test
    fun test08_cancelImmediateBeforeRunIdHaltsThinkingAndNeverShowsThoughtForNs() = runBlocking {
        val gate = CompletableDeferred<Unit>()
        val coordinator = buildCoordinator(
            onStart = { _, _ ->
                gate.await()
                Response.success(
                    AgentRun(
                        ok = true,
                        runId = "late_run",
                        status = "completed",
                        structuredResponse = AgentStructuredResponse(summaryText = "Should be ignored after cancel")
                    )
                )
            }
        )

        val runJob = launch { coordinator.startRun("work") }
        delay(20)
        assertEquals(AgentRunStatus.PLANNING, coordinator.state.value.status)

        coordinator.cancelActiveRun()
        assertEquals(AgentRunStatus.CANCELLED, coordinator.state.value.status)
        assertNull(coordinator.state.value.elapsedSeconds)

        // Late network completion must NOT revive or overwrite cancelled state
        gate.complete(Unit)
        runJob.join()
        assertEquals(AgentRunStatus.CANCELLED, coordinator.state.value.status)
        assertNull(coordinator.state.value.structuredResponse)
    }

    // 9. Retry after offline failure keeps single user bubble without duplication
    @Test
    fun test09_retryAfterInitialNetworkFailureKeepsSingleUserBubble() = runBlocking {
        var shouldFail = true
        val coordinator = buildCoordinator(
            onStart = { _, _ ->
                if (shouldFail) throw IOException("Offline")
                Response.success(
                    AgentRun(
                        ok = true,
                        runId = "run_retry_ok",
                        status = "completed",
                        messages = listOf(
                            AgentMessage(id = "srv_u_retry", role = "user", content = "Check tax"),
                            AgentMessage(id = "srv_a_retry", role = "assistant", content = "Tax calculated.")
                        ),
                        structuredResponse = AgentStructuredResponse(summaryText = "Estimated tax: **$1,240**.")
                    )
                )
            }
        )

        coordinator.startRun("Check tax")
        assertEquals(AgentRunStatus.FAILED, coordinator.state.value.status)
        assertEquals(1, coordinator.state.value.messages.count { it.role == "user" })

        shouldFail = false
        coordinator.retryLastOperation()
        assertEquals(AgentRunStatus.COMPLETED, coordinator.state.value.status)
        assertEquals(1, coordinator.state.value.messages.count { it.role == "user" })
        assertEquals(1, coordinator.state.value.messages.count { it.role == "assistant" })
    }

    // 10. Snapshot recovery & polling unfinished run does not duplicate messages
    @Test
    fun test10_snapshotRecoveryAndStatusPollNeverDuplicateMessages() = runBlocking {
        val runSnapshot = AgentRun(
            ok = true,
            runId = "run_recover_1",
            conversationId = "conv_recover_1",
            status = "in_progress",
            messages = listOf(
                AgentMessage(id = "u_rec_1", role = "user", content = "Project retirement")
            ),
            events = listOf(
                AgentEvent(id = "ev_rec_1", runId = "run_recover_1", type = "tool_started", title = "Reading saved calculation")
            )
        )

        val coordinator = buildCoordinator(
            onStart = { _, _ -> Response.success(runSnapshot) },
            onStatus = { runId, _ ->
                Response.success(
                    AgentRun(
                        ok = true,
                        runId = runId,
                        conversationId = "conv_recover_1",
                        status = "completed",
                        messages = listOf(
                            AgentMessage(id = "u_rec_1", role = "user", content = "Project retirement"),
                            AgentMessage(id = "a_rec_1", role = "assistant", content = "Retirement plan ready.")
                        ),
                        events = listOf(
                            AgentEvent(id = "ev_rec_1", runId = runId, type = "tool_started", title = "Reading saved calculation"),
                            AgentEvent(id = "ev_rec_2", runId = runId, type = "tool_completed", title = "Built retirement projection")
                        ),
                        structuredResponse = AgentStructuredResponse(summaryText = "Your retirement target is **$850,000**.")
                    )
                )
            }
        )

        // Persist snapshot manually and simulate cold recovery
        val tokenProvider = ConfigurableAgentSessionTokenProvider(
            initialState = AgentAuthSessionState.AuthenticatedUser(
                userId = "user_test",
                email = "test@dexcalc.app",
                accessToken = "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9.valid.sig",
                refreshToken = "refresh_valid",
                expiresAtEpochMillis = System.currentTimeMillis() + 3_600_000L
            ),
            context = context
        )
        val repo = AgentRepository(
            apiClient = AgentApiClient(config = AgentConfig(), tokenProvider = tokenProvider),
            context = context
        )
        repo.persistRunSnapshot(runSnapshot)

        coordinator.recoverPendingOperation()

        assertEquals(AgentRunStatus.COMPLETED, coordinator.state.value.status)
        assertEquals(1, coordinator.state.value.messages.count { it.role == "user" })
        assertEquals(1, coordinator.state.value.messages.count { it.role == "assistant" })
    }

    // 11. Failed/cancelled steps excluded from completedSteps checklist
    @Test
    fun test11_failedAndCancelledEventsNeverAppearInCompletedChecklist() {
        val steps = AgentActivityFormatter.buildCompletedSteps(
            listOf(
                AgentEvent(id = "1", type = "tool_started", toolRequestId = "t1", title = "Reading your latest Salary result"),
                AgentEvent(id = "2", type = "tool_completed", toolRequestId = "t1", title = "Read your latest Salary result"),
                AgentEvent(id = "3", type = "tool_started", toolRequestId = "t2", title = "Creating reminder"),
                AgentEvent(id = "4", type = "failed", toolRequestId = "t2", title = "Failed reminder"),
                AgentEvent(id = "5", type = "cancelled", title = "Run cancelled")
            )
        )
        assertEquals(listOf("Read your latest Salary result"), steps)
    }

    // 12. Compose UI: Initial Thinking row, Cancel tap, and Expand/Collapse "Thought for 5s"
    @Test
    fun test12_composeUiThinkingExpandCollapseAndSingleAssistantRendering() {
        composeTestRule.setContent {
            AgentProgressTimeline(
                events = listOf(
                    AgentEvent(id = "c1", type = "tool_completed", title = "Reading your latest Salary result"),
                    AgentEvent(id = "c2", type = "tool_completed", title = "Choosing Compound Interest"),
                    AgentEvent(id = "c3", type = "tool_completed", title = "Running 120 monthly periods"),
                    AgentEvent(id = "c4", type = "tool_completed", title = "Building the projection")
                ),
                status = AgentRunStatus.COMPLETED,
                elapsedSeconds = 5,
                summaryKey = "ui_test_1"
            )
        }

        // Collapsed by default: "Thought for 5s" visible, step rows NOT visible yet
        composeTestRule.onNodeWithText("Thought for 5s").assertIsDisplayed()
        composeTestRule.onAllNodesWithText("Reading your latest Salary result").assertCountEquals(0)

        // Tap to open the slide-up Summary panel -> all 4 concise steps become visible
        composeTestRule.onNodeWithTag("agent_thought_summary_toggle").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Reading your latest Salary result").assertIsDisplayed()
        composeTestRule.onNodeWithText("Choosing Compound Interest").assertIsDisplayed()
        composeTestRule.onNodeWithText("Running 120 monthly periods").assertIsDisplayed()
        composeTestRule.onNodeWithText("Building the projection").assertIsDisplayed()

        // Close the panel -> the steps are no longer shown
        composeTestRule.onNodeWithContentDescription("Close summary").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onAllNodesWithTag("agent_expanded_steps_list").assertCountEquals(0)
    }

    // 13. Compose UI Full Screen: User sends prompt -> single bubble + "Thinking…" -> structured response rendered once
    @Test
    fun test13_fullScreenSingleSubmissionAndStructuredResponseWithoutDuplicateBubbles() {
        val gate = CompletableDeferred<Unit>()
        val coordinator = buildCoordinator(
            onStart = { _, _ ->
                gate.await()
                Response.success(
                    AgentRun(
                        ok = true,
                        runId = "run_ui_full",
                        conversationId = "conv_ui_full",
                        status = "completed",
                        messages = listOf(
                            AgentMessage(id = "srv_u_ui", role = "user", content = "work"),
                            AgentMessage(id = "srv_a_ui", role = "assistant", content = "Your 10-year projection reaches $225,840.")
                        ),
                        events = listOf(
                            AgentEvent(id = "eu1", type = "tool_completed", title = "Reading your latest Salary result"),
                            AgentEvent(id = "eu2", type = "tool_completed", title = "Running 120 monthly periods")
                        ),
                        structuredResponse = AgentStructuredResponse(
                            summaryText = "Your **10-year projection** reaches **$225,840**.",
                            blocks = listOf(
                                AgentUiBlock(
                                    id = "blk_ui_metrics",
                                    type = "metrics",
                                    metrics = listOf(
                                        AgentMetricItem(label = "Final balance", value = "$225,840")
                                    )
                                )
                            )
                        )
                    )
                )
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
                onApproveRequest = { id, approved -> scope.launch { coordinator.resolveApproval(id, approved) } },
                onExecuteToolRequest = {},
                onNavigateTo = {}
            )
        }

        // Enter prompt and tap send twice rapidly
        composeTestRule.onNodeWithTag("agent_prompt_input").performTextInput("work")
        composeTestRule.onNodeWithTag("agent_send_button").performClick()
        composeTestRule.waitForIdle()

        // Exactly 1 user bubble and "Thinking…" active label shown, NO "Working on that..."
        composeTestRule.onAllNodesWithText("work").assertCountEquals(1)
        composeTestRule.onNodeWithTag("agent_active_activity_label").assertIsDisplayed()
        composeTestRule.onNodeWithText("Thinking…").assertIsDisplayed()
        composeTestRule.onAllNodesWithText("Working on that…").assertCountEquals(0)
        composeTestRule.onNodeWithTag("agent_stop_button").assertIsDisplayed()
        composeTestRule.onAllNodesWithTag("agent_cancel_run_button").assertCountEquals(0)

        // Complete backend response
        gate.complete(Unit)
        composeTestRule.waitUntil(timeoutMillis = 3_000L) {
            coordinator.state.value.status == AgentRunStatus.COMPLETED
        }
        composeTestRule.waitForIdle()

        // User bubble remains single, active label gone, summary & metric rendered ONCE
        composeTestRule.onAllNodesWithText("work").assertCountEquals(1)
        composeTestRule.onNodeWithTag("agent_thought_summary_toggle").assertIsDisplayed()
        composeTestRule.onNodeWithTag("agent_thought_summary_label", useUnmergedTree = true).assertIsDisplayed()
        composeTestRule.onAllNodesWithTag("agent_structured_response").assertCountEquals(1)
        composeTestRule.onAllNodesWithText("$225,840").assertCountEquals(1)
    }

    // Repro A: Simple greeting "Hi" -> 1 user bubble, 1 /start request, plain reply rendered once
    @Test
    fun test14_reproA_simpleGreetingSingleBubbleSingleRequestAndReply() {
        val coordinator = buildCoordinator(
            onStart = { req, _ ->
                Response.success(
                    AgentRun(
                        ok = true,
                        runId = "run_repro_a",
                        conversationId = "conv_repro_a",
                        status = "completed",
                        messages = listOf(
                            AgentMessage(id = "srv_u_a", role = "user", content = req.prompt),
                            AgentMessage(id = "srv_a_a", role = "assistant", content = "Hi! Ask me to calculate savings, tax, loans, or build a plan.")
                        )
                    )
                )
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

        composeTestRule.onNodeWithTag("agent_prompt_input").performTextInput("Hi")
        composeTestRule.onNodeWithTag("agent_send_button").performClick()
        composeTestRule.waitUntil(timeoutMillis = 3_000L) {
            coordinator.state.value.status == AgentRunStatus.COMPLETED
        }
        composeTestRule.waitForIdle()

        assertEquals(1, coordinator.state.value.diagnostics.turnStartRequestsSent)
        assertEquals(1, coordinator.state.value.diagnostics.totalStartRequestsSent)
        assertEquals(1, coordinator.state.value.messages.count { it.role == "user" })
        assertEquals(1, coordinator.state.value.messages.count { it.role == "assistant" })
        composeTestRule.onAllNodesWithText("Hi").assertCountEquals(1)
        composeTestRule.onNodeWithText("Hi! Ask me to calculate savings, tax, loans, or build a plan.").assertIsDisplayed()
        composeTestRule.onAllNodesWithTag("agent_active_activity_label").assertCountEquals(0)
    }

    // Repro B: Document prompt without attachment asks for attachment cleanly and never hangs
    @Test
    fun test15_reproB_documentPromptWithoutAttachmentAsksForFileAndCompletesCleanly() {
        val docPrompt = "Break down a financial document or invoice into key figures, tax, and due dates."
        val coordinator = buildCoordinator(
            onStart = { req, _ ->
                assertTrue(req.clientContext.attachments.isEmpty())
                Response.success(
                    AgentRun(
                        ok = true,
                        runId = "run_repro_b",
                        conversationId = "conv_repro_b",
                        status = "done",
                        outputText = "Please attach a receipt, invoice photo, or PDF using the + button so I can extract the figures, tax, and due dates."
                    )
                )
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

        // Tapping preset suggestion populates the composer draft without auto-submitting
        composeTestRule.onNodeWithTag("agent_home_cards_stack").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("agent_suggestion_break_down_doc").performClick()
        composeTestRule.waitForIdle()
        assertEquals(0, coordinator.state.value.diagnostics.totalStartRequestsSent)

        // Tap Send button to submit the populated prompt
        composeTestRule.onNodeWithTag("agent_send_button").performClick()
        composeTestRule.waitUntil(timeoutMillis = 3_000L) {
            coordinator.state.value.status == AgentRunStatus.COMPLETED
        }
        composeTestRule.waitForIdle()

        assertEquals(AgentRunStatus.COMPLETED, coordinator.state.value.status)
        assertEquals(1, coordinator.state.value.messages.count { it.role == "user" })
        assertEquals(1, coordinator.state.value.messages.count { it.role == "assistant" })
        composeTestRule.onAllNodesWithText(docPrompt).assertCountEquals(1)
        composeTestRule.onNodeWithText("Please attach a receipt, invoice photo, or PDF using the + button so I can extract the figures, tax, and due dates.").assertIsDisplayed()
        composeTestRule.onAllNodesWithTag("agent_active_activity_label").assertCountEquals(0)
    }

    // Repro C: Compound interest prompt executes real calc.run (COMPOUND) via CompoundInterestEngine -> /continue -> displays real result
    @Test
    fun test16_reproC_compoundPromptExecutesRealCalcRunAndContinueDisplaysRealTotal() = runBlocking {
        var continueFutureValue: Double? = null
        val coordinator = buildCoordinator(
            onStart = { _, _ ->
                Response.success(
                    AgentRun(
                        ok = true,
                        runId = "run_repro_c",
                        conversationId = "conv_repro_c",
                        interactionId = "resp_repro_c_1",
                        status = "requires_action",
                        events = listOf(
                            AgentEvent(id = "ec1", runId = "run_repro_c", type = "skill_loaded", skillId = "compound", title = "Choosing Compound Interest")
                        ),
                        pendingToolRequests = listOf(
                            AgentToolRequest(
                                requestId = "req_compound_real",
                                toolId = "calc.run",
                                arguments = mapOf(
                                    "calculatorId" to "COMPOUND",
                                    "inputs" to mapOf(
                                        "principal" to 12000.0,
                                        "annualRatePercent" to 8.0,
                                        "years" to 10,
                                        "compoundingFrequency" to 12,
                                        "monthlyContribution" to 600.0
                                    )
                                )
                            )
                        )
                    )
                )
            },
            onContinue = { continueReq, _ ->
                val calcResult = continueReq.toolResults.firstOrNull { it.requestId == "req_compound_real" }
                val formatted = calcResult?.output?.get("primaryResult")?.toString() ?: "$0.00"
                continueFutureValue = formatted.replace(Regex("[^0-9.]"), "").toDoubleOrNull()
                Response.success(
                    AgentRun(
                        ok = true,
                        runId = continueReq.runId,
                        conversationId = "conv_repro_c",
                        interactionId = "resp_repro_c_2",
                        status = "completed",
                        structuredResponse = AgentStructuredResponse(
                            summaryText = "Your 10-year projection reaches **$formatted**.",
                            blocks = listOf(
                                AgentUiBlock(
                                    id = "blk_repro_c",
                                    type = "metrics",
                                    metrics = listOf(
                                        AgentMetricItem(label = "Projected balance", value = formatted)
                                    )
                                )
                            )
                        )
                    )
                )
            }
        )

        coordinator.startRun("Project my savings if I invest $600 a month at 8% for 10 years, with $12,000 starting.")

        assertEquals(AgentRunStatus.COMPLETED, coordinator.state.value.status)
        assertEquals(1, coordinator.state.value.diagnostics.continueRequestsSent)
        assertTrue((continueFutureValue ?: 0.0) > 130_000.0)
        val summary = coordinator.state.value.structuredResponse?.summaryText.orEmpty()
        assertTrue("Structured response must embed real engine value, was: $summary", summary.contains("137,135.09"))
        assertEquals(1, coordinator.state.value.messages.count { it.role == "user" })
        assertEquals(1, coordinator.state.value.messages.count { it.role == "assistant" })
    }

    // Repro D: Contextual planning, skill_loaded, tool_started, tool_completed events -> shimmer label -> "Thought for Ns" checklist
    @Test
    fun test17_reproD_contextualEventsShimmerProgressionAndExpandableThoughtChecklist() {
        val phaseGate = CompletableDeferred<Unit>()
        var statusPoll = 0
        val coordinator = buildCoordinator(
            pollIntervalMs = 5L,
            onStart = { _, _ ->
                Response.success(
                    AgentRun(
                        ok = true,
                        runId = "run_repro_d",
                        conversationId = "conv_repro_d",
                        status = "queued",
                        events = listOf(
                            AgentEvent(id = "ed1", runId = "run_repro_d", type = "skill_loaded", skillId = "compound", title = "Choosing Compound Interest")
                        )
                    )
                )
            },
            onStatus = { runId, _ ->
                statusPoll++
                if (statusPoll == 1) {
                    phaseGate.await()
                    Response.success(
                        AgentRun(
                            ok = true,
                            runId = runId,
                            conversationId = "conv_repro_d",
                            status = "processing",
                            events = listOf(
                                AgentEvent(id = "ed2", runId = runId, type = "tool_started", toolId = "calc.run", title = "Running 120 monthly periods")
                            )
                        )
                    )
                } else {
                    Response.success(
                        AgentRun(
                            ok = true,
                            runId = runId,
                            conversationId = "conv_repro_d",
                            status = "succeeded",
                            events = listOf(
                                AgentEvent(id = "ed3", runId = runId, type = "tool_completed", toolId = "calc.run", title = "Ran 120 monthly periods")
                            ),
                            structuredResponse = AgentStructuredResponse(summaryText = "Projection complete.")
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
                onCancelRun = { scope.launch { coordinator.cancelActiveRun() } },
                onStartNewConversation = {},
                onApproveRequest = { _, _ -> },
                onExecuteToolRequest = {},
                onNavigateTo = {}
            )
        }

        composeTestRule.onNodeWithTag("agent_prompt_input").performTextInput("Run compound projection")
        composeTestRule.onNodeWithTag("agent_send_button").performClick()

        composeTestRule.waitUntil(timeoutMillis = 3_000L) {
            coordinator.state.value.events.any { it.id == "ed1" }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Choosing Compound Interest…").assertIsDisplayed()

        phaseGate.complete(Unit)
        composeTestRule.waitUntil(timeoutMillis = 3_000L) {
            coordinator.state.value.status == AgentRunStatus.COMPLETED
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("agent_thought_summary_toggle").assertIsDisplayed().performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Choosing Compound Interest").assertIsDisplayed()
        composeTestRule.onNodeWithText("Ran 120 monthly periods").assertIsDisplayed()
    }

    // Repro E: Rapid in-flight double-tap => 1 bubble & 1 /start; Two separate intentional "work" submissions => 2 bubbles & 2 /starts
    @Test
    fun test18_reproE_uiRapidDoubleTapSingleBubbleVsTwoIntentionalIdenticalSubmissions() {
        val firstGate = CompletableDeferred<Unit>()
        var calls = 0
        val coordinator = buildCoordinator(
            onStart = { req, _ ->
                calls++
                if (calls == 1) firstGate.await()
                Response.success(
                    AgentRun(
                        ok = true,
                        runId = "run_repro_e_$calls",
                        conversationId = "conv_repro_e",
                        status = "completed",
                        messages = listOf(
                            AgentMessage(id = "srv_u_e_$calls", role = "user", content = req.prompt),
                            AgentMessage(id = "srv_a_e_$calls", role = "assistant", content = "Answer #$calls")
                        )
                    )
                )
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

        // First intentional submission + immediate duplicate submission attempt while in flight
        composeTestRule.onNodeWithTag("agent_prompt_input").performTextInput("work")
        composeTestRule.onNodeWithTag("agent_send_button").performClick()
        composeTestRule.waitForIdle()

        // While in-flight, Send button is replaced by square Stop button and duplicate startRun is rejected
        composeTestRule.onNodeWithTag("agent_stop_button").assertIsDisplayed()
        composeTestRule.onAllNodesWithTag("agent_send_button").assertCountEquals(0)
        composeTestRule.onNodeWithTag("agent_prompt_input").performTextInput("work")
        runBlocking { coordinator.startRun("work") }
        composeTestRule.waitForIdle()

        assertEquals(1, coordinator.state.value.diagnostics.totalStartRequestsSent)
        composeTestRule.onAllNodesWithText("work")
            .filter(!hasTestTag("agent_prompt_input"))
            .assertCountEquals(1)

        firstGate.complete(Unit)
        composeTestRule.waitUntil(timeoutMillis = 3_000L) {
            coordinator.state.value.status == AgentRunStatus.COMPLETED
        }
        composeTestRule.waitForIdle()
        assertEquals(1, coordinator.state.value.messages.count { it.role == "user" })

        // Clear unsubmitted draft from in-flight attempt, then intentionally submit identical text "work"
        composeTestRule.onNodeWithTag("agent_prompt_input").performTextClearance()
        composeTestRule.onNodeWithTag("agent_prompt_input").performTextInput("work")
        composeTestRule.onNodeWithTag("agent_send_button").performClick()
        composeTestRule.waitUntil(timeoutMillis = 3_000L) {
            coordinator.state.value.diagnostics.totalStartRequestsSent == 2 &&
                coordinator.state.value.status == AgentRunStatus.COMPLETED
        }
        composeTestRule.waitForIdle()

        assertEquals(2, coordinator.state.value.messages.count { it.role == "user" })
        assertEquals(2, coordinator.state.value.messages.count { it.role == "assistant" })
        composeTestRule.onAllNodesWithText("work")
            .filter(!hasTestTag("agent_prompt_input"))
            .assertCountEquals(2)
    }

    // Repro F: Expired session (401 + failed refresh -> Sign in required) and HTTP 5xx / offline -> Error card + Retry recovery
    @Test
    fun test19_reproF_expiredSessionShowsAuthPromptAnd5xxRetryRecoversCleanly() {
        // Part 1: 401 with failed token refresh shows Sign in required banner and Open Settings action
        val expiredCoordinator = buildCoordinator(
            tokenRefreshCallback = { null },
            onStart = { _, _ ->
                Response.error(
                    401,
                    """{"ok":false,"error":{"code":"INVALID_SESSION","message":"Your session is invalid or expired. Please sign in again."}}"""
                        .toResponseBody("application/json".toMediaType())
                )
            }
        )
        runBlocking { expiredCoordinator.startRun("Check my plan") }
        assertEquals(AgentRunStatus.FAILED, expiredCoordinator.state.value.status)
        assertTrue(expiredCoordinator.state.value.isSessionExpired)
        assertEquals("SESSION_EXPIRED", expiredCoordinator.state.value.errorCode)

        // Part 2: HTTP 503 error surfaces error card and Retry recovers without duplicating user message
        var failWith503 = true
        val recoverableCoordinator = buildCoordinator(
            onStart = { req, _ ->
                if (failWith503) {
                    Response.error(
                        503,
                        """{"ok":false,"error":{"code":"UPSTREAM_UNAVAILABLE","message":"Temporary service outage"}}"""
                            .toResponseBody("application/json".toMediaType())
                    )
                } else {
                    Response.success(
                        AgentRun(
                            ok = true,
                            runId = "run_repro_f_ok",
                            conversationId = "conv_repro_f",
                            status = "completed",
                            messages = listOf(
                                AgentMessage(id = "srv_u_f", role = "user", content = req.prompt),
                                AgentMessage(id = "srv_a_f", role = "assistant", content = "Recovered cleanly.")
                            )
                        )
                    )
                }
            }
        )

        composeTestRule.setContent {
            val scope = androidx.compose.runtime.rememberCoroutineScope()
            val state by recoverableCoordinator.state.collectAsState()
            DexCalcAgentScreen(
                state = state,
                sessionState = AgentAuthSessionState.Unauthenticated,
                backendHealth = null,
                currentRoute = "ai_agent",
                onBackClick = {},
                onSendPrompt = { prompt, atts ->
                    scope.launch { recoverableCoordinator.startRun(prompt, attachments = atts) }
                },
                onRetry = { scope.launch { recoverableCoordinator.retryLastOperation() } },
                onCancelRun = {},
                onStartNewConversation = {},
                onApproveRequest = { _, _ -> },
                onExecuteToolRequest = {},
                onNavigateTo = {}
            )
        }

        composeTestRule.onNodeWithTag("agent_prompt_input").performTextInput("Check balance")
        composeTestRule.onNodeWithTag("agent_send_button").performClick()
        composeTestRule.waitUntil(timeoutMillis = 3_000L) {
            recoverableCoordinator.state.value.status == AgentRunStatus.FAILED
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithText("Temporary service outage").assertIsDisplayed()
        composeTestRule.onNodeWithTag("agent_retry_button").assertIsDisplayed()

        failWith503 = false
        composeTestRule.onNodeWithTag("agent_retry_button").performClick()
        composeTestRule.waitUntil(timeoutMillis = 3_000L) {
            recoverableCoordinator.state.value.status == AgentRunStatus.COMPLETED
        }
        composeTestRule.waitForIdle()

        assertEquals(1, recoverableCoordinator.state.value.messages.count { it.role == "user" })
        assertEquals(1, recoverableCoordinator.state.value.messages.count { it.role == "assistant" })
        composeTestRule.onAllNodesWithText("Check balance").assertCountEquals(1)
        composeTestRule.onNodeWithText("Recovered cleanly.").assertIsDisplayed()
    }

    private fun buildCoordinator(
        monotonicClock: () -> Long = { android.os.SystemClock.elapsedRealtime() },
        pollIntervalMs: Long = 10L,
        tokenRefreshCallback: (suspend (String?) -> AgentAuthSessionState.AuthenticatedUser?)? = null,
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
                userId = "user_test",
                email = "test@dexcalc.app",
                accessToken = "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9.valid_jwt.sig",
                refreshToken = "refresh_valid",
                expiresAtEpochMillis = System.currentTimeMillis() + 3_600_000L
            ),
            context = context,
            tokenRefreshCallback = tokenRefreshCallback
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
            pollIntervalMillis = pollIntervalMs
        )
    }
}
