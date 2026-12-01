package com.example.agent

import android.content.ClipboardManager
import android.content.Context
import android.graphics.Bitmap
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.agent.auth.AgentAuthSessionState
import com.example.agent.auth.ConfigurableAgentSessionTokenProvider
import com.example.agent.config.AgentConfig
import com.example.agent.coordinator.AgentCoordinatorState
import com.example.agent.coordinator.AgentLibraryUiState
import com.example.agent.coordinator.AgentRunCoordinator
import com.example.agent.executor.AgentToolExecutor
import com.example.agent.model.*
import com.example.agent.network.AgentApiClient
import com.example.agent.network.AgentApiResult
import com.example.agent.network.AgentApiService
import com.example.agent.network.ArtifactUrlFetcher
import com.example.agent.network.SignedUrlByteUploader
import com.example.agent.repository.AgentRepository
import com.example.agent.ui.AgentAttachmentMediaHelper
import com.example.agent.ui.AgentReadAloudDriver
import com.example.agent.ui.DexCalcAgentScreen
import com.example.agent.ui.extractPlainReplyText
import com.example.data.db.DexCalcDatabase
import com.example.data.preferences.UserSettings
import com.example.data.repository.CalendarRepository
import com.example.data.repository.PlanRepository
import com.example.reminder.AndroidReminderScheduler
import com.example.ui.theme.DexCalcTheme
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.junit.After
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
import java.io.FileOutputStream

