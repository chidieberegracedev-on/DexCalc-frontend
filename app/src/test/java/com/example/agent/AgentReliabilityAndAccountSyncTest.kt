package com.example.agent

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.util.Base64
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
import com.example.agent.model.AgentApproveRequest
import com.example.agent.model.AgentArtifactResolveRequest
import com.example.agent.model.AgentArtifactResolveResponse
import com.example.agent.model.AgentAttachment
import com.example.agent.model.AgentAttachmentCompleteRequest
import com.example.agent.model.AgentAttachmentCompleteResponse
import com.example.agent.model.AgentAttachmentUploadStatus
import com.example.agent.model.AgentAttachmentUploadUrlRequest
import com.example.agent.model.AgentAttachmentUploadUrlResponse
import com.example.agent.model.AgentCancelRequest
import com.example.agent.model.AgentContinueRequest
import com.example.agent.model.AgentDownloadBlockData
import com.example.agent.model.AgentHealthResponse
import com.example.agent.model.AgentMessage
import com.example.agent.model.AgentRemoteAttachmentMetadata
import com.example.agent.model.AgentResolvedArtifactPayload
import com.example.agent.model.AgentRun
import com.example.agent.model.AgentRunStatus
import com.example.agent.model.AgentSkillsResponse
import com.example.agent.model.AgentStartRequest
import com.example.agent.model.AgentStructuredResponse
import com.example.agent.model.AgentThreadCursor
import com.example.agent.model.AgentThreadMetadata
import com.example.agent.model.AgentThreadStatusResponse
import com.example.agent.model.AgentThreadsListResponse
import com.example.agent.model.AgentUiBlock
import com.example.agent.model.AgentWebsiteBlockData
import com.example.agent.network.AgentApiClient
import com.example.agent.network.AgentApiResult
import com.example.agent.network.AgentApiService
import com.example.agent.network.ArtifactUrlFetcher
import com.example.agent.network.SignedUrlByteUploader
import com.example.agent.repository.AgentRepository
import com.example.agent.ui.AgentDownloadCard
import com.example.data.db.DexCalcDatabase
import com.example.data.preferences.UserSettings
import com.example.data.repository.CalendarRepository
import com.example.data.repository.PlanRepository
import com.example.reminder.AndroidReminderScheduler
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.net.SocketTimeoutException
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Phase 10 regression suite verifying all 17 reliability, cross-device account synchronization,
 * active-run recovery, attachment retry, website preview/ZIP, PDF binary download,
 * incognito exclusion, and multi-account isolation guarantees.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AgentReliabilityAndAccountSyncTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private lateinit var context: Context
    private lateinit var db: DexCalcDatabase
    private lateinit var toolExecutor: AgentToolExecutor

    private val samplePdfBytes: ByteArray =
        "%PDF-1.7\n1 0 obj<<>>endobj\ntrailer<<>>\n%%EOF\n".toByteArray(Charsets.US_ASCII)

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

    // -------------------------------------------------------------------------
    // 1. Cross-device account thread discovery (Phone A -> Phone B)
    // -------------------------------------------------------------------------
    @Test
    fun test01_conversationCreatedOnPhoneAAppearsOnPhoneBAfterSignIn() = runBlocking {
        val serverThreads = mutableListOf<AgentThreadMetadata>()
        val serverMessagesByThread = mutableMapOf<String, List<AgentMessage>>()

        val sharedBackend = createMockService(
            onStart = { req, _ ->
                val threadId = "thread_cross_device_1"
                val title = "Retirement Savings Plan"
                val msgs = listOf(
                    AgentMessage(
                        id = "srv_u_1",
                        serverMessageId = "srv_u_1",
                        clientMessageId = req.clientMessageId,
                        role = "user",
                        content = req.prompt,
                        createdAt = 1_700_000_001_000L
                    ),
                    AgentMessage(
                        id = "srv_a_1",
                        serverMessageId = "srv_a_1",
                        role = "assistant",
                        content = "Saving $600/month at 7% reaches $312,000 in 20 years.",
                        createdAt = 1_700_000_002_000L,
                        turnRunId = "run_phone_a_1"
                    )
                )
                serverMessagesByThread[threadId] = msgs
                serverThreads.add(
                    AgentThreadMetadata(
                        id = threadId,
                        title = title,
                        subtitle = "Saving $600/month at 7%...",
                        createdAtIso = "2026-11-26T10:00:00Z",
                        updatedAtIso = "2026-11-26T10:00:02Z"
                    )
                )
                Response.success(
                    AgentRun(
                        ok = true,
                        runId = "run_phone_a_1",
                        threadId = threadId,
                        threadTitle = title,
                        status = "completed",
                        messages = msgs,
                        structuredResponse = AgentStructuredResponse(
                            summaryText = "Saving $600/month at 7% reaches $312,000 in 20 years."
                        )
                    )
                )
            },
            onAccountThreads = { _, _, _, _ ->
                Response.success(
                    AgentThreadsListResponse(
                        ok = true,
                        threads = serverThreads.toList(),
                        hasMore = false
                    )
                )
            },
            onThreadHistory = { threadId, _, _, _ ->
                Response.success(
                    AgentThreadStatusResponse(
                        ok = true,
                        threadId = threadId,
                        thread = serverThreads.firstOrNull { it.effectiveId == threadId },
                        messages = serverMessagesByThread[threadId].orEmpty(),
                        hasMore = false
                    )
                )
            }
        )

        // Phone A creates conversation
        val dbPhoneA = Room.inMemoryDatabaseBuilder(context, DexCalcDatabase::class.java)
            .allowMainThreadQueries().build()
        val phoneA = buildCoordinator(userId = "user_shared_acct", database = dbPhoneA, service = sharedBackend)
        phoneA.startRun("Help me plan retirement savings")
        assertEquals("thread_cross_device_1", phoneA.state.value.conversationId)
        assertEquals("Retirement Savings Plan", phoneA.state.value.activeThreadTitle)
        dbPhoneA.close()

        // Phone B (separate local Room DB) signs in with same account and syncs account threads
        val dbPhoneB = Room.inMemoryDatabaseBuilder(context, DexCalcDatabase::class.java)
            .allowMainThreadQueries().build()
        val phoneB = buildCoordinator(userId = "user_shared_acct", database = dbPhoneB, service = sharedBackend)
        val synced = phoneB.syncAccountThreads()
        assertTrue(synced)

        val discovered = phoneB.state.value.conversationHistory
        assertEquals(1, discovered.size)
        assertEquals("thread_cross_device_1", discovered.first().conversationId)
        assertEquals("Retirement Savings Plan", discovered.first().title)

        // Opening the thread on Phone B hydrates full server messages
        phoneB.openAndSyncConversationThread("thread_cross_device_1")
        assertEquals(2, phoneB.state.value.messages.size)
        assertEquals("Help me plan retirement savings", phoneB.state.value.messages[0].content)
        assertEquals("Saving $600/month at 7% reaches $312,000 in 20 years.", phoneB.state.value.messages[1].content)
        dbPhoneB.close()
    }

    // -------------------------------------------------------------------------
    // 2. Force-stopping and restarting restores thread list & full thread history
    // -------------------------------------------------------------------------
    @Test
    fun test02_forceStopAndRestartRestoresThreadListAndFullThreadHistory() = runBlocking {
        val threadId = "thread_restart_persist_1"
        val remoteMessages = listOf(
            AgentMessage(id = "u_r1", serverMessageId = "u_r1", role = "user", content = "Calculate ROI on $10,000", createdAt = 1000L),
            AgentMessage(id = "a_r1", serverMessageId = "a_r1", role = "assistant", content = "ROI is 45% over 3 years.", createdAt = 2000L, turnRunId = "run_r1")
        )
        val service = createMockService(
            onStart = { req, _ ->
                Response.success(
                    AgentRun(
                        ok = true,
                        runId = "run_r1",
                        threadId = threadId,
                        threadTitle = "ROI Calculation",
                        status = "completed",
                        messages = listOf(
                            AgentMessage(id = "u_r1", serverMessageId = "u_r1", clientMessageId = req.clientMessageId, role = "user", content = req.prompt, createdAt = 1000L)
                        ),
                        structuredResponse = AgentStructuredResponse(summaryText = "ROI is 45% over 3 years.")
                    )
                )
            },
            onThreadHistory = { tid, _, _, _ ->
                Response.success(
                    AgentThreadStatusResponse(
                        ok = true,
                        threadId = tid,
                        thread = AgentThreadMetadata(id = tid, title = "ROI Calculation"),
                        messages = remoteMessages,
                        hasMore = false
                    )
                )
            }
        )

        // Session 1 before force-stop
        val session1 = buildCoordinator(userId = "user_restart", database = db, service = service)
        session1.startRun("Calculate ROI on $10,000")
        session1.persistCurrentThreadToRoom()

        // Simulate app force-stop and restart: fresh Repository + Coordinator on same Room DB
        val session2 = buildCoordinator(userId = "user_restart", database = db, service = service)
        session2.hydrateFromLocalCache()

        assertTrue(session2.state.value.conversationHistory.any { it.conversationId == threadId && it.title == "ROI Calculation" })

        // Open thread after restart -> immediate Room cache + server sync
        session2.openAndSyncConversationThread(threadId)
        assertEquals(threadId, session2.state.value.conversationId)
        assertEquals(2, session2.state.value.messages.size)
        assertEquals("Calculate ROI on $10,000", session2.state.value.messages[0].content)
        assertEquals("ROI is 45% over 3 years.", session2.state.value.messages[1].content)
    }

    // -------------------------------------------------------------------------
    // 3. Persistent first-message titles identical across devices & never overwritten
    // -------------------------------------------------------------------------
    @Test
    fun test03_conversationTitlesStayConsistentAcrossDevicesAndAreNotOverwritten() = runBlocking {
        val threadId = "thread_title_stable"
        val establishedTitle = "Mortgage Refinance Breakdown"
        var turn = 0

        val service = createMockService(
            onStart = { req, _ ->
                turn++
                Response.success(
                    AgentRun(
                        ok = true,
                        runId = "run_title_$turn",
                        threadId = threadId,
                        // Backend sets title on turn 1; subsequent turns return same or null title
                        threadTitle = if (turn == 1) establishedTitle else null,
                        thread = AgentThreadMetadata(id = threadId, title = establishedTitle),
                        status = "completed",
                        messages = listOf(
                            AgentMessage(id = "u_t$turn", serverMessageId = "u_t$turn", clientMessageId = req.clientMessageId, role = "user", content = req.prompt, createdAt = turn * 1000L)
                        ),
                        structuredResponse = AgentStructuredResponse(summaryText = "Reply $turn")
                    )
                )
            },
            onAccountThreads = { _, _, _, _ ->
                Response.success(
                    AgentThreadsListResponse(
                        ok = true,
                        threads = listOf(
                            AgentThreadMetadata(id = threadId, title = establishedTitle, updatedAtIso = "2026-11-26T12:00:00Z")
                        )
                    )
                )
            }
        )

        val phoneA = buildCoordinator(userId = "user_title_acct", database = db, service = service)
        phoneA.startRun("Compare 15-year vs 30-year mortgage refinance")
        assertEquals(establishedTitle, phoneA.state.value.activeThreadTitle)
        assertTrue(phoneA.state.value.activeThreadHasServerTitle)

        // Follow-up message must NOT overwrite established conversation title
        phoneA.startRun("What if rates drop by 1% next year?")
        assertEquals(establishedTitle, phoneA.state.value.activeThreadTitle)
        phoneA.persistCurrentThreadToRoom()

        val savedInRoom = db.agentChatDao().getThreadByIdForAccount("user_title_acct", threadId)
        assertNotNull(savedInRoom)
        assertEquals(establishedTitle, savedInRoom!!.title)
        assertTrue(savedInRoom.hasServerTitle)

        // Phone B discovers exact same title
        val dbB = Room.inMemoryDatabaseBuilder(context, DexCalcDatabase::class.java).allowMainThreadQueries().build()
        val phoneB = buildCoordinator(userId = "user_title_acct", database = dbB, service = service)
        phoneB.syncAccountThreads()
        assertEquals(establishedTitle, phoneB.state.value.conversationHistory.first().title)
        dbB.close()
    }

    // -------------------------------------------------------------------------
    // 4. Messages render in strict chronological order (createdAt ASC + ID tie-breaker)
    // -------------------------------------------------------------------------
    @Test
    fun test04_messagesRenderInStrictChronologicalOrderWithIdTieBreaker() = runBlocking {
        val threadId = "thread_chrono_order"
        // Deliberately unsorted & tied timestamps
        val unsortedServerMessages = listOf(
            AgentMessage(id = "msg_04", serverMessageId = "msg_04", role = "assistant", content = "Fourth", createdAt = 3000L),
            AgentMessage(id = "msg_02_b", serverMessageId = "msg_02_b", role = "assistant", content = "Second-B", createdAt = 2000L),
            AgentMessage(id = "msg_01", serverMessageId = "msg_01", role = "user", content = "First", createdAt = 1000L),
            AgentMessage(id = "msg_02_a", serverMessageId = "msg_02_a", role = "user", content = "Second-A", createdAt = 2000L)
        )

        val service = createMockService(
            onThreadHistory = { tid, _, _, _ ->
                Response.success(
                    AgentThreadStatusResponse(
                        ok = true,
                        threadId = tid,
                        thread = AgentThreadMetadata(id = tid, title = "Chrono Check"),
                        messages = unsortedServerMessages,
                        hasMore = false
                    )
                )
            }
        )

        val coordinator = buildCoordinator(userId = "user_chrono", database = db, service = service)
        coordinator.openAndSyncConversationThread(threadId)

        val ordered = coordinator.state.value.messages.map { it.content }
        assertEquals(listOf("First", "Second-A", "Second-B", "Fourth"), ordered)
    }

    // -------------------------------------------------------------------------
    // 5. Slow build hitting /status timeouts & network drops does NOT fail and completes
    // -------------------------------------------------------------------------
    @Test
    fun test05_slowBuildWithStatusTimeoutsAndNetworkDropsDoesNotFailAndCompletes() = runBlocking {
        var pollCount = 0
        val service = createMockService(
            onStart = { req, _ ->
                Response.success(
                    AgentRun(
                        ok = true,
                        runId = "run_slow_build_99",
                        threadId = "thread_slow_build",
                        threadTitle = "SaaS Landing Page",
                        status = "in_progress",
                        messages = listOf(
                            AgentMessage(id = "u_slow", serverMessageId = "u_slow", clientMessageId = req.clientMessageId, role = "user", content = req.prompt, createdAt = 1000L)
                        )
                    )
                )
            },
            onStatus = { runId, _ ->
                pollCount++
                when (pollCount) {
                    1 -> throw SocketTimeoutException("Read timed out during /status")
                    2 -> throw IOException("Temporary network drop")
                    3 -> Response.error(503, """{"ok":false,"error":{"code":"TEMP_BUSY","message":"Busy"}}""".toResponseBody("application/json".toMediaType()))
                    4 -> Response.success(AgentRun(ok = true, runId = runId, threadId = "thread_slow_build", status = "in_progress"))
                    else -> Response.success(
                        AgentRun(
                            ok = true,
                            runId = runId,
                            threadId = "thread_slow_build",
                            status = "completed",
                            structuredResponse = AgentStructuredResponse(
                                summaryText = "Your SaaS landing page is ready.",
                                blocks = listOf(
                                    AgentUiBlock(
                                        id = "blk_site_1",
                                        type = "website",
                                        title = "SaaS Landing Page",
                                        website = AgentWebsiteBlockData(
                                            artifactId = "art_slow_site_99",
                                            title = "SaaS Landing Page",
                                            entryFile = "index.html",
                                            fileCount = 4
                                        )
                                    )
                                )
                            )
                        )
                    )
                }
            }
        )

        val coordinator = buildCoordinator(
            userId = "user_slow",
            database = db,
            service = service,
            pollIntervalMs = 2L
        )
        coordinator.startRun("Build a SaaS landing page")

        assertEquals(AgentRunStatus.COMPLETED, coordinator.state.value.status)
        assertFalse(coordinator.state.value.isReconnectingStatusPoll)
        assertEquals(5, pollCount)
        assertEquals(1, coordinator.state.value.messages.count { it.role == "user" })
        assertEquals(1, coordinator.state.value.messages.count { it.role == "assistant" })
        assertEquals("Your SaaS landing page is ready.", coordinator.state.value.structuredResponse?.summaryText)
        assertTrue(db.agentChatDao().getActiveRunsForAccount("user_slow").isEmpty())
    }

    // -------------------------------------------------------------------------
    // 6. Website build started before backgrounding/restart resumes without duplicate /start
    // -------------------------------------------------------------------------
    @Test
    fun test06_websiteBuildResumesAfterProcessRestartWithoutDuplicateStart() = runBlocking {
        var startCount = 0
        val polledRuns = mutableListOf<String>()
        var backendCompleted = false

        val service = createMockService(
            onStart = { req, _ ->
                startCount++
                Response.success(
                    AgentRun(
                        ok = true,
                        runId = "run_bg_website_77",
                        threadId = "thread_bg_website_77",
                        threadTitle = "Portfolio Site",
                        status = "in_progress",
                        messages = listOf(
                            AgentMessage(id = "u_bg", serverMessageId = "u_bg", clientMessageId = req.clientMessageId, role = "user", content = req.prompt, createdAt = 1000L)
                        )
                    )
                )
            },
            onStatus = { runId, _ ->
                polledRuns.add(runId)
                if (!backendCompleted) {
                    Response.success(AgentRun(ok = true, runId = runId, threadId = "thread_bg_website_77", status = "in_progress"))
                } else {
                    Response.success(
                        AgentRun(
                            ok = true,
                            runId = runId,
                            threadId = "thread_bg_website_77",
                            status = "completed",
                            structuredResponse = AgentStructuredResponse(
                                summaryText = "Portfolio website built.",
                                blocks = listOf(
                                    AgentUiBlock(
                                        id = "blk_site_bg",
                                        type = "website",
                                        website = AgentWebsiteBlockData(
                                            artifactId = "art_bg_portfolio",
                                            title = "Portfolio Site",
                                            entryFile = "index.html"
                                        )
                                    )
                                )
                            )
                        )
                    )
                }
            }
        )

        // Simulate app starting build and getting backgrounded/killed while still in_progress
        val session1 = buildCoordinator(
            userId = "user_bg_resume",
            database = db,
            service = service,
            pollIntervalMs = 5L,
            maxStatusPollAttempts = 1
        )
        session1.startRun("Create my portfolio website")
        assertEquals(1, startCount)

        // Persisted active run MUST survive in Room `agent_active_runs`
        val persistedActiveRuns = db.agentChatDao().getActiveRunsForAccount("user_bg_resume")
        assertEquals(1, persistedActiveRuns.size)
        assertEquals("run_bg_website_77", persistedActiveRuns.first().runId)

        // Backend finishes while app is closed
        backendCompleted = true

        // Fresh process/ViewModel after restart calls recoverPendingOperation()
        val session2 = buildCoordinator(
            userId = "user_bg_resume",
            database = db,
            service = service,
            pollIntervalMs = 2L
        )
        session2.recoverPendingOperation()

        assertEquals("Recovery must NEVER create a duplicate /start", 1, startCount)
        assertTrue(polledRuns.contains("run_bg_website_77"))
        assertEquals(AgentRunStatus.COMPLETED, session2.state.value.status)
        val siteBlock = session2.state.value.structuredResponse?.blocks?.firstOrNull()?.effectiveWebsite
        assertNotNull("Completed website card must be rendered after recovery", siteBlock)
        assertEquals("art_bg_portfolio", siteBlock!!.artifactId)
        assertTrue(db.agentChatDao().getActiveRunsForAccount("user_bg_resume").isEmpty())
    }

    // -------------------------------------------------------------------------
    // 7. PDF generation completes and downloads valid binary PDF via /artifacts/resolve
    // -------------------------------------------------------------------------
    @Test
    fun test07_pdfGenerationCompletesAndDownloadsValidBinaryPdf() = runBlocking {
        var resolveCalled = false
        val service = createMockService(
            onStart = { req, _ ->
                Response.success(
                    AgentRun(
                        ok = true,
                        runId = "run_pdf_gen_1",
                        threadId = "thread_pdf_gen_1",
                        threadTitle = "Q4 Cashflow PDF",
                        status = "completed",
                        messages = listOf(
                            AgentMessage(id = "u_pdf", serverMessageId = "u_pdf", clientMessageId = req.clientMessageId, role = "user", content = req.prompt, createdAt = 1000L)
                        ),
                        structuredResponse = AgentStructuredResponse(
                            summaryText = "Your Q4 Cashflow Report PDF is ready.",
                            blocks = listOf(
                                AgentUiBlock(
                                    id = "blk_pdf_1",
                                    type = "download",
                                    download = AgentDownloadBlockData(
                                        artifactId = "art_pdf_q4",
                                        fileName = "q4-cashflow-report",
                                        mime = "application/pdf",
                                        title = "Q4 Cashflow Report"
                                    )
                                )
                            )
                        )
                    )
                )
            },
            onResolveArtifact = { req, _ ->
                resolveCalled = true
                assertEquals("art_pdf_q4", req.artifactId)
                Response.success(
                    AgentArtifactResolveResponse(
                        ok = true,
                        artifactId = "art_pdf_q4",
                        downloadUrl = "https://cdn.dexcalc.app/signed/q4-cashflow-report.pdf?sig=fresh",
                        fileName = "q4-cashflow-report.pdf",
                        mime = "application/pdf"
                    )
                )
            }
        )

        val repo = buildRepository(
            userId = "user_pdf",
            database = db,
            service = service,
            urlFetcher = ArtifactUrlFetcher { url ->
                assertEquals("https://cdn.dexcalc.app/signed/q4-cashflow-report.pdf?sig=fresh", url)
                AgentApiResult.Success(samplePdfBytes)
            }
        )
        val coordinator = AgentRunCoordinator(repository = repo, toolExecutor = toolExecutor, pollIntervalMillis = 2L)
        coordinator.startRun("Generate a PDF report of my Q4 cashflow")

        assertEquals(AgentRunStatus.COMPLETED, coordinator.state.value.status)
        val downloadBlock = coordinator.state.value.structuredResponse?.blocks?.firstOrNull()?.effectiveDownload
        assertNotNull(downloadBlock)
        assertTrue(downloadBlock!!.isPdf)

        val downloadRes = repo.downloadDownloadBlockArtifact(downloadBlock, threadId = "thread_pdf_gen_1")
        assertTrue(resolveCalled)
        assertTrue(downloadRes is AgentApiResult.Success)
        val payload = (downloadRes as AgentApiResult.Success).data
        assertTrue(payload.fileName.endsWith(".pdf"))
        assertEquals("application/pdf", payload.mimeType)
        assertTrue(AgentRepository.isValidPdfBytes(payload.bytes))
        assertArrayEquals(samplePdfBytes, payload.bytes)
    }

    // -------------------------------------------------------------------------
    // 8. Retrying after /start network failure reuses persisted clientMessageId
    // -------------------------------------------------------------------------
    @Test
    fun test08_retryAfterStartNetworkFailureReusesPersistedClientMessageIdWithoutDuplicates() = runBlocking {
        val seenIds = mutableListOf<String>()
        var attempts = 0
        val service = createMockService(
            onStart = { req, _ ->
                attempts++
                seenIds.add(req.clientMessageId.orEmpty())
                if (attempts == 1) {
                    throw IOException("Offline during /start")
                }
                Response.success(
                    AgentRun(
                        ok = true,
                        runId = "run_retry_ok",
                        threadId = "thread_retry_ok",
                        threadTitle = "Tax Estimate",
                        status = "completed",
                        messages = listOf(
                            AgentMessage(id = "srv_u_retry", serverMessageId = "srv_u_retry", clientMessageId = req.clientMessageId, role = "user", content = req.prompt, createdAt = 1000L)
                        ),
                        structuredResponse = AgentStructuredResponse(summaryText = "Estimated tax is $14,200.")
                    )
                )
            }
        )

        val coordinator = buildCoordinator(userId = "user_retry_start", database = db, service = service)
        coordinator.startRun("Estimate my income tax on $85,000")
        assertEquals(AgentRunStatus.FAILED, coordinator.state.value.status)
        assertEquals(1, seenIds.size)
        // Pending message was persisted to Room BEFORE /start
        val cachedThreads = db.agentChatDao().getAllThreadsForAccount("user_retry_start")
        assertEquals(1, cachedThreads.size)

        coordinator.retryLastOperation()
        assertEquals(AgentRunStatus.COMPLETED, coordinator.state.value.status)
        assertEquals(2, seenIds.size)
        assertEquals("Retry MUST reuse exact persisted clientMessageId", seenIds[0], seenIds[1])
        assertEquals(1, coordinator.state.value.messages.count { it.role == "user" })
        assertEquals(1, coordinator.state.value.messages.count { it.role == "assistant" })
        // Local draft thread migrated cleanly to server threadId
        val migratedThreads = db.agentChatDao().getAllThreadsForAccount("user_retry_start")
        assertTrue(migratedThreads.any { it.threadId == "thread_retry_ok" })
        assertFalse(migratedThreads.any { it.threadId.startsWith("local_") })
    }

    // -------------------------------------------------------------------------
    // 9. Loading older messages prepends cleanly without duplicates or reordering
    // -------------------------------------------------------------------------
    @Test
    fun test09_loadingOlderMessagesPrependsInOrderWithoutDuplicates() = runBlocking {
        val threadId = "thread_paginated_hist"
        val service = createMockService(
            onThreadHistory = { tid, _, beforeCreatedAt, beforeId ->
                if (beforeCreatedAt == null && beforeId == null) {
                    Response.success(
                        AgentThreadStatusResponse(
                            ok = true,
                            threadId = tid,
                            thread = AgentThreadMetadata(id = tid, title = "Paginated Thread"),
                            messages = listOf(
                                AgentMessage(id = "m3", serverMessageId = "m3", role = "user", content = "Message 3", createdAt = 3000L),
                                AgentMessage(id = "m4", serverMessageId = "m4", role = "assistant", content = "Message 4", createdAt = 4000L)
                            ),
                            hasMore = true,
                            nextCursor = AgentThreadCursor(beforeCreatedAt = "3000", beforeId = "m3")
                        )
                    )
                } else {
                    assertEquals("3000", beforeCreatedAt)
                    assertEquals("m3", beforeId)
                    Response.success(
                        AgentThreadStatusResponse(
                            ok = true,
                            threadId = tid,
                            thread = AgentThreadMetadata(id = tid, title = "Paginated Thread"),
                            messages = listOf(
                                AgentMessage(id = "m1", serverMessageId = "m1", role = "user", content = "Message 1", createdAt = 1000L),
                                AgentMessage(id = "m2", serverMessageId = "m2", role = "assistant", content = "Message 2", createdAt = 2000L)
                            ),
                            hasMore = false,
                            nextCursor = null
                        )
                    )
                }
            }
        )

        val coordinator = buildCoordinator(userId = "user_paging", database = db, service = service)
        coordinator.openAndSyncConversationThread(threadId)
        assertEquals(listOf("Message 3", "Message 4"), coordinator.state.value.messages.map { it.content })
        assertTrue(coordinator.state.value.hasMoreHistory)

        val loadedMore = coordinator.loadOlderMessages()
        assertTrue(loadedMore)
        assertFalse(coordinator.state.value.hasMoreHistory)
        assertEquals(
            listOf("Message 1", "Message 2", "Message 3", "Message 4"),
            coordinator.state.value.messages.map { it.content }
        )
    }

    // -------------------------------------------------------------------------
    // 10. Switching threads ignores late responses/polls from old run
    // -------------------------------------------------------------------------
    @Test
    fun test10_switchingThreadsIgnoresLateResponsesFromOldRun() = runBlocking {
        val gate = CompletableDeferred<Unit>()
        val startedPolling = CompletableDeferred<Unit>()

        val service = createMockService(
            onStart = { req, _ ->
                Response.success(
                    AgentRun(
                        ok = true,
                        runId = "run_old_A",
                        threadId = "thread_A",
                        status = "in_progress",
                        messages = listOf(AgentMessage(id = "u_a", role = "user", content = req.prompt, clientMessageId = req.clientMessageId))
                    )
                )
            },
            onStatus = { runId, _ ->
                startedPolling.complete(Unit)
                gate.await()
                Response.success(
                    AgentRun(
                        ok = true,
                        runId = runId,
                        threadId = "thread_A",
                        status = "completed",
                        structuredResponse = AgentStructuredResponse(summaryText = "STALE ANSWER FROM THREAD A")
                    )
                )
            },
            onThreadHistory = { tid, _, _, _ ->
                Response.success(
                    AgentThreadStatusResponse(
                        ok = true,
                        threadId = tid,
                        thread = AgentThreadMetadata(id = tid, title = "Thread B"),
                        messages = listOf(
                            AgentMessage(id = "u_b", serverMessageId = "u_b", role = "user", content = "Hello Thread B", createdAt = 1000L),
                            AgentMessage(id = "a_b", serverMessageId = "a_b", role = "assistant", content = "Answer for Thread B", createdAt = 2000L)
                        ),
                        hasMore = false
                    )
                )
            }
        )

        val coordinator = buildCoordinator(userId = "user_switch", database = db, service = service, pollIntervalMs = 2L)
        val oldJob = async { coordinator.startRun("Slow question on Thread A") }
        startedPolling.await()

        // Switch to Thread B while Thread A poll is still in flight
        coordinator.openAndSyncConversationThread("thread_B")
        assertEquals("thread_B", coordinator.state.value.conversationId)

        // Release stale response from Thread A
        gate.complete(Unit)
        oldJob.await()

        assertEquals("thread_B", coordinator.state.value.conversationId)
        assertTrue(coordinator.state.value.messages.none { it.content.contains("STALE ANSWER") })
        assertTrue(coordinator.state.value.diagnostics.ignoredStaleResponsesCount > 0)
    }

    // -------------------------------------------------------------------------
    // 11. Image upload failing mid-upload retries cleanly and attaches attachmentIds
    // -------------------------------------------------------------------------
    @Test
    fun test11_imageUploadFailingMidUploadRetriesCleanlyAndAttachesIdsToStart() = runBlocking {
        var uploadUrlCalls = 0
        var putCalls = 0
        var completeCalls = 0
        var capturedAttachmentIds: List<String> = emptyList()

        val imageFile = createSamplePngFile("receipt_midfail.png")
        val service = createMockService(
            onUploadUrl = { _, _ ->
                uploadUrlCalls++
                Response.success(
                    AgentAttachmentUploadUrlResponse(
                        ok = true,
                        attachmentId = "att_remote_11",
                        threadId = "thread_att_11",
                        uploadUrl = "https://storage.dexcalc.app/signed/att_remote_11",
                        method = "PUT",
                        headers = mapOf("x-upsert" to "true"),
                        expiresInSeconds = 3600
                    )
                )
            },
            onCompleteUpload = { req, _ ->
                completeCalls++
                Response.success(
                    AgentAttachmentCompleteResponse(
                        ok = true,
                        status = "ready",
                        attachment = AgentRemoteAttachmentMetadata(
                            id = req.attachmentId,
                            threadId = "thread_att_11",
                            fileName = "receipt_midfail.png",
                            contentType = "image/png",
                            byteSize = req.byteSize,
                            sha256 = req.sha256,
                            status = "ready"
                        )
                    )
                )
            },
            onStart = { req, _ ->
                capturedAttachmentIds = req.attachmentIds
                Response.success(
                    AgentRun(
                        ok = true,
                        runId = "run_att_11",
                        threadId = "thread_att_11",
                        status = "completed",
                        structuredResponse = AgentStructuredResponse(summaryText = "Receipt total is $42.50.")
                    )
                )
            }
        )

        val uploader = SignedUrlByteUploader { _, _, _, headers ->
            putCalls++
            assertFalse("Signed PUT must never attach Authorization header", headers.keys.any { it.equals("Authorization", ignoreCase = true) })
            if (putCalls == 1) {
                AgentApiResult.NetworkError(
                    exception = IOException("Connection reset mid-PUT"),
                    isTimeout = false,
                    message = "Connection reset mid-PUT"
                )
            } else {
                AgentApiResult.Success(Unit)
            }
        }

        val repo = buildRepository(userId = "user_att11", database = db, service = service, binaryUploader = uploader)
        val coordinator = AgentRunCoordinator(repository = repo, toolExecutor = toolExecutor, pollIntervalMillis = 2L)

        val draft = AgentAttachment(
            id = "local_att_11",
            name = "receipt_midfail.png",
            mimeType = "image/png",
            localTempFilePath = imageFile.absolutePath,
            sizeBytes = imageFile.length(),
            kind = "photo"
        )
        coordinator.addDraftAttachment(draft)

        // First attempt fails at PUT
        val firstOutcome = coordinator.uploadDraftAttachment(draft)
        assertFalse(firstOutcome.isSuccess)
        assertEquals(AgentAttachmentUploadStatus.FAILED, firstOutcome.attachment.parsedUploadStatus)
        assertEquals(1, uploadUrlCalls)
        assertEquals(1, putCalls)
        assertEquals(0, completeCalls)

        // Retry resumes directly at PUT without re-calling /upload-url
        val retryOutcome = coordinator.retryDraftAttachmentUpload(firstOutcome.attachment)
        assertTrue(retryOutcome.isSuccess)
        assertEquals(AgentAttachmentUploadStatus.READY, retryOutcome.attachment.parsedUploadStatus)
        assertEquals(1, uploadUrlCalls)
        assertEquals(2, putCalls)
        assertEquals(1, completeCalls)
        assertEquals("att_remote_11", retryOutcome.attachment.remoteAttachmentId)

        // Send prompt with READY attachment -> attachmentIds sent in /start
        coordinator.startRun("Analyze this receipt", attachments = listOf(retryOutcome.attachment))
        assertEquals(listOf("att_remote_11"), capturedAttachmentIds)
    }

    // -------------------------------------------------------------------------
    // 12. Image upload failing at /complete retries ONLY /complete without re-uploading bytes
    // -------------------------------------------------------------------------
    @Test
    fun test12_imageUploadFailingAtCompleteRetriesCompleteWithoutReUploadingBytes() = runBlocking {
        var uploadUrlCalls = 0
        var putCalls = 0
        var completeCalls = 0

        val imageFile = createSamplePngFile("invoice_completefail.png")
        val service = createMockService(
            onUploadUrl = { _, _ ->
                uploadUrlCalls++
                Response.success(
                    AgentAttachmentUploadUrlResponse(
                        ok = true,
                        attachmentId = "att_remote_12",
                        threadId = "thread_att_12",
                        uploadUrl = "https://storage.dexcalc.app/signed/att_remote_12",
                        method = "PUT",
                        expiresInSeconds = 3600
                    )
                )
            },
            onCompleteUpload = { req, _ ->
                completeCalls++
                if (completeCalls == 1) {
                    throw IOException("Timeout during /complete")
                }
                Response.success(
                    AgentAttachmentCompleteResponse(
                        ok = true,
                        status = "ready",
                        attachment = AgentRemoteAttachmentMetadata(
                            id = req.attachmentId,
                            threadId = "thread_att_12",
                            fileName = "invoice_completefail.png",
                            contentType = "image/png",
                            byteSize = req.byteSize,
                            sha256 = req.sha256,
                            status = "ready"
                        )
                    )
                )
            }
        )

        val uploader = SignedUrlByteUploader { _, _, _, _ ->
            putCalls++
            AgentApiResult.Success(Unit)
        }

        val repo = buildRepository(userId = "user_att12", database = db, service = service, binaryUploader = uploader)
        val draft = AgentAttachment(
            id = "local_att_12",
            name = "invoice_completefail.png",
            mimeType = "image/png",
            localTempFilePath = imageFile.absolutePath,
            sizeBytes = imageFile.length(),
            kind = "photo"
        )

        val failOutcome = repo.uploadAndFinalizeAttachment(draft, threadId = null)
        assertFalse(failOutcome.isSuccess)
        assertEquals(AgentAttachmentUploadStatus.FAILED, failOutcome.attachment.parsedUploadStatus)
        assertEquals(1, uploadUrlCalls)
        assertEquals(1, putCalls)
        assertEquals(1, completeCalls)

        // Retry MUST call only /complete — 0 extra /upload-url and 0 extra PUT byte uploads!
        val retryOutcome = repo.uploadAndFinalizeAttachment(failOutcome.attachment, threadId = null)
        assertTrue(retryOutcome.isSuccess)
        assertEquals(AgentAttachmentUploadStatus.READY, retryOutcome.attachment.parsedUploadStatus)
        assertEquals(1, uploadUrlCalls)
        assertEquals("Retry after /complete failure must NOT re-upload raw bytes", 1, putCalls)
        assertEquals(2, completeCalls)
    }

    // -------------------------------------------------------------------------
    // 13. Website preview resolves fresh signed HTTPS previewUrl (never data:text/html;base64)
    // -------------------------------------------------------------------------
    @Test
    fun test13_websitePreviewResolvesFreshSignedHttpsUrlNeverBase64DataUrl() = runBlocking {
        var resolveCount = 0
        val service = createMockService(
            onResolveArtifact = { req, _ ->
                resolveCount++
                assertEquals("art_site_preview_13", req.artifactId)
                Response.success(
                    AgentArtifactResolveResponse(
                        ok = true,
                        artifactId = "art_site_preview_13",
                        artifact = AgentResolvedArtifactPayload(
                            artifactId = "art_site_preview_13",
                            previewUrl = "https://preview.dexcalc.app/sites/art_site_preview_13?token=fresh_123",
                            downloadUrl = "https://cdn.dexcalc.app/sites/art_site_preview_13-source.zip?token=fresh_123"
                        )
                    )
                )
            }
        )

        val repo = buildRepository(userId = "user_site13", database = db, service = service)
        val website = AgentWebsiteBlockData(
            artifactId = "art_site_preview_13",
            title = "Interactive Pricing Site",
            // Even if block had an expired URL, resolveWebsitePreview MUST fetch a fresh signed URL
            previewUrl = "https://preview.dexcalc.app/sites/art_site_preview_13?token=expired_old"
        )

        val resolved = repo.resolveWebsitePreview(website, threadId = "thread_site_13")
        assertTrue(resolved is AgentApiResult.Success)
        assertEquals(1, resolveCount)
        val previewUrl = (resolved as AgentApiResult.Success).data.previewUrl
        assertNotNull(previewUrl)
        assertTrue(previewUrl!!.startsWith("https://"))
        assertTrue(previewUrl.contains("token=fresh_123"))
        assertFalse(previewUrl.startsWith("data:text/html"))
    }

    // -------------------------------------------------------------------------
    // 14. Website download resolves fresh URL and downloads complete -source.zip
    // -------------------------------------------------------------------------
    @Test
    fun test14_websiteDownloadResolvesFreshUrlAndDownloadsCompleteSourceZip() = runBlocking {
        val realZipBytes = buildSampleZipBytes(
            mapOf(
                "index.html" to "<!doctype html><html><body>Hello</body></html>",
                "styles.css" to "body { color: #fff; }",
                "app.js" to "console.log('ready');"
            )
        )
        var resolveCalled = false
        val service = createMockService(
            onResolveArtifact = { req, _ ->
                resolveCalled = true
                assertEquals("art_site_zip_14", req.artifactId)
                Response.success(
                    AgentArtifactResolveResponse(
                        ok = true,
                        artifactId = "art_site_zip_14",
                        downloadUrl = "https://cdn.dexcalc.app/downloads/acme-site-source.zip?sig=fresh",
                        fileName = "acme-site-source.zip",
                        mime = "application/zip"
                    )
                )
            }
        )

        val repo = buildRepository(
            userId = "user_zip14",
            database = db,
            service = service,
            urlFetcher = ArtifactUrlFetcher { url ->
                assertEquals("https://cdn.dexcalc.app/downloads/acme-site-source.zip?sig=fresh", url)
                AgentApiResult.Success(realZipBytes)
            }
        )

        val website = AgentWebsiteBlockData(
            artifactId = "art_site_zip_14",
            title = "Acme Site",
            entryFile = "index.html"
        )
        val zipRes = repo.downloadWebsiteSourceZip(website = website)
        assertTrue(resolveCalled)
        assertTrue(zipRes is AgentApiResult.Success)
        val payload = (zipRes as AgentApiResult.Success).data
        assertTrue("Expected -source.zip filename, got ${payload.fileName}", payload.fileName.endsWith(".zip"))
        assertFalse("Website download must never save raw index.html", payload.fileName.equals("index.html", ignoreCase = true))
        assertEquals("application/zip", payload.mimeType)
        // Verify genuine ZIP magic bytes ('P','K',3,4)
        assertEquals('P'.code.toByte(), payload.bytes[0])
        assertEquals('K'.code.toByte(), payload.bytes[1])
        assertArrayEquals(realZipBytes, payload.bytes)
    }

    // -------------------------------------------------------------------------
    // 15. PDF download decodes base64 to real %PDF- binary & rejects plain text
    // -------------------------------------------------------------------------
    @Test
    fun test15_pdfDownloadDecodesBase64BinaryAndRejectsFakePlainTextPdf() = runBlocking {
        val repo = buildRepository(userId = "user_pdf15", database = db, service = createMockService())
        val base64Pdf = Base64.encodeToString(samplePdfBytes, Base64.NO_WRAP)

        // A. Valid Base64-encoded PDF block -> decoded binary %PDF- bytes
        val validPdfBlock = AgentDownloadBlockData(
            fileName = "amortization_schedule",
            mime = "application/pdf",
            encoding = "base64",
            content = base64Pdf,
            title = "Amortization Schedule"
        )
        val decodedRes = repo.downloadDownloadBlockArtifact(validPdfBlock)
        assertTrue(decodedRes is AgentApiResult.Success)
        val decodedPayload = (decodedRes as AgentApiResult.Success).data
        assertEquals("amortization_schedule.pdf", decodedPayload.fileName)
        assertEquals("application/pdf", decodedPayload.mimeType)
        assertTrue(AgentRepository.isValidPdfBytes(decodedPayload.bytes))
        assertArrayEquals(samplePdfBytes, decodedPayload.bytes)

        // B. Fake plain text claiming to be a PDF -> MUST be rejected (never saved as fake .pdf)
        val fakeTextPdf = AgentDownloadBlockData(
            fileName = "broken_report.pdf",
            mime = "application/pdf",
            content = "This is plain text, definitely NOT a valid PDF binary."
        )
        val rejectedRes = repo.downloadDownloadBlockArtifact(fakeTextPdf)
        assertTrue(rejectedRes is AgentApiResult.HttpError)
        assertEquals("INVALID_PDF_PAYLOAD", (rejectedRes as AgentApiResult.HttpError).errorCode)

        // C. UI test: AgentDownloadCard renders PDF badge and saves valid Base64 PDF cleanly
        composeTestRule.setContent {
            AgentDownloadCard(
                blockId = "pdf_card_15",
                download = validPdfBlock,
                artifactRepository = repo
            )
        }
        composeTestRule.onNodeWithText("PDF").assertIsDisplayed()
        composeTestRule.onNodeWithTag("agent_download_button_pdf_card_15").performClick()
        composeTestRule.waitUntil(timeoutMillis = 3_000L) {
            runCatching {
                composeTestRule.onNodeWithText("Saved amortization_schedule.pdf to Downloads").assertIsDisplayed()
                true
            }.getOrDefault(false)
        }
        composeTestRule.onNodeWithText("Saved amortization_schedule.pdf to Downloads").assertIsDisplayed()
        Unit
    }

    // -------------------------------------------------------------------------
    // 16. Incognito conversation excluded from cross-device list and Room history
    // -------------------------------------------------------------------------
    @Test
    fun test16_incognitoConversationDoesNotAppearInNormalThreadListOrRoom() = runBlocking {
        var capturedIncognitoFlag: Boolean? = null
        val service = createMockService(
            onStart = { req, _ ->
                capturedIncognitoFlag = req.incognito
                Response.success(
                    AgentRun(
                        ok = true,
                        runId = "run_incog_16",
                        threadId = "thread_incog_16",
                        threadTitle = "Private Inquiry",
                        incognito = true,
                        status = "completed",
                        structuredResponse = AgentStructuredResponse(summaryText = "Private answer.")
                    )
                )
            },
            onAccountThreads = { _, _, _, _ ->
                // Even if backend ever returned an incognito entry alongside a normal one, client excludes it
                Response.success(
                    AgentThreadsListResponse(
                        ok = true,
                        threads = listOf(
                            AgentThreadMetadata(id = "thread_normal_16", title = "Normal Budget"),
                            AgentThreadMetadata(id = "thread_incog_16", title = "Private Inquiry", incognito = true)
                        )
                    )
                )
            }
        )

        val coordinator = buildCoordinator(userId = "user_incog", database = db, service = service)
        coordinator.startNewConversation(incognito = true)
        assertTrue(coordinator.state.value.isIncognito)

        coordinator.startRun("Sensitive private question")
        assertEquals(true, capturedIncognitoFlag)
        coordinator.persistCurrentThreadToRoom()

        // Incognito thread MUST NOT be stored in Room or conversation history
        val roomThreads = db.agentChatDao().getAllThreadsForAccount("user_incog")
        assertTrue(roomThreads.none { it.threadId == "thread_incog_16" })
        assertTrue(coordinator.state.value.conversationHistory.none { it.conversationId == "thread_incog_16" })

        // Syncing account threads keeps normal threads and excludes incognito threads
        coordinator.syncAccountThreads()
        val syncedIds = coordinator.state.value.conversationHistory.map { it.conversationId }
        assertEquals(listOf("thread_normal_16"), syncedIds)
    }

    // -------------------------------------------------------------------------
    // 17. Switching accounts NEVER shows Account A's cached threads/messages in Account B
    // -------------------------------------------------------------------------
    @Test
    fun test17_switchingAccountsStrictlyIsolatesCachedThreadsAndMessages() = runBlocking {
        val tokenProvider = ConfigurableAgentSessionTokenProvider(
            initialState = AgentAuthSessionState.AuthenticatedUser(
                userId = "acct_alpha",
                email = "alpha@dexcalc.app",
                accessToken = "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9.alpha.sig",
                refreshToken = "ref_alpha",
                expiresAtEpochMillis = System.currentTimeMillis() + 3_600_000L
            ),
            context = context
        )

        val service = createMockService(
            onStart = { req, _ ->
                Response.success(
                    AgentRun(
                        ok = true,
                        runId = "run_alpha_1",
                        threadId = "thread_alpha_secret",
                        threadTitle = "Alpha Secret Plan",
                        status = "completed",
                        messages = listOf(
                            AgentMessage(id = "u_alpha", serverMessageId = "u_alpha", clientMessageId = req.clientMessageId, role = "user", content = req.prompt, createdAt = 1000L)
                        ),
                        structuredResponse = AgentStructuredResponse(summaryText = "Alpha private numbers: $999,000.")
                    )
                )
            },
            onAccountThreads = { _, _, _, _ ->
                val activeUser = (tokenProvider.sessionState.value as? AgentAuthSessionState.AuthenticatedUser)?.userId
                val threads = if (activeUser == "acct_beta") {
                    listOf(AgentThreadMetadata(id = "thread_beta_only", title = "Beta Business Loan"))
                } else {
                    listOf(AgentThreadMetadata(id = "thread_alpha_secret", title = "Alpha Secret Plan"))
                }
                Response.success(AgentThreadsListResponse(ok = true, threads = threads))
            }
        )

        val apiClient = AgentApiClient(config = AgentConfig(), tokenProvider = tokenProvider, apiServiceOverride = service)
        val repo = AgentRepository(apiClient = apiClient, appContext = context, agentChatDao = db.agentChatDao())
        val coordinator = AgentRunCoordinator(repository = repo, toolExecutor = toolExecutor, pollIntervalMillis = 2L)

        // Account A creates and persists a conversation
        coordinator.startRun("Alpha confidential financial plan")
        coordinator.persistCurrentThreadToRoom()
        assertEquals("acct_alpha", coordinator.state.value.currentAccountUserId)
        assertEquals("thread_alpha_secret", coordinator.state.value.conversationId)

        // Switch session to Account B
        tokenProvider.updateSession(
            AgentAuthSessionState.AuthenticatedUser(
                userId = "acct_beta",
                email = "beta@dexcalc.app",
                accessToken = "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9.beta.sig",
                refreshToken = "ref_beta",
                expiresAtEpochMillis = System.currentTimeMillis() + 3_600_000L
            )
        )
        coordinator.onAccountSessionChanged("acct_beta", isAuthenticatedAccount = true)

        assertEquals("acct_beta", coordinator.state.value.currentAccountUserId)
        assertNull("Previous account's active conversation must be cleared on account switch", coordinator.state.value.conversationId)
        assertTrue("Previous account's active messages must be cleared", coordinator.state.value.messages.isEmpty())
        assertEquals(listOf("thread_beta_only"), coordinator.state.value.conversationHistory.map { it.conversationId })
        assertTrue(coordinator.state.value.conversationHistory.none { it.conversationId == "thread_alpha_secret" })
        // Account B cannot load Account A's thread from Room
        assertNull(repo.loadThreadFromRoom("thread_alpha_secret", accountUserId = "acct_beta"))
        // Account A's data remains safely preserved under acct_alpha partition
        assertNotNull(repo.loadThreadFromRoom("thread_alpha_secret", accountUserId = "acct_alpha"))
    }

    // =========================================================================
    // Test Helpers
    // =========================================================================

    private fun buildRepository(
        userId: String,
        database: DexCalcDatabase,
        service: AgentApiService,
        binaryUploader: SignedUrlByteUploader? = null,
        urlFetcher: ArtifactUrlFetcher? = null
    ): AgentRepository {
        val tokenProvider = ConfigurableAgentSessionTokenProvider(
            initialState = AgentAuthSessionState.AuthenticatedUser(
                userId = userId,
                email = "$userId@dexcalc.app",
                accessToken = "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9.${userId}.sig",
                refreshToken = "refresh_$userId",
                expiresAtEpochMillis = System.currentTimeMillis() + 3_600_000L
            ),
            context = context
        )
        val apiClient = AgentApiClient(
            config = AgentConfig(),
            tokenProvider = tokenProvider,
            apiServiceOverride = service,
            signedUrlUploaderOverride = binaryUploader,
            artifactUrlFetcherOverride = urlFetcher
        )
        return AgentRepository(
            apiClient = apiClient,
            appContext = context,
            agentChatDao = database.agentChatDao()
        )
    }

    private fun buildCoordinator(
        userId: String,
        database: DexCalcDatabase,
        service: AgentApiService,
        pollIntervalMs: Long = 2L,
        maxStatusPollAttempts: Int = Int.MAX_VALUE
    ): AgentRunCoordinator {
        val repo = buildRepository(userId = userId, database = database, service = service)
        return AgentRunCoordinator(
            repository = repo,
            toolExecutor = toolExecutor,
            pollIntervalMillis = pollIntervalMs,
            maxStatusPollAttempts = maxStatusPollAttempts
        )
    }

    private fun createMockService(
        onStart: suspend (AgentStartRequest, Map<String, String>) -> Response<AgentRun> = { req, _ ->
            Response.success(AgentRun(ok = true, runId = "run_${UUID.randomUUID()}", threadId = req.conversationId ?: "thread_default", status = "completed"))
        },
        onStatus: suspend (String, Map<String, String>) -> Response<AgentRun> = { runId, _ ->
            Response.success(AgentRun(ok = true, runId = runId, status = "completed"))
        },
        onThreadHistory: suspend (String, Int, String?, String?) -> Response<AgentThreadStatusResponse> = { threadId, _, _, _ ->
            Response.success(AgentThreadStatusResponse(ok = true, threadId = threadId, messages = emptyList(), hasMore = false))
        },
        onAccountThreads: suspend (Int, Int, String?, String?) -> Response<AgentThreadsListResponse> = { _, _, _, _ ->
            Response.success(AgentThreadsListResponse(ok = true, threads = emptyList(), hasMore = false, nextCursor = null))
        },
        onUploadUrl: suspend (AgentAttachmentUploadUrlRequest, Map<String, String>) -> Response<AgentAttachmentUploadUrlResponse> = { _, _ ->
            Response.success(AgentAttachmentUploadUrlResponse(ok = true, attachmentId = "att_def", uploadUrl = "https://storage.dexcalc.app/put"))
        },
        onCompleteUpload: suspend (AgentAttachmentCompleteRequest, Map<String, String>) -> Response<AgentAttachmentCompleteResponse> = { req, _ ->
            Response.success(
                AgentAttachmentCompleteResponse(
                    ok = true,
                    status = "ready",
                    attachment = AgentRemoteAttachmentMetadata(id = req.attachmentId, status = "ready")
                )
            )
        },
        onResolveArtifact: suspend (AgentArtifactResolveRequest, Map<String, String>) -> Response<AgentArtifactResolveResponse> = { req, _ ->
            Response.success(AgentArtifactResolveResponse(ok = true, artifactId = req.artifactId))
        }
    ): AgentApiService = object : BaseFakeAgentApiService() {
        override suspend fun getHealth(headers: Map<String, String>) =
            Response.success(AgentHealthResponse(ok = true, status = "ok", environment = "production"))
        override suspend fun getSkills(headers: Map<String, String>) =
            Response.success(AgentSkillsResponse(ok = true))
        override suspend fun startRun(request: AgentStartRequest, headers: Map<String, String>) =
            onStart(request, headers)
        override suspend fun continueRun(request: AgentContinueRequest, headers: Map<String, String>) =
            Response.success(AgentRun(ok = true, runId = request.runId, status = "completed"))
        override suspend fun approveAction(request: AgentApproveRequest, headers: Map<String, String>) =
            Response.success(AgentRun(ok = true, runId = request.runId, status = "completed"))
        override suspend fun cancelRun(request: AgentCancelRequest, headers: Map<String, String>) =
            Response.success(AgentRun(ok = true, runId = request.runId, status = "cancelled"))
        override suspend fun getRunStatus(runId: String, headers: Map<String, String>) =
            onStatus(runId, headers)
        override suspend fun getThreadHistoryStatus(
            threadId: String,
            limit: Int,
            beforeCreatedAt: String?,
            beforeId: String?,
            headers: Map<String, String>
        ) = onThreadHistory(threadId, limit, beforeCreatedAt, beforeId)
        override suspend fun getAccountThreads(
            threads: Int,
            limit: Int,
            beforeUpdatedAt: String?,
            beforeId: String?,
            headers: Map<String, String>
        ) = onAccountThreads(threads, limit, beforeUpdatedAt, beforeId)
        override suspend fun reserveAttachmentUploadUrl(
            request: AgentAttachmentUploadUrlRequest,
            headers: Map<String, String>
        ) = onUploadUrl(request, headers)
        override suspend fun completeAttachmentUpload(
            request: AgentAttachmentCompleteRequest,
            headers: Map<String, String>
        ) = onCompleteUpload(request, headers)
        override suspend fun resolveArtifact(
            request: AgentArtifactResolveRequest,
            headers: Map<String, String>
        ) = onResolveArtifact(request, headers)
    }

    private fun createSamplePngFile(name: String): File {
        val dir = File(context.cacheDir, "test_uploads").apply { mkdirs() }
        val file = File(dir, name)
        val bmp = Bitmap.createBitmap(16, 16, Bitmap.Config.ARGB_8888)
        file.outputStream().use { out ->
            bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
        }
        return file
    }

    private fun buildSampleZipBytes(entries: Map<String, String>): ByteArray {
        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zos ->
            entries.forEach { (name, content) ->
                zos.putNextEntry(ZipEntry(name))
                zos.write(content.toByteArray(Charsets.UTF_8))
                zos.closeEntry()
            }
        }
        return baos.toByteArray()
    }
}
