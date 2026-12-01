package com.example.agent

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.agent.auth.AgentAuthSessionState
import com.example.agent.auth.ConfigurableAgentSessionTokenProvider
import com.example.agent.config.AgentConfig
import com.example.agent.coordinator.AgentRunCoordinator
import com.example.agent.executor.AgentToolExecutor
import com.example.agent.model.*
import com.example.agent.network.AgentApiClient
import com.example.agent.network.AgentApiResult
import com.example.agent.network.AgentApiService
import com.example.agent.registry.AgentCapabilityGroup
import com.example.agent.registry.AgentLocalToolRegistry
import com.example.agent.registry.ToolValidationResult
import com.example.agent.repository.AgentRepository
import com.example.data.db.DexCalcDatabase
import com.example.data.preferences.UserSettings
import com.example.data.repository.CalendarRepository
import com.example.data.repository.PlanRepository
import com.example.reminder.AndroidReminderScheduler
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import retrofit2.Response
import java.io.IOException

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AgentIntegrationUnitTest {

    private lateinit var context: Context
    private lateinit var db: DexCalcDatabase
    private lateinit var planRepository: PlanRepository
    private lateinit var calendarRepository: CalendarRepository
    private lateinit var userSettings: UserSettings
    private lateinit var toolExecutor: AgentToolExecutor
    private var lastNavigatedRoute: String? = null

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
        userSettings = UserSettings(context)
        planRepository = PlanRepository(
            db.planDao(),
            db.planItemDao(),
            db.planChecklistItemDao(),
            db.savedCalculationDao()
        )
        calendarRepository = CalendarRepository(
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
            userSettings = userSettings,
            onNavigateCallback = { route -> lastNavigatedRoute = route }
        )
    }

    @After
    fun teardown() {
        db.close()
    }

    // =========================================================================
    // Test A — Health check against live production Vercel deployment
    // =========================================================================
    @Test
    fun testA_LiveProductionBackendHealthCheck() = runBlocking {
        val config = AgentConfig()
        assertEquals("https://dexcalculator-backend.vercel.app/", config.normalizedBaseUrl)
        assertTrue(
            "AgentConfig.isAgentEnabled must be derived from valid HTTPS production config",
            config.isAgentEnabled
        )
        // Verify duplicate /api suffixes are stripped during normalization
        assertEquals(
            "https://dexcalculator-backend.vercel.app/",
            AgentConfig.normalizeBaseUrl("https://dexcalculator-backend.vercel.app/api/")
        )
        // Verify HTTP (non-HTTPS) URLs are rejected
        assertFalse(AgentConfig.isValidBackendConfiguration("http://dexcalculator-backend.vercel.app/"))

        val tokenProvider = ConfigurableAgentSessionTokenProvider(context = context, config = config)
        val liveClient = AgentApiClient(config = config, tokenProvider = tokenProvider)
        val healthResult = liveClient.getHealth()

        assertTrue(
            "Live GET https://dexcalculator-backend.vercel.app/api/health must succeed, got: $healthResult",
            healthResult is AgentApiResult.Success
        )
        val health = (healthResult as AgentApiResult.Success).data
        assertTrue("Health response ok must be true", health.ok)
        assertTrue("Health isHealthy must be true", health.isHealthy)
        assertEquals("production", health.environment)
        assertEquals(true, health.checks?.supabaseConfigured)
        assertEquals(true, health.checks?.supabaseReachable)
        assertEquals(true, health.checks?.openaiConfigured)
        assertTrue("missingEnvironment must be empty", health.missingEnvironment.isEmpty())
    }

    // =========================================================================
    // Test B — Authentication, session restoration, token refresh & /api/v1/agent/skills
    // =========================================================================
    @Test
    fun testB_AuthenticationSessionRestoreAndSkillsContract() = runBlocking {
        val config = AgentConfig()
        assertEquals("https://acazxzptrsqavutyhwlc.supabase.co", config.supabaseUrl)
        assertTrue("AgentConfig.isSupabaseClientConfigured must be true", config.isSupabaseClientConfigured)

        // 1. Verify publishable/anon key cannot be confused with user JWT access token
        assertThrows(SecurityException::class.java) {
            AgentConfig.assertValidUserAccessToken(
                accessToken = config.supabaseAnonPublicKey,
                configuredPublishableKey = config.supabaseAnonPublicKey
            )
        }

        // 2. Verify live production backend returns HTTP 401 AUTH_REQUIRED when unauthenticated
        val unauthProvider = ConfigurableAgentSessionTokenProvider(context = context, config = config)
        val liveClient = AgentApiClient(config = config, tokenProvider = unauthProvider)
        val unauthSkillsResult = liveClient.getSkills()
        assertTrue(
            "Unauthenticated GET /api/v1/agent/skills must return UnauthorizedSessionExpired",
            unauthSkillsResult is AgentApiResult.UnauthorizedSessionExpired
        )
        val unauthErr = unauthSkillsResult as AgentApiResult.UnauthorizedSessionExpired
        assertEquals(401, unauthErr.httpCode)
        assertEquals("AUTH_REQUIRED", unauthErr.errorCode)

        // 3. Verify startup session persistence and restoration
        val validJwt = "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9.eyJzdWIiOiJ1c2VyXzEyMyJ9.sig"
        unauthProvider.updateSession(
            AgentAuthSessionState.AuthenticatedUser(
                userId = "user_123",
                email = "user@dexcalc.app",
                accessToken = validJwt,
                refreshToken = "refresh_tok_123",
                expiresAtEpochMillis = System.currentTimeMillis() + 3_600_000L
            )
        )
        val restoredProvider = ConfigurableAgentSessionTokenProvider(context = context, config = config)
        val restoredState = restoredProvider.sessionState.value
        assertTrue(
            "Startup must restore persisted AuthenticatedUser session",
            restoredState is AgentAuthSessionState.AuthenticatedUser
        )
        assertEquals(validJwt, (restoredState as AgentAuthSessionState.AuthenticatedUser).accessToken)

        // 4. Verify authenticated GET /api/v1/agent/skills with automatic token refresh on 401
        val refreshedJwt = "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9.eyJzdWIiOiJ1c2VyXzEyMyIsImZyZXNoIjp0cnVlfQ.sig2"
        var refreshInvoked = false
        val refreshingProvider = ConfigurableAgentSessionTokenProvider(
            initialState = AgentAuthSessionState.AuthenticatedUser(
                userId = "user_123",
                email = "user@dexcalc.app",
                accessToken = "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9.expired.sig",
                refreshToken = "refresh_tok_123",
                expiresAtEpochMillis = System.currentTimeMillis() + 60_000L
            ),
            context = context,
            config = config,
            tokenRefreshCallback = { refreshTok ->
                refreshInvoked = true
                assertEquals("refresh_tok_123", refreshTok)
                AgentAuthSessionState.AuthenticatedUser(
                    userId = "user_123",
                    email = "user@dexcalc.app",
                    accessToken = refreshedJwt,
                    refreshToken = "refresh_tok_456",
                    expiresAtEpochMillis = System.currentTimeMillis() + 3_600_000L
                )
            }
        )

        var skillsAttempts = 0
        val skillsService = object : BaseFakeAgentApiService() {
            override suspend fun getHealth(headers: Map<String, String>) =
                Response.success(AgentHealthResponse(ok = true, status = "ok"))

            override suspend fun getSkills(headers: Map<String, String>): Response<AgentSkillsResponse> {
                skillsAttempts++
                val authHeader = headers["Authorization"]
                return if (authHeader == "Bearer $refreshedJwt") {
                    Response.success(
                        AgentSkillsResponse(
                            ok = true,
                            skills = listOf(
                                AgentSkillDescriptor(
                                    id = "financial_planning",
                                    name = "Financial Planning",
                                    description = "Calculates and schedules financial goals",
                                    supportedTools = listOf("calc.run", "calendar.list_upcoming", "calendar.create_reminder")
                                )
                            )
                        )
                    )
                } else {
                    Response.error(
                        401,
                        """{"ok":false,"error":{"code":"AUTH_REQUIRED","message":"Token expired"}}"""
                            .toResponseBody("application/json".toMediaType())
                    )
                }
            }

            override suspend fun startRun(request: AgentStartRequest, headers: Map<String, String>) =
                throw UnsupportedOperationException()
            override suspend fun continueRun(request: AgentContinueRequest, headers: Map<String, String>) =
                throw UnsupportedOperationException()
            override suspend fun approveAction(request: AgentApproveRequest, headers: Map<String, String>) =
                throw UnsupportedOperationException()
            override suspend fun cancelRun(request: AgentCancelRequest, headers: Map<String, String>) =
                throw UnsupportedOperationException()
            override suspend fun getRunStatus(runId: String, headers: Map<String, String>) =
                throw UnsupportedOperationException()
        }

        val clientWithRefresh = AgentApiClient(
            config = config,
            tokenProvider = refreshingProvider,
            apiServiceOverride = skillsService
        )
        val skillsRes = clientWithRefresh.getSkills()
        assertTrue("Token refresh must be invoked on 401", refreshInvoked)
        assertEquals(2, skillsAttempts)
        assertTrue(skillsRes is AgentApiResult.Success)
        val skillsData = (skillsRes as AgentApiResult.Success).data
        assertEquals(1, skillsData.skills.size)
        assertEquals("financial_planning", skillsData.skills.first().id)
    }

    // =========================================================================
    // Test C — Basic AI response
    // =========================================================================
    @Test
    fun testC_BasicAiResponseLifecycle() = runBlocking {
        val coordinator = createAuthenticatedCoordinator(
            onStart = { req, headers ->
                assertTrue(headers["Authorization"]?.startsWith("Bearer ") == true)
                Response.success(
                    AgentRun(
                        ok = true,
                        runId = "run_basic_c",
                        conversationId = "conv_c1",
                        interactionId = "resp_openai_c1",
                        status = "completed",
                        events = listOf(
                            AgentEvent(id = "ev1", runId = "run_basic_c", type = "planning", title = "Understanding question"),
                            AgentEvent(id = "ev2", runId = "run_basic_c", type = "completed", title = "Response ready")
                        ),
                        structuredResponse = AgentStructuredResponse(
                            summaryText = "The 50/30/20 rule allocates 50% of net pay to needs, 30% to wants, and 20% to savings.",
                            blocks = listOf(
                                AgentUiBlock(
                                    id = "blk_list",
                                    type = "list",
                                    title = "Budget Allocation",
                                    items = listOf("50% Needs", "30% Wants", "20% Savings & Debt")
                                )
                            )
                        )
                    )
                )
            }
        )

        coordinator.startRun("Explain the 50/30/20 budgeting rule")

        val state = coordinator.state.value
        assertEquals(AgentRunStatus.COMPLETED, state.status)
        assertEquals("run_basic_c", state.activeRunId)
        assertEquals("conv_c1", state.conversationId)
        assertEquals("resp_openai_c1", state.interactionId)
        assertNotNull(state.structuredResponse)
        assertTrue(state.structuredResponse!!.summaryText.contains("50/30/20"))
        assertEquals(1, state.structuredResponse!!.blocks.size)
    }

    // =========================================================================
    // Test D — Android read action (upcoming reminders / due items)
    // =========================================================================
    @Test
    fun testD_AndroidReadActionUpcomingItems() = runBlocking {
        // Seed a real upcoming schedule item in Room DB
        val tomorrowMillis = System.currentTimeMillis() + 86_400_000L
        val seedRes = toolExecutor.execute(
            AgentToolRequest(
                requestId = "seed_sched",
                toolId = "calendar.create_reminder",
                arguments = mapOf(
                    "title" to "Quarterly VAT Payment",
                    "startAtMillis" to tomorrowMillis,
                    "amount" to 1250.0
                )
            )
        )
        assertTrue("Seed reminder must succeed: ${seedRes.errorMessage}", seedRes.isSuccess)

        var continueSubmittedResults: List<AgentToolResult>? = null
        val coordinator = createAuthenticatedCoordinator(
            onStart = { _, _ ->
                Response.success(
                    AgentRun(
                        ok = true,
                        runId = "run_read_d",
                        conversationId = "conv_d1",
                        interactionId = "resp_d1",
                        status = "tool_started",
                        pendingToolRequests = listOf(
                            AgentToolRequest(
                                requestId = "req_upcoming_1",
                                toolId = "calendar.list_upcoming",
                                arguments = mapOf("daysAhead" to 30)
                            )
                        )
                    )
                )
            },
            onContinue = { req, _ ->
                continueSubmittedResults = req.toolResults
                assertEquals("run_read_d", req.runId)
                assertEquals("resp_d1", req.interactionId)
                Response.success(
                    AgentRun(
                        ok = true,
                        runId = "run_read_d",
                        conversationId = "conv_d1",
                        interactionId = "resp_d2",
                        status = "completed",
                        structuredResponse = AgentStructuredResponse(
                            summaryText = "You have 1 upcoming item: Quarterly VAT Payment ($1,250.00)."
                        )
                    )
                )
            }
        )

        coordinator.startRun("What reminders or due items do I have coming up?")

        assertNotNull("Coordinator must send local read tool result to /continue", continueSubmittedResults)
        assertEquals(1, continueSubmittedResults!!.size)
        val toolResult = continueSubmittedResults!!.first()
        assertTrue("calendar.list_upcoming failed: ${toolResult.errorMessage}", toolResult.isSuccess)
        assertEquals("calendar.list_upcoming", toolResult.toolId)
        val count = (toolResult.output["count"] as Number).toInt()
        assertTrue("Local Room query must find the seeded upcoming reminder", count >= 1)
        assertEquals(AgentRunStatus.COMPLETED, coordinator.state.value.status)
    }

    // =========================================================================
    // Test E — Android write action (create a reminder)
    // =========================================================================
    @Test
    fun testE_AndroidWriteActionCreateReminder() = runBlocking {
        val targetDueMillis = System.currentTimeMillis() + 2 * 86_400_000L
        var continueReceivedNumericId: Long? = null

        val coordinator = createAuthenticatedCoordinator(
            onStart = { _, _ ->
                Response.success(
                    AgentRun(
                        ok = true,
                        runId = "run_write_e",
                        conversationId = "conv_e1",
                        interactionId = "resp_e1",
                        status = "tool_started",
                        pendingToolRequests = listOf(
                            AgentToolRequest(
                                requestId = "req_create_rem_1",
                                toolId = "calendar.create_reminder",
                                idempotencyKey = "idem_rem_e1",
                                arguments = mapOf(
                                    "title" to "Pay Business Insurance",
                                    "startAtMillis" to targetDueMillis,
                                    "amount" to 640.0,
                                    "reminderOffsetMinutes" to 60
                                )
                            )
                        )
                    )
                )
            },
            onContinue = { req, _ ->
                val firstRes = req.toolResults.first()
                assertTrue("calendar.create_reminder failed: ${firstRes.errorMessage}", firstRes.isSuccess)
                val out = firstRes.output
                continueReceivedNumericId = (out["numericId"] as Number).toLong()
                Response.success(
                    AgentRun(
                        ok = true,
                        runId = "run_write_e",
                        conversationId = "conv_e1",
                        interactionId = "resp_e2",
                        status = "completed",
                        structuredResponse = AgentStructuredResponse(
                            summaryText = "Created reminder 'Pay Business Insurance' for $640.00."
                        )
                    )
                )
            }
        )

        coordinator.startRun("Remind me to pay $640 business insurance in 2 days")

        assertNotNull("Schedule numericId must be created and sent to /continue", continueReceivedNumericId)
        val createdInDb = db.scheduleDao().getEntryById(continueReceivedNumericId!!)
        assertNotNull("Reminder must be persisted in Room ScheduleDao", createdInDb)
        assertEquals("Pay Business Insurance", createdInDb!!.title)
        assertEquals(640.0, createdInDb.amount ?: 0.0, 0.01)
        assertEquals(60, createdInDb.reminderOffsetMinutes)
    }

    // =========================================================================
    // Test F — Calculator integration (run calculator, save result, add to plan)
    // =========================================================================
    @Test
    fun testF_CalculatorIntegrationRunSaveAndAddToPlan() = runBlocking {
        var continuationRound = 0
        val coordinator = createAuthenticatedCoordinator(
            onStart = { _, _ ->
                Response.success(
                    AgentRun(
                        ok = true,
                        runId = "run_calc_f",
                        conversationId = "conv_f1",
                        interactionId = "resp_f1",
                        status = "tool_started",
                        pendingToolRequests = listOf(
                            AgentToolRequest(
                                requestId = "req_calc_f1",
                                toolId = "calc.run",
                                arguments = mapOf(
                                    "calculatorId" to "COMPOUND",
                                    "inputs" to mapOf(
                                        "principal" to 10000.0,
                                        "annualRatePercent" to 7.0,
                                        "years" to 10,
                                        "compoundingFrequency" to 12,
                                        "monthlyContribution" to 200.0
                                    )
                                )
                            ),
                            AgentToolRequest(
                                requestId = "req_save_f2",
                                toolId = "calc.save",
                                idempotencyKey = "idem_save_f2",
                                arguments = mapOf(
                                    "title" to "10-Year Growth Fund",
                                    "calculatorId" to "COMPOUND",
                                    "inputs" to mapOf(
                                        "principal" to 10000.0,
                                        "annualRatePercent" to 7.0,
                                        "years" to 10,
                                        "compoundingFrequency" to 12,
                                        "monthlyContribution" to 200.0
                                    )
                                )
                            ),
                            AgentToolRequest(
                                requestId = "req_create_plan_f2",
                                toolId = "plan.create",
                                idempotencyKey = "idem_create_plan_f2",
                                arguments = mapOf(
                                    "title" to "10-Year Wealth Plan",
                                    "type" to "SAVINGS_PLAN"
                                )
                            )
                        )
                    )
                )
            },
            onContinue = { req, _ ->
                continuationRound++
                if (continuationRound == 1) {
                    val savedOut = req.toolResults.first { it.toolId == "calc.save" }.output
                    val savedId = (savedOut["savedCalculationId"] as Number).toLong()
                    val planOut = req.toolResults.first { it.toolId == "plan.create" }.output
                    val planId = (planOut["planId"] as Number).toLong()
                    Response.success(
                        AgentRun(
                            ok = true,
                            runId = "run_calc_f",
                            conversationId = "conv_f1",
                            interactionId = "resp_f2",
                            status = "tool_started",
                            pendingToolRequests = listOf(
                                AgentToolRequest(
                                    requestId = "req_attach_f3",
                                    toolId = "calc.attach_to_plan",
                                    idempotencyKey = "idem_attach_f3",
                                    arguments = mapOf(
                                        "planId" to planId,
                                        "savedCalculationId" to savedId
                                    )
                                )
                            )
                        )
                    )
                } else {
                    Response.success(
                        AgentRun(
                            ok = true,
                            runId = "run_calc_f",
                            conversationId = "conv_f1",
                            interactionId = "resp_f3",
                            status = "completed",
                            structuredResponse = AgentStructuredResponse(
                                summaryText = "Calculated $54,671.95, saved calculation, and attached to '10-Year Wealth Plan'."
                            )
                        )
                    )
                }
            }
        )

        coordinator.startRun("Calculate $10k at 7% for 10 years with $200/mo, save it, and add to a plan")

        assertEquals(AgentRunStatus.COMPLETED, coordinator.state.value.status)
        val savedList = db.savedCalculationDao().getAllSaved().first()
        assertEquals(1, savedList.size)
        assertEquals("10-Year Growth Fund", savedList.first().title)

        val plans = planRepository.observePlansList("", null).first()
        assertEquals(1, plans.size)
        assertEquals("10-Year Wealth Plan", plans.first().plan.title)
    }

    // =========================================================================
    // Test G — Approval flow (confirm & reject destructive actions)
    // =========================================================================
    @Test
    fun testG_ApprovalFlowApproveAndReject() = runBlocking {
        // Create a plan to test deletion approval
        val createRes = toolExecutor.execute(
            AgentToolRequest(
                requestId = "seed_plan_g",
                toolId = "plan.create",
                arguments = mapOf("title" to "Plan To Protect", "type" to "SAVINGS_PLAN")
            )
        )
        val planId = (createRes.output["planId"] as Number).toLong()

        var lastApproveRequest: AgentApproveRequest? = null
        var startCall = 0
        val coordinator = createAuthenticatedCoordinator(
            onStart = { _, _ ->
                startCall++
                Response.success(
                    AgentRun(
                        ok = true,
                        runId = "run_approval_g_$startCall",
                        conversationId = "conv_g1",
                        interactionId = "resp_g_$startCall",
                        status = "awaiting_approval",
                        pendingToolRequests = listOf(
                            AgentToolRequest(
                                requestId = "req_del_plan_g",
                                toolId = "plan.delete",
                                requiresApproval = true,
                                arguments = mapOf("planId" to planId)
                            )
                        )
                    )
                )
            },
            onApprove = { req, _ ->
                lastApproveRequest = req
                Response.success(
                    AgentRun(
                        ok = true,
                        runId = req.runId,
                        conversationId = "conv_g1",
                        interactionId = "resp_g2",
                        status = "completed",
                        structuredResponse = AgentStructuredResponse(
                            summaryText = if (req.approved) "Plan deleted." else "Deletion cancelled by user."
                        )
                    )
                )
            }
        )

        // 1. Trigger destructive action -> must pause in AWAITING_APPROVAL before executing
        coordinator.startRun("Delete my Plan To Protect")
        assertEquals(AgentRunStatus.AWAITING_APPROVAL, coordinator.state.value.status)
        assertEquals(1, coordinator.state.value.pendingApprovals.size)
        val approval = coordinator.state.value.pendingApprovals.first()
        assertNotNull("Plan must NOT be deleted before user approval", planRepository.getPlanDetail(planId).first())

        // 2. Reject the action -> plan must remain intact and backend notified with approved = false
        coordinator.resolveApproval(approval.approvalId, approved = false, userNote = "Keep this plan")
        assertNotNull(lastApproveRequest)
        assertFalse(lastApproveRequest!!.approved)
        assertEquals("USER_REJECTED_APPROVAL", lastApproveRequest!!.toolResult?.errorCode)
        assertNotNull("Plan must remain in Room DB after rejection", planRepository.getPlanDetail(planId).first())

        // 3. Trigger again and approve -> plan must be deleted and backend notified with approved = true
        coordinator.startRun("Delete my Plan To Protect now")
        val secondApproval = coordinator.state.value.pendingApprovals.first()
        coordinator.resolveApproval(secondApproval.approvalId, approved = true)
        assertTrue(lastApproveRequest!!.approved)
        assertTrue(lastApproveRequest!!.toolResult?.isSuccess == true)
        assertNull("Plan must be deleted from Room DB after approval", planRepository.getPlanDetail(planId).first())
    }

    // =========================================================================
    // Test H — Conversation continuity (multi-message conversationId & interactionId)
    // =========================================================================
    @Test
    fun testH_ConversationContinuityPreservesIds() = runBlocking {
        val capturedStartRequests = mutableListOf<AgentStartRequest>()
        var turn = 0

        val coordinator = createAuthenticatedCoordinator(
            onStart = { req, _ ->
                turn++
                capturedStartRequests.add(req)
                Response.success(
                    AgentRun(
                        ok = true,
                        runId = "run_h_$turn",
                        conversationId = req.conversationId ?: "conv_persistent_h1",
                        interactionId = "interaction_h_$turn",
                        status = "completed",
                        structuredResponse = AgentStructuredResponse(
                            summaryText = "Turn $turn response"
                        )
                    )
                )
            }
        )

        // Turn 1
        coordinator.startRun("Calculate mortgage on $350,000 at 6% for 30 years")
        assertEquals("conv_persistent_h1", coordinator.state.value.conversationId)
        assertEquals("interaction_h_1", coordinator.state.value.interactionId)

        // Turn 2 in same conversation (without explicitly passing conversationId)
        coordinator.startRun("What if I put 20% down instead?")
        assertEquals(2, capturedStartRequests.size)
        val secondStart = capturedStartRequests[1]
        assertEquals(
            "Second message must preserve conversationId from first turn",
            "conv_persistent_h1",
            secondStart.conversationId
        )
        assertNull(
            "Ordinary /start turns must use canonical conversationId instead of chaining provider previousInteractionId",
            secondStart.clientContext.previousInteractionId
        )
        assertEquals("interaction_h_2", coordinator.state.value.interactionId)
        assertEquals(4, coordinator.state.value.messages.size) // 2 user + 2 assistant messages
    }

    // =========================================================================
    // Test I — Recovery (process recreation snapshot & connectivity failure retry)
    // =========================================================================
    @Test
    fun testI_RecoveryProcessRecreationAndConnectivityFailure() = runBlocking {
        var shouldFailNetwork = true
        var statusPolled = false

        val tokenProvider = ConfigurableAgentSessionTokenProvider(
            initialState = AgentAuthSessionState.AuthenticatedUser(
                userId = "user_i",
                email = "user@dexcalc.app",
                accessToken = "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9.valid.sig",
                refreshToken = "ref_i",
                expiresAtEpochMillis = System.currentTimeMillis() + 3_600_000L
            ),
            context = context
        )

        val service = object : BaseFakeAgentApiService() {
            override suspend fun getHealth(headers: Map<String, String>) =
                Response.success(AgentHealthResponse(ok = true, status = "ok"))
            override suspend fun getSkills(headers: Map<String, String>) =
                Response.success(AgentSkillsResponse(ok = true))

            override suspend fun startRun(
                request: AgentStartRequest,
                headers: Map<String, String>
            ): Response<AgentRun> {
                if (shouldFailNetwork) {
                    throw IOException("Simulated offline network drop")
                }
                return Response.success(
                    AgentRun(
                        ok = true,
                        runId = "run_rec_i1",
                        conversationId = "conv_rec_i1",
                        interactionId = "int_rec_i1",
                        status = "awaiting_approval",
                        pendingApprovals = listOf(
                            AgentApprovalRequest(
                                approvalId = "appr_rec_1",
                                runId = "run_rec_i1",
                                title = "Confirm delete",
                                description = "Deletes saved calculation #10",
                                impactSummary = "Deletes saved calculation #10",
                                toolRequest = AgentToolRequest(
                                    requestId = "req_del_10",
                                    toolId = "saved.delete",
                                    requiresApproval = true,
                                    arguments = mapOf("savedCalculationId" to 10L)
                                )
                            )
                        )
                    )
                )
            }

            override suspend fun continueRun(request: AgentContinueRequest, headers: Map<String, String>) =
                throw UnsupportedOperationException()
            override suspend fun approveAction(request: AgentApproveRequest, headers: Map<String, String>) =
                throw UnsupportedOperationException()
            override suspend fun cancelRun(request: AgentCancelRequest, headers: Map<String, String>) =
                throw UnsupportedOperationException()

            override suspend fun getRunStatus(runId: String, headers: Map<String, String>): Response<AgentRun> {
                statusPolled = true
                return Response.success(
                    AgentRun(
                        ok = true,
                        runId = runId,
                        conversationId = "conv_rec_i1",
                        interactionId = "int_rec_i1",
                        status = "awaiting_approval",
                        pendingApprovals = listOf(
                            AgentApprovalRequest(
                                approvalId = "appr_rec_1",
                                runId = runId,
                                title = "Confirm delete",
                                description = "Deletes saved calculation #10",
                                impactSummary = "Deletes saved calculation #10",
                                toolRequest = AgentToolRequest(
                                    requestId = "req_del_10",
                                    toolId = "saved.delete",
                                    requiresApproval = true,
                                    arguments = mapOf("savedCalculationId" to 10L)
                                )
                            )
                        )
                    )
                )
            }
        }

        val apiClient = AgentApiClient(
            config = AgentConfig(),
            tokenProvider = tokenProvider,
            apiServiceOverride = service
        )
        val repository = AgentRepository(apiClient = apiClient, context = context)
        val coordinator = AgentRunCoordinator(repository = repository, toolExecutor = toolExecutor)

        // 1. Offline failure: must set isOfflineError = true and NOT crash; local calculators still work
        coordinator.startRun("Delete saved calculation #10")
        assertEquals(AgentRunStatus.FAILED, coordinator.state.value.status)
        assertTrue(coordinator.state.value.isOfflineError)
        assertEquals("NETWORK_UNAVAILABLE", coordinator.state.value.errorCode)

        // Verify local calculator works completely offline while backend is unreachable
        val offlineCalc = toolExecutor.execute(
            AgentToolRequest(
                requestId = "offline_calc_1",
                toolId = "calc.run",
                arguments = mapOf(
                    "calculatorId" to "DISCOUNT",
                    "inputs" to mapOf("originalPrice" to 200.0, "discountPercent" to 20.0)
                )
            )
        )
        assertTrue("Local calculator must work 100% offline", offlineCalc.isSuccess)

        // 2. Network restored -> retryLastOperation() succeeds and persists pending approval snapshot
        shouldFailNetwork = false
        coordinator.retryLastOperation()
        assertEquals(AgentRunStatus.AWAITING_APPROVAL, coordinator.state.value.status)
        assertEquals("run_rec_i1", coordinator.state.value.activeRunId)
        assertEquals(1, coordinator.state.value.pendingApprovals.size)

        // 3. Simulate process death & recreation: create brand-new Repository + Coordinator from Context
        val recreatedRepository = AgentRepository(apiClient = apiClient, context = context)
        val recreatedCoordinator = AgentRunCoordinator(repository = recreatedRepository, toolExecutor = toolExecutor)
        assertTrue(
            "Recreated coordinator must restore persisted snapshot from SharedPreferences",
            recreatedCoordinator.restoreLocalSnapshotIfPresent()
        )
        assertEquals("run_rec_i1", recreatedCoordinator.state.value.activeRunId)
        assertEquals("conv_rec_i1", recreatedCoordinator.state.value.conversationId)
        assertEquals(1, recreatedCoordinator.state.value.pendingApprovals.size)

        recreatedCoordinator.recoverPendingOperation()
        assertTrue("recoverPendingOperation must poll /api/v1/agent/status", statusPolled)
        assertEquals(AgentRunStatus.AWAITING_APPROVAL, recreatedCoordinator.state.value.status)
    }

    // =========================================================================
    // Additional Guard & Tool Registry Tests
    // =========================================================================
    @Test
    fun testToolRegistryCompletenessAndRiskClassification() {
        val allTools = AgentLocalToolRegistry.allTools
        assertTrue("Registry must expose at least 30 allowlisted tools", allTools.size >= 30)

        val groups = allTools.map { it.group }.toSet()
        assertEquals(AgentCapabilityGroup.entries.toSet(), groups)

        val destructiveIds = listOf("plan.delete", "saved.delete", "history.delete", "calendar.delete_item")
        for (id in destructiveIds) {
            val tool = AgentLocalToolRegistry.getTool(id)
            assertNotNull("Tool $id must exist", tool)
            assertEquals(ToolRiskClassification.DESTRUCTIVE_OR_SENSITIVE, tool!!.riskClassification)
            assertTrue("Tool $id must require approval", tool.requiresApproval)
        }
    }

    @Test
    fun testUnauthorizedToolRejection() = runBlocking {
        val unauthorizedReq = AgentToolRequest(
            requestId = "req_unauth_1",
            toolId = "system.exec_shell",
            arguments = mapOf("cmd" to "rm -rf /")
        )
        val result = toolExecutor.execute(unauthorizedReq)
        assertEquals(AgentToolResult.STATUS_REJECTED_UNAUTHORIZED, result.status)
        assertEquals("UNAUTHORIZED_TOOL", result.errorCode)
        assertFalse(result.isSuccess)
    }

    @Test
    fun testArgumentValidationForToolsAndCalculators() {
        val navInvalid = AgentLocalToolRegistry.validateRequest("app.navigate", emptyMap())
        assertTrue(navInvalid is ToolValidationResult.InvalidArguments)

        val navForbiddenRoute = AgentLocalToolRegistry.validateRequest(
            "app.navigate",
            mapOf("route" to "https://evil.example.com")
        )
        assertTrue(navForbiddenRoute is ToolValidationResult.InvalidArguments)

        val navValid = AgentLocalToolRegistry.validateRequest(
            "app.navigate",
            mapOf("route" to "plans")
        )
        assertEquals(ToolValidationResult.Valid, navValid)

        val breakEvenInvalid = AgentLocalToolRegistry.validateRequest(
            "calc.run",
            mapOf(
                "calculatorId" to "BREAKEVEN",
                "inputs" to mapOf(
                    "fixedCosts" to 5000.0,
                    "variableCostPerUnit" to 50.0,
                    "sellingPricePerUnit" to 40.0
                )
            )
        )
        assertTrue(breakEvenInvalid is ToolValidationResult.InvalidArguments)
    }

    @Test
    fun testDuplicateToolCallPreventionIdempotency() = runBlocking {
        val req1 = AgentToolRequest(
            requestId = "req_100",
            toolId = "plan.create",
            idempotencyKey = "idem_create_retirement_plan",
            arguments = mapOf("title" to "Retirement 2045", "type" to "SAVINGS_PLAN")
        )
        val firstResult = toolExecutor.execute(req1)
        assertEquals(AgentToolResult.STATUS_SUCCESS, firstResult.status)
        assertFalse(firstResult.fromIdempotencyCache)

        val req2 = req1.copy(requestId = "req_101")
        val secondResult = toolExecutor.execute(req2)
        assertEquals(AgentToolResult.STATUS_DEDUPLICATED, secondResult.status)
        assertTrue(secondResult.fromIdempotencyCache)
        assertEquals(firstResult.output["planId"], secondResult.output["planId"])

        val allPlans = planRepository.observePlansList("", null).first()
        assertEquals("Exactly 1 plan must exist after deduplicated retry", 1, allPlans.size)
    }

    @Test
    fun testAllElevenCalculatorEnginesViaToolExecutor() = runBlocking {
        val cases = listOf(
            "CURRENCY" to mapOf("amount" to 250.0, "fromCurrency" to "USD", "toCurrency" to "EUR"),
            "SALARY" to mapOf("grossAmount" to 6000.0, "isAnnualInput" to false, "taxPercentage" to 15.0, "pensionPercentage" to 8.0, "bonusAmount" to 1000.0),
            "TAX" to mapOf("grossIncome" to 95000.0, "country" to "United States", "filingStatusId" to "SINGLE"),
            "COMPOUND" to mapOf("principal" to 10000.0, "annualRatePercent" to 8.0, "years" to 10, "compoundingFrequency" to 12, "monthlyContribution" to 250.0),
            "MORTGAGE" to mapOf("homePrice" to 400000.0, "downPayment" to 80000.0, "loanTermYears" to 30, "annualInterestRatePercent" to 6.5),
            "LOAN" to mapOf("loanAmount" to 75000.0, "annualInterestRatePercent" to 9.0, "loanTermYears" to 5.0),
            "MARGIN" to mapOf("revenue" to 12000.0, "cost" to 7500.0),
            "ROI" to mapOf("initialInvestment" to 20000.0, "finalReturn" to 28000.0, "holdingPeriodYears" to 2.0),
            "BREAKEVEN" to mapOf("fixedCosts" to 15000.0, "variableCostPerUnit" to 25.0, "sellingPricePerUnit" to 65.0),
            "DISCOUNT" to mapOf("originalPrice" to 500.0, "discountPercent" to 25.0),
            "PERCENTAGE" to mapOf("mode" to "PERCENT_OF_Y", "valX" to 15.0, "valY" to 800.0)
        )

        for ((calcId, inputs) in cases) {
            val res = toolExecutor.execute(
                AgentToolRequest(
                    requestId = "calc_run_$calcId",
                    toolId = "calc.run",
                    arguments = mapOf("calculatorId" to calcId, "inputs" to inputs)
                )
            )
            assertTrue("Calculator $calcId failed: ${res.errorMessage}", res.isSuccess)
            val primaryResult = res.output["primaryResult"]?.toString().orEmpty()
            assertTrue("Calculator $calcId must return non-empty primaryResult", primaryResult.isNotBlank())
        }
    }

    @Test
    fun testForbiddenServerSecretsGuard() {
        assertThrows(SecurityException::class.java) {
            AgentConfig.assertNoForbiddenServerSecrets("GEMINI_API_KEY=AIzaSy12345", "header")
        }
        assertThrows(SecurityException::class.java) {
            AgentConfig.assertNoForbiddenServerSecrets("OPENAI_API_KEY=sk-proj-abc123", "header")
        }
        assertThrows(SecurityException::class.java) {
            AgentConfig.assertNoForbiddenServerSecrets("sb_secret_987654321", "token")
        }
        assertThrows(SecurityException::class.java) {
            AgentConfig.assertNoForbiddenServerSecrets("SUPABASE_SERVICE_ROLE_KEY=eyJ...", "token")
        }
    }

    @Test
    fun testStructuredBlocksAttachmentsAndConversationHistory() = runBlocking {
        var capturedAttachments: List<AgentAttachment> = emptyList()
        val coordinator = createAuthenticatedCoordinator(
            onStart = { req, _ ->
                capturedAttachments = req.clientContext.attachments
                Response.success(
                    AgentRun(
                        ok = true,
                        runId = "run_full_spec",
                        conversationId = "conv_full_spec",
                        interactionId = "int_full_spec",
                        status = "completed",
                        events = listOf(
                            AgentEvent(id = "e1", runId = "run_full_spec", type = "planning", title = "Read current settings & currency"),
                            AgentEvent(id = "e2", runId = "run_full_spec", type = "tool_completed", title = "Ran Compound Interest calculator")
                        ),
                        structuredResponse = AgentStructuredResponse(
                            summaryText = "Contributing **$600/mo** at **8%** grows to **$225,840**.",
                            isPartial = true,
                            partialMessage = "Payment terms were missing on page 1.",
                            blocks = listOf(
                                AgentUiBlock(type = "heading", title = "10-year savings projection", subtitle = "Monthly compounding"),
                                AgentUiBlock(
                                    type = "metrics",
                                    metrics = listOf(
                                        AgentMetricItem(label = "Final balance", value = "$225,840"),
                                        AgentMetricItem(label = "Contributed", value = "$84,000"),
                                        AgentMetricItem(label = "Interest", value = "+$141,840", isPositive = true)
                                    )
                                ),
                                AgentUiBlock(
                                    type = "chart",
                                    title = "Growth trajectory",
                                    badgeText = "10 yrs",
                                    chartPoints = listOf(
                                        AgentChartPoint("Now", 12000.0),
                                        AgentChartPoint("Yr 5", 81540.0),
                                        AgentChartPoint("Yr 10", 225840.0)
                                    )
                                ),
                                AgentUiBlock(
                                    type = "table",
                                    title = "Milestone breakdown",
                                    tableHeaders = listOf("Year", "Paid in", "Interest", "Total"),
                                    tableRows = listOf(
                                        listOf("Year 2", "$26,400", "+$5,120", "$31,520"),
                                        listOf("Year 10", "$84,000", "+$141,840", "$225,840")
                                    )
                                ),
                                AgentUiBlock(
                                    type = "calculation_card",
                                    calculationCard = AgentCalculationCardData(
                                        calculatorId = "COMPOUND",
                                        calculatorTitle = "Compound Interest",
                                        primaryLabel = "Result",
                                        primaryResult = "$225,840.18",
                                        inputsSummary = "$12,000 + $600/mo @ 8%",
                                        supportingMetrics = listOf(
                                            AgentMetricItem("Starting principal", "$12,000"),
                                            AgentMetricItem("Monthly contribution", "$600")
                                        )
                                    )
                                ),
                                AgentUiBlock(
                                    type = "plan_preview",
                                    planPreview = AgentPlanPreviewData(
                                        planId = 1L,
                                        title = "10-Year Wealth Builder",
                                        planType = "SAVINGS_PLAN",
                                        completedCount = 1,
                                        totalCount = 3,
                                        progressPercent = 5,
                                        targetLabel = "Target $225,840 · $12,000 saved",
                                        statusBadge = "Draft",
                                        highlights = listOf("Auto-transfer $600 on the 1st", "Quarterly rate check")
                                    )
                                ),
                                AgentUiBlock(
                                    type = "schedule_preview",
                                    scheduleItems = listOf(
                                        AgentSchedulePreviewData(
                                            scheduleId = "SCHED_1",
                                            title = "Monthly investment transfer",
                                            scheduleType = "REMINDER",
                                            startAtMillis = 1796083200000L,
                                            formattedDateTime = "Dec 1",
                                            recurrenceSummary = "Repeats monthly · 9:00 AM",
                                            amountFormatted = "$600"
                                        )
                                    )
                                ),
                                AgentUiBlock(
                                    type = "checklist",
                                    title = "Checklist",
                                    checklistItems = listOf(
                                        AgentChecklistRow(id = 1L, planId = 1L, text = "Link Compound Interest calculation", isChecked = true),
                                        AgentChecklistRow(id = 2L, planId = 1L, text = "Set up standing order for the 1st", isChecked = false)
                                    )
                                ),
                                AgentUiBlock(
                                    type = "partial_result",
                                    title = "Partial result",
                                    body = "Payment terms were missing on page 1 — defaulted due date to 14 days."
                                ),
                                AgentUiBlock(
                                    type = "copy_card",
                                    title = "Copy-ready summary",
                                    copyText = "Invoice #INV-2048 · Northwind Studio\nTotal due: $4,752.00"
                                )
                            ),
                            continuationChips = listOf(
                                AgentContinuationChip(id = "c1", label = "Try $800 / mo", prompt = "Try $800 / mo", iconType = "sparkle")
                            )
                        )
                    )
                )
            }
        )

        val invoiceAttachment = AgentAttachment(
            name = "Q4_Invoice.pdf",
            mimeType = "application/pdf",
            sizeBytes = 42_000L,
            kind = "file"
        )
        coordinator.startRun(
            prompt = "Break down this invoice and project savings",
            attachments = listOf(invoiceAttachment)
        )

        assertEquals(1, capturedAttachments.size)
        assertEquals("Q4_Invoice.pdf", capturedAttachments.first().name)

        val stateAfterRun = coordinator.state.value
        assertEquals(AgentRunStatus.COMPLETED, stateAfterRun.status)
        assertNotNull(stateAfterRun.elapsedSeconds)
        assertEquals(10, stateAfterRun.structuredResponse?.blocks?.size)
        assertEquals(1, stateAfterRun.conversationHistory.size)
        assertEquals("conv_full_spec", stateAfterRun.conversationHistory.first().conversationId)

        // Start a new conversation and verify history is preserved and restorable
        coordinator.startNewConversation()
        assertTrue(coordinator.state.value.messages.isEmpty())
        assertEquals(1, coordinator.state.value.conversationHistory.size)

        coordinator.loadConversationThread("conv_full_spec")
        assertEquals("conv_full_spec", coordinator.state.value.conversationId)
        assertEquals("int_full_spec", coordinator.state.value.interactionId)
        assertEquals(2, coordinator.state.value.messages.size)
        assertEquals(1, coordinator.state.value.messages.first().attachments.size)
    }

    private fun createAuthenticatedCoordinator(
        onStart: suspend (AgentStartRequest, Map<String, String>) -> Response<AgentRun>,
        onContinue: suspend (AgentContinueRequest, Map<String, String>) -> Response<AgentRun> = { req, _ ->
            Response.success(AgentRun(ok = true, runId = req.runId, status = "completed"))
        },
        onApprove: suspend (AgentApproveRequest, Map<String, String>) -> Response<AgentRun> = { req, _ ->
            Response.success(AgentRun(ok = true, runId = req.runId, status = "completed"))
        }
    ): AgentRunCoordinator {
        val tokenProvider = ConfigurableAgentSessionTokenProvider(
            initialState = AgentAuthSessionState.AuthenticatedUser(
                userId = "user_test",
                email = "test@dexcalc.app",
                accessToken = "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9.valid_user_jwt.sig",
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
                Response.success(AgentRun(ok = true, runId = runId, status = "completed"))
        }
        val apiClient = AgentApiClient(
            config = AgentConfig(),
            tokenProvider = tokenProvider,
            apiServiceOverride = service
        )
        val repository = AgentRepository(apiClient = apiClient, context = context)
        return AgentRunCoordinator(repository = repository, toolExecutor = toolExecutor)
    }
}