/**
 * Comprehensive Part B regression suite covering:
 * 1. Plus button -> Add to chat bottom sheet (Camera / Photos / Files / From library) without
 *    altering composer dimensions/layout.
 * 2. Full-screen Library (All / Photos / Files filter, search, multi-select, Add N visibility,
 *    cursor pagination, empty/loading/error states, account-switch isolation).
 * 3. Multiplexed upload flow (`POST status?resource=uploads` -> direct PUT + thumbnail PUT ->
 *    `POST status?resource=upload-complete`), SHA-256 deduplication (`deduplicated: true` skips PUT),
 *    upload failure + retry, and `/start` sending `attachments: [{ "uploadId": "..." }]`.
 * 4. Compact composer previews + conversation history layouts (single right-aligned image,
 *    2..4 images in 2-col grid, 5..8 images in 3-col grid, document cards + FileProvider viewer,
 *    mixed photos + documents, expired signed-URL refresh retry).
 * 5. Reply typography & whole-block typewriter reveal (including reduced-motion instant reveal
 *    and no re-typing on historical replies).
 * 6. Six real actions beneath completed replies (Copy text-only, Share, Read aloud TTS toggle,
 *    Good/Bad mutual exclusion + `"rating": null` clear + Room persistence, Retry regenerate by
 *    stable `messageId`).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w412dp-h915dp-xxhdpi")
class AgentPartBUploadLibraryAndActionsTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private lateinit var context: Context
    private lateinit var db: DexCalcDatabase
    private lateinit var tokenProvider: ConfigurableAgentSessionTokenProvider

    private val authenticatedUser = AgentAuthSessionState.AuthenticatedUser(
        userId = "partb_user_1",
        email = "partb@dexcalc.app",
        accessToken = "jwt_partb_valid_token",
        refreshToken = "refresh_partb",
        expiresAtEpochMillis = Long.MAX_VALUE
    )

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
        tokenProvider = ConfigurableAgentSessionTokenProvider(
            initialState = authenticatedUser,
            context = context
        )
    }

    @After
    fun tearDown() {
        db.close()
    }

    private fun createCoordinator(
        service: FakePartBApiService,
        signedUploader: SignedUrlByteUploader = SignedUrlByteUploader { _, _, _, _ ->
            AgentApiResult.Success(Unit)
        },
        artifactFetcher: ArtifactUrlFetcher = ArtifactUrlFetcher { _ ->
            AgentApiResult.Success("%PDF-1.4\nhello".toByteArray())
        }
    ): Pair<AgentRunCoordinator, AgentRepository> {
        val apiClient = AgentApiClient(
            config = AgentConfig(baseUrl = "https://example.invalid/"),
            tokenProvider = tokenProvider,
            apiServiceOverride = service,
            signedUrlUploaderOverride = signedUploader,
            artifactUrlFetcherOverride = artifactFetcher
        )
        val repository = AgentRepository(
            apiClient = apiClient,
            appContext = context,
            agentChatDao = db.agentChatDao()
        )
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
        val toolExecutor = AgentToolExecutor(
            context = context,
            historyDao = db.historyDao(),
            savedCalculationDao = db.savedCalculationDao(),
            scheduleDao = db.scheduleDao(),
            planRepository = planRepository,
            calendarRepository = calendarRepository,
            userSettings = UserSettings(context)
        )
        val coordinator = AgentRunCoordinator(repository = repository, toolExecutor = toolExecutor, pollIntervalMillis = 2L)
        return coordinator to repository
    }

    private fun createTempJpegFile(name: String = "sample.jpg"): File {
        val dir = File(context.cacheDir, "partb_test_files").apply { mkdirs() }
        val file = File(dir, name)
        val bmp = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888)
        ByteArrayOutputStream().use { baos ->
            bmp.compress(Bitmap.CompressFormat.JPEG, 90, baos)
            FileOutputStream(file).use { out -> out.write(baos.toByteArray()) }
        }
        bmp.recycle()
        return file
    }

    // ------------------------------------------------------------------------
    // 1. Multiplexed Upload Flow, Progress, Deduplication, Failure + Retry
    // ------------------------------------------------------------------------

    @Test
    fun multiplexedUpload_reservesUploadsBytesAndThumb_completesAndSendsUploadIdInStart() = runBlocking {
        val uploadedUrls = mutableListOf<String>()
        val service = FakePartBApiService()
        val (coordinator, repository) = createCoordinator(
            service = service,
            signedUploader = SignedUrlByteUploader { url, _, _, _ ->
                uploadedUrls += url
                AgentApiResult.Success(Unit)
            }
        )

        val imageFile = createTempJpegFile("receipt_1.jpg")
        val draft = AgentAttachment(
            id = "att_local_1",
            name = imageFile.name,
            mimeType = "image/jpeg",
            sizeBytes = imageFile.length(),
            uriString = imageFile.toURI().toString(),
            kind = "photo",
            localTempFilePath = imageFile.absolutePath
        )

        val progressUpdates = mutableListOf<Float>()
        val outcome = repository.uploadAndFinalizeAttachment(
            attachment = draft,
            threadId = null,
            onProgress = { updated -> progressUpdates += updated.uploadProgress }
        )

        assertTrue("Upload should succeed", outcome.isSuccess)
        val completed = outcome.attachment
        assertEquals("up_new_101", completed.effectiveUploadId)
        assertEquals("https://cdn.example/thumb_101.jpg", completed.thumbUrl)
        assertEquals(AgentAttachmentUploadStatus.READY, completed.parsedUploadStatus)
        assertEquals(1, service.reserveRequests.size)
        assertEquals(1, service.completeRequests.size)
        assertEquals("up_new_101", service.completeRequests.first().uploadId)
        assertTrue("Main signed PUT should execute", uploadedUrls.any { it.contains("put-main-101") })
        assertTrue("Thumbnail signed PUT should execute", uploadedUrls.any { it.contains("put-thumb-101") })
        assertTrue("Progress should advance to 1f", progressUpdates.lastOrNull() == 1f)

        // Now send prompt with the uploaded attachment -> /start must include attachments:[{uploadId}]
        coordinator.addDraftAttachment(completed)
        coordinator.startRun(
            prompt = "Analyze this receipt",
            attachments = listOf(completed)
        )
        val sentReq = service.lastStartRequest
        assertNotNull(sentReq)
        assertEquals(listOf("up_new_101"), sentReq!!.attachments?.map { it.uploadId })
        assertTrue(
            "Library uploadIds must be sent in attachments:[{uploadId}], not duplicated in legacy attachmentIds",
            sentReq.attachmentIds.isEmpty()
        )
    }

    @Test
    fun multiplexedUpload_deduplicatedTrue_reusesExistingUploadWithoutPuttingBytes() = runBlocking {
        var putCallCount = 0
        val service = FakePartBApiService(nextReserveDeduplicated = true)
        val (_, repository) = createCoordinator(
            service = service,
            signedUploader = SignedUrlByteUploader { _, _, _, _ ->
                putCallCount += 1
                AgentApiResult.Success(Unit)
            }
        )

        val imageFile = createTempJpegFile("dup_receipt.jpg")
        val draft = AgentAttachment(
            id = "att_dup_1",
            name = imageFile.name,
            mimeType = "image/jpeg",
            sizeBytes = imageFile.length(),
            uriString = imageFile.toURI().toString(),
            kind = "photo",
            localTempFilePath = imageFile.absolutePath
        )

        val outcome = repository.uploadAndFinalizeAttachment(attachment = draft, threadId = null)
        assertTrue(outcome.isSuccess)
        assertEquals("up_dedup_999", outcome.attachment.effectiveUploadId)
        assertEquals("Deduplicated upload must skip PUT bytes", 0, putCallCount)
        assertEquals("Deduplicated upload must skip upload-complete", 0, service.completeRequests.size)
    }

    @Test
    fun multiplexedUpload_putFailureThenRetrySucceeds() = runBlocking {
        var attempt = 0
        val service = FakePartBApiService()
        val (coordinator, _) = createCoordinator(
            service = service,
            signedUploader = SignedUrlByteUploader { url, _, _, _ ->
                if (url.contains("put-main")) {
                    attempt += 1
                    if (attempt == 1) {
                        return@SignedUrlByteUploader AgentApiResult.NetworkError(
                            exception = java.io.IOException("Simulated network drop"),
                            isTimeout = false,
                            message = "Simulated network drop"
                        )
                    }
                }
                AgentApiResult.Success(Unit)
            }
        )

        val imageFile = createTempJpegFile("retry_receipt.jpg")
        val draft = AgentAttachment(
            id = "att_retry_1",
            name = imageFile.name,
            mimeType = "image/jpeg",
            sizeBytes = imageFile.length(),
            uriString = imageFile.toURI().toString(),
            kind = "photo",
            localTempFilePath = imageFile.absolutePath
        )

        coordinator.addDraftAttachment(draft)
        coordinator.uploadDraftAttachment(draft)
        val failedDraft = coordinator.state.value.draftAttachments.first()
        assertEquals(
            AgentAttachmentUploadStatus.FAILED,
            failedDraft.parsedUploadStatus
        )

        // Retry should succeed on second attempt
        coordinator.retryDraftAttachmentUpload(failedDraft)
        val afterRetry = coordinator.state.value.draftAttachments.first()
        assertEquals(AgentAttachmentUploadStatus.READY, afterRetry.parsedUploadStatus)
        assertEquals("up_new_101", afterRetry.effectiveUploadId)
    }

    // ------------------------------------------------------------------------
    // 2. Library List, Filter, Search, Pagination, Multi-Select, Account Switch
    // ------------------------------------------------------------------------

    @Test
    fun libraryFlow_filterSearchPaginationMultiSelectAndSendWithoutReupload() = runBlocking {
        var putCallCount = 0
        val service = FakePartBApiService()
        val (coordinator, _) = createCoordinator(
            service = service,
            signedUploader = SignedUrlByteUploader { _, _, _, _ ->
                putCallCount += 1
                AgentApiResult.Success(Unit)
            }
        )

        // Load page 1
        coordinator.loadLibrary(kind = "all", query = "", reset = true)
        assertEquals(2, coordinator.state.value.libraryState.items.size)
        assertTrue(coordinator.state.value.libraryState.hasMore)
        assertEquals("cursor_page_2", coordinator.state.value.libraryState.nextCursor)

        // Load page 2 via cursor pagination
        coordinator.loadMoreLibrary()
        assertEquals(3, coordinator.state.value.libraryState.items.size)
        assertFalse(coordinator.state.value.libraryState.hasMore)

        // Multi-select 2 items & add to composer draft
        coordinator.toggleLibrarySelection("lib_photo_1")
        coordinator.toggleLibrarySelection("lib_doc_2")
        assertEquals(setOf("lib_photo_1", "lib_doc_2"), coordinator.state.value.libraryState.selectedUploadIds)

        val added = coordinator.addSelectedLibraryItemsToDraft()
        assertEquals(2, added.size)
        assertTrue(coordinator.state.value.libraryState.selectedUploadIds.isEmpty())
        assertEquals(2, coordinator.state.value.draftAttachments.size)

        // Send message referencing library items -> zero byte re-uploads!
        coordinator.startRun(
            prompt = "Compare these two files",
            attachments = coordinator.state.value.draftAttachments
        )
        assertEquals(0, putCallCount)
        assertEquals(
            listOf("lib_photo_1", "lib_doc_2"),
            service.lastStartRequest?.attachments?.map { it.uploadId }
        )

        // Account switch clears library state & selections
        coordinator.toggleLibrarySelection("lib_photo_1")
        coordinator.onAccountSessionChanged("partb_user_2", isAuthenticatedAccount = true)
        assertTrue(coordinator.state.value.libraryState.items.isEmpty())
        assertTrue(coordinator.state.value.libraryState.selectedUploadIds.isEmpty())
    }

    @Test
    fun expiredSignedUrl_documentDownloadRetriesOnceWithFreshResolvedUrl() = runBlocking {
        val fetchedUrls = mutableListOf<String>()
        val service = FakePartBApiService()
        val (_, repository) = createCoordinator(
            service = service,
            artifactFetcher = ArtifactUrlFetcher { url ->
                fetchedUrls += url
                if (url.contains("expired")) {
                    AgentApiResult.HttpError(
                        httpCode = 403,
                        errorBody = "URL expired",
                        errorCode = "EXPIRED",
                        message = "URL expired"
                    )
                } else {
                    AgentApiResult.Success("%PDF-1.4\nFreshContent".toByteArray())
                }
            }
        )

        val attachment = AgentAttachment(
            id = "hist_doc_1",
            name = "Q3-Report.pdf",
            mimeType = "application/pdf",
            sizeBytes = 2048L,
            uploadId = "lib_doc_2",
            downloadUrl = "https://cdn.example/expired-doc-url.pdf"
        )

        val result = repository.downloadAttachmentForPreview(attachment)
        assertTrue("Should recover via 1x fresh signed URL retry", result is AgentApiResult.Success)
        assertEquals(2, fetchedUrls.size)
        assertTrue(fetchedUrls[0].contains("expired"))
        assertTrue(fetchedUrls[1].contains("fresh-doc-2"))
        assertEquals(2, service.resolveUploadIds.size)
        assertEquals("lib_doc_2", service.resolveUploadIds.first())

        // Verify FileProvider temp file & viewer intent creation
        val bytes = (result as AgentApiResult.Success).data.bytes
        val intentRes = AgentAttachmentMediaHelper.writeTempPreviewFileAndBuildViewerIntent(
            context = context,
            bytes = bytes,
            fileName = attachment.name,
            mimeType = attachment.mimeType
        )
        assertTrue(intentRes.isSuccess)
        val intent = intentRes.getOrThrow()
        assertEquals(android.content.Intent.ACTION_VIEW, intent.action)
        assertEquals("application/pdf", intent.type)
        assertTrue((intent.flags and android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION) != 0)
    }

    // ------------------------------------------------------------------------
    // 3. Feedback (Good / Bad / Clear null + Room Persistence) & Regenerate
    // ------------------------------------------------------------------------

    @Test
    fun feedback_goodBadMutuallyExclusive_clearSendsExplicitNull_persistsInRoom() = runBlocking {
        val service = FakePartBApiService()
        val (coordinator, _) = createCoordinator(service = service)

        // Run a turn that produces an assistant message with stable backend messageId
        coordinator.startRun(prompt = "What is 2 + 2?")
        val assistantMsg = coordinator.state.value.messages.last { it.role == "assistant" }
        assertEquals("srv_msg_assistant_42", assistantMsg.effectiveServerMessageId)

        // Good response -> "up"
        val resUp = coordinator.submitMessageFeedback(assistantMsg, "up")
        assertTrue(resUp.isSuccess)
        assertEquals("up", coordinator.state.value.messages.last { it.role == "assistant" }.effectiveFeedbackRating)
        assertTrue(service.rawFeedbackPayloads.last().contains("\"action\":\"feedback\""))
        assertTrue(service.rawFeedbackPayloads.last().contains("\"messageId\":\"srv_msg_assistant_42\""))
        assertTrue(service.rawFeedbackPayloads.last().contains("\"rating\":\"up\""))

        // Bad response -> switches cleanly to "down" (mutually exclusive)
        val updatedAfterUp = coordinator.state.value.messages.last { it.role == "assistant" }
        val resDown = coordinator.submitMessageFeedback(updatedAfterUp, "down")
        assertTrue(resDown.isSuccess)
        assertEquals("down", coordinator.state.value.messages.last { it.role == "assistant" }.effectiveFeedbackRating)
        assertTrue(service.rawFeedbackPayloads.last().contains("\"rating\":\"down\""))

        // Verify persisted in Room
        val convId = coordinator.state.value.conversationId!!
        val storedInRoom = db.agentChatDao().getMessagesForThread(convId)
        assertEquals("down", storedInRoom.last { it.role == "assistant" }.feedbackRating)

        // Tap Bad again -> clears with explicit JSON `"rating":null`
        val updatedAfterDown = coordinator.state.value.messages.last { it.role == "assistant" }
        val resClear = coordinator.submitMessageFeedback(updatedAfterDown, null)
        assertTrue(resClear.isSuccess)
        assertNull(coordinator.state.value.messages.last { it.role == "assistant" }.effectiveFeedbackRating)
        assertTrue(
            "Clearing feedback MUST serialize explicit JSON null for rating: ${service.rawFeedbackPayloads.last()}",
            service.rawFeedbackPayloads.last().contains("\"rating\":null")
        )
    }

    @Test
    fun regenerate_usesStableServerMessageIdAndReplacesVisibleAnswer() = runBlocking {
        val service = FakePartBApiService()
        val (coordinator, _) = createCoordinator(service = service)

        coordinator.startRun(prompt = "Explain compound interest")
        val initialAssistant = coordinator.state.value.messages.last { it.role == "assistant" }
        assertEquals("srv_msg_assistant_42", initialAssistant.effectiveServerMessageId)
        assertTrue(initialAssistant.content.contains("Initial answer"))

        // Trigger regenerate
        coordinator.regenerateAssistantMessage(initialAssistant)
        val regenReq = service.lastRegenerateRequest
        assertNotNull(regenReq)
        assertEquals("regenerate", regenReq!!.action)
        assertEquals("srv_msg_assistant_42", regenReq.messageId)

        val replacedAssistant = coordinator.state.value.messages.last { it.role == "assistant" }
        assertTrue(
            "Visible answer should be replaced with regenerated answer",
            replacedAssistant.content.contains("Regenerated answer")
        )
    }

    @Test
    fun extractPlainReplyText_omitsBlockLabelsAndDoesNotDuplicateSummary() {
        val msg = AgentMessage(
            id = "m1",
            role = "assistant",
            content = "Fallback",
            structuredResponse = AgentStructuredResponse(
                summaryText = "Your monthly savings reach $18,400.",
                blocks = listOf(
                    AgentUiBlock(id = "b1", type = "paragraph", text = "Your monthly savings reach $18,400."),
                    AgentUiBlock(id = "b2", type = "paragraph", text = "Compounding adds $2,100 in interest.")
                )
            )
        )
        val plain = extractPlainReplyText(msg)
        assertEquals(
            "Your monthly savings reach $18,400.\n\nCompounding adds $2,100 in interest.",
            plain
        )
        assertFalse(plain.contains("paragraph"))
    }

    // ------------------------------------------------------------------------
    // 4. Compose UI Tests: Plus Sheet, Library Screen, Thread Grids, Typewriter, 6 Actions
    // ------------------------------------------------------------------------

    @Test
    fun composeUi_plusSheetAndLibraryOpenClose_composerSizeUnchanged() {
        var currentState by mutableStateOf(
            AgentCoordinatorState(
                libraryState = AgentLibraryUiState(
                    items = listOf(
                        AgentLibraryUploadItem(
                            uploadId = "lib_1",
                            kind = "photo",
                            fileName = "Desk.jpg",
                            mimeType = "image/jpeg",
                            byteSize = 42_000L
                        ),
                        AgentLibraryUploadItem(
                            uploadId = "lib_2",
                            kind = "file",
                            fileName = "Invoice.pdf",
                            mimeType = "application/pdf",
                            byteSize = 95_000L
                        )
                    )
                )
            )
        )
        var addedDraftCount = 0

        composeTestRule.setContent {
            DexCalcTheme(darkTheme = true) {
                DexCalcAgentScreen(
                    state = currentState,
                    sessionState = authenticatedUser,
                    backendHealth = null,
                    currentRoute = "home",
                    onBackClick = {},
                    onSendPrompt = { _, _ -> },
                    onRetry = {},
                    onCancelRun = {},
                    onStartNewConversation = {},
                    onApproveRequest = { _, _ -> },
                    onExecuteToolRequest = {},
                    onNavigateTo = {},
                    onToggleLibrarySelection = { id ->
                        val nextSel = if (id in currentState.libraryState.selectedUploadIds) {
                            currentState.libraryState.selectedUploadIds - id
                        } else {
                            currentState.libraryState.selectedUploadIds + id
                        }
                        currentState = currentState.copy(
                            libraryState = currentState.libraryState.copy(selectedUploadIds = nextSel)
                        )
                    },
                    onAddSelectedLibraryItemsToDraft = {
                        val chosen = currentState.libraryState.items
                            .filter { it.effectiveUploadId in currentState.libraryState.selectedUploadIds }
                            .map { it.toReadyDraftAttachment() }
                        addedDraftCount += chosen.size
                        currentState = currentState.copy(
                            draftAttachments = currentState.draftAttachments + chosen,
                            libraryState = currentState.libraryState.copy(selectedUploadIds = emptySet())
                        )
                        chosen
                    }
                )
            }
        }

        // Measure composer container before opening sheet
        val boundsBefore = composeTestRule.onNodeWithTag("agent_floating_composer").getUnclippedBoundsInRoot()

        // Tap (+) button -> Add to chat sheet opens with Camera, Photos, Files, From library
        composeTestRule.onNodeWithTag("agent_attach_button").performClick()
        composeTestRule.onNodeWithText("Add to chat").assertIsDisplayed()
        composeTestRule.onNodeWithTag("agent_attach_camera").assertIsDisplayed()
        composeTestRule.onNodeWithTag("agent_attach_photos").assertIsDisplayed()
        composeTestRule.onNodeWithTag("agent_attach_files").assertIsDisplayed()
        composeTestRule.onNodeWithTag("agent_attach_from_library").assertIsDisplayed()

        // Open Library from sheet
        composeTestRule.onNodeWithTag("agent_attach_from_library").performClick()
        composeTestRule.onNodeWithTag("agent_library_screen").assertIsDisplayed()
        composeTestRule.onNodeWithTag("agent_library_filter_all").assertIsDisplayed()
        composeTestRule.onNodeWithTag("agent_library_filter_photo").assertIsDisplayed()
        composeTestRule.onNodeWithTag("agent_library_filter_file").assertIsDisplayed()
        // Add button MUST be hidden when 0 items selected
        composeTestRule.onAllNodesWithTag("agent_library_add_button").assertCountEquals(0)

        // Select 2 items -> "Add 2" appears -> confirm adds to composer strip & closes Library
        composeTestRule.onNodeWithTag("agent_library_item_lib_1").performClick()
        composeTestRule.onNodeWithTag("agent_library_item_lib_2").performClick()
        composeTestRule.onNodeWithTag("agent_library_add_button").assertIsDisplayed()
        composeTestRule.onNodeWithText("Add 2").assertIsDisplayed()
        composeTestRule.onNodeWithTag("agent_library_add_button").performClick()

        assertEquals(2, addedDraftCount)
        composeTestRule.onAllNodesWithTag("agent_library_screen").assertCountEquals(0)
        composeTestRule.onNodeWithTag("agent_composer_attachment_strip").assertIsDisplayed()

        // Remove attachments and verify composer height/width remained intact
        currentState = currentState.copy(draftAttachments = emptyList())
        composeTestRule.waitForIdle()
        val boundsAfter = composeTestRule.onNodeWithTag("agent_floating_composer").getUnclippedBoundsInRoot()
        assertEquals(boundsBefore.width.value, boundsAfter.width.value, 1f)
        assertEquals(boundsBefore.height.value, boundsAfter.height.value, 1f)
    }

    @Test
    fun composeUi_threadAttachmentLayouts_single2Col3ColAndMixedDocs() {
        val singleImg = AgentAttachment(id = "img_1", name = "solo.jpg", mimeType = "image/jpeg", kind = "photo")
        val fourImgs = (1..4).map { AgentAttachment(id = "g2_$it", name = "p$it.jpg", mimeType = "image/jpeg", kind = "photo") }
        val sixImgs = (1..6).map { AgentAttachment(id = "g3_$it", name = "q$it.jpg", mimeType = "image/jpeg", kind = "photo") }
        val docAtt = AgentAttachment(id = "doc_1", name = "Budget.pdf", mimeType = "application/pdf", sizeBytes = 24_576L, kind = "file")

        val state = AgentCoordinatorState(
            messages = listOf(
                AgentMessage(id = "u_single", role = "user", content = "Single image", attachments = listOf(singleImg)),
                AgentMessage(id = "u_2col", role = "user", content = "Four images", attachments = fourImgs),
                AgentMessage(id = "u_3col_mixed", role = "user", content = "Six images plus PDF", attachments = sixImgs + docAtt)
            )
        )

        composeTestRule.setContent {
            DexCalcTheme(darkTheme = true) {
                DexCalcAgentScreen(
                    state = state,
                    sessionState = authenticatedUser,
                    backendHealth = null,
                    currentRoute = "home",
                    onBackClick = {},
                    onSendPrompt = { _, _ -> },
                    onRetry = {},
                    onCancelRun = {},
                    onStartNewConversation = {},
                    onApproveRequest = { _, _ -> },
                    onExecuteToolRequest = {},
                    onNavigateTo = {}
                )
            }
        }

        // Single image right-aligned bubble (capped <= 220dp)
        val singleBounds = composeTestRule.onNodeWithTag("agent_thread_single_image_img_1").getUnclippedBoundsInRoot()
        assertTrue("Single image width must be <= 220dp", singleBounds.width.value <= 222f)

        // 2..4 images -> 2-column grid with individual tiles
        composeTestRule.onNodeWithTag("agent_thread_image_grid_2col").assertIsDisplayed()
        composeTestRule.onNodeWithTag("agent_thread_image_tile_g2_1").assertIsDisplayed()
        composeTestRule.onNodeWithTag("agent_thread_image_tile_g2_4").assertIsDisplayed()

        // 5..8 images -> 3-column grid + separate readable document card
        composeTestRule.onNodeWithTag("agent_thread_image_grid_3col").assertIsDisplayed()
        composeTestRule.onNodeWithTag("agent_thread_image_tile_g3_6").assertIsDisplayed()
        composeTestRule.onNodeWithTag("agent_thread_doc_card_doc_1").assertIsDisplayed()

        // Tapping a thread image opens the full-screen zoomable viewer
        composeTestRule.onNodeWithTag("agent_thread_single_image_img_1").performClick()
        composeTestRule.onNodeWithTag("agent_image_viewer_dialog").assertIsDisplayed()
        composeTestRule.onNodeWithTag("agent_image_viewer_close").performClick()
        composeTestRule.onAllNodesWithTag("agent_image_viewer_dialog").assertCountEquals(0)
    }

    @Test
    fun composeUi_sixAssistantActions_copyTtsFeedbackRetryAndHiddenWhileRunning() {
        val fakeTts = FakeReadAloudDriver()
        val feedbackCalls = mutableListOf<Pair<String, String?>>()
        val regenerateCalls = mutableListOf<String>()

        val assistantMsg = AgentMessage(
            id = "asst_1",
            serverMessageId = "srv_asst_1",
            role = "assistant",
            content = "Your savings target is on track.",
            structuredResponse = AgentStructuredResponse(
                summaryText = "Your savings target is on track.",
                blocks = listOf(
                    AgentUiBlock(id = "p1", type = "paragraph", text = "Your savings target is on track.")
                )
            )
        )

        var screenState by mutableStateOf(
            AgentCoordinatorState(
                status = AgentRunStatus.COMPLETED,
                messages = listOf(assistantMsg),
                newlyCompletedAssistantMessageIds = setOf("asst_1")
            )
        )

        composeTestRule.setContent {
            DexCalcTheme(darkTheme = true) {
                DexCalcAgentScreen(
                    state = screenState,
                    sessionState = authenticatedUser,
                    backendHealth = null,
                    currentRoute = "home",
                    onBackClick = {},
                    onSendPrompt = { _, _ -> },
                    onRetry = {},
                    onCancelRun = {},
                    onStartNewConversation = {},
                    onApproveRequest = { _, _ -> },
                    onExecuteToolRequest = {},
                    onNavigateTo = {},
                    ttsDriverOverride = fakeTts,
                    animationsDisabledOverride = true, // Reduced-motion instant reveal
                    onSubmitMessageFeedback = { msg, rating, onDone ->
                        feedbackCalls += (msg.effectiveServerMessageId ?: msg.id) to rating
                        screenState = screenState.copy(
                            messages = screenState.messages.map {
                                if (it.id == msg.id) it.copy(feedbackRating = rating) else it
                            }
                        )
                        onDone(Result.success(rating))
                    },
                    onRegenerateMessage = { msg ->
                        regenerateCalls += (msg.effectiveServerMessageId ?: msg.id)
                    }
                )
            }
        }

        // Reduced-motion reveals full paragraph immediately
        composeTestRule.onNodeWithTag("agent_paragraph_part_p1_0")
            .assertTextContains("Your savings target is on track.")

        // All 6 action buttons are visible beneath completed reply
        composeTestRule.onNodeWithTag("agent_action_copy_asst_1").assertIsDisplayed()
        composeTestRule.onNodeWithTag("agent_action_share_asst_1").assertIsDisplayed()
        composeTestRule.onNodeWithTag("agent_action_read_aloud_asst_1").assertIsDisplayed()
        composeTestRule.onNodeWithTag("agent_action_good_asst_1").assertIsDisplayed()
        composeTestRule.onNodeWithTag("agent_action_bad_asst_1").assertIsDisplayed()
        composeTestRule.onNodeWithTag("agent_action_retry_asst_1").assertIsDisplayed()

        // 1. Copy writes clean reply text to clipboard
        composeTestRule.onNodeWithTag("agent_action_copy_asst_1").performClick()
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        assertEquals("Your savings target is on track.", clipboard.primaryClip?.getItemAt(0)?.text?.toString())

        // 3. Read aloud toggles TTS speak -> stop
        composeTestRule.onNodeWithTag("agent_action_read_aloud_asst_1").performClick()
        assertEquals(1, fakeTts.speakCalls.size)
        assertEquals("Your savings target is on track.", fakeTts.speakCalls.first())
        composeTestRule.onNodeWithTag("agent_action_read_aloud_asst_1").performClick()
        assertTrue(fakeTts.stopCalls >= 1)

        // 4 & 5. Good -> Bad -> Clear null
        composeTestRule.onNodeWithTag("agent_action_good_asst_1").performClick()
        composeTestRule.onNodeWithTag("agent_action_bad_asst_1").performClick()
        composeTestRule.onNodeWithTag("agent_action_bad_asst_1").performClick()
        assertEquals(
            listOf("srv_asst_1" to "up", "srv_asst_1" to "down", "srv_asst_1" to null),
            feedbackCalls
        )

        // 6. Retry triggers regenerate with stable server messageId
        composeTestRule.onNodeWithTag("agent_action_retry_asst_1").performClick()
        assertEquals(listOf("srv_asst_1"), regenerateCalls)

        // While running, action row is hidden
        screenState = screenState.copy(status = AgentRunStatus.PLANNING)
        composeTestRule.waitForIdle()
        composeTestRule.onAllNodesWithTag("agent_assistant_actions_asst_1").assertCountEquals(0)
    }

    // ------------------------------------------------------------------------
    // 5. Part B Hotfix Tests: Real Retrofit Proxy HTTP Contract & Retry Newest-Message-Only Visibility
    // ------------------------------------------------------------------------

    @Test
    fun composeUi_retryIconVisibility_onlyNewestVisibleCompletedAssistantWithPersistedId() {
        val olderUser = AgentMessage(
            id = "u_1",
            serverMessageId = "11111111-1111-4111-8111-111111111111",
            role = "user",
            content = "First question"
        )
        val olderAssistant = AgentMessage(
            id = "22222222-2222-4222-8222-222222222222",
            serverMessageId = "22222222-2222-4222-8222-222222222222",
            role = "assistant",
            content = "First assistant answer"
        )
        val secondUser = AgentMessage(
            id = "u_2",
            serverMessageId = "33333333-3333-4333-8333-333333333333",
            role = "user",
            content = "Second question"
        )
        val latestAssistant = AgentMessage(
            id = "44444444-4444-4444-8444-444444444444",
            serverMessageId = "44444444-4444-4444-8444-444444444444",
            role = "assistant",
            content = "Second assistant answer"
        )

        var screenState by mutableStateOf(
            AgentCoordinatorState(
                status = AgentRunStatus.COMPLETED,
                messages = listOf(olderUser, olderAssistant, secondUser, latestAssistant)
            )
        )

        composeTestRule.setContent {
            DexCalcTheme(darkTheme = true) {
                DexCalcAgentScreen(
                    state = screenState,
                    sessionState = authenticatedUser,
                    backendHealth = null,
                    currentRoute = "home",
                    onBackClick = {},
                    onSendPrompt = { _, _ -> },
                    onRetry = {},
                    onCancelRun = {},
                    onStartNewConversation = {},
                    onApproveRequest = { _, _ -> },
                    onExecuteToolRequest = {},
                    onNavigateTo = {},
                    animationsDisabledOverride = true
                )
            }
        }

        // Older assistant message shows Copy/Share/Read aloud/Good/Bad, but MUST NOT show Retry!
        composeTestRule.onNodeWithTag("agent_action_copy_${olderAssistant.id}").assertIsDisplayed()
        composeTestRule.onNodeWithTag("agent_action_good_${olderAssistant.id}").assertIsDisplayed()
        composeTestRule.onAllNodesWithTag("agent_action_retry_${olderAssistant.id}").assertCountEquals(0)

        // Newest visible message (latestAssistant) shows Retry!
        composeTestRule.onNodeWithTag("agent_action_retry_${latestAssistant.id}").assertIsDisplayed()

        // When a newer user message is appended at the end of the conversation, the earlier assistant message MUST NOT show Retry!
        val thirdUser = AgentMessage(
            id = "u_3",
            role = "user",
            content = "Third question pending",
            isPendingLocal = true
        )
        screenState = screenState.copy(
            messages = listOf(olderUser, olderAssistant, secondUser, latestAssistant, thirdUser)
        )
        composeTestRule.waitForIdle()
        composeTestRule.onAllNodesWithTag("agent_action_retry_${olderAssistant.id}").assertCountEquals(0)
        composeTestRule.onAllNodesWithTag("agent_action_retry_${latestAssistant.id}").assertCountEquals(0)

        // When latestAssistant has no persisted server messageId (e.g. local synthetic msg_assistant_*), Retry is hidden
        val unpersistedAssistant = AgentMessage(
            id = "msg_assistant_local_only",
            serverMessageId = null,
            role = "assistant",
            content = "Unpersisted reply"
        )
        screenState = screenState.copy(
            messages = listOf(olderUser, unpersistedAssistant)
        )
        composeTestRule.waitForIdle()
        composeTestRule.onAllNodesWithTag("agent_action_retry_${unpersistedAssistant.id}").assertCountEquals(0)
    }

    @Test
    fun realRetrofitHttp_libraryListEmptyAndError_uploadLifecycle_feedbackAndRegenerate() = runBlocking {
        data class CapturedHttpCall(
            val method: String,
            val path: String,
            val query: String?,
            val authHeader: String?,
            val contentType: String?,
            val bodyBytes: ByteArray
        ) {
            val bodyUtf8: String get() = bodyBytes.toString(Charsets.UTF_8)
        }

        val capturedCalls = mutableListOf<CapturedHttpCall>()
        var nextLibraryStatus = 200
        var nextLibraryBody = """{"ok":true,"uploads":[],"hasMore":false,"nextCursor":null}"""
        var nextFeedbackStatus = 200
        var nextFeedbackBody = """{"ok":true,"messageId":"88888888-8888-4888-8888-888888888888","rating":"up"}"""
        var nextRegenerateStatus = 200
        var pollCount = 0

        val transportInterceptor = okhttp3.Interceptor { chain ->
            val req = chain.request()
            val buf = Buffer()
            req.body?.writeTo(buf)
            val bytes = buf.readByteArray()
            val call = CapturedHttpCall(
                method = req.method,
                path = req.url.encodedPath,
                query = req.url.encodedQuery,
                authHeader = req.header("Authorization"),
                contentType = req.body?.contentType()?.toString() ?: req.header("Content-Type"),
                bodyBytes = bytes
            )
            capturedCalls += call

            val (code, responseJson) = when {
                // Storage signed PUT
                req.url.host == "storage.dexcalc.test" && req.method == "PUT" -> {
                    200 to ""
                }
                // Library List: GET /api/v1/agent/status?resource=uploads...
                req.method == "GET" && req.url.encodedPath == "/api/v1/agent/status" &&
                    req.url.queryParameter("resource") == "uploads" -> {
                    nextLibraryStatus to nextLibraryBody
                }
                // Upload Reserve: POST /api/v1/agent/status?resource=uploads
                req.method == "POST" && req.url.encodedPath == "/api/v1/agent/status" &&
                    req.url.queryParameter("resource") == "uploads" -> {
                    val bodyStr = call.bodyUtf8
                    if (bodyStr.contains("dedupe_sha256")) {
                        200 to """
                        {
                          "ok": true,
                          "deduplicated": true,
                          "upload": {
                            "uploadId": "aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa",
                            "kind": "photo",
                            "name": "receipt.jpg",
                            "mime": "image/jpeg",
                            "sizeBytes": 6,
                            "status": "ready",
                            "url": "https://cdn.dexcalc.test/dedup.jpg",
                            "thumbUrl": "https://cdn.dexcalc.test/dedup_thumb.jpg"
                          }
                        }
                        """.trimIndent()
                    } else {
                        200 to """
                        {
                          "ok": true,
                          "deduplicated": false,
                          "uploadId": "bbbbbbbb-bbbb-4bbb-8bbb-bbbbbbbbbbbb",
                          "uploadUrl": "https://storage.dexcalc.test/put-main",
                          "method": "PUT",
                          "headers": { "Content-Type": "image/jpeg" },
                          "thumbnailUploadUrl": "https://storage.dexcalc.test/put-thumb",
                          "thumbnailMethod": "PUT",
                          "thumbnailHeaders": { "Content-Type": "image/jpeg" },
                          "expiresInSeconds": 900
                        }
                        """.trimIndent()
                    }
                }
                // Upload Complete: POST /api/v1/agent/status?resource=upload-complete
                req.method == "POST" && req.url.encodedPath == "/api/v1/agent/status" &&
                    req.url.queryParameter("resource") == "upload-complete" -> {
                    200 to """
                    {
                      "ok": true,
                      "upload": {
                        "uploadId": "bbbbbbbb-bbbb-4bbb-8bbb-bbbbbbbbbbbb",
                        "kind": "photo",
                        "name": "receipt.jpg",
                        "mime": "image/jpeg",
                        "sizeBytes": 128,
                        "status": "ready",
                        "url": "https://cdn.dexcalc.test/final.jpg",
                        "thumbUrl": "https://cdn.dexcalc.test/final_thumb.jpg"
                      }
                    }
                    """.trimIndent()
                }
                // Resolve Single Upload: GET /api/v1/agent/status?resource=upload&uploadId=...
                req.method == "GET" && req.url.encodedPath == "/api/v1/agent/status" &&
                    req.url.queryParameter("resource") == "upload" -> {
                    val upId = req.url.queryParameter("uploadId")
                    200 to """
                    {
                      "ok": true,
                      "upload": {
                        "uploadId": "$upId",
                        "kind": "photo",
                        "name": "receipt.jpg",
                        "mime": "image/jpeg",
                        "sizeBytes": 128,
                        "status": "ready",
                        "url": "https://cdn.dexcalc.test/resolved_full.jpg",
                        "thumbUrl": "https://cdn.dexcalc.test/resolved_thumb.jpg"
                      }
                    }
                    """.trimIndent()
                }
                // Delete Single Upload: DELETE /api/v1/agent/status?resource=upload&uploadId=...
                req.method == "DELETE" && req.url.encodedPath == "/api/v1/agent/status" &&
                    req.url.queryParameter("resource") == "upload" -> {
                    val upId = req.url.queryParameter("uploadId")
                    200 to """{"ok":true,"deleted":true,"uploadId":"$upId"}"""
                }
                // POST /api/v1/agent/start (normal start, feedback, or regenerate)
                req.method == "POST" && req.url.encodedPath == "/api/v1/agent/start" -> {
                    val bodyStr = call.bodyUtf8
                    when {
                        bodyStr.contains("\"action\":\"feedback\"") -> {
                            nextFeedbackStatus to nextFeedbackBody
                        }
                        bodyStr.contains("\"action\":\"regenerate\"") -> {
                            if (nextRegenerateStatus != 200) {
                                nextRegenerateStatus to """{"ok":false,"error":{"code":"MESSAGE_NOT_FOUND","message":"Target message could not be regenerated."}}"""
                            } else {
                                200 to """
                                {
                                  "ok": true,
                                  "runId": "run_regen_real_1",
                                  "threadId": "thread_real_1",
                                  "status": "executing",
                                  "events": [
                                    { "id": "ev_r1", "runId": "run_regen_real_1", "type": "planning", "title": "Recalculating answer" }
                                  ]
                                }
                                """.trimIndent()
                            }
                        }
                        else -> {
                            200 to """
                            {
                              "ok": true,
                              "runId": "run_initial_real_1",
                              "threadId": "thread_real_1",
                              "status": "completed",
                              "assistantMessageId": "88888888-8888-4888-8888-888888888888",
                              "structuredResponse": {
                                "summaryText": "Original verified answer.",
                                "blocks": [
                                  { "id": "b1", "type": "paragraph", "text": "Original verified answer." }
                                ]
                              }
                            }
                            """.trimIndent()
                        }
                    }
                }
                // Poll Run Status: GET /api/v1/agent/status?runId=...
                req.method == "GET" && req.url.encodedPath == "/api/v1/agent/status" &&
                    req.url.queryParameter("runId") != null -> {
                    pollCount++
                    200 to """
                    {
                      "ok": true,
                      "runId": "run_regen_real_1",
                      "threadId": "thread_real_1",
                      "status": "completed",
                      "assistantMessageId": "99999999-9999-4999-8999-999999999999",
                      "structuredResponse": {
                        "summaryText": "Fresh regenerated answer.",
                        "blocks": [
                          { "id": "b2", "type": "paragraph", "text": "Fresh regenerated answer." }
                        ]
                      }
                    }
                    """.trimIndent()
                }
                else -> 404 to """{"ok":false,"error":{"code":"NOT_FOUND","message":"Route not matched"}}"""
            }

            okhttp3.Response.Builder()
                .request(req)
                .protocol(okhttp3.Protocol.HTTP_1_1)
                .code(code)
                .message(if (code in 200..299) "OK" else "Error")
                .body(responseJson.toResponseBody("application/json".toMediaType()))
                .build()
        }

        val realOkHttp = okhttp3.OkHttpClient.Builder()
            .addInterceptor(transportInterceptor)
            .build()

        // Create AgentApiClient WITHOUT apiServiceOverride so the real Retrofit.create(AgentApiService::class.java) proxy is exercised!
        val realApiClient = AgentApiClient(
            config = AgentConfig(baseUrl = "https://dexcalculator-backend.vercel.app/", maxIdempotentGetRetries = 0),
            tokenProvider = tokenProvider,
            apiServiceOverride = null,
            okHttpClientOverride = realOkHttp
        )
        val realRepo = AgentRepository(
            apiClient = realApiClient,
            appContext = context,
            agentChatDao = db.agentChatDao()
        )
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
        val toolExecutor = AgentToolExecutor(
            context = context,
            historyDao = db.historyDao(),
            savedCalculationDao = db.savedCalculationDao(),
            scheduleDao = db.scheduleDao(),
            planRepository = planRepository,
            calendarRepository = calendarRepository,
            userSettings = UserSettings(context)
        )
        val realCoordinator = AgentRunCoordinator(
            repository = realRepo,
            toolExecutor = toolExecutor,
            pollIntervalMillis = 2L
        )

        // 1. Library List Empty State via real Retrofit proxy: GET /api/v1/agent/status?resource=uploads&kind=all&limit=50
        realCoordinator.loadLibrary(kind = "all", query = "", reset = true)
        val libCall = capturedCalls.last()
        assertEquals("GET", libCall.method)
        assertEquals("/api/v1/agent/status", libCall.path)
        assertEquals("resource=uploads&kind=all&limit=50", libCall.query)
        assertTrue(libCall.authHeader?.startsWith("Bearer ") == true)
        assertNull("HTTP 200 with empty uploads[] must render empty state, NOT an error", realCoordinator.state.value.libraryState.errorMessage)
        assertTrue(realCoordinator.state.value.libraryState.items.isEmpty())

        // 2. Library List non-2xx preserves safe backend error.code and error.message
        nextLibraryStatus = 503
        nextLibraryBody = """{"ok":false,"error":{"code":"STORAGE_UNAVAILABLE","message":"Upload storage is temporarily unavailable."}}"""
        realCoordinator.loadLibrary(kind = "photo", query = "tax", reset = true)
        val failedLibCall = capturedCalls.last()
        assertEquals("resource=uploads&kind=photo&q=tax&limit=50", failedLibCall.query)
        val libErr = realCoordinator.state.value.libraryState.errorMessage.orEmpty()
        assertTrue("Library error must preserve backend message ($libErr)", libErr.contains("Upload storage is temporarily unavailable."))
        assertTrue("Library error must preserve backend code ($libErr)", libErr.contains("STORAGE_UNAVAILABLE"))

        // 3. Upload Reserve + Signed PUT + Upload Complete via real Retrofit proxy
        val imgFile = createTempJpegFile("real_retrofit_receipt.jpg")
        val selectedAtt = AgentAttachment(
            id = "att_real_retrofit_1",
            name = imgFile.name,
            mimeType = "image/jpeg",
            sizeBytes = imgFile.length(),
            uriString = imgFile.toURI().toString(),
            kind = "photo",
            localTempFilePath = imgFile.absolutePath
        )
        val uploadOutcome = realRepo.uploadAndFinalizeAttachment(
            attachment = selectedAtt,
            threadId = null
        )
        assertTrue("Upload through real Retrofit proxy must succeed: ${uploadOutcome.errorMessage}", uploadOutcome.isSuccess)
        assertEquals("bbbbbbbb-bbbb-4bbb-8bbb-bbbbbbbbbbbb", uploadOutcome.attachment.effectiveUploadId)

        val reserveCall = capturedCalls.first { it.method == "POST" && it.query == "resource=uploads" }
        assertTrue("Reserve JSON must include name", reserveCall.bodyUtf8.contains("\"name\":\"real_retrofit_receipt.jpg\""))
        assertTrue("Reserve JSON must include mime", reserveCall.bodyUtf8.contains("\"mime\":\"image/jpeg\""))
        assertTrue("Reserve JSON must include sizeBytes", reserveCall.bodyUtf8.contains("\"sizeBytes\":"))
        assertTrue("Reserve JSON must include sha256", reserveCall.bodyUtf8.contains("\"sha256\":"))

        val storagePutCalls = capturedCalls.filter { it.method == "PUT" }
        assertTrue("Storage PUT must be executed", storagePutCalls.isNotEmpty())
        assertNull("Storage PUT must not forward user Bearer token", storagePutCalls.first().authHeader)

        val completeCall = capturedCalls.first { it.method == "POST" && it.query == "resource=upload-complete" }
        assertTrue(completeCall.bodyUtf8.contains("\"uploadId\":\"bbbbbbbb-bbbb-4bbb-8bbb-bbbbbbbbbbbb\""))
        assertTrue(completeCall.bodyUtf8.contains("\"sha256\":"))

        // 4. Resolve single upload & delete upload via real Retrofit proxy
        val resolvedItem = realCoordinator.resolveFreshLibraryUpload("bbbbbbbb-bbbb-4bbb-8bbb-bbbbbbbbbbbb", forceRefresh = true)
        assertNotNull(resolvedItem)
        assertEquals("https://cdn.dexcalc.test/resolved_full.jpg", resolvedItem!!.effectivePreviewUrl)
        assertEquals("https://cdn.dexcalc.test/resolved_thumb.jpg", resolvedItem.effectiveThumbUrl)

        val deletedOk = realCoordinator.deleteLibraryUpload("bbbbbbbb-bbbb-4bbb-8bbb-bbbbbbbbbbbb")
        assertTrue(deletedOk)
        assertTrue(capturedCalls.any { it.method == "DELETE" && it.query == "resource=upload&uploadId=bbbbbbbb-bbbb-4bbb-8bbb-bbbbbbbbbbbb" })

        // 5. Start run -> Feedback HTTP 200 vs non-200 failure via real Retrofit proxy
        realCoordinator.startRun(
            prompt = "Calculate tax on $100k",
            defaultCurrency = "USD",
            selectedTaxCountry = "United States",
            currentRoute = "home"
        )
        val initialAssistant = realCoordinator.state.value.messages.last { it.role == "assistant" }
        assertEquals("88888888-8888-4888-8888-888888888888", initialAssistant.effectiveServerMessageId)

        // When feedback fails with HTTP 500, icon rating MUST NOT change and safe backend error message is returned
        nextFeedbackStatus = 500
        nextFeedbackBody = """{"ok":false,"error":{"code":"FEEDBACK_SAVE_FAILED","message":"Database could not save rating."}}"""
        val failedFeedback = realCoordinator.submitMessageFeedback(initialAssistant, "up")
        assertTrue(failedFeedback.isFailure)
        assertEquals("Database could not save rating.", failedFeedback.exceptionOrNull()?.message)
        assertNull(
            "Icon state must remain unselected when feedback HTTP call fails",
            realCoordinator.state.value.messages.last { it.role == "assistant" }.effectiveFeedbackRating
        )

        // When feedback returns HTTP 200, icon updates and persists to Room
        nextFeedbackStatus = 200
        nextFeedbackBody = """{"ok":true,"messageId":"88888888-8888-4888-8888-888888888888","rating":"up"}"""
        val okFeedback = realCoordinator.submitMessageFeedback(initialAssistant, "up")
        assertTrue(okFeedback.isSuccess)
        assertEquals("up", realCoordinator.state.value.messages.last { it.role == "assistant" }.effectiveFeedbackRating)

        // Clear feedback sends explicit "rating":null
        nextFeedbackBody = """{"ok":true,"messageId":"88888888-8888-4888-8888-888888888888","rating":null}"""
        val latestWithUp = realCoordinator.state.value.messages.last { it.role == "assistant" }
        val clearedFeedback = realCoordinator.submitMessageFeedback(latestWithUp, "up")
        assertTrue(clearedFeedback.isSuccess)
        val clearFeedbackCall = capturedCalls.last { it.bodyUtf8.contains("\"action\":\"feedback\"") }
        assertEquals(
            """{"action":"feedback","messageId":"88888888-8888-4888-8888-888888888888","rating":null}""",
            clearFeedbackCall.bodyUtf8
        )
        assertNull(realCoordinator.state.value.messages.last { it.role == "assistant" }.effectiveFeedbackRating)

        // 6. Regenerate via real Retrofit proxy: never throws "regenerateMessage not mocked", polls run, and replaces reply with new messageId
        realCoordinator.regenerateAssistantMessage(
            realCoordinator.state.value.messages.last { it.role == "assistant" }
        )
        val regenCall = capturedCalls.last { it.bodyUtf8.contains("\"action\":\"regenerate\"") }
        assertTrue(regenCall.bodyUtf8.contains("\"messageId\":\"88888888-8888-4888-8888-888888888888\""))
        assertTrue("Regenerated run must be polled via /api/v1/agent/status?runId=...", pollCount >= 1)

        val assistantMessagesAfterRegen = realCoordinator.state.value.messages.filter { it.role == "assistant" }
        assertEquals("Old reply must be replaced, not duplicated", 1, assistantMessagesAfterRegen.size)
        val replaced = assistantMessagesAfterRegen.single()
        assertEquals("99999999-9999-4999-8999-999999999999", replaced.effectiveServerMessageId)
        assertTrue(replaced.content.contains("Fresh regenerated answer."))
        assertNull(realCoordinator.state.value.errorMessage)
    }

    // ------------------------------------------------------------------------
    // 6. Thread & Attachment Hotfix + Production Evidence Addendum Tests (1..10)
    // ------------------------------------------------------------------------

    @Test
    fun attachmentIdentity_priorThreadScopedAttachmentIdKeptSeparateFromLibraryUploadId() = runBlocking {
        var putCallCount = 0
        val service = FakePartBApiService()
        val (coordinator, _) = createCoordinator(
            service = service,
            signedUploader = SignedUrlByteUploader { _, _, _, _ ->
                putCallCount += 1
                AgentApiResult.Success(Unit)
            }
        )

        // Case A: An attachment loaded from a prior thread's history with a thread-scoped attachmentId
        // (and no Library uploadId) must NEVER have its threadScopedAttachmentId promoted into libraryUploadId.
        val priorThreadHistoricalMessage = AgentMessage(
            id = "hist_user_1",
            role = "user",
            content = "hi",
            attachments = listOf(
                AgentAttachment(
                    id = "3c26fd0a-7c18-4b77-9499-0b8d72521111",
                    attachmentId = "3c26fd0a-7c18-4b77-9499-0b8d72521111",
                    remoteAttachmentId = "3c26fd0a-7c18-4b77-9499-0b8d72521111",
                    uploadId = null,
                    name = "prior_thread_photo.jpg",
                    mimeType = "image/jpeg",
                    kind = "photo",
                    isFromLibrary = false
                )
            )
        ).normalized()

        val normalizedPriorAtt = priorThreadHistoricalMessage.attachments.single()
        assertNull(
            "Thread-scoped attachmentId from prior thread must NEVER be copied into uploadId",
            normalizedPriorAtt.libraryUploadId
        )
        assertEquals(
            "3c26fd0a-7c18-4b77-9499-0b8d72521111",
            normalizedPriorAtt.threadScopedAttachmentId
        )

        // Case B: Selecting an existing Library image and sending "hi" in a new conversation
        // sends `attachments: [{ "uploadId": "<library-upload-uuid>" }]`, performs zero binary PUT calls,
        // and does NOT send a conflicting `attachmentIds` array.
        val libraryItem = AgentLibraryUploadItem(
            uploadId = "978e2524-53d9-4ff4-a813-53c2eb6d2222",
            kind = "photo",
            fileName = "library_chart.png",
            mimeType = "image/png",
            byteSize = 64_120L,
            url = "https://cdn.example/library_chart.png",
            thumbUrl = "https://cdn.example/library_chart_thumb.jpg"
        )
        coordinator.addLibraryItemsToDraft(listOf(libraryItem))
        val draftAtt = coordinator.state.value.draftAttachments.single()
        assertEquals("978e2524-53d9-4ff4-a813-53c2eb6d2222", draftAtt.libraryUploadId)
        assertNull("Library draft must not carry a thread-scoped attachmentId", draftAtt.threadScopedAttachmentId)

        coordinator.startRun(
            prompt = "hi",
            attachments = coordinator.state.value.draftAttachments
        )

        assertEquals("Existing Library attachment must perform zero new binary upload calls", 0, putCallCount)
        assertEquals(0, service.reserveRequests.size)
        val sentStart = service.lastStartRequest
        assertNotNull(sentStart)
        assertEquals(
            listOf("978e2524-53d9-4ff4-a813-53c2eb6d2222"),
            sentStart!!.attachments?.map { it.uploadId }
        )
        assertTrue(
            "Library selection must not send stale/duplicate attachmentIds alongside attachments",
            sentStart.attachmentIds.isEmpty()
        )
        assertEquals(AgentRunStatus.COMPLETED, coordinator.state.value.status)
    }

    @Test
    fun rejectedAttachment_400NotAvailableToAccountOrConversation_surfacesCleanErrorState() = runBlocking {
        val transportInterceptor = okhttp3.Interceptor { chain ->
            val req = chain.request()
            val responseJson = """
                {
                  "ok": false,
                  "error": {
                    "code": "ATTACHMENT_UNAVAILABLE",
                    "message": "One or more attachments are not available to this account or conversation."
                  }
                }
            """.trimIndent()
            okhttp3.Response.Builder()
                .request(req)
                .protocol(okhttp3.Protocol.HTTP_1_1)
                .code(400)
                .message("Bad Request")
                .body(responseJson.toResponseBody("application/json".toMediaType()))
                .build()
        }
        val realApiClient = AgentApiClient(
            config = AgentConfig(baseUrl = "https://dexcalculator-backend.vercel.app/", maxIdempotentGetRetries = 0),
            tokenProvider = tokenProvider,
            apiServiceOverride = null,
            okHttpClientOverride = okhttp3.OkHttpClient.Builder().addInterceptor(transportInterceptor).build()
        )
        val realRepo = AgentRepository(apiClient = realApiClient, appContext = context, agentChatDao = db.agentChatDao())
        val planRepository = PlanRepository(db.planDao(), db.planItemDao(), db.planChecklistItemDao(), db.savedCalculationDao())
        val calendarRepository = CalendarRepository(
            db.scheduleDao(), db.planItemDao(), db.planDao(), db.savedCalculationDao(), AndroidReminderScheduler(context)
        )
        val toolExecutor = AgentToolExecutor(
            context, db.historyDao(), db.savedCalculationDao(), db.scheduleDao(), planRepository, calendarRepository, UserSettings(context)
        )
        val coordinator = AgentRunCoordinator(repository = realRepo, toolExecutor = toolExecutor, pollIntervalMillis = 2L)

        val libraryDraft = AgentLibraryUploadItem(
            uploadId = "deadbeef-dead-4bee-8bee-deadbeef0000",
            kind = "photo",
            fileName = "missing.jpg",
            mimeType = "image/jpeg",
            byteSize = 1024L
        ).toReadyDraftAttachment()

        coordinator.startRun(prompt = "hi", attachments = listOf(libraryDraft))

        assertEquals(AgentRunStatus.FAILED, coordinator.state.value.status)
        assertEquals("ATTACHMENT_UNAVAILABLE", coordinator.state.value.errorCode)
        assertEquals(
            "One or more attachments are not available to this account or conversation.",
            coordinator.state.value.errorMessage
        )
        assertEquals(
            "Failed run must keep the user message bubble and never synthesize an assistant reply",
            listOf("user"),
            coordinator.state.value.messages.map { it.role }
        )
    }

    @Test
    fun duplicateSendTriggers_andFailedStartRetry_produceSingleClientMessageIdAndSingleThread() = runBlocking {
        val capturedStartBodies = mutableListOf<String>()
        var failNextStartWithNetworkDrop = false

        val transportInterceptor = okhttp3.Interceptor { chain ->
            val req = chain.request()
            val buf = Buffer()
            req.body?.writeTo(buf)
            val bodyStr = buf.readUtf8()

            if (req.method == "POST" && req.url.encodedPath == "/api/v1/agent/start") {
                capturedStartBodies += bodyStr
                if (failNextStartWithNetworkDrop) {
                    throw java.io.IOException("Simulated transient connection reset before /start response")
                }
                val json = """
                    {
                      "ok": true,
                      "runId": "run_single_send_1",
                      "threadId": "be90bc12-1111-4222-8333-444444444444",
                      "conversationId": "be90bc12-1111-4222-8333-444444444444",
                      "status": "completed",
                      "messageId": "msg_srv_single_1",
                      "structuredResponse": {
                        "summaryText": "Hello! How can I help with your calculations?",
                        "blocks": [
                          { "id": "b1", "type": "paragraph", "text": "Hello! How can I help with your calculations?" }
                        ]
                      }
                    }
                """.trimIndent()
                return@Interceptor okhttp3.Response.Builder()
                    .request(req)
                    .protocol(okhttp3.Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body(json.toResponseBody("application/json".toMediaType()))
                    .build()
            }
            okhttp3.Response.Builder()
                .request(req)
                .protocol(okhttp3.Protocol.HTTP_1_1)
                .code(200)
                .message("OK")
                .body("""{"ok":true}""".toResponseBody("application/json".toMediaType()))
                .build()
        }

        val realApiClient = AgentApiClient(
            config = AgentConfig(baseUrl = "https://dexcalculator-backend.vercel.app/", maxIdempotentGetRetries = 0),
            tokenProvider = tokenProvider,
            apiServiceOverride = null,
            okHttpClientOverride = okhttp3.OkHttpClient.Builder().addInterceptor(transportInterceptor).build()
        )
        val realRepo = AgentRepository(apiClient = realApiClient, appContext = context, agentChatDao = db.agentChatDao())
        val planRepository = PlanRepository(db.planDao(), db.planItemDao(), db.planChecklistItemDao(), db.savedCalculationDao())
        val calendarRepository = CalendarRepository(
            db.scheduleDao(), db.planItemDao(), db.planDao(), db.savedCalculationDao(), AndroidReminderScheduler(context)
        )
        val toolExecutor = AgentToolExecutor(
            context, db.historyDao(), db.savedCalculationDao(), db.scheduleDao(), planRepository, calendarRepository, UserSettings(context)
        )
        val coordinator = AgentRunCoordinator(repository = realRepo, toolExecutor = toolExecutor, pollIntervalMillis = 2L)

        // Scenario A: First /start fails due to network drop, then user taps Retry ->
        // MUST reuse the exact same clientMessageId and produce only ONE user message bubble and ONE thread!
        failNextStartWithNetworkDrop = true
        coordinator.startRun(prompt = "hi")
        assertEquals(AgentRunStatus.FAILED, coordinator.state.value.status)
        assertEquals(1, capturedStartBodies.size)
        val firstClientMessageId = coordinator.state.value.messages.single { it.role == "user" }.clientMessageId
        assertNotNull(firstClientMessageId)

        failNextStartWithNetworkDrop = false
        coordinator.retryLastOperation()

        assertEquals(AgentRunStatus.COMPLETED, coordinator.state.value.status)
        assertEquals(2, capturedStartBodies.size)
        assertTrue(
            "Retry of failed /start must reuse the original clientMessageId ($firstClientMessageId)",
            capturedStartBodies[1].contains("\"clientMessageId\":\"$firstClientMessageId\"")
        )
        val userMessagesAfterRetry = coordinator.state.value.messages.filter { it.role == "user" }
        assertEquals("Retrying a failed /start must not duplicate the user message bubble", 1, userMessagesAfterRetry.size)
        assertEquals("be90bc12-1111-4222-8333-444444444444", coordinator.state.value.conversationId)

        // Verify Room contains only the single migrated server thread (no leftover local_draft_* thread)
        val roomThreads = realRepo.loadAllThreadsFromRoom()
        assertEquals(1, roomThreads.size)
        assertEquals("be90bc12-1111-4222-8333-444444444444", roomThreads.single().conversationId)
    }

    @Test
    fun pollingSameCompletedRunThreeTimes_rendersSingleAssistantBubbleKeyedByMessageId() = runBlocking {
        var statusPollCounter = 0
        val completedMid = "77777777-7777-4777-8777-777777777777"
        val runUuid = "3fa2b7e5-895d-40f6-bb8c-9ce0eb2b8a31"
        val threadUuid = "3f2f3f0e-47cc-4c0a-92df-111111111111"

        val transportInterceptor = okhttp3.Interceptor { chain ->
            val req = chain.request()
            val (code, json) = when {
                req.method == "POST" && req.url.encodedPath == "/api/v1/agent/start" -> {
                    // Initial /start returns in_progress without top-level messageId yet
                    200 to """
                        {
                          "ok": true,
                          "runId": "$runUuid",
                          "threadId": "$threadUuid",
                          "conversationId": "$threadUuid",
                          "status": "in_progress",
                          "messages": [
                            {
                              "id": "usr_srv_100",
                              "role": "user",
                              "content": "hi",
                              "createdAt": 1700000001000
                            }
                          ]
                        }
                    """.trimIndent()
                }
                req.method == "GET" && req.url.encodedPath == "/api/v1/agent/status" &&
                    req.url.queryParameter("runId") == runUuid -> {
                    statusPollCounter++
                    // Poll 1: still running with streaming partial; Poll 2+: completed with top-level messageId
                    // Note: backend excludes current run's assistant row from `messages` and returns it in `structuredResponse` + `assistant`
                    if (statusPollCounter == 1) {
                        200 to """
                            {
                              "ok": true,
                              "runId": "$runUuid",
                              "threadId": "$threadUuid",
                              "conversationId": "$threadUuid",
                              "status": "executing",
                              "messages": [
                                {
                                  "id": "usr_srv_100",
                                  "role": "user",
                                  "content": "hi",
                                  "createdAt": 1700000001000
                                }
                              ],
                              "structuredResponse": {
                                "summaryText": "Hello! Let me check...",
                                "blocks": [
                                  { "id": "b1", "type": "paragraph", "text": "Hello! Let me check..." }
                                ]
                              }
                            }
                        """.trimIndent()
                    } else {
                        200 to """
                            {
                              "ok": true,
                              "runId": "$runUuid",
                              "threadId": "$threadUuid",
                              "conversationId": "$threadUuid",
                              "status": "completed",
                              "messageId": "$completedMid",
                              "messages": [
                                {
                                  "id": "usr_srv_100",
                                  "role": "user",
                                  "content": "hi",
                                  "createdAt": 1700000001000
                                }
                              ],
                              "structuredResponse": {
                                "summaryText": "Hello! What would you like to calculate today?",
                                "blocks": [
                                  { "id": "b1", "type": "paragraph", "text": "Hello! What would you like to calculate today?" }
                                ]
                              },
                              "assistant": {
                                "summaryText": "Hello! What would you like to calculate today?",
                                "blocks": [
                                  { "id": "b1", "type": "paragraph", "text": "Hello! What would you like to calculate today?" }
                                ]
                              }
                            }
                        """.trimIndent()
                    }
                }
                else -> 404 to """{"ok":false}"""
            }
            okhttp3.Response.Builder()
                .request(req)
                .protocol(okhttp3.Protocol.HTTP_1_1)
                .code(code)
                .message("OK")
                .body(json.toResponseBody("application/json".toMediaType()))
                .build()
        }

        val realApiClient = AgentApiClient(
            config = AgentConfig(baseUrl = "https://dexcalculator-backend.vercel.app/", maxIdempotentGetRetries = 0),
            tokenProvider = tokenProvider,
            apiServiceOverride = null,
            okHttpClientOverride = okhttp3.OkHttpClient.Builder().addInterceptor(transportInterceptor).build()
        )
        val realRepo = AgentRepository(apiClient = realApiClient, appContext = context, agentChatDao = db.agentChatDao())
        val planRepository = PlanRepository(db.planDao(), db.planItemDao(), db.planChecklistItemDao(), db.savedCalculationDao())
        val calendarRepository = CalendarRepository(
            db.scheduleDao(), db.planItemDao(), db.planDao(), db.savedCalculationDao(), AndroidReminderScheduler(context)
        )
        val toolExecutor = AgentToolExecutor(
            context, db.historyDao(), db.savedCalculationDao(), db.scheduleDao(), planRepository, calendarRepository, UserSettings(context)
        )
        val coordinator = AgentRunCoordinator(repository = realRepo, toolExecutor = toolExecutor, pollIntervalMillis = 1L)

        // Start run -> polls until completed (poll 1 executing, poll 2 completed)
        coordinator.startRun(prompt = "hi")
        assertEquals(AgentRunStatus.COMPLETED, coordinator.state.value.status)

        // Now simulate 2 additional polls/recoveries of the exact same completed runId (total 3 completed polls)
        coordinator.recoverPendingOperation(runUuid)
        coordinator.recoverPendingOperation(runUuid)
        assertTrue("Expected at least 3 status polls of the completed run", statusPollCounter >= 3)

        val assistantMessages = coordinator.state.value.messages.filter { it.role == "assistant" }
        assertEquals(
            "Polling the same completed run 3 times must produce exactly ONE assistant message bubble",
            1,
            assistantMessages.size
        )
        val singleAssistant = assistantMessages.single()
        assertEquals(completedMid, singleAssistant.id)
        assertEquals(completedMid, singleAssistant.effectiveServerMessageId)
        assertEquals(runUuid, singleAssistant.effectiveRunId)
        assertEquals("Hello! What would you like to calculate today?", singleAssistant.content)
    }

    @Test
    fun crossThreadPollIsolation_andIdenticalPromptThreadsNeverMergeByText() = runBlocking {
        val threadA = "aaaa1111-1111-4111-8111-111111111111"
        val threadB = "bbbb2222-2222-4222-8222-222222222222"
        val runA = "run_thread_a_1"
        val runB = "run_thread_b_1"
        val msgAsstA = "asst_msg_thread_a_1"
        val msgAsstB = "asst_msg_thread_b_1"

        val transportInterceptor = okhttp3.Interceptor { chain ->
            val req = chain.request()
            val buf = Buffer()
            req.body?.writeTo(buf)
            val bodyStr = buf.readUtf8()

            val (code, json) = when {
                req.method == "POST" && req.url.encodedPath == "/api/v1/agent/start" -> {
                    // Decide whether this /start is for Thread A or Thread B
                    val isSecondThread = bodyStr.contains(threadB)
                    if (!isSecondThread) {
                        200 to """
                            {
                              "ok": true,
                              "runId": "$runA",
                              "threadId": "$threadA",
                              "conversationId": "$threadA",
                              "status": "completed",
                              "messageId": "$msgAsstA",
                              "structuredResponse": {
                                "summaryText": "Hello! Ready to help.",
                                "blocks": [
                                  { "id": "ba", "type": "paragraph", "text": "Hello! Ready to help." }
                                ]
                              }
                            }
                        """.trimIndent()
                    } else {
                        200 to """
                            {
                              "ok": true,
                              "runId": "$runB",
                              "threadId": "$threadB",
                              "conversationId": "$threadB",
                              "status": "completed",
                              "messageId": "$msgAsstB",
                              "structuredResponse": {
                                "summaryText": "Hello! Ready to help.",
                                "blocks": [
                                  { "id": "bb", "type": "paragraph", "text": "Hello! Ready to help." }
                                ]
                              }
                            }
                        """.trimIndent()
                    }
                }
                req.method == "GET" && req.url.encodedPath == "/api/v1/agent/status" &&
                    req.url.queryParameter("runId") == runA -> {
                    200 to """
                        {
                          "ok": true,
                          "runId": "$runA",
                          "threadId": "$threadA",
                          "conversationId": "$threadA",
                          "status": "completed",
                          "messageId": "$msgAsstA",
                          "structuredResponse": {
                            "summaryText": "Delayed Thread A response that completed later.",
                            "blocks": [
                              { "id": "ba_late", "type": "paragraph", "text": "Delayed Thread A response that completed later." }
                            ]
                          }
                        }
                    """.trimIndent()
                }
                req.method == "GET" && req.url.encodedPath == "/api/v1/agent/status" &&
                    req.url.queryParameter("threadId") == threadA -> {
                    200 to """
                        {
                          "ok": true,
                          "threadId": "$threadA",
                          "thread": { "id": "$threadA", "title": "hi" },
                          "messages": [
                            { "id": "u_a_1", "role": "user", "content": "hi", "createdAt": 1700000001000 },
                            {
                              "id": "$msgAsstA",
                              "messageId": "$msgAsstA",
                              "role": "assistant",
                              "content": "Hello! Ready to help.",
                              "createdAt": 1700000002000,
                              "structuredResponse": {
                                "summaryText": "Hello! Ready to help.",
                                "blocks": [{ "id": "ba", "type": "paragraph", "text": "Hello! Ready to help." }]
                              }
                            }
                          ]
                        }
                    """.trimIndent()
                }
                req.method == "GET" && req.url.encodedPath == "/api/v1/agent/status" &&
                    req.url.queryParameter("threadId") == threadB -> {
                    200 to """
                        {
                          "ok": true,
                          "threadId": "$threadB",
                          "thread": { "id": "$threadB", "title": "hi" },
                          "messages": [
                            { "id": "u_b_1", "role": "user", "content": "hi", "createdAt": 1700000005000 },
                            {
                              "id": "$msgAsstB",
                              "messageId": "$msgAsstB",
                              "role": "assistant",
                              "content": "Hello! Ready to help.",
                              "createdAt": 1700000006000,
                              "structuredResponse": {
                                "summaryText": "Hello! Ready to help.",
                                "blocks": [{ "id": "bb", "type": "paragraph", "text": "Hello! Ready to help." }]
                              }
                            }
                          ]
                        }
                    """.trimIndent()
                }
                else -> 200 to """{"ok":true}"""
            }

            okhttp3.Response.Builder()
                .request(req)
                .protocol(okhttp3.Protocol.HTTP_1_1)
                .code(code)
                .message("OK")
                .body(json.toResponseBody("application/json".toMediaType()))
                .build()
        }

        val realApiClient = AgentApiClient(
            config = AgentConfig(baseUrl = "https://dexcalculator-backend.vercel.app/", maxIdempotentGetRetries = 0),
            tokenProvider = tokenProvider,
            apiServiceOverride = null,
            okHttpClientOverride = okhttp3.OkHttpClient.Builder().addInterceptor(transportInterceptor).build()
        )
        val realRepo = AgentRepository(apiClient = realApiClient, appContext = context, agentChatDao = db.agentChatDao())
        val planRepository = PlanRepository(db.planDao(), db.planItemDao(), db.planChecklistItemDao(), db.savedCalculationDao())
        val calendarRepository = CalendarRepository(
            db.scheduleDao(), db.planItemDao(), db.planDao(), db.savedCalculationDao(), AndroidReminderScheduler(context)
        )
        val toolExecutor = AgentToolExecutor(
            context, db.historyDao(), db.savedCalculationDao(), db.scheduleDao(), planRepository, calendarRepository, UserSettings(context)
        )
        val coordinator = AgentRunCoordinator(repository = realRepo, toolExecutor = toolExecutor, pollIntervalMillis = 1L)

        // 1. Send "hi" in Thread A
        coordinator.startRun(prompt = "hi")
        assertEquals(threadA, coordinator.state.value.conversationId)
        assertEquals(2, coordinator.state.value.messages.size)

        // 2. Start a New Conversation (Thread B) and send the exact same prompt "hi"
        coordinator.startNewConversation()
        assertNull(coordinator.state.value.conversationId)
        assertTrue(coordinator.state.value.messages.isEmpty())

        coordinator.startRun(prompt = "hi", conversationId = threadB)
        assertEquals(threadB, coordinator.state.value.conversationId)
        assertEquals(2, coordinator.state.value.messages.size)
        assertEquals(msgAsstB, coordinator.state.value.messages.last { it.role == "assistant" }.effectiveServerMessageId)

        // 3. While Thread B is open, simulate a late poll/recovery response arriving for Thread A's runId (`runA`).
        // It MUST update Thread A's Room cache in the background and NEVER append Thread A's response into Thread B!
        coordinator.recoverPendingOperation(runIdOverride = runA)

        assertEquals(
            "Visible conversation must remain Thread B",
            threadB,
            coordinator.state.value.conversationId
        )
        val threadBMessages = coordinator.state.value.messages
        assertEquals("Thread B must still have only its own 2 messages", 2, threadBMessages.size)
        assertFalse(
            "Thread A's delayed response must never leak into Thread B",
            threadBMessages.any { it.content.contains("Delayed Thread A") }
        )

        // Verify Thread A's Room cache received the delayed completion
        val cachedThreadA = realRepo.loadThreadFromRoom(threadA)?.thread
        assertNotNull(cachedThreadA)
        assertTrue(
            "Thread A's background Room cache must contain Thread A's updated response",
            cachedThreadA!!.messages.any { it.id == msgAsstA && it.content.contains("Delayed Thread A") }
        )

        // Verify Thread A and Thread B remain two distinct threads in Room despite having identical prompt "hi"
        val allThreads = realRepo.loadAllThreadsFromRoom()
        assertEquals(setOf(threadA, threadB), allThreads.map { it.conversationId }.toSet())
    }

    // ------------------------------------------------------------------------
    // Test Doubles
    // ------------------------------------------------------------------------

    private class FakeReadAloudDriver : AgentReadAloudDriver {
        val speakCalls = mutableListOf<String>()
        var stopCalls = 0
        var shutdownCalls = 0

        override fun speak(
            utteranceId: String,
            text: String,
            onFinished: () -> Unit,
            onError: (String) -> Unit
        ) {
            speakCalls += text
        }

        override fun stop() {
            stopCalls += 1
        }

        override fun shutdown() {
            shutdownCalls += 1
        }
    }

    private class FakePartBApiService(
        private val nextReserveDeduplicated: Boolean = false
    ) : BaseFakeAgentApiService() {
        val reserveRequests = mutableListOf<AgentLibraryUploadReserveRequest>()
        val completeRequests = mutableListOf<AgentLibraryUploadCompleteRequest>()
        val resolveUploadIds = mutableListOf<String>()
        val rawFeedbackPayloads = mutableListOf<String>()
        var lastStartRequest: AgentStartRequest? = null
        var lastRegenerateRequest: AgentRegenerateRequest? = null

        override suspend fun getHealth(headers: Map<String, String>): Response<AgentHealthResponse> =
            Response.success(AgentHealthResponse(ok = true, status = "ok"))

        override suspend fun getSkills(headers: Map<String, String>): Response<AgentSkillsResponse> =
            Response.success(AgentSkillsResponse(skills = emptyList()))

        override suspend fun startRun(
            request: AgentStartRequest,
            headers: Map<String, String>
        ): Response<AgentRun> {
            lastStartRequest = request
            val run = AgentRun(
                runId = "run_partb_1",
                threadId = "thread_partb_1",
                status = "completed",
                assistantMessageId = "srv_msg_assistant_42",
                structuredResponse = AgentStructuredResponse(
                    summaryText = "Initial answer from backend.",
                    blocks = listOf(AgentUiBlock(id = "b_init", type = "paragraph", text = "Initial answer from backend."))
                )
            )
            return Response.success(run)
        }

        override suspend fun continueRun(
            request: AgentContinueRequest,
            headers: Map<String, String>
        ): Response<AgentRun> = Response.success(AgentRun(runId = request.runId, status = "completed"))

        override suspend fun approveAction(
            request: AgentApproveRequest,
            headers: Map<String, String>
        ): Response<AgentRun> = Response.success(AgentRun(runId = request.runId, status = "completed"))

        override suspend fun cancelRun(
            request: AgentCancelRequest,
            headers: Map<String, String>
        ): Response<AgentRun> = Response.success(AgentRun(runId = request.runId, status = "cancelled"))

        override suspend fun getRunStatus(
            runId: String,
            headers: Map<String, String>
        ): Response<AgentRun> = Response.success(AgentRun(runId = runId, status = "completed"))

        override suspend fun getThreadHistoryStatus(
            threadId: String,
            limit: Int,
            beforeCreatedAt: String?,
            beforeId: String?,
            headers: Map<String, String>
        ): Response<AgentThreadStatusResponse> = Response.success(
            AgentThreadStatusResponse(threadId = threadId, messages = emptyList())
        )

        override suspend fun getAccountThreads(
            threads: Int,
            limit: Int,
            beforeUpdatedAt: String?,
            beforeId: String?,
            headers: Map<String, String>
        ): Response<AgentThreadsListResponse> = Response.success(AgentThreadsListResponse())

        override suspend fun reserveLibraryUpload(
            resource: String,
            request: AgentLibraryUploadReserveRequest,
            headers: Map<String, String>
        ): Response<AgentLibraryUploadReserveResponse> {
            reserveRequests += request
            return if (nextReserveDeduplicated) {
                Response.success(
                    AgentLibraryUploadReserveResponse(
                        deduplicated = true,
                        upload = AgentLibraryUploadItem(
                            uploadId = "up_dedup_999",
                            kind = "photo",
                            fileName = request.fileName,
                            mimeType = request.mimeType,
                            byteSize = request.byteSize,
                            thumbUrl = "https://cdn.example/dedup_thumb.jpg"
                        )
                    )
                )
            } else {
                Response.success(
                    AgentLibraryUploadReserveResponse(
                        deduplicated = false,
                        uploadId = "up_new_101",
                        upload = AgentLibraryUploadItem(
                            uploadId = "up_new_101",
                            kind = "photo",
                            fileName = request.fileName,
                            mimeType = request.mimeType,
                            byteSize = request.byteSize
                        ),
                        fileUpload = AgentLibraryUploadTarget(
                            url = "https://storage.example/put-main-101",
                            method = "PUT",
                            headers = mapOf("Content-Type" to request.mimeType)
                        ),
                        thumbnailUpload = AgentLibraryUploadTarget(
                            url = "https://storage.example/put-thumb-101",
                            method = "PUT",
                            headers = mapOf("Content-Type" to "image/jpeg")
                        )
                    )
                )
            }
        }

        override suspend fun completeLibraryUpload(
            resource: String,
            request: AgentLibraryUploadCompleteRequest,
            headers: Map<String, String>
        ): Response<AgentLibraryUploadCompleteResponse> {
            completeRequests += request
            return Response.success(
                AgentLibraryUploadCompleteResponse(
                    upload = AgentLibraryUploadItem(
                        uploadId = request.uploadId,
                        kind = "photo",
                        fileName = "receipt_1.jpg",
                        mimeType = "image/jpeg",
                        byteSize = 1024L,
                        thumbUrl = "https://cdn.example/thumb_101.jpg",
                        downloadUrl = "https://cdn.example/full_101.jpg"
                    )
                )
            )
        }

        override suspend fun listLibraryUploads(
            resource: String,
            kind: String?,
            query: String?,
            cursor: String?,
            limit: Int?,
            headers: Map<String, String>
        ): Response<AgentLibraryListResponse> {
            val page1 = listOf(
                AgentLibraryUploadItem(
                    uploadId = "lib_photo_1",
                    kind = "photo",
                    fileName = "Chart.png",
                    mimeType = "image/png",
                    byteSize = 55_000L,
                    thumbUrl = "https://cdn.example/lib_photo_1_thumb.jpg",
                    downloadUrl = "https://cdn.example/lib_photo_1.png"
                ),
                AgentLibraryUploadItem(
                    uploadId = "lib_doc_2",
                    kind = "file",
                    fileName = "Q3-Report.pdf",
                    mimeType = "application/pdf",
                    byteSize = 128_000L,
                    downloadUrl = "https://cdn.example/lib_doc_2.pdf"
                )
            )
            val page2 = listOf(
                AgentLibraryUploadItem(
                    uploadId = "lib_photo_3",
                    kind = "photo",
                    fileName = "Receipt.jpg",
                    mimeType = "image/jpeg",
                    byteSize = 31_000L,
                    thumbUrl = "https://cdn.example/lib_photo_3_thumb.jpg"
                )
            )
            return if (cursor == null) {
                Response.success(
                    AgentLibraryListResponse(
                        items = page1,
                        nextCursor = "cursor_page_2",
                        hasMore = true
                    )
                )
            } else {
                Response.success(
                    AgentLibraryListResponse(
                        items = page2,
                        nextCursor = null,
                        hasMore = false
                    )
                )
            }
        }

        override suspend fun resolveLibraryUpload(
            resource: String,
            uploadId: String,
            headers: Map<String, String>
        ): Response<AgentLibrarySingleUploadResponse> {
            resolveUploadIds += uploadId
            val resolvedUrl = if (resolveUploadIds.size == 1) {
                "https://cdn.example/expired-doc-2.pdf"
            } else {
                "https://cdn.example/fresh-doc-2.pdf"
            }
            return Response.success(
                AgentLibrarySingleUploadResponse(
                    upload = AgentLibraryUploadItem(
                        uploadId = uploadId,
                        kind = "file",
                        fileName = "Q3-Report.pdf",
                        mimeType = "application/pdf",
                        byteSize = 2048L,
                        downloadUrl = resolvedUrl
                    )
                )
            )
        }

        override suspend fun submitMessageFeedback(
            body: RequestBody,
            headers: Map<String, String>
        ): Response<AgentFeedbackResponse> {
            val buffer = Buffer()
            body.writeTo(buffer)
            val raw = buffer.readUtf8()
            rawFeedbackPayloads += raw
            val rating = when {
                raw.contains("\"rating\":\"up\"") -> "up"
                raw.contains("\"rating\":\"down\"") -> "down"
                else -> null
            }
            return Response.success(
                AgentFeedbackResponse(ok = true, messageId = "srv_msg_assistant_42", rating = rating)
            )
        }

        override suspend fun regenerateMessage(
            request: AgentRegenerateRequest,
            headers: Map<String, String>
        ): Response<AgentRun> {
            lastRegenerateRequest = request
            return Response.success(
                AgentRun(
                    runId = "run_regen_2",
                    threadId = "thread_partb_1",
                    status = "completed",
                    assistantMessageId = "srv_msg_assistant_43",
                    structuredResponse = AgentStructuredResponse(
                        summaryText = "Regenerated answer from backend.",
                        blocks = listOf(AgentUiBlock(id = "b_regen", type = "paragraph", text = "Regenerated answer from backend."))
                    )
                )
            )
        }
    }
}
