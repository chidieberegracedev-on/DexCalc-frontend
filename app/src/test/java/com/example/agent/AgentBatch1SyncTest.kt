package com.example.agent

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.agent.auth.AgentAuthSessionState
import com.example.agent.auth.ConfigurableAgentSessionTokenProvider
import com.example.agent.config.AgentConfig
import com.example.agent.coordinator.AgentActivityFormatter
import com.example.agent.coordinator.AgentRunCoordinator
import com.example.agent.executor.AgentToolExecutor
import com.example.agent.model.*
import com.example.agent.network.AgentApiClient
import com.example.agent.network.AgentApiResult
import com.example.agent.network.AgentApiService
import com.example.agent.network.SignedUrlByteUploader
import com.example.agent.repository.AgentRepository
import com.example.agent.ui.*
import com.example.data.db.DexCalcDatabase
import com.example.data.preferences.UserSettings
import com.example.data.repository.CalendarRepository
import com.example.data.repository.PlanRepository
import com.example.reminder.AndroidReminderScheduler
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import retrofit2.Response
import java.io.ByteArrayOutputStream

/**
 * Batch 1 (P0) Android-Backend Synchronisation Verification Suite.
 *
 * Exercises real Moshi JSON serialization/deserialization, [AgentActivityFormatter],
 * [AgentBlockRendererRegistry], [AgentRepository], [AgentRunCoordinator], and Jetpack Compose
 * renderers against representative DexCalc backend payloads (Phases 0-6).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w412dp-h3200dp-xxhdpi")
class AgentBatch1SyncTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var context: Context
    private lateinit var db: DexCalcDatabase
    private lateinit var toolExecutor: AgentToolExecutor

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences(ConfigurableAgentSessionTokenProvider.PREFS_NAME, Context.MODE_PRIVATE)
            .edit().clear().commit()
        context.getSharedPreferences(AgentRepository.SNAPSHOT_PREFS_NAME, Context.MODE_PRIVATE)
            .edit().clear().commit()

        db = Room.inMemoryDatabaseBuilder(context, DexCalcDatabase::class.java)
            .allowMainThreadQueries()
            .build()

        val planRepo = PlanRepository(
            db.planDao(),
            db.planItemDao(),
            db.planChecklistItemDao(),
            db.savedCalculationDao()
        )
        val calRepo = CalendarRepository(
            scheduleDao = db.scheduleDao(),
            planItemDao = db.planItemDao(),
            planDao = db.planDao(),
            savedCalculationDao = db.savedCalculationDao(),
            reminderScheduler = AndroidReminderScheduler(context)
        )
        val settings = UserSettings(context)
        toolExecutor = AgentToolExecutor(
            context = context,
            historyDao = db.historyDao(),
            savedCalculationDao = db.savedCalculationDao(),
            scheduleDao = db.scheduleDao(),
            planRepository = planRepo,
            calendarRepository = calRepo,
            userSettings = settings,
            onNavigateCallback = {}
        )
    }

    @After
    fun tearDown() {
        db.close()
    }

    private fun createTokenProvider(token: String = "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9.user.sig"): ConfigurableAgentSessionTokenProvider {
        return ConfigurableAgentSessionTokenProvider(
            initialState = AgentAuthSessionState.AuthenticatedUser(
                userId = "user_batch1",
                email = "batch1@dexcalc.app",
                accessToken = token,
                refreshToken = "refresh_batch1",
                expiresAtEpochMillis = System.currentTimeMillis() + 3_600_000L
            ),
            context = context
        )
    }

    private fun stubApiService(
        onStart: suspend (AgentStartRequest, Map<String, String>) -> Response<AgentRun> = { _, _ ->
            Response.success(AgentRun(ok = true, runId = "run_stub", conversationId = "thread_stub", status = "completed"))
        },
        onContinue: suspend (AgentContinueRequest, Map<String, String>) -> Response<AgentRun> = { _, _ ->
            Response.success(AgentRun(ok = true, runId = "run_stub", conversationId = "thread_stub", status = "completed"))
        },
        onUploadUrl: suspend (AgentAttachmentUploadUrlRequest, Map<String, String>) -> Response<AgentAttachmentUploadUrlResponse> = { _, _ ->
            Response.success(
                AgentAttachmentUploadUrlResponse(
                    ok = true,
                    attachmentId = "att_server_1",
                    threadId = "thread_from_upload",
                    storagePath = null,
                    uploadUrl = "https://storage.dexcalc.test/signed-put",
                    token = null,
                    method = "PUT",
                    headers = mapOf("x-upsert" to "true"),
                    expiresInSeconds = 7200
                )
            )
        },
        onCompleteUpload: suspend (AgentAttachmentCompleteRequest, Map<String, String>) -> Response<AgentAttachmentCompleteResponse> = { req, _ ->
            Response.success(
                AgentAttachmentCompleteResponse(
                    ok = true,
                    status = "ready",
                    extractionStatus = "pending",
                    attachment = AgentRemoteAttachmentMetadata(
                        id = req.attachmentId,
                        threadId = "thread_from_upload",
                        fileName = "document",
                        contentType = "application/pdf",
                        byteSize = req.byteSize,
                        sha256 = req.sha256,
                        status = "ready",
                        extractionStatus = "pending"
                    )
                )
            )
        },
        onResolveArtifact: suspend (AgentArtifactResolveRequest, Map<String, String>) -> Response<AgentArtifactResolveResponse> = { req, _ ->
            Response.success(
                AgentArtifactResolveResponse(
                    ok = true,
                    artifactId = req.artifactId,
                    previewUrl = "https://dexcalculator-backend.vercel.app/api/v1/agent/artifacts/preview?artifactId=${req.artifactId}&token=fresh_tok",
                    downloadUrl = "https://storage.dexcalc.test/fresh-download.zip"
                )
            )
        },
        onResolveArtifactFile: suspend (AgentArtifactResolveFileRequest, Map<String, String>) -> Response<AgentArtifactResolveFileResponse> = { req, _ ->
            Response.success(
                AgentArtifactResolveFileResponse(
                    ok = true,
                    artifactId = req.artifactId,
                    filePath = req.filePath,
                    content = "<!doctype html><html><body><h1>Resolved</h1></body></html>"
                )
            )
        },
        onPreviewHtml: suspend (String, String?, Map<String, String>) -> Response<ResponseBody> = { _, _, _ ->
            Response.success("<!doctype html><html><body><h1>Live Preview</h1></body></html>".toResponseBody("text/html".toMediaType()))
        }
    ): AgentApiService {
        return object : BaseFakeAgentApiService() {
            override suspend fun getHealth(headers: Map<String, String>) =
                Response.success(AgentHealthResponse(ok = true, status = "ok"))

            override suspend fun getSkills(headers: Map<String, String>) =
                Response.success(AgentSkillsResponse(ok = true))

            override suspend fun startRun(request: AgentStartRequest, headers: Map<String, String>) =
                onStart(request, headers)

            override suspend fun continueRun(request: AgentContinueRequest, headers: Map<String, String>) =
                onContinue(request, headers)

            override suspend fun approveAction(request: AgentApproveRequest, headers: Map<String, String>) =
                Response.success(AgentRun(ok = true, runId = request.runId, status = "completed"))

            override suspend fun cancelRun(request: AgentCancelRequest, headers: Map<String, String>) =
                Response.success(AgentRun(ok = true, runId = request.runId, status = "cancelled"))

            override suspend fun getRunStatus(runId: String, headers: Map<String, String>) =
                Response.success(AgentRun(ok = true, runId = runId, status = "completed"))

            override suspend fun reserveAttachmentUploadUrl(
                request: AgentAttachmentUploadUrlRequest,
                headers: Map<String, String>
            ) = onUploadUrl(request, headers)

            override suspend fun completeAttachmentUpload(
                request: AgentAttachmentCompleteRequest,
                headers: Map<String, String>
            ) = onCompleteUpload(request, headers)

            override suspend fun resolveAttachments(
                request: AgentAttachmentResolveRequest,
                headers: Map<String, String>
            ) = Response.success(AgentAttachmentResolveResponse(ok = true))

            override suspend fun resolveArtifact(
                request: AgentArtifactResolveRequest,
                headers: Map<String, String>
            ) = onResolveArtifact(request, headers)

            override suspend fun resolveArtifactFile(
                request: AgentArtifactResolveFileRequest,
                headers: Map<String, String>
            ) = onResolveArtifactFile(request, headers)

            override suspend fun getArtifactPreview(
                artifactId: String,
                token: String?,
                headers: Map<String, String>
            ) = onPreviewHtml(artifactId, token, headers)
        }
    }

    // ========================================================================
    // 1. All 17 real backend progress events + sanitization
    // ========================================================================

    @Test
    fun test01_All17BackendProgressEvents_ParseAndFormatSafelyWithoutInternalLeaks() {
        val expectedMappings = mapOf(
            "planning" to AgentEventType.PLANNING,
            "route_selected" to AgentEventType.ROUTE_SELECTED,
            "skill_activated" to AgentEventType.SKILL_ACTIVATED,
            "skill_loaded" to AgentEventType.SKILL_LOADED,
            "server_tool_started" to AgentEventType.SERVER_TOOL_STARTED,
            "server_tool_completed" to AgentEventType.SERVER_TOOL_COMPLETED,
            "tool_validation_failed" to AgentEventType.TOOL_VALIDATION_FAILED,
            "tool_started" to AgentEventType.TOOL_STARTED,
            "tool_completed" to AgentEventType.TOOL_COMPLETED,
            "awaiting_approval" to AgentEventType.AWAITING_APPROVAL,
            "completed" to AgentEventType.COMPLETED,
            "failed" to AgentEventType.FAILED,
            "build_plan_started" to AgentEventType.BUILD_PLAN_STARTED,
            "build_plan_completed" to AgentEventType.BUILD_PLAN_COMPLETED,
            "build_file_started" to AgentEventType.BUILD_FILE_STARTED,
            "build_file_completed" to AgentEventType.BUILD_FILE_COMPLETED,
            "block.completed" to AgentEventType.BLOCK_COMPLETED
        )

        expectedMappings.forEach { (wireName, expectedEnum) ->
            assertEquals("Wire event '$wireName' must parse to $expectedEnum", expectedEnum, AgentEventType.fromWireValue(wireName))
        }

        val events = listOf(
            AgentEvent(id = "e1", type = "planning", title = "Thinking..."),
            AgentEvent(id = "e2", type = "route_selected", route = "build", title = "route_selected"),
            AgentEvent(id = "e3", type = "skill_activated", skillId = "compound_interest", title = """{"skill":"compound_interest"}"""),
            AgentEvent(id = "e4", type = "server_tool_started", toolId = "server.analyze_doc", toolRequestId = "sr1", title = "Running server.analyze_doc"),
            AgentEvent(id = "e5", type = "server_tool_completed", toolId = "server.analyze_doc", toolRequestId = "sr1", title = "Completed server.analyze_doc"),
            AgentEvent(id = "e6", type = "tool_validation_failed", toolId = "calc.run", toolRequestId = "tr_bad", title = """{"error":"invalid"}"""),
            AgentEvent(id = "e7", type = "tool_started", toolId = "calc.run", toolRequestId = "tr_ok", title = "Running calc.run"),
            AgentEvent(id = "e8", type = "tool_completed", toolId = "calc.run", toolRequestId = "tr_ok", title = "Completed calc.run"),
            AgentEvent(id = "e9", type = "build_plan_started", title = "resp_abc123 gpt-5"),
            AgentEvent(id = "e10", type = "build_plan_completed"),
            AgentEvent(id = "e11", type = "build_file_started", fileName = "src/index.html"),
            AgentEvent(id = "e12", type = "build_file_completed", fileName = "src/index.html"),
            AgentEvent(id = "e13", type = "block.completed", blockType = "website_preview"),
            AgentEvent(id = "e14", type = "completed")
        )

        val steps = AgentActivityFormatter.buildCompletedSteps(events)
        assertTrue("Expected non-empty completed steps", steps.isNotEmpty())
        assertTrue(steps.contains("Selected build workflow"))
        assertTrue(steps.contains("Activated Compound Interest"))
        assertTrue(steps.contains("Completed analysis"))
        assertTrue(steps.contains("Ran calculation"))
        assertTrue(steps.contains("Planned build"))
        assertTrue(steps.contains("Generated index.html"))
        assertTrue(steps.contains("Prepared website preview"))

        // Verify no raw tool IDs, JSON blobs, provider metadata, or validation-failed steps leaked
        steps.forEach { step ->
            assertFalse("Raw tool ID leaked in '$step'", step.contains("server.analyze_doc") || step.contains("calc.run"))
            assertFalse("Raw JSON leaked in '$step'", step.contains("{") || step.contains("}"))
            assertFalse("Provider metadata leaked in '$step'", step.contains("resp_") || step.contains("gpt-"))
            assertFalse("Validation failure must not be a completed step: '$step'", step.contains("Adjusting"))
        }

        // Verify active formatting for tool_validation_failed is safe and human-readable
        val activeValidation = AgentActivityFormatter.formatEventLabel(
            AgentEvent(id = "ev", type = "tool_validation_failed", title = """{"tool":"calc.run"}"""),
            forCompletedChecklist = false
        )
        assertEquals("Adjusting parameters…", activeValidation)
    }

    // ========================================================================
    // 2. Unknown event names do not become misleading "Thinking…" steps
    // ========================================================================

    @Test
    fun test02_UnknownEvents_MapToUnknownAndNeverBecomeMisleadingThinkingSteps() {
        val unknownNames = listOf("usage", "future_telemetry_ping", "provider_metric", "custom.unknown.v9")
        unknownNames.forEach { raw ->
            assertEquals(AgentEventType.UNKNOWN, AgentEventType.fromWireValue(raw))
            val evt = AgentEvent(id = "u_$raw", type = raw, title = """{"prompt_tokens":120}""")
            assertNull("Active label for unknown event '$raw' must be null", AgentActivityFormatter.formatEventLabel(evt, false))
            assertNull("Completed label for unknown event '$raw' must be null", AgentActivityFormatter.formatEventLabel(evt, true))
        }

        val eventsWithTrailingUnknown = listOf(
            AgentEvent(id = "1", type = "build_file_started", fileName = "styles.css"),
            AgentEvent(id = "2", type = "usage", title = "prompt_tokens: 400"),
            AgentEvent(id = "3", type = "future_event_xyz", title = "Internal metric")
        )
        // Active label stays on the last known meaningful step rather than falling back to "Thinking…"
        assertEquals(
            "Generating styles.css…",
            AgentActivityFormatter.formatActiveLabel(eventsWithTrailingUnknown, AgentRunStatus.PLANNING)
        )
        val completed = AgentActivityFormatter.buildCompletedSteps(eventsWithTrailingUnknown)
        assertEquals(listOf("Generated styles.css"), completed)
        assertTrue(completed.none { it.contains("Thinking", ignoreCase = true) || it.contains("usage", ignoreCase = true) })
    }

    // ========================================================================
    // 3. Structured response version & schemaVersion deserialization (Moshi)
    // ========================================================================

    @Test
    fun test03_StructuredResponse_DeserializesVersionAndSchemaVersionAndLegacyAssistant() {
        val client = AgentApiClient(AgentConfig(), createTokenProvider(), stubApiService())

        val v2Json = """
            {
              "ok": true,
              "runId": "run_v2",
              "threadId": "thread_canonical_123",
              "status": "completed",
              "structuredResponse": {
                "schemaVersion": "2.0",
                "version": "1.0",
                "mode": "answer",
                "summaryText": "Your projection is ready.",
                "blocks": []
              }
            }
        """.trimIndent()
        val parsedV2 = client.parseAgentRunJson(v2Json)
        assertNotNull(parsedV2)
        assertEquals("thread_canonical_123", parsedV2?.conversationId)
        assertEquals("2.0", parsedV2?.structuredResponse?.schemaVersion)
        assertEquals("1.0", parsedV2?.structuredResponse?.version)
        assertEquals("2.0", parsedV2?.structuredResponse?.effectiveVersion)

        val legacyAssistantJson = """
            {
              "ok": true,
              "run": {
                "runId": "run_legacy",
                "conversationId": "conv_legacy_1",
                "status": "completed",
                "assistant": {
                  "version": "1.1",
                  "summaryText": "Legacy assistant envelope works.",
                  "blocks": []
                }
              }
            }
        """.trimIndent()
        val parsedLegacy = client.parseAgentRunJson(legacyAssistantJson)
        assertNotNull(parsedLegacy)
        assertNull("Normalized run clears legacy assistant alias", parsedLegacy?.assistant)
        assertEquals("1.1", parsedLegacy?.structuredResponse?.effectiveVersion)
        assertEquals("Legacy assistant envelope works.", parsedLegacy?.structuredResponse?.summaryText)
    }

    // ========================================================================
    // 4. website_preview block with nested website object + preview/refresh intact
    // ========================================================================

    @Test
    fun test04_WebsitePreviewBlock_DeserializesNestedWebsiteAndRendersPreviewCard() {
        val json = """
            {
              "schemaVersion": "2.0",
              "summaryText": "Built a responsive compound savings landing page.",
              "blocks": [
                {
                  "id": "blk_web_1",
                  "type": "website_preview",
                  "title": "Outer Fallback Title",
                  "website": {
                    "title": "Compound Savings Studio",
                    "description": "Interactive savings landing page with responsive layout.",
                    "html": "<!doctype html><html><body><h1>Savings Studio</h1></body></html>",
                    "entryFile": "index.html",
                    "artifactId": "art_web_99",
                    "previewUrl": "/api/v1/agent/artifacts/preview?artifactId=art_web_99&token=tok1",
                    "downloadUrl": "https://storage.dexcalc.test/savings.zip",
                    "fileCount": 3,
                    "byteSize": 8192,
                    "downloadExpiresInSeconds": 3600
                  }
                }
              ]
            }
        """.trimIndent()

        val parsed = AgentApiClient.parseStructuredResponseJson(json)
        assertNotNull(parsed)
        val block = parsed!!.blocks.single()
        val resolved = AgentBlockRendererRegistry.resolve(block)
        assertTrue("website_preview must resolve to Website", resolved is ResolvedAgentUiBlock.Website)
        assertNull("website_preview must not accidentally resolve as Bundle", block.effectiveBundle)

        val websiteData = (resolved as ResolvedAgentUiBlock.Website).data
        assertEquals("Compound Savings Studio", websiteData.title)
        assertEquals("art_web_99", websiteData.artifactId)
        assertEquals(3, websiteData.effectiveFileCount)

        var openedWebsite: AgentWebsiteBlockData? = null
        composeRule.setContent {
            AgentStructuredResponseView(
                response = parsed,
                onNavigateTo = {},
                onExecuteToolRequest = {},
                onApproveRequest = { _, _ -> },
                onSelectContinuationChip = {},
                onOpenWebsitePreview = { openedWebsite = it }
            )
        }

        composeRule.onNodeWithTag("agent_block_website_blk_web_1").assertIsDisplayed()
        composeRule.onNodeWithText("Compound Savings Studio").assertIsDisplayed()
        composeRule.onNodeWithTag("agent_website_open_preview_blk_web_1").performClick()
        assertEquals("art_web_99", openedWebsite?.artifactId)
    }

    @Test
    fun test04b_WebsiteArtifactEndpoints_ResolveRefreshAndResolveFileRemainIntact() = runBlocking {
        var resolveCalled = false
        var resolveFileCalled = false
        val service = stubApiService(
            onResolveArtifact = { req, _ ->
                resolveCalled = true
                Response.success(
                    AgentArtifactResolveResponse(
                        ok = true,
                        artifactId = req.artifactId,
                        previewUrl = "/api/v1/agent/artifacts/preview?artifactId=${req.artifactId}&token=refreshed"
                    )
                )
            },
            onResolveArtifactFile = { req, _ ->
                resolveFileCalled = true
                Response.success(
                    AgentArtifactResolveFileResponse(
                        ok = true,
                        artifactId = req.artifactId,
                        filePath = req.filePath,
                        content = "<!doctype html><html><body>Fresh Source</body></html>"
                    )
                )
            },
            onPreviewHtml = { _, token, _ ->
                if (token == "expired") {
                    Response.error(410, """{"ok":false,"error":{"code":"ARTIFACT_URL_EXPIRED","message":"Expired"}}""".toResponseBody("application/json".toMediaType()))
                } else {
                    Response.success("<!doctype html><html><body>Refreshed Preview</body></html>".toResponseBody("text/html".toMediaType()))
                }
            }
        )
        val repo = AgentRepository(AgentApiClient(AgentConfig(), createTokenProvider(), service), context)
        val website = AgentWebsiteBlockData(
            title = "Demo",
            artifactId = "art_refresh_1",
            previewUrl = "/api/v1/agent/artifacts/preview?artifactId=art_refresh_1&token=expired",
            html = null
        )

        val previewRes = repo.loadWebsitePreviewHtml(website)
        assertTrue(previewRes is AgentApiResult.Success)
        assertTrue(resolveCalled)
        assertTrue((previewRes as AgentApiResult.Success).data.contains("Refreshed Preview"))

        val sourceRes = repo.loadWebsiteEntrySource(website)
        assertTrue(sourceRes is AgentApiResult.Success)
        assertTrue(resolveFileCalled)
        assertTrue((sourceRes as AgentApiResult.Success).data.contains("Fresh Source"))
    }

    // ========================================================================
    // 5. file_artifact block with nested file object (all 9 exact fields)
    // ========================================================================

    @Test
    fun test05_FileArtifactBlock_DeserializesAll9NestedFieldsAndRendersDownloadCard() {
        val json = """
            {
              "schemaVersion": "2.0",
              "summaryText": "Generated your quarterly budget CSV.",
              "blocks": [
                {
                  "id": "blk_file_1",
                  "type": "file_artifact",
                  "file": {
                    "title": "Q4 Operating Budget",
                    "description": "Itemized revenue and operating expenses.",
                    "fileName": "q4_budget.csv",
                    "contentType": "text/csv",
                    "content": "Category,Amount\nRevenue,120000\nCOGS,45000",
                    "artifactId": "art_file_42",
                    "downloadUrl": "https://storage.dexcalc.test/q4_budget.csv",
                    "byteSize": 2048,
                    "downloadExpiresInSeconds": 1800
                  }
                }
              ]
            }
        """.trimIndent()

        val parsed = AgentApiClient.parseStructuredResponseJson(json)
        assertNotNull(parsed)
        val block = parsed!!.blocks.single()
        assertNotNull(block.file)
        assertEquals("Q4 Operating Budget", block.file?.title)
        assertEquals("Itemized revenue and operating expenses.", block.file?.description)
        assertEquals("q4_budget.csv", block.file?.fileName)
        assertEquals("text/csv", block.file?.contentType)
        assertEquals("Category,Amount\nRevenue,120000\nCOGS,45000", block.file?.content)
        assertEquals("art_file_42", block.file?.artifactId)
        assertEquals("https://storage.dexcalc.test/q4_budget.csv", block.file?.downloadUrl)
        assertEquals(2048L, block.file?.byteSize)
        assertEquals(1800, block.file?.downloadExpiresInSeconds)

        val resolved = AgentBlockRendererRegistry.resolve(block)
        assertTrue("file_artifact must resolve to Download", resolved is ResolvedAgentUiBlock.Download)
        val download = (resolved as ResolvedAgentUiBlock.Download).data
        assertEquals("Q4 Operating Budget", download.effectiveTitle)
        assertEquals("q4_budget.csv", download.effectiveFileName)
        assertEquals("text/csv", download.effectiveMimeType)
        assertEquals("art_file_42", download.artifactId)
        assertEquals(2048L, download.effectiveByteSize)
        assertEquals(1800, download.downloadExpiresInSeconds)

        composeRule.setContent {
            AgentStructuredResponseView(
                response = parsed,
                onNavigateTo = {},
                onExecuteToolRequest = {},
                onApproveRequest = { _, _ -> },
                onSelectContinuationChip = {}
            )
        }

        composeRule.onNodeWithTag("agent_block_download_blk_file_1").assertIsDisplayed()
        composeRule.onNodeWithText("Q4 Operating Budget").assertIsDisplayed()
        composeRule.onNodeWithText("q4_budget.csv · text/csv · 2.0 KB").assertIsDisplayed()
        composeRule.onNodeWithTag("agent_download_button_blk_file_1").assertIsDisplayed()
    }

    // ========================================================================
    // 6. Flattened website, download, and bundle responses
    // ========================================================================

    @Test
    fun test06_FlattenedWebsiteDownloadAndBundleResponses_StillResolveAndRender() {
        val json = """
            {
              "version": "1.0",
              "summaryText": "",
              "blocks": [
                {
                  "id": "flat_web",
                  "type": "website",
                  "title": "Flat Website",
                  "html": "<!doctype html><html><body>Hi</body></html>",
                  "entryFile": "index.html",
                  "artifactId": "art_flat_web"
                },
                {
                  "id": "flat_dl",
                  "type": "download",
                  "fileName": "report.csv",
                  "mimeType": "text/csv",
                  "byteSize": 1024,
                  "downloadUrl": "https://storage.dexcalc.test/report.csv"
                },
                {
                  "id": "flat_bundle",
                  "type": "bundle",
                  "title": "Starter Bundle",
                  "artifactId": "art_flat_bundle",
                  "files": [
                    {"path": "index.html", "mimeType": "text/html", "byteSize": 512, "isEntry": true},
                    {"path": "app.js", "mimeType": "application/javascript", "byteSize": 256}
                  ]
                }
              ]
            }
        """.trimIndent()

        val parsed = AgentApiClient.parseStructuredResponseJson(json)
        assertNotNull(parsed)
        assertEquals(3, parsed!!.blocks.size)
        assertTrue(AgentBlockRendererRegistry.resolve(parsed.blocks[0]) is ResolvedAgentUiBlock.Website)
        assertTrue(AgentBlockRendererRegistry.resolve(parsed.blocks[1]) is ResolvedAgentUiBlock.Download)
        assertTrue(AgentBlockRendererRegistry.resolve(parsed.blocks[2]) is ResolvedAgentUiBlock.Bundle)
    }

    // ========================================================================
    // 7. Exact MIME types (all 13), unsupported image conversion/error, unsupported doc rejection
    // ========================================================================

    @Test
    fun test07_AttachmentMimeTypes_PreserveAll13TypesConvertImagesAndRejectUnsupportedBeforeNetwork() = runBlocking {
        val all13Cases = listOf(
            Triple("photo.jpg", "image/jpeg", "image/jpeg"),
            Triple("chart.png", "image/png", "image/png"),
            Triple("hero.webp", "image/webp", "image/webp"),
            Triple("statement.pdf", "application/pdf", "application/pdf"),
            Triple("notes.txt", "text/plain", "text/plain"),
            Triple("readme.md", "text/markdown", "text/markdown"),
            Triple("ledger.csv", "text/csv", "text/csv"),
            Triple("memo.rtf", "application/rtf", "application/rtf"),
            Triple("legacy.doc", "application/msword", "application/msword"),
            Triple("proposal.docx", "application/vnd.openxmlformats-officedocument.wordprocessingml.document", "application/vnd.openxmlformats-officedocument.wordprocessingml.document"),
            Triple("old.xls", "application/vnd.ms-excel", "application/vnd.ms-excel"),
            Triple("model.xlsx", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"),
            Triple("deck.ppt", "application/vnd.ms-powerpoint", "application/vnd.ms-powerpoint"),
            Triple("pitch.pptx", "application/vnd.openxmlformats-officedocument.presentationml.presentation", "application/vnd.openxmlformats-officedocument.presentationml.presentation")
        )

        all13Cases.forEach { (fileName, rawMime, expected) ->
            assertEquals(
                "Exact MIME must be preserved for $fileName",
                expected,
                AgentRepository.resolveAttachmentContentType(fileName, rawMime)
            )
            // Also verify extension-based inference when OS returns application/octet-stream (never misclassified as PDF!)
            assertEquals(
                "Extension fallback must not misclassify $fileName",
                expected,
                AgentRepository.resolveAttachmentContentType(fileName, "application/octet-stream")
            )
        }

        // Unsupported documents must be rejected BEFORE any network call
        var networkCallCount = 0
        val countingService = stubApiService(
            onUploadUrl = { req, _ ->
                networkCallCount++
                Response.success(
                    AgentAttachmentUploadUrlResponse(
                        ok = true,
                        attachmentId = "att_conv",
                        threadId = "thread_conv",
                        uploadUrl = "https://storage.dexcalc.test/put"
                    )
                )
            },
            onCompleteUpload = { req, _ ->
                Response.success(
                    AgentAttachmentCompleteResponse(
                        ok = true,
                        attachment = AgentRemoteAttachmentMetadata(
                            id = req.attachmentId,
                            threadId = "thread_conv",
                            fileName = "converted.jpg",
                            contentType = "image/jpeg",
                            byteSize = req.byteSize,
                            status = "ready"
                        )
                    )
                )
            }
        )
        val uploader = SignedUrlByteUploader { _, _, _, _ -> AgentApiResult.Success(Unit) }
        val repo = AgentRepository(
            AgentApiClient(AgentConfig(), createTokenProvider(), countingService, uploader),
            context
        )

        val unsupportedDocOutcome = repo.uploadAndFinalizeAttachment(
            attachment = AgentAttachment(name = "archive.zip", mimeType = "application/zip"),
            threadId = null,
            rawBytesOverride = byteArrayOf(0x50, 0x4B, 0x03, 0x04)
        )
        assertFalse(unsupportedDocOutcome.isSuccess)
        assertEquals("UNSUPPORTED_ATTACHMENT_TYPE", unsupportedDocOutcome.errorCode)
        assertEquals("Unsupported document must fail before network request", 0, networkCallCount)

        // Undecodable unsupported image format (e.g. corrupt HEIC) returns clear error before network request
        val undecodableHeic = repo.uploadAndFinalizeAttachment(
            attachment = AgentAttachment(name = "photo.heic", mimeType = "image/heic"),
            threadId = null,
            rawBytesOverride = "not-real-heic-bytes".toByteArray()
        )
        assertFalse(undecodableHeic.isSuccess)
        assertEquals("UNSUPPORTED_IMAGE_FORMAT", undecodableHeic.errorCode)
        assertEquals("Undecodable HEIC must fail before network request", 0, networkCallCount)

        // Decodable unsupported image format (PNG bytes labeled as image/bmp) converts to image/jpeg
        val bmp = Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888)
        val out = ByteArrayOutputStream()
        bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
        bmp.recycle()
        val convertibleBytes = out.toByteArray()

        var capturedMime: String? = null
        var capturedFileName: String? = null
        val convertService = stubApiService(
            onUploadUrl = { req, _ ->
                capturedMime = req.contentType
                capturedFileName = req.fileName
                Response.success(
                    AgentAttachmentUploadUrlResponse(
                        ok = true,
                        attachmentId = "att_bmp_jpg",
                        threadId = "thread_bmp",
                        uploadUrl = "https://storage.dexcalc.test/put-jpg"
                    )
                )
            }
        )
        val convertRepo = AgentRepository(
            AgentApiClient(AgentConfig(), createTokenProvider(), convertService, uploader),
            context
        )
        val convertedOutcome = convertRepo.uploadAndFinalizeAttachment(
            attachment = AgentAttachment(name = "scan.bmp", mimeType = "image/bmp"),
            threadId = null,
            rawBytesOverride = convertibleBytes
        )
        assertTrue("Decodable unsupported image should convert to JPEG", convertedOutcome.isSuccess)
        assertEquals("image/jpeg", capturedMime)
        assertEquals("scan.jpg", capturedFileName)
    }

    // ========================================================================
    // 8. Complete 3-step upload lifecycle (all key formats, no storagePath/token,
    //    no user Auth header on PUT, extractionStatus pending/processing non-blocking, UI indicator)
    // ========================================================================

    @Test
    fun test08_CompleteAttachmentLifecycle_AllFormats_ExtractionProcessingDoesNotBlockStart() = runBlocking {
        val sampleFiles = listOf(
            Triple("receipt.jpg", "image/jpeg", byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte())),
            Triple("chart.png", "image/png", byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47)),
            Triple("banner.webp", "image/webp", "RIFF1234WEBP".toByteArray()),
            Triple("invoice.pdf", "application/pdf", "%PDF-1.7\nBody".toByteArray()),
            Triple("contract.docx", "application/vnd.openxmlformats-officedocument.wordprocessingml.document", "PK\u0003\u0004docx".toByteArray()),
            Triple("slides.pptx", "application/vnd.openxmlformats-officedocument.presentationml.presentation", "PK\u0003\u0004pptx".toByteArray()),
            Triple("budget.xlsx", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", "PK\u0003\u0004xlsx".toByteArray()),
            Triple("transactions.csv", "text/csv", "date,amount\n2026-01-01,500".toByteArray())
        )

        val uploadedMimes = mutableListOf<String>()
        val putHeadersList = mutableListOf<Map<String, String>>()
        var capturedStartReq: AgentStartRequest? = null
        var seq = 0

        val service = stubApiService(
            onUploadUrl = { req, headers ->
                assertTrue("Step 1 must attach user Bearer JWT", headers["Authorization"]?.startsWith("Bearer ") == true)
                uploadedMimes.add(req.contentType)
                seq++
                // Deliberately omit storagePath and token to verify backend compatibility
                Response.success(
                    AgentAttachmentUploadUrlResponse(
                        ok = true,
                        attachmentId = "att_id_$seq",
                        threadId = req.threadId ?: "thread_attachments_canonical",
                        storagePath = null,
                        uploadUrl = "https://signed.storage.test/upload/$seq",
                        token = null,
                        method = "PUT",
                        headers = mapOf("x-storage-sig" to "sig_$seq"),
                        expiresInSeconds = 7200
                    )
                )
            },
            onCompleteUpload = { req, headers ->
                assertTrue("Step 3 must attach user Bearer JWT", headers["Authorization"]?.startsWith("Bearer ") == true)
                val extStatus = if (req.attachmentId.endsWith("5")) "processing" else "pending"
                Response.success(
                    AgentAttachmentCompleteResponse(
                        ok = true,
                        status = "ready",
                        extractionStatus = extStatus,
                        attachment = AgentRemoteAttachmentMetadata(
                            id = req.attachmentId,
                            threadId = "thread_attachments_canonical",
                            fileName = sampleFiles[seq - 1].first,
                            contentType = sampleFiles[seq - 1].second,
                            byteSize = req.byteSize,
                            sha256 = req.sha256,
                            status = "ready",
                            extractionStatus = extStatus
                        )
                    )
                )
            },
            onStart = { req, _ ->
                capturedStartReq = req
                Response.success(
                    AgentRun(
                        ok = true,
                        runId = "run_with_attachments",
                        threadId = req.conversationId ?: "thread_attachments_canonical",
                        status = "completed",
                        structuredResponse = AgentStructuredResponse(summaryText = "Analyzed all 8 attachments.")
                    )
                )
            }
        )

        val byteUploader = SignedUrlByteUploader { _, bytes, contentType, headers ->
            assertTrue(bytes.isNotEmpty())
            assertTrue(contentType.isNotBlank())
            putHeadersList.add(headers)
            assertFalse(
                "Step 2 raw PUT must NOT include backend user Authorization header",
                headers.keys.any { it.equals("Authorization", ignoreCase = true) }
            )
            AgentApiResult.Success(Unit)
        }

        val apiClient = AgentApiClient(AgentConfig(), createTokenProvider(), service, byteUploader)
        val repository = AgentRepository(apiClient, context)
        val coordinator = AgentRunCoordinator(repository, toolExecutor)

        val readyAttachments = mutableListOf<AgentAttachment>()
        for ((name, mime, bytes) in sampleFiles) {
            val outcome = coordinator.uploadDraftAttachment(
                attachment = AgentAttachment(name = name, mimeType = mime, uploadStatus = "pending_upload"),
                rawBytesOverride = bytes
            )
            assertTrue("Upload must succeed for $name even while extraction is pending/processing", outcome.isSuccess)
            assertEquals(AgentAttachmentUploadStatus.READY, outcome.attachment.parsedUploadStatus)
            assertTrue("Extraction should be tracked separately as in-progress", outcome.attachment.isExtractionInProgress)
            assertEquals("thread_attachments_canonical", outcome.resolvedThreadId)
            readyAttachments.add(outcome.attachment)
        }

        assertEquals(sampleFiles.map { it.second }, uploadedMimes)
        assertEquals(sampleFiles.size, putHeadersList.size)

        // Starting a run with attachments whose extractionStatus is pending/processing must NOT be blocked
        coordinator.startRun(
            prompt = "Summarize these files",
            attachments = readyAttachments
        )

        assertNotNull("startRun must be dispatched", capturedStartReq)
        assertEquals("thread_attachments_canonical", capturedStartReq?.conversationId)
        assertEquals((1..8).map { "att_id_$it" }, capturedStartReq?.attachmentIds)
    }

    @Test
    fun test08b_AttachmentPreviewCard_ShowsProcessingIndicatorAndOfficeBadge() {
        val docxProcessing = AgentAttachment(
            id = "att_docx_ui",
            name = "Q4_Proposal.docx",
            mimeType = "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
            sizeBytes = 42_000L,
            uploadStatus = AgentAttachmentUploadStatus.READY.wireValue,
            extractionStatus = "processing"
        )
        val pptxReady = AgentAttachment(
            id = "att_pptx_ui",
            name = "BoardDeck.pptx",
            mimeType = "application/vnd.openxmlformats-officedocument.presentationml.presentation",
            sizeBytes = 128_000L,
            uploadStatus = AgentAttachmentUploadStatus.READY.wireValue,
            extractionStatus = "ready"
        )

        composeRule.setContent {
            androidx.compose.foundation.layout.Row {
                AgentAttachmentPreviewCard(attachment = docxProcessing, isRemovable = false)
                AgentAttachmentPreviewCard(attachment = pptxReady, isRemovable = false)
            }
        }

        composeRule.onNodeWithTag("agent_attachment_doc_preview_att_docx_ui").assertIsDisplayed()
        composeRule.onNodeWithText("DOCX").assertIsDisplayed()
        composeRule.onNodeWithTag("agent_attachment_processing_att_docx_ui").assertIsDisplayed()
        composeRule.onNodeWithText("Processing…").assertIsDisplayed()

        composeRule.onNodeWithText("PPTX").assertIsDisplayed()
        composeRule.onNodeWithText("Presentation").assertIsDisplayed()
    }

    // ========================================================================
    // 9. Canonical thread IDs, root-level incognito, no previousInteractionId on /start
    // ========================================================================

    @Test
    fun test09_CanonicalThreadIds_RootIncognito_AndContinueInteractionId() = runBlocking {
        val capturedStarts = mutableListOf<AgentStartRequest>()
        var capturedContinue: AgentContinueRequest? = null

        val service = stubApiService(
            onStart = { req, _ ->
                capturedStarts.add(req)
                if (capturedStarts.size == 1) {
                    Response.success(
                        AgentRun(
                            ok = true,
                            runId = "run_t1",
                            threadId = "550e8400-e29b-41d4-a716-446655440000",
                            interactionId = "resp_t1",
                            status = "executing_local_tools",
                            pendingToolRequests = listOf(
                                AgentToolRequest(requestId = "req_1", toolId = "calc.list")
                            )
                        )
                    )
                } else {
                    Response.success(
                        AgentRun(
                            ok = true,
                            runId = "run_t2",
                            threadId = req.conversationId ?: "550e8400-e29b-41d4-a716-446655440000",
                            interactionId = "resp_t2",
                            status = "completed",
                            structuredResponse = AgentStructuredResponse(summaryText = "Follow-up done.")
                        )
                    )
                }
            },
            onContinue = { req, _ ->
                capturedContinue = req
                Response.success(
                    AgentRun(
                        ok = true,
                        runId = req.runId,
                        threadId = "550e8400-e29b-41d4-a716-446655440000",
                        interactionId = "resp_t1_cont",
                        status = "completed",
                        structuredResponse = AgentStructuredResponse(summaryText = "Turn 1 done.")
                    )
                )
            }
        )

        val apiClient = AgentApiClient(AgentConfig(), createTokenProvider(), service)
        val repository = AgentRepository(apiClient, context)
        val coordinator = AgentRunCoordinator(repository, toolExecutor)

        // Synthetic local ID passed accidentally must be stripped before /start
        coordinator.startRun(
            prompt = "List calculators",
            conversationId = "conv_1700000000000"
        )

        assertEquals(1, capturedStarts.size)
        assertNull("Synthetic timestamp conv_* ID must never be sent to backend", capturedStarts[0].conversationId)
        assertEquals("550e8400-e29b-41d4-a716-446655440000", coordinator.state.value.conversationId)
        assertEquals("resp_t1", capturedContinue?.interactionId)

        // Second turn reuses server UUID conversationId and does NOT send previousInteractionId
        coordinator.startRun(prompt = "Now explain ROI")
        assertEquals(2, capturedStarts.size)
        assertEquals("550e8400-e29b-41d4-a716-446655440000", capturedStarts[1].conversationId)
        assertNull(capturedStarts[1].clientContext.previousInteractionId)

        // Verify root-level incognito serializes via real Moshi
        val startAdapter = apiClient.moshi.adapter(AgentStartRequest::class.java)
        val incognitoJson = startAdapter.toJson(
            AgentStartRequest(
                prompt = "Private question",
                conversationId = null,
                incognito = true
            )
        )
        assertTrue("Root-level incognito must serialize in AgentStartRequest JSON", incognitoJson.contains("\"incognito\":true"))
        val roundTripped = startAdapter.fromJson(incognitoJson)
        assertEquals(true, roundTripped?.incognito)
    }

    // ========================================================================
    // 10. summaryText visibility without duplication
    // ========================================================================

    @Test
    fun test10_SummaryTextVisibility_ShowsUsefulIntroAndSuppressesDuplicates() {
        // Case A: Empty blocks -> show fallback summaryText
        val emptyBlocksResponse = AgentStructuredResponse(
            summaryText = "Your monthly payment is $1,842.",
            blocks = emptyList()
        )
        assertTrue(shouldRenderVisibleSummaryText(emptyBlocksResponse))

        // Case B: Card/chart-only blocks without intro text -> show non-duplicate summaryText
        val chartOnlyResponse = AgentStructuredResponse(
            summaryText = "Your 10-year investment grows steadily to $225,840.",
            blocks = listOf(
                AgentUiBlock(
                    id = "c1",
                    type = "chart",
                    title = "Growth Trajectory",
                    chart = AgentChartSpec(
                        chartType = "line",
                        headline = "Growth Trajectory",
                        series = listOf(
                            AgentChartSeries(
                                id = "s1",
                                label = "Balance",
                                points = listOf(AgentChartPoint("Y1", 10000.0), AgentChartPoint("Y10", 225840.0))
                            )
                        )
                    )
                )
            )
        )
        assertTrue(shouldRenderVisibleSummaryText(chartOnlyResponse))

        // Case C: Introductory paragraph already present -> suppress summaryText
        val withParagraphResponse = AgentStructuredResponse(
            summaryText = "Your 10-year investment grows steadily to $225,840.",
            blocks = listOf(
                AgentUiBlock(id = "p1", type = "paragraph", text = "Your 10-year investment grows steadily to $225,840."),
                AgentUiBlock(id = "m1", type = "metrics", metrics = listOf(AgentMetricItem("Total", "$225,840")))
            )
        )
        assertFalse(shouldRenderVisibleSummaryText(withParagraphResponse))

        // Case D: Summary duplicates visible card description/title -> suppress
        val duplicateOfWebsiteResponse = AgentStructuredResponse(
            summaryText = "Interactive savings landing page with responsive layout.",
            blocks = listOf(
                AgentUiBlock(
                    id = "w1",
                    type = "website_preview",
                    website = AgentWebsiteBlockData(
                        title = "Savings Studio",
                        description = "Interactive savings landing page with responsive layout.",
                        html = "<html></html>"
                    )
                )
            )
        )
        assertFalse(shouldRenderVisibleSummaryText(duplicateOfWebsiteResponse))

        // Verify Compose renders summaryText for chart-only response cleanly
        composeRule.setContent {
            AgentStructuredResponseView(
                response = chartOnlyResponse,
                onNavigateTo = {},
                onExecuteToolRequest = {},
                onApproveRequest = { _, _ -> },
                onSelectContinuationChip = {}
            )
        }
        composeRule.onNodeWithText("Your 10-year investment grows steadily to $225,840.").assertIsDisplayed()
        composeRule.onAllNodesWithText("Your 10-year investment grows steadily to $225,840.").assertCountEquals(1)
    }

    // ========================================================================
    // 11. Backend error envelope parsing resilience (nested, flat, string)
    // ========================================================================

    @Test
    fun test11_BackendErrorEnvelopeParsing_HandlesNestedFlatAndStringFormats() = runBlocking {
        val payloads = listOf(
            """{"ok":false,"error":{"code":"UNSUPPORTED_MIME","message":"Unsupported file type"}}""" to ("UNSUPPORTED_MIME" to "Unsupported file type"),
            """{"ok":false,"code":"RATE_LIMITED","message":"Too many requests"}""" to ("RATE_LIMITED" to "Too many requests"),
            """{"ok":false,"error":"Temporary backend error"}""" to (null to "Temporary backend error")
        )

        payloads.forEach { (bodyJson, expected) ->
            val service = stubApiService(
                onStart = { _, _ ->
                    Response.error(400, bodyJson.toResponseBody("application/json".toMediaType()))
                }
            )
            val client = AgentApiClient(AgentConfig(), createTokenProvider(), service)
            val res = client.startRun(AgentStartRequest(prompt = "Test"))
            assertTrue(res is AgentApiResult.HttpError)
            val err = res as AgentApiResult.HttpError
            assertEquals(expected.first, err.errorCode)
            assertEquals(expected.second, err.message)
        }
    }
}
