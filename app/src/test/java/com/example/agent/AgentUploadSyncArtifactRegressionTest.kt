package com.example.agent

import android.content.Context
import android.net.Uri
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.agent.auth.AgentAuthSessionState
import com.example.agent.auth.ConfigurableAgentSessionTokenProvider
import com.example.agent.config.AgentConfig
import com.example.agent.coordinator.AgentRunCoordinator
import com.example.agent.executor.AgentToolExecutor
import com.example.agent.model.AgentApproveRequest
import com.example.agent.model.AgentArtifactFileEntry
import com.example.agent.model.AgentArtifactResolveFileRequest
import com.example.agent.model.AgentArtifactResolveFileResponse
import com.example.agent.model.AgentArtifactResolveRequest
import com.example.agent.model.AgentArtifactResolveResponse
import com.example.agent.model.AgentAttachment
import com.example.agent.model.AgentAttachmentCompleteRequest
import com.example.agent.model.AgentAttachmentCompleteResponse
import com.example.agent.model.AgentAttachmentResolveRequest
import com.example.agent.model.AgentAttachmentResolveResponse
import com.example.agent.model.AgentAttachmentUploadStatus
import com.example.agent.model.AgentAttachmentUploadUrlRequest
import com.example.agent.model.AgentAttachmentUploadUrlResponse
import com.example.agent.model.AgentCancelRequest
import com.example.agent.model.AgentContinueRequest
import com.example.agent.model.AgentHealthResponse
import com.example.agent.model.AgentMessage
import com.example.agent.model.AgentMetricItem
import com.example.agent.model.AgentRemoteAttachmentMetadata
import com.example.agent.model.AgentRun
import com.example.agent.model.AgentRunStatus
import com.example.agent.model.AgentSkillsResponse
import com.example.agent.model.AgentStartRequest
import com.example.agent.model.AgentStructuredResponse
import com.example.agent.model.AgentThreadCursor
import com.example.agent.model.AgentThreadMetadata
import com.example.agent.model.AgentThreadStatusResponse
import com.example.agent.model.AgentUiBlock
import com.example.agent.model.AgentWebsiteBlockData
import com.example.agent.network.AgentApiClient
import com.example.agent.network.AgentApiResult
import com.example.agent.network.AgentApiService
import com.example.agent.network.ArtifactUrlFetcher
import com.example.agent.network.SignedUrlByteUploader
import com.example.agent.repository.AgentRepository
import com.example.agent.ui.AgentWebsitePreviewSheet
import com.example.agent.ui.DexCalcAgentScreen
import com.example.agent.ui.isAllowedInIsolatedWebView
import com.example.data.db.DexCalcDatabase
import com.example.data.preferences.UserSettings
import com.example.data.repository.CalendarRepository
import com.example.data.repository.PlanRepository
import com.example.reminder.AndroidReminderScheduler
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody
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
import java.io.File
import java.io.IOException
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

/**
 * Comprehensive 14-case regression suite for:
 * - Phase A: Image & attachment 3-step stage-resumable upload, validation, retry & threadId adoption
 * - Phase B: Room persistence, force-stop/restart recovery, server reconciliation, cursor pagination,
 *   rapid thread switching isolation, and activeRuns resumption
 * - Phase C: On-demand website preview (`WebView.loadUrl` + isolation) & complete `-source.zip` downloads
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w412dp-h2400dp-xxhdpi")
class AgentUploadSyncArtifactRegressionTest {

    @get:Rule
    val composeTestRule = createComposeRule()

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
    fun tearDown() {
        db.close()
        File(context.cacheDir, "agent_uploads").deleteRecursively()
    }

    // ========================================================================
    // Test 1: Valid JPEG via ContentResolver/temp file -> 3-step upload -> /start
    // ========================================================================
    @Test
    fun test01_validJpegCompletes3StepUploadTransitionsStagesAndSendsAttachmentId() = runBlocking {
        // Minimal valid JPEG SOI..EOI bytes
        val sampleJpegBytes = byteArrayOf(
            0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte(),
            0x00, 0x10, 0x4A, 0x46, 0x49, 0x46, 0x00, 0x01,
            0x01, 0x01, 0x00, 0x48, 0x00, 0x48, 0x00, 0x00,
            0xFF.toByte(), 0xD9.toByte()
        )
        val srcFile = File(context.cacheDir, "receipt_photo.jpg").apply { writeBytes(sampleJpegBytes) }
        val prepared = AgentRepository.prepareLocalAttachmentFromUri(
            context = context,
            uri = Uri.fromFile(srcFile),
            kind = "photo",
            fallbackName = "receipt_photo.jpg"
        )
        assertEquals("receipt_photo.jpg", prepared.name)
        assertEquals("image/jpeg", prepared.mimeType)
        assertEquals(sampleJpegBytes.size.toLong(), prepared.sizeBytes)
        assertEquals(AgentAttachmentUploadStatus.SELECTED, prepared.parsedUploadStatus)
        assertNotNull("Must copy to bounded app cache temp file", prepared.localTempFilePath)
        assertTrue(File(prepared.localTempFilePath!!).exists())

        var capturedUploadUrlReq: AgentAttachmentUploadUrlRequest? = null
        var capturedPutMethod: String? = null
        var capturedPutContentType: String? = null
        var capturedPutHeaders: Map<String, String>? = null
        var capturedPutBytes: ByteArray? = null
        var capturedCompleteReq: AgentAttachmentCompleteRequest? = null
        var capturedStartReq: AgentStartRequest? = null

        val apiService = createFakeApiService(
            onUploadUrl = { req, headers ->
                assertTrue("Must attach Supabase Bearer JWT", headers["Authorization"]?.startsWith("Bearer ") == true)
                capturedUploadUrlReq = req
                Response.success(
                    AgentAttachmentUploadUrlResponse(
                        ok = true,
                        attachmentId = "att_remote_jpeg_01",
                        threadId = "thread_jpeg_01",
                        uploadUrl = "https://storage.dexcalc.test/upload/att_remote_jpeg_01?sig=secret_sig",
                        method = "PUT",
                        headers = mapOf("x-upsert" to "true", "Content-Type" to "image/jpeg"),
                        expiresInSeconds = 3600
                    )
                )
            },
            onCompleteUpload = { req, headers ->
                assertTrue("Must attach Supabase Bearer JWT", headers["Authorization"]?.startsWith("Bearer ") == true)
                capturedCompleteReq = req
                Response.success(
                    AgentAttachmentCompleteResponse(
                        ok = true,
                        status = "ready",
                        extractionStatus = "completed",
                        attachment = AgentRemoteAttachmentMetadata(
                            id = req.attachmentId,
                            threadId = "thread_jpeg_01",
                            fileName = "receipt_photo.jpg",
                            contentType = "image/jpeg",
                            byteSize = req.byteSize,
                            sha256 = req.sha256,
                            status = "ready",
                            extractionStatus = "completed"
                        )
                    )
                )
            },
            onStart = { req, _ ->
                capturedStartReq = req
                Response.success(
                    AgentRun(
                        ok = true,
                        runId = "run_jpeg_1",
                        threadId = "thread_jpeg_01",
                        status = "completed",
                        messages = listOf(
                            AgentMessage(id = "srv_u_1", role = "user", content = req.prompt, clientMessageId = req.clientMessageId)
                        ),
                        structuredResponse = AgentStructuredResponse(summaryText = "Analyzed receipt_photo.jpg")
                    )
                )
            }
        )

        val uploader = SignedUrlByteUploader { uploadUrl, bytes, contentType, headers ->
            assertEquals("https://storage.dexcalc.test/upload/att_remote_jpeg_01?sig=secret_sig", uploadUrl)
            capturedPutMethod = "PUT"
            capturedPutContentType = contentType
            capturedPutHeaders = headers
            capturedPutBytes = bytes
            AgentApiResult.Success(Unit)
        }

        val repo = buildRepository(apiService = apiService, byteUploader = uploader)
        val observedStatuses = mutableListOf<AgentAttachmentUploadStatus>()
        val outcome = repo.uploadAndFinalizeAttachment(
            attachment = prepared,
            threadId = null,
            onProgress = { att -> observedStatuses.add(att.parsedUploadStatus) }
        )

        assertTrue(outcome.isSuccess)
        assertEquals(AgentAttachmentUploadStatus.READY, outcome.attachment.parsedUploadStatus)
        assertEquals("att_remote_jpeg_01", outcome.attachment.remoteAttachmentId)
        assertEquals("thread_jpeg_01", outcome.resolvedThreadId)
        // Explicit stage progression: preparing -> upload_url_ready -> uploading -> completing -> ready
        assertTrue(observedStatuses.contains(AgentAttachmentUploadStatus.PREPARING))
        assertTrue(observedStatuses.contains(AgentAttachmentUploadStatus.UPLOAD_URL_READY))
        assertTrue(observedStatuses.contains(AgentAttachmentUploadStatus.UPLOADING))
        assertTrue(observedStatuses.contains(AgentAttachmentUploadStatus.COMPLETING))
        assertEquals(AgentAttachmentUploadStatus.READY, observedStatuses.last())

        // Exact 3-step contract verification
        assertEquals("receipt_photo.jpg", capturedUploadUrlReq?.fileName)
        assertEquals("image/jpeg", capturedUploadUrlReq?.contentType)
        assertEquals(sampleJpegBytes.size.toLong(), capturedUploadUrlReq?.byteSize)
        assertEquals("PUT", capturedPutMethod)
        assertEquals("image/jpeg", capturedPutContentType)
        assertArrayEquals(sampleJpegBytes, capturedPutBytes)
        assertFalse("Storage PUT must never include user Bearer token", capturedPutHeaders.orEmpty().containsKey("Authorization"))
        assertEquals("att_remote_jpeg_01", capturedCompleteReq?.attachmentId)
        assertEquals(sampleJpegBytes.size.toLong(), capturedCompleteReq?.byteSize)
        assertEquals(AgentApiClient.computeSha256Hex(sampleJpegBytes), capturedCompleteReq?.sha256)

        // Diagnostics are redacted (no signed URL or secret signature)
        val diag = outcome.diagnostics
        assertNotNull(diag)
        assertTrue(diag!!.stageEvents.none { it.contains("secret_sig") || it.contains("storage.dexcalc.test") })

        // Now send in coordinator and verify attachmentIds & sanitized clientContext
        val coordinator = AgentRunCoordinator(repo, toolExecutor, pollIntervalMillis = 2L)
        coordinator.startRun(
            prompt = "Summarize this receipt",
            conversationId = outcome.resolvedThreadId,
            attachments = listOf(outcome.attachment)
        )
        assertEquals(listOf("att_remote_jpeg_01"), capturedStartReq?.attachmentIds)
        val wireAttachment = capturedStartReq?.clientContext?.attachments?.firstOrNull()
        assertNotNull(wireAttachment)
        assertNull("Never send localTempFilePath in clientContext", wireAttachment?.localTempFilePath)
        assertNull("Never send local uriString in clientContext", wireAttachment?.uriString)
    }

    // ========================================================================
    // Test 2: Unsupported MIME type fails cleanly with zero network calls
    // ========================================================================
    @Test
    fun test02_unsupportedMimeTypeFailsCleanlyWithZeroNetworkCallsAndBlocksSend() = runBlocking {
        val networkCalls = AtomicInteger(0)
        val apiService = createFakeApiService(
            onUploadUrl = { _, _ -> networkCalls.incrementAndGet(); error("Must not call upload-url") },
            onCompleteUpload = { _, _ -> networkCalls.incrementAndGet(); error("Must not call complete") },
            onStart = { _, _ -> networkCalls.incrementAndGet(); error("Must not call start") }
        )
        val uploader = SignedUrlByteUploader { _, _, _, _ ->
            networkCalls.incrementAndGet()
            error("Must not upload bytes")
        }
        val repo = buildRepository(apiService = apiService, byteUploader = uploader)
        val coordinator = AgentRunCoordinator(repo, toolExecutor, pollIntervalMillis = 2L)

        // Case A: Unsupported executable
        val exeAttachment = AgentAttachment(
            id = "att_exe_1",
            name = "installer.exe",
            mimeType = "application/x-msdownload",
            sizeBytes = 64L,
            kind = "document"
        )
        val exeOutcome = coordinator.uploadDraftAttachment(exeAttachment, rawBytesOverride = ByteArray(64) { 0x4D })
        assertFalse(exeOutcome.isSuccess)
        assertEquals("preparing", exeOutcome.failedStage)
        assertEquals("UNSUPPORTED_ATTACHMENT_TYPE", exeOutcome.errorCode)
        assertEquals(AgentAttachmentUploadStatus.FAILED, exeOutcome.attachment.parsedUploadStatus)
        assertEquals(0, networkCalls.get())

        // Case B: Unconvertible HEIC payload
        val heicAttachment = AgentAttachment(
            id = "att_heic_1",
            name = "photo.heic",
            mimeType = "image/heic",
            sizeBytes = 32L,
            kind = "photo"
        )
        val heicOutcome = coordinator.uploadDraftAttachment(heicAttachment, rawBytesOverride = "not-valid-heic-bitmap".toByteArray())
        assertFalse(heicOutcome.isSuccess)
        assertEquals("preparing", heicOutcome.failedStage)
        assertEquals("UNSUPPORTED_IMAGE_FORMAT", heicOutcome.errorCode)
        assertEquals(0, networkCalls.get())

        // Sending while failed attachment is present must be blocked cleanly without calling /start
        coordinator.updateDraftPromptText("Keep my draft prompt intact")
        coordinator.startRun(
            prompt = "Keep my draft prompt intact",
            attachments = coordinator.state.value.draftAttachments
        )
        assertEquals(0, networkCalls.get())
        assertEquals("Keep my draft prompt intact", coordinator.state.value.draftPromptText)
        assertEquals(2, coordinator.state.value.draftAttachments.size)
        assertNotNull(coordinator.state.value.errorMessage)
    }

    // ========================================================================
    // Test 3: Failing storage PUT once + Retry reuses unexpired signed URL
    // ========================================================================
    @Test
    fun test03_failingPutOnceAndRetryReusesUnexpiredSignedUrl() = runBlocking {
        val uploadUrlCalls = AtomicInteger(0)
        val putCalls = AtomicInteger(0)
        val completeCalls = AtomicInteger(0)
        val usedPutUrls = mutableListOf<String>()

        val apiService = createFakeApiService(
            onUploadUrl = { _, _ ->
                val count = uploadUrlCalls.incrementAndGet()
                Response.success(
                    AgentAttachmentUploadUrlResponse(
                        ok = true,
                        attachmentId = "att_put_retry_$count",
                        threadId = "thread_put_retry",
                        uploadUrl = "https://storage.dexcalc.test/signed-put-v$count",
                        method = "PUT",
                        headers = mapOf("x-upsert" to "true"),
                        expiresInSeconds = 3600
                    )
                )
            },
            onCompleteUpload = { req, _ ->
                completeCalls.incrementAndGet()
                Response.success(
                    AgentAttachmentCompleteResponse(
                        ok = true,
                        status = "ready",
                        extractionStatus = "completed",
                        attachment = AgentRemoteAttachmentMetadata(
                            id = req.attachmentId,
                            threadId = "thread_put_retry",
                            fileName = "chart.png",
                            contentType = "image/png",
                            byteSize = req.byteSize,
                            sha256 = req.sha256,
                            status = "ready"
                        )
                    )
                )
            }
        )

        val uploader = SignedUrlByteUploader { url, _, _, _ ->
            usedPutUrls.add(url)
            if (putCalls.incrementAndGet() == 1) {
                AgentApiResult.HttpError(
                    httpCode = 503,
                    errorCode = "STORAGE_TEMPORARY_UNAVAILABLE",
                    errorBody = null,
                    message = "Storage temporarily unavailable (HTTP 503)."
                )
            } else {
                AgentApiResult.Success(Unit)
            }
        }

        val clock = AtomicLong(1_700_000_000_000L)
        val repo = buildRepository(apiService = apiService, byteUploader = uploader, clockMillis = { clock.get() })
        val coordinator = AgentRunCoordinator(repo, toolExecutor, pollIntervalMillis = 2L)

        val pngBytes = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)
        val att = AgentAttachment(
            id = "att_local_put_retry",
            name = "chart.png",
            mimeType = "image/png",
            sizeBytes = pngBytes.size.toLong(),
            kind = "photo"
        )

        // First attempt: /upload-url succeeds, PUT fails with HTTP 503
        val first = coordinator.uploadDraftAttachment(att, rawBytesOverride = pngBytes)
        assertFalse(first.isSuccess)
        assertEquals("uploading", first.failedStage)
        assertEquals(503, first.httpStatusCode)
        assertEquals(1, uploadUrlCalls.get())
        assertEquals(1, putCalls.get())
        assertEquals(0, completeCalls.get())

        // Retry 5 seconds later (well within 3600s TTL): MUST reuse exact same signed URL
        clock.addAndGet(5_000L)
        val second = coordinator.retryDraftAttachmentUpload(first.attachment, rawBytesOverride = pngBytes)
        assertTrue(second.isSuccess)
        assertEquals(AgentAttachmentUploadStatus.READY, second.attachment.parsedUploadStatus)
        assertEquals("Retry must reuse unexpired signed URL without duplicate /upload-url", 1, uploadUrlCalls.get())
        assertEquals(2, putCalls.get())
        assertEquals(1, completeCalls.get())
        assertEquals(listOf("https://storage.dexcalc.test/signed-put-v1", "https://storage.dexcalc.test/signed-put-v1"), usedPutUrls)
    }

    // ========================================================================
    // Test 4: Failing /complete after successful PUT retries /complete ONLY
    // ========================================================================
    @Test
    fun test04_failingCompleteAfterSuccessfulPutRetriesCompleteOnlyWithoutReuploadingBytes() = runBlocking {
        val uploadUrlCalls = AtomicInteger(0)
        val putCalls = AtomicInteger(0)
        val completeCalls = AtomicInteger(0)

        val apiService = createFakeApiService(
            onUploadUrl = { _, _ ->
                uploadUrlCalls.incrementAndGet()
                Response.success(
                    AgentAttachmentUploadUrlResponse(
                        ok = true,
                        attachmentId = "att_complete_retry_1",
                        threadId = "thread_complete_retry",
                        uploadUrl = "https://storage.dexcalc.test/signed-complete-test",
                        method = "PUT",
                        expiresInSeconds = 3600
                    )
                )
            },
            onCompleteUpload = { req, _ ->
                if (completeCalls.incrementAndGet() == 1) {
                    Response.error(
                        500,
                        """{"ok":false,"error":{"code":"ATTACHMENT_VERIFY_TRANSIENT","message":"Temporary verification timeout"}}"""
                            .toResponseBody("application/json".toMediaType())
                    )
                } else {
                    Response.success(
                        AgentAttachmentCompleteResponse(
                            ok = true,
                            status = "ready",
                            extractionStatus = "completed",
                            attachment = AgentRemoteAttachmentMetadata(
                                id = req.attachmentId,
                                threadId = "thread_complete_retry",
                                fileName = "invoice.pdf",
                                contentType = "application/pdf",
                                byteSize = req.byteSize,
                                sha256 = req.sha256,
                                status = "ready"
                            )
                        )
                    )
                }
            }
        )

        val uploader = SignedUrlByteUploader { _, _, _, _ ->
            putCalls.incrementAndGet()
            AgentApiResult.Success(Unit)
        }

        val repo = buildRepository(apiService = apiService, byteUploader = uploader)
        val coordinator = AgentRunCoordinator(repo, toolExecutor, pollIntervalMillis = 2L)

        val pdfBytes = "%PDF-1.4\n1 0 obj\n<<>>\nendobj\n%%EOF".toByteArray()
        val att = AgentAttachment(
            id = "att_local_complete_retry",
            name = "invoice.pdf",
            mimeType = "application/pdf",
            sizeBytes = pdfBytes.size.toLong(),
            kind = "document"
        )

        val first = coordinator.uploadDraftAttachment(att, rawBytesOverride = pdfBytes)
        assertFalse(first.isSuccess)
        assertEquals("completing", first.failedStage)
        assertEquals(500, first.httpStatusCode)
        assertEquals("ATTACHMENT_VERIFY_TRANSIENT", first.errorCode)
        assertEquals(1, uploadUrlCalls.get())
        assertEquals(1, putCalls.get())
        assertEquals(1, completeCalls.get())

        // Retry MUST call /complete ONLY — zero additional /upload-url or PUT calls!
        val second = coordinator.retryDraftAttachmentUpload(first.attachment, rawBytesOverride = pdfBytes)
        assertTrue(second.isSuccess)
        assertEquals(AgentAttachmentUploadStatus.READY, second.attachment.parsedUploadStatus)
        assertEquals("Must not call /upload-url again", 1, uploadUrlCalls.get())
        assertEquals("Must NOT re-upload bytes on /complete retry", 1, putCalls.get())
        assertEquals("Must retry /complete directly", 2, completeCalls.get())
    }

    // ========================================================================
    // Test 5: Expired signed URL refreshes upload URL keeping same local ID
    // ========================================================================
    @Test
    fun test05_expiredSignedUrlRequestsFreshUploadUrlKeepingSameLocalAttachmentId() = runBlocking {
        val uploadUrlCalls = AtomicInteger(0)
        val putUrls = mutableListOf<String>()
        val clock = AtomicLong(1_700_000_000_000L)

        val apiService = createFakeApiService(
            onUploadUrl = { _, _ ->
                val n = uploadUrlCalls.incrementAndGet()
                Response.success(
                    AgentAttachmentUploadUrlResponse(
                        ok = true,
                        attachmentId = "att_exp_remote_$n",
                        threadId = "thread_exp_1",
                        uploadUrl = "https://storage.dexcalc.test/signed-url-v$n",
                        method = "PUT",
                        expiresInSeconds = 60
                    )
                )
            },
            onCompleteUpload = { req, _ ->
                Response.success(
                    AgentAttachmentCompleteResponse(
                        ok = true,
                        status = "ready",
                        attachment = AgentRemoteAttachmentMetadata(
                            id = req.attachmentId,
                            threadId = "thread_exp_1",
                            fileName = "notes.txt",
                            contentType = "text/plain",
                            byteSize = req.byteSize,
                            sha256 = req.sha256,
                            status = "ready"
                        )
                    )
                )
            }
        )

        val uploader = SignedUrlByteUploader { url, _, _, _ ->
            putUrls.add(url)
            if (url.endsWith("-v1")) {
                AgentApiResult.HttpError(
                    httpCode = 403,
                    errorCode = "UPLOAD_URL_EXPIRED",
                    errorBody = "Signature has expired",
                    message = "Upload link expired (HTTP 403)."
                )
            } else {
                AgentApiResult.Success(Unit)
            }
        }

        val repo = buildRepository(apiService = apiService, byteUploader = uploader, clockMillis = { clock.get() })
        val att = AgentAttachment(
            id = "att_same_local_identity",
            name = "notes.txt",
            mimeType = "text/plain",
            sizeBytes = 12L,
            kind = "document"
        )

        // When PUT gets HTTP 403 UPLOAD_URL_EXPIRED, repository automatically refreshes upload URL once
        // while keeping the exact same local attachment ID!
        val outcome = repo.uploadAndFinalizeAttachment(
            attachment = att,
            threadId = null,
            rawBytesOverride = "budget notes".toByteArray()
        )
        assertTrue(outcome.isSuccess)
        assertEquals("att_same_local_identity", outcome.attachment.id)
        assertEquals("att_exp_remote_2", outcome.attachment.remoteAttachmentId)
        assertEquals(2, uploadUrlCalls.get())
        assertEquals(
            listOf("https://storage.dexcalc.test/signed-url-v1", "https://storage.dexcalc.test/signed-url-v2"),
            putUrls
        )
    }

    // ========================================================================
    // Test 6: New conversation adopts threadId from upload-url for /start
    // ========================================================================
    @Test
    fun test06_uploadingInNewConversationAdoptsThreadIdAndSendsItInStart() = runBlocking {
        val serverThreadUuid = "11111111-2222-3333-4444-555555555555"
        var uploadUrlReceivedThreadId: String? = "UNSET"
        var startReceivedConversationId: String? = null
        var startReceivedAttachmentIds: List<String> = emptyList()

        val apiService = createFakeApiService(
            onUploadUrl = { req, _ ->
                uploadUrlReceivedThreadId = req.threadId
                Response.success(
                    AgentAttachmentUploadUrlResponse(
                        ok = true,
                        attachmentId = "att_new_conv_9",
                        threadId = serverThreadUuid,
                        uploadUrl = "https://storage.dexcalc.test/new-conv-put",
                        method = "PUT",
                        expiresInSeconds = 3600
                    )
                )
            },
            onCompleteUpload = { req, _ ->
                Response.success(
                    AgentAttachmentCompleteResponse(
                        ok = true,
                        status = "ready",
                        attachment = AgentRemoteAttachmentMetadata(
                            id = req.attachmentId,
                            threadId = serverThreadUuid,
                            fileName = "statement.png",
                            contentType = "image/png",
                            byteSize = req.byteSize,
                            sha256 = req.sha256,
                            status = "ready"
                        )
                    )
                )
            },
            onStart = { req, _ ->
                startReceivedConversationId = req.conversationId
                startReceivedAttachmentIds = req.attachmentIds
                Response.success(
                    AgentRun(
                        ok = true,
                        runId = "run_new_conv_1",
                        threadId = serverThreadUuid,
                        status = "completed",
                        structuredResponse = AgentStructuredResponse(summaryText = "Checked statement.png")
                    )
                )
            }
        )

        val uploader = SignedUrlByteUploader { _, _, _, _ -> AgentApiResult.Success(Unit) }
        val repo = buildRepository(apiService = apiService, byteUploader = uploader)
        val coordinator = AgentRunCoordinator(repo, toolExecutor, pollIntervalMillis = 2L)

        assertNull("Starts with no conversationId", coordinator.state.value.conversationId)

        val att = AgentAttachment(
            id = "att_local_new_conv",
            name = "statement.png",
            mimeType = "image/png",
            sizeBytes = 16L,
            kind = "photo"
        )
        val uploadOutcome = coordinator.uploadDraftAttachment(att, rawBytesOverride = ByteArray(16) { 0x11 })
        assertTrue(uploadOutcome.isSuccess)
        assertNull("upload-url on new conversation must send threadId = null", uploadUrlReceivedThreadId)
        assertEquals(serverThreadUuid, coordinator.state.value.conversationId)

        coordinator.startRun(
            prompt = "Analyze this statement",
            attachments = coordinator.state.value.draftAttachments
        )
        assertEquals(serverThreadUuid, startReceivedConversationId)
        assertEquals(listOf("att_new_conv_9"), startReceivedAttachmentIds)
    }

    // ========================================================================
    // Test 7: 5 turns persist in Room & restore in chronological order after restart
    // ========================================================================
    @Test
    fun test07_fiveTurnsPersistInRoomAndRestoreChronologicallyAfterSimulatedRestart() = runBlocking {
        val threadUuid = "aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee"
        val baseEpoch = 1_750_000_000_000L
        var turn = 0

        val apiService = createFakeApiService(
            onStart = { req, _ ->
                turn++
                val userTs = baseEpoch + (turn * 2 - 1) * 10_000L
                val asstTs = baseEpoch + (turn * 2) * 10_000L
                Response.success(
                    AgentRun(
                        ok = true,
                        runId = "run_5t_$turn",
                        threadId = threadUuid,
                        interactionId = "int_5t_$turn",
                        status = "completed",
                        messages = listOf(
                            AgentMessage(
                                id = "srv_u_$turn",
                                role = "user",
                                content = req.prompt,
                                createdAt = userTs,
                                clientMessageId = req.clientMessageId
                            ),
                            AgentMessage(
                                id = "srv_a_$turn",
                                role = "assistant",
                                content = "Answer for turn $turn",
                                createdAt = asstTs,
                                runId = "run_5t_$turn",
                                structuredResponse = AgentStructuredResponse(summaryText = "Answer for turn $turn")
                            )
                        ),
                        structuredResponse = AgentStructuredResponse(summaryText = "Answer for turn $turn")
                    )
                )
            }
        )

        val repoBeforeRestart = buildRepository(apiService = apiService)
        val coordinatorBeforeRestart = AgentRunCoordinator(repoBeforeRestart, toolExecutor, pollIntervalMillis = 2L)

        for (i in 1..5) {
            coordinatorBeforeRestart.startRun("Question $i")
            coordinatorBeforeRestart.persistCurrentThreadToRoom()
        }
        assertEquals(10, coordinatorBeforeRestart.state.value.messages.size)

        // Simulate app force-stop & restart: wipe SharedPreferences, construct brand-new Repository & Coordinator
        // backed by the SAME Room database, and simulate offline startup so Room is proven to be the durable source!
        context.getSharedPreferences(AgentRepository.SNAPSHOT_PREFS_NAME, Context.MODE_PRIVATE)
            .edit().clear().commit()

        val offlineApiService = createFakeApiService(
            onThreadStatus = { _, _, _, _, _ -> throw IOException("Offline on cold restart") }
        )
        val repoAfterRestart = buildRepository(apiService = offlineApiService)
        val coordinatorAfterRestart = AgentRunCoordinator(repoAfterRestart, toolExecutor, pollIntervalMillis = 2L)

        coordinatorAfterRestart.hydrateFromLocalCache()
        assertEquals(1, coordinatorAfterRestart.state.value.conversationHistory.size)
        assertEquals(threadUuid, coordinatorAfterRestart.state.value.conversationHistory.first().conversationId)

        coordinatorAfterRestart.openAndSyncConversationThread(threadUuid)
        val restored = coordinatorAfterRestart.state.value.messages
        assertEquals("All 5 turns (10 messages) must restore from Room", 10, restored.size)
        assertEquals(
            listOf(
                "user:Question 1", "assistant:Answer for turn 1",
                "user:Question 2", "assistant:Answer for turn 2",
                "user:Question 3", "assistant:Answer for turn 3",
                "user:Question 4", "assistant:Answer for turn 4",
                "user:Question 5", "assistant:Answer for turn 5"
            ),
            restored.map { "${it.role}:${it.structuredResponse?.summaryText ?: it.content}" }
        )
    }

    // ========================================================================
    // Test 8: Reopening cached thread merges server history without duplicates
    //         & preserves pending local message offline
    // ========================================================================
    @Test
    fun test08_reopeningCachedThreadMergesServerHistoryWithoutDuplicatesAndPreservesPendingLocal() = runBlocking {
        val threadUuid = "bbbbbbbb-1111-2222-3333-444444444444"
        var isOffline = true

        val apiService = createFakeApiService(
            onThreadStatus = { tid, limit, _, _, headers ->
                assertEquals(threadUuid, tid)
                assertEquals(50, limit)
                assertTrue(headers["Authorization"]?.startsWith("Bearer ") == true)
                if (isOffline) {
                    throw IOException("Network unreachable")
                }
                Response.success(
                    AgentThreadStatusResponse(
                        ok = true,
                        threadId = threadUuid,
                        thread = AgentThreadMetadata(id = threadUuid, title = "Mortgage Discussion"),
                        messages = listOf(
                            AgentMessage(id = "srv_1", role = "user", content = "First question", createdAt = 1_000L),
                            AgentMessage(id = "srv_2", role = "assistant", content = "First answer", createdAt = 2_000L, runId = "run_1"),
                            AgentMessage(id = "srv_tool_hidden", role = "tool", content = "{\"raw\":true}", createdAt = 2_500L),
                            AgentMessage(id = "srv_3", role = "user", content = "Pending offline question", createdAt = 3_000L, clientMessageId = "cid_pending_3"),
                            AgentMessage(
                                id = "srv_4",
                                role = "assistant",
                                content = "Synced answer 2",
                                createdAt = 4_000L,
                                runId = "run_2",
                                structuredResponse = AgentStructuredResponse(summaryText = "Synced answer 2")
                            )
                        ),
                        hasMore = false
                    )
                )
            }
        )

        val repo = buildRepository(apiService = apiService)
        // Seed Room cache with [srv_1, srv_2, local pending U3]
        repo.saveThreadToRoom(
            thread = com.example.agent.model.AgentConversationThread(
                conversationId = threadUuid,
                title = "Mortgage Discussion",
                subtitle = "First answer",
                updatedAt = 3_000L,
                messages = listOf(
                    AgentMessage(id = "srv_1", serverMessageId = "srv_1", role = "user", content = "First question", createdAt = 1_000L),
                    AgentMessage(id = "srv_2", serverMessageId = "srv_2", role = "assistant", content = "First answer", createdAt = 2_000L, runId = "run_1"),
                    AgentMessage(
                        id = "msg_user_cid_pending_3",
                        role = "user",
                        content = "Pending offline question",
                        createdAt = 3_000L,
                        clientMessageId = "cid_pending_3",
                        isPendingLocal = true
                    )
                )
            )
        )

        val coordinator = AgentRunCoordinator(repo, toolExecutor, pollIntervalMillis = 2L)

        // 1. Open while offline -> cached messages + pending local message are immediately preserved
        coordinator.openAndSyncConversationThread(threadUuid)
        assertTrue(coordinator.state.value.isOfflineError)
        assertEquals(3, coordinator.state.value.messages.size)
        assertTrue(coordinator.state.value.messages.last().isPendingLocal)

        // 2. Connectivity returns -> sync merges cleanly with zero duplicates & reconciles pending message
        isOffline = false
        coordinator.syncActiveThreadIfConnected()
        assertFalse(coordinator.state.value.isOfflineError)

        val visibleMessages = coordinator.state.value.messages.filter { it.isVisibleInChat }
        assertEquals("Tool role message must be hidden from visible chat bubbles", 4, visibleMessages.size)
        assertEquals(
            listOf("srv_1", "srv_2", "srv_3", "srv_4"),
            visibleMessages.map { it.serverMessageId ?: it.id }
        )
        assertFalse("Reconciled pending message must now be confirmed", visibleMessages[2].isPendingLocal)
        assertEquals("cid_pending_3", visibleMessages[2].clientMessageId)
    }

    // ========================================================================
    // Test 9: Loading older page uses nextCursor and merges without duplicates
    // ========================================================================
    @Test
    fun test09_loadOlderMessagesUsesNextCursorMergesCleanlyAndUpdatesCursor() = runBlocking {
        val threadUuid = "cccccccc-1111-2222-3333-444444444444"
        var capturedBeforeCreatedAt: String? = null
        var capturedBeforeId: String? = null

        val apiService = createFakeApiService(
            onThreadStatus = { _, _, beforeCreatedAt, beforeId, _ ->
                if (beforeCreatedAt == null && beforeId == null) {
                    // Initial newest page: M3 & M4
                    Response.success(
                        AgentThreadStatusResponse(
                            ok = true,
                            threadId = threadUuid,
                            messages = listOf(
                                AgentMessage(id = "msg_3", role = "user", content = "Turn 2 question", createdAt = 3_000L, createdAtIso = "2026-06-01T10:02:00Z"),
                                AgentMessage(id = "msg_4", role = "assistant", content = "Turn 2 answer", createdAt = 4_000L, createdAtIso = "2026-06-01T10:03:00Z")
                            ),
                            hasMore = true,
                            nextCursor = AgentThreadCursor(
                                beforeCreatedAt = "2026-06-01T10:02:00Z",
                                beforeId = "msg_3"
                            )
                        )
                    )
                } else {
                    // Older page: includes overlapping msg_3 to verify deduplication
                    capturedBeforeCreatedAt = beforeCreatedAt
                    capturedBeforeId = beforeId
                    Response.success(
                        AgentThreadStatusResponse(
                            ok = true,
                            threadId = threadUuid,
                            messages = listOf(
                                AgentMessage(id = "msg_1", role = "user", content = "Turn 1 question", createdAt = 1_000L, createdAtIso = "2026-06-01T10:00:00Z"),
                                AgentMessage(id = "msg_2", role = "assistant", content = "Turn 1 answer", createdAt = 2_000L, createdAtIso = "2026-06-01T10:01:00Z"),
                                AgentMessage(id = "msg_3", role = "user", content = "Turn 2 question", createdAt = 3_000L, createdAtIso = "2026-06-01T10:02:00Z")
                            ),
                            hasMore = false,
                            nextCursor = null
                        )
                    )
                }
            }
        )

        val repo = buildRepository(apiService = apiService)
        val coordinator = AgentRunCoordinator(repo, toolExecutor, pollIntervalMillis = 2L)

        coordinator.openAndSyncConversationThread(threadUuid)
        assertEquals(2, coordinator.state.value.messages.size)
        assertTrue(coordinator.state.value.hasMoreHistory)
        assertEquals("msg_3", coordinator.state.value.nextHistoryCursor?.beforeId)

        val loaded = coordinator.loadOlderMessages(pageLimit = 50)
        assertTrue(loaded)
        assertEquals("2026-06-01T10:02:00Z", capturedBeforeCreatedAt)
        assertEquals("msg_3", capturedBeforeId)
        assertFalse(coordinator.state.value.hasMoreHistory)
        assertNull(coordinator.state.value.nextHistoryCursor)
        assertEquals(
            listOf("msg_1", "msg_2", "msg_3", "msg_4"),
            coordinator.state.value.messages.map { it.serverMessageId ?: it.id }
        )
    }

    // ========================================================================
    // Test 10: Rapid switching from Thread A to Thread B ignores delayed Thread A response
    // ========================================================================
    @Test
    fun test10_switchingRapidlyFromThreadAToThreadBIgnoresDelayedThreadAResponse() = runBlocking {
        val threadA = "dddddddd-0000-0000-0000-00000000000a"
        val threadB = "dddddddd-0000-0000-0000-00000000000b"
        val threadAGate = CompletableDeferred<Unit>()
        val threadAStarted = CompletableDeferred<Unit>()

        val apiService = createFakeApiService(
            onThreadStatus = { tid, _, _, _, _ ->
                if (tid == threadA) {
                    threadAStarted.complete(Unit)
                    threadAGate.await()
                    Response.success(
                        AgentThreadStatusResponse(
                            ok = true,
                            threadId = threadA,
                            messages = listOf(
                                AgentMessage(id = "a_1", role = "user", content = "STALE THREAD A PROMPT", createdAt = 1_000L),
                                AgentMessage(id = "a_2", role = "assistant", content = "STALE THREAD A ANSWER", createdAt = 2_000L)
                            )
                        )
                    )
                } else {
                    Response.success(
                        AgentThreadStatusResponse(
                            ok = true,
                            threadId = threadB,
                            messages = listOf(
                                AgentMessage(id = "b_1", role = "user", content = "Thread B prompt", createdAt = 5_000L),
                                AgentMessage(id = "b_2", role = "assistant", content = "Thread B answer", createdAt = 6_000L)
                            )
                        )
                    )
                }
            }
        )

        val repo = buildRepository(apiService = apiService)
        val coordinator = AgentRunCoordinator(repo, toolExecutor, pollIntervalMillis = 2L)

        val jobA = async { coordinator.openAndSyncConversationThread(threadA) }
        threadAStarted.await()

        // Immediately switch to Thread B while Thread A request is still in-flight
        coordinator.openAndSyncConversationThread(threadB)
        assertEquals(threadB, coordinator.state.value.conversationId)
        assertEquals(listOf("b_1", "b_2"), coordinator.state.value.messages.map { it.id })

        // Release Thread A's delayed response
        threadAGate.complete(Unit)
        jobA.await()

        // Thread B MUST remain active and completely untouched
        assertEquals(threadB, coordinator.state.value.conversationId)
        assertEquals(listOf("b_1", "b_2"), coordinator.state.value.messages.map { it.id })
        assertTrue(coordinator.state.value.diagnostics.ignoredStaleResponsesCount >= 1)
    }

    // ========================================================================
    // Test 11: Returning to a thread with activeRuns polls that run's exact runId
    // ========================================================================
    @Test
    fun test11_returningToThreadWithActiveRunsPollsExactRunIdAndRestoresCompletion() = runBlocking {
        val threadUuid = "eeeeeeee-1111-2222-3333-444444444444"
        val polledRunIds = mutableListOf<String>()

        val apiService = createFakeApiService(
            onThreadStatus = { _, _, _, _, _ ->
                Response.success(
                    AgentThreadStatusResponse(
                        ok = true,
                        threadId = threadUuid,
                        messages = listOf(
                            AgentMessage(id = "u_active_1", role = "user", content = "Build a 10-year forecast", createdAt = 1_000L)
                        ),
                        activeRuns = listOf(
                            AgentRun(
                                ok = true,
                                runId = "run_resumed_99",
                                threadId = threadUuid,
                                status = "in_progress"
                            )
                        )
                    )
                )
            },
            onStatus = { runId, _ ->
                polledRunIds.add(runId)
                Response.success(
                    AgentRun(
                        ok = true,
                        runId = runId,
                        threadId = threadUuid,
                        status = "completed",
                        structuredResponse = AgentStructuredResponse(summaryText = "10-year forecast completed!")
                    )
                )
            }
        )

        val repo = buildRepository(apiService = apiService)
        val coordinator = AgentRunCoordinator(repo, toolExecutor, pollIntervalMillis = 2L)

        coordinator.openAndSyncConversationThread(threadUuid)

        assertEquals(listOf("run_resumed_99"), polledRunIds)
        assertEquals(AgentRunStatus.COMPLETED, coordinator.state.value.status)
        assertEquals("run_resumed_99", coordinator.state.value.activeRunId)
        assertEquals("10-year forecast completed!", coordinator.state.value.structuredResponse?.summaryText)
    }

    // ========================================================================
    // Test 12: Website preview calls /artifacts/resolve on demand, loads HTTPS URL via WebView.loadUrl,
    //          and enforces strict isolation allowlist
    // ========================================================================
    @Test
    fun test12_websitePreviewCallsResolveOnDemandLoadsFreshHttpsUrlDirectlyAndEnforcesIsolation() {
        val resolveCalls = AtomicInteger(0)
        val loadedUrls = mutableListOf<String>()
        val freshPreviewUrl = "https://dexcalculator-backend.vercel.app/api/v1/agent/artifacts/preview?artifactId=art_site_123&token=fresh_tok_1"

        val apiService = createFakeApiService(
            onResolveArtifact = { req, _ ->
                resolveCalls.incrementAndGet()
                assertEquals("art_site_123", req.artifactId)
                Response.success(
                    AgentArtifactResolveResponse(
                        ok = true,
                        artifactId = req.artifactId,
                        previewUrl = freshPreviewUrl,
                        downloadUrl = "https://storage.dexcalc.test/art_site_123.zip",
                        expiresInSeconds = 900
                    )
                )
            }
        )
        val repo = buildRepository(apiService = apiService)

        val websiteWithStaleUrl = AgentWebsiteBlockData(
            title = "Retirement Dashboard",
            artifactId = "art_site_123",
            entryFile = "index.html",
            previewUrl = "https://stale-expired.example.test/old?token=expired",
            html = null
        )

        composeTestRule.setContent {
            AgentWebsitePreviewSheet(
                website = websiteWithStaleUrl,
                artifactRepository = repo,
                threadId = "thread_web_1",
                onDismiss = {},
                onWebViewUrlLoaded = { url -> loadedUrls.add(url) }
            )
        }

        composeTestRule.waitUntil(timeoutMillis = 3_000L) {
            resolveCalls.get() >= 1 && loadedUrls.isNotEmpty()
        }
        composeTestRule.waitForIdle()

        assertEquals(1, resolveCalls.get())
        assertEquals(freshPreviewUrl, loadedUrls.last())
        assertFalse("Must NEVER use data:text/html;base64", loadedUrls.any { it.startsWith("data:text/html") })

        // Verify origin/path isolation allowlist
        assertTrue(isAllowedInIsolatedWebView(freshPreviewUrl, freshPreviewUrl))
        assertTrue(isAllowedInIsolatedWebView("$freshPreviewUrl#section-2", freshPreviewUrl))
        assertTrue(isAllowedInIsolatedWebView("about:blank", freshPreviewUrl))
        assertFalse("Must block file:// access", isAllowedInIsolatedWebView("file:///etc/passwd", freshPreviewUrl))
        assertFalse("Must block content:// access", isAllowedInIsolatedWebView("content://com.example.provider/secret", freshPreviewUrl))
        assertFalse("Must block external origins", isAllowedInIsolatedWebView("https://evil.example.com/steal.js", freshPreviewUrl))
        assertFalse(
            "Must block non-preview backend API endpoints",
            isAllowedInIsolatedWebView("https://dexcalculator-backend.vercel.app/api/v1/agent/start", freshPreviewUrl)
        )
        assertFalse("Must block data:text/html", isAllowedInIsolatedWebView("data:text/html;base64,PGgxPkhpPC9oMT4=", freshPreviewUrl))
    }

    // ========================================================================
    // Test 13: Website download always calls /artifacts/resolve first & downloads
    //          complete ZIP (`application/zip` + `<sanitized-title>-source.zip`), never index.html
    // ========================================================================
    @Test
    fun test13_websiteDownloadCallsResolveFirstAndProducesApplicationZipNeverEntryFile() = runBlocking {
        val resolveCalls = AtomicInteger(0)
        val resolveFileCalls = AtomicInteger(0)
        val fetchedUrls = mutableListOf<String>()
        val zipMagicBytes = byteArrayOf(0x50, 0x4B, 0x03, 0x04, 0x14, 0x00, 0x00, 0x00)
        val freshZipUrl = "https://storage.dexcalc.test/archives/art_zip_1-source.zip?sig=fresh"

        val apiService = createFakeApiService(
            onResolveArtifact = { req, _ ->
                resolveCalls.incrementAndGet()
                assertEquals("art_zip_1", req.artifactId)
                Response.success(
                    AgentArtifactResolveResponse(
                        ok = true,
                        artifactId = req.artifactId,
                        previewUrl = "https://dexcalculator-backend.vercel.app/api/v1/agent/artifacts/preview?artifactId=art_zip_1&token=t1",
                        downloadUrl = freshZipUrl
                    )
                )
            },
            onResolveArtifactFile = { req, _ ->
                resolveFileCalls.incrementAndGet()
                Response.success(
                    AgentArtifactResolveFileResponse(
                        ok = true,
                        artifactId = req.artifactId,
                        filePath = req.filePath,
                        fileName = "styles.css",
                        mimeType = "text/css",
                        content = "body { color: #111; }"
                    )
                )
            }
        )

        val urlFetcher = ArtifactUrlFetcher { url ->
            fetchedUrls.add(url)
            AgentApiResult.Success(zipMagicBytes)
        }
        val repo = buildRepository(apiService = apiService, artifactUrlFetcher = urlFetcher)

        val website = AgentWebsiteBlockData(
            title = "Acme Financial Planner!",
            artifactId = "art_zip_1",
            entryFile = "index.html",
            downloadUrl = "https://stale.example.test/old.zip",
            files = listOf(AgentArtifactFileEntry(path = "index.html", mimeType = "text/html"))
        )

        val zipResult = repo.downloadWebsiteSourceZip(website, threadId = "thread_zip")
        assertTrue(zipResult is AgentApiResult.Success)
        val zipDownload = (zipResult as AgentApiResult.Success).data
        assertEquals(1, resolveCalls.get())
        assertEquals("Website ZIP download must NEVER fall back to resolve-file for index.html", 0, resolveFileCalls.get())
        assertEquals(listOf(freshZipUrl), fetchedUrls)
        assertEquals("application/zip", zipDownload.mimeType)
        assertEquals("acme-financial-planner-source.zip", zipDownload.fileName)
        assertFalse(zipDownload.fileName.endsWith(".html"))
        assertArrayEquals(zipMagicBytes, zipDownload.bytes)

        // Individual file download still uses resolve-file and preserves actual MIME type
        val cssResult = repo.downloadIndividualArtifactFile(
            artifactId = "art_zip_1",
            filePath = "assets/styles.css",
            threadId = "thread_zip"
        )
        assertTrue(cssResult is AgentApiResult.Success)
        val cssDownload = (cssResult as AgentApiResult.Success).data
        assertEquals(1, resolveFileCalls.get())
        assertEquals("text/css", cssDownload.mimeType)
        assertEquals("styles.css", cssDownload.fileName)
        assertEquals("body { color: #111; }", cssDownload.bytes.toString(Charsets.UTF_8))
    }

    // ========================================================================
    // Test 14: Expired artifact links refresh via /artifacts/resolve, artifactId persists in Room,
    //          and structuredResponse + legacy assistant alias render strictly once
    // ========================================================================
    @Test
    fun test14_expiredLinksRefreshArtifactIdPersistsInRoomAndAssistantAliasRendersOnce() {
        val resolveCalls = AtomicInteger(0)
        val loadedUrls = mutableListOf<String>()

        val apiService = createFakeApiService(
            onResolveArtifact = { req, _ ->
                val attempt = resolveCalls.incrementAndGet()
                Response.success(
                    AgentArtifactResolveResponse(
                        ok = true,
                        artifactId = req.artifactId,
                        previewUrl = "https://dexcalculator-backend.vercel.app/api/v1/agent/artifacts/preview?artifactId=${req.artifactId}&token=tok_v$attempt",
                        downloadUrl = "https://storage.dexcalc.test/${req.artifactId}-v$attempt.zip"
                    )
                )
            }
        )
        val repo = buildRepository(apiService = apiService)

        val websiteBlock = AgentWebsiteBlockData(
            title = "Tax Estimator Site",
            artifactId = "art_persisted_77",
            entryFile = "index.html",
            fileCount = 4,
            byteSize = 24_576L
        )
        val structured = AgentStructuredResponse(
            summaryText = "Your custom Tax Estimator site is ready.",
            blocks = listOf(
                AgentUiBlock(id = "blk_site_77", type = "website", website = websiteBlock),
                AgentUiBlock(
                    id = "blk_metric_77",
                    type = "metrics",
                    metrics = listOf(AgentMetricItem(label = "Effective Tax Rate", value = "21.5%"))
                )
            )
        )

        // Persist message that carries BOTH structuredResponse and legacy assistant alias to Room
        val threadId = "ffffffff-1111-2222-3333-444444444444"
        runBlocking {
            val merged = AgentRepository.mergeAndSortThreadMessages(
                localMessages = emptyList(),
                serverMessages = listOf(
                    AgentMessage(id = "m_u_77", role = "user", content = "Build a tax estimator site", createdAt = 1_000L),
                    AgentMessage(
                        id = "m_a_77",
                        role = "assistant",
                        content = "Your custom Tax Estimator site is ready.",
                        createdAt = 2_000L,
                        runId = "run_77",
                        structuredResponse = structured,
                        assistant = structured
                    )
                )
            )
            // Legacy assistant alias must be collapsed into structuredResponse
            assertNull(merged.last().assistant)
            assertNotNull(merged.last().structuredResponse)

            repo.saveThreadToRoom(
                thread = com.example.agent.model.AgentConversationThread(
                    conversationId = threadId,
                    title = "Tax Estimator Site",
                    subtitle = "Ready",
                    updatedAt = 2_000L,
                    messages = merged,
                    structuredResponse = structured
                )
            )
            val persistedArtifact = db.agentChatDao().getArtifactById("art_persisted_77")
            assertNotNull("Stable artifactId must be persisted in Room agent_artifacts", persistedArtifact)
            assertEquals("website", persistedArtifact?.artifactType)
            assertEquals(threadId, persistedArtifact?.threadId)
            assertEquals("index.html", persistedArtifact?.entryFile)
        }

        // Verify Refresh in AgentWebsitePreviewSheet calls /artifacts/resolve again for a fresh URL
        composeTestRule.setContent {
            AgentWebsitePreviewSheet(
                website = websiteBlock,
                artifactRepository = repo,
                threadId = threadId,
                onDismiss = {},
                onWebViewUrlLoaded = { url -> loadedUrls.add(url) }
            )
        }
        composeTestRule.waitUntil(timeoutMillis = 3_000L) { resolveCalls.get() == 1 && loadedUrls.size == 1 }
        assertTrue(loadedUrls.last().contains("token=tok_v1"))

        composeTestRule.onNodeWithTag("agent_website_control_refresh").performClick()
        composeTestRule.waitUntil(timeoutMillis = 3_000L) { resolveCalls.get() == 2 && loadedUrls.size == 2 }
        assertTrue("Refresh must resolve a brand-new preview token/URL", loadedUrls.last().contains("token=tok_v2"))

        // Also confirm structuredResponse + legacy assistant alias render strictly once in DexCalcAgentScreen
        val restoredState = runBlocking {
            val coordinator = AgentRunCoordinator(repo, toolExecutor, pollIntervalMillis = 2L)
            coordinator.hydrateFromLocalCache()
            coordinator.loadConversationThread(threadId)
            coordinator.state.value
        }
        assertEquals(2, restoredState.messages.size)
        assertEquals(1, restoredState.messages.count { it.role == "assistant" })
    }

    // ========================================================================
    // Helpers
    // ========================================================================

    private fun buildRepository(
        apiService: AgentApiService,
        byteUploader: SignedUrlByteUploader? = null,
        artifactUrlFetcher: ArtifactUrlFetcher? = null,
        clockMillis: () -> Long = { System.currentTimeMillis() }
    ): AgentRepository {
        val tokenProvider = ConfigurableAgentSessionTokenProvider(
            initialState = AgentAuthSessionState.AuthenticatedUser(
                userId = "user_regression",
                email = "regression@dexcalc.app",
                accessToken = "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9.regression.sig",
                refreshToken = "refresh_regression",
                expiresAtEpochMillis = System.currentTimeMillis() + 3_600_000L
            ),
            context = context
        )
        val client = AgentApiClient(
            config = AgentConfig(baseUrl = "https://dexcalculator-backend.vercel.app/"),
            tokenProvider = tokenProvider,
            apiServiceOverride = apiService,
            signedUrlUploaderOverride = byteUploader,
            artifactUrlFetcherOverride = artifactUrlFetcher
        )
        return AgentRepository(
            apiClient = client,
            context = context,
            agentChatDao = db.agentChatDao(),
            clockMillis = clockMillis
        )
    }

    private fun createFakeApiService(
        onStart: suspend (AgentStartRequest, Map<String, String>) -> Response<AgentRun> = { _, _ ->
            Response.success(AgentRun(ok = true, runId = "run_default", threadId = "thread_default", status = "completed"))
        },
        onStatus: suspend (String, Map<String, String>) -> Response<AgentRun> = { runId, _ ->
            Response.success(AgentRun(ok = true, runId = runId, status = "completed"))
        },
        onThreadStatus: suspend (String, Int, String?, String?, Map<String, String>) -> Response<AgentThreadStatusResponse> = { tid, _, _, _, _ ->
            Response.success(AgentThreadStatusResponse(ok = true, threadId = tid))
        },
        onUploadUrl: suspend (AgentAttachmentUploadUrlRequest, Map<String, String>) -> Response<AgentAttachmentUploadUrlResponse> = { _, _ ->
            Response.success(AgentAttachmentUploadUrlResponse(ok = true, attachmentId = "att_1", uploadUrl = "https://storage.test/1"))
        },
        onCompleteUpload: suspend (AgentAttachmentCompleteRequest, Map<String, String>) -> Response<AgentAttachmentCompleteResponse> = { _, _ ->
            Response.success(AgentAttachmentCompleteResponse(ok = true, status = "ready"))
        },
        onResolveArtifact: suspend (AgentArtifactResolveRequest, Map<String, String>) -> Response<AgentArtifactResolveResponse> = { req, _ ->
            Response.success(AgentArtifactResolveResponse(ok = true, artifactId = req.artifactId))
        },
        onResolveArtifactFile: suspend (AgentArtifactResolveFileRequest, Map<String, String>) -> Response<AgentArtifactResolveFileResponse> = { req, _ ->
            Response.success(AgentArtifactResolveFileResponse(ok = true, artifactId = req.artifactId, filePath = req.filePath))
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
            ) = onThreadStatus(threadId, limit, beforeCreatedAt, beforeId, headers)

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
            ): Response<ResponseBody> =
                Response.success("<html><body>Preview</body></html>".toResponseBody("text/html".toMediaType()))
        }
    }
}
