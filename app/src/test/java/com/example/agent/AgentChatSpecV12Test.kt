package com.example.agent

import android.content.Context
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
import com.example.agent.model.AgentArtifactTypedPreviewResponse
import com.example.agent.model.AgentCitationSource
import com.example.agent.model.AgentConversationThread
import com.example.agent.model.AgentDocumentReferenceData
import com.example.agent.model.AgentMessage
import com.example.agent.model.AgentRun
import com.example.agent.model.AgentStartRequest
import com.example.agent.model.AgentThreadMetadata
import com.example.agent.model.AgentThreadStatusResponse
import com.example.agent.network.AgentApiClient
import com.example.agent.repository.AgentRepository
import com.example.agent.ui.AgentArtifactViewerTarget
import com.example.agent.ui.AgentChatsHistoryScreen
import com.example.agent.ui.AgentFullScreenArtifactViewer
import com.example.agent.ui.dexCalcLinkGreen
import com.example.agent.ui.formatChatHistoryTimeLabel
import com.example.agent.ui.resolveSourceLinkPreview
import com.example.data.db.DexCalcDatabase
import com.example.data.preferences.UserSettings
import com.example.data.repository.CalendarRepository
import com.example.data.repository.PlanRepository
import com.example.reminder.AndroidReminderScheduler
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import retrofit2.Response
import java.util.Calendar
import java.util.TimeZone

/**
 * Unit & Robolectric test suite for DexCalc AI Chat Spec v1.2 (Phase 1 & Phase 2).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w412dp-h915dp-xxhdpi")
class AgentChatSpecV12Test {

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
    fun tearDown() {
        db.close()
    }

    private fun buildCoordinator(fakeApi: BaseFakeAgentApiService): Pair<AgentRepository, AgentRunCoordinator> {
        val tokenProvider = ConfigurableAgentSessionTokenProvider(
            initialState = AgentAuthSessionState.AuthenticatedUser(
                userId = "user-v12-test",
                email = "v12@dexcalc.app",
                accessToken = "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9.v12_jwt.sig",
                refreshToken = "refresh_v12",
                expiresAtEpochMillis = System.currentTimeMillis() + 3_600_000L
            ),
            context = context
        )
        val apiClient = AgentApiClient(
            config = AgentConfig(),
            tokenProvider = tokenProvider,
            apiServiceOverride = fakeApi
        )
        val repository = AgentRepository(
            apiClient = apiClient,
            context = context,
            agentChatDao = db.agentChatDao()
        )
        val coordinator = AgentRunCoordinator(
            repository = repository,
            toolExecutor = toolExecutor,
            pollIntervalMillis = 10L
        )
        return repository to coordinator
    }

    @Test
    fun phase1_messagesSortStrictlyBySeqEvenWhenTimestampsAreInverted() {
        val existing = listOf(
            AgentMessage(
                id = "msg_local_1",
                clientMessageId = "client-uuid-1",
                role = "user",
                content = "First question",
                createdAt = 5_000L, // deliberately later timestamp than seq 2
                seq = 1L,
                status = "sending"
            )
        )
        val incoming = listOf(
            AgentMessage(
                id = "server-uuid-2",
                serverMessageId = "server-uuid-2",
                role = "assistant",
                content = "Second reply",
                createdAt = 1_000L, // deliberately earlier timestamp than seq 1
                seq = 2L,
                status = "completed"
            ),
            AgentMessage(
                id = "server-uuid-1",
                serverMessageId = "server-uuid-1",
                clientMessageId = "client-uuid-1",
                role = "user",
                content = "First question",
                createdAt = 2_000L,
                seq = 1L,
                status = "completed"
            )
        )

        val merged = AgentRepository.mergeAndSortThreadMessages(existing, incoming)
        assertEquals("Reconciled user + assistant should produce exactly 2 messages", 2, merged.size)
        assertEquals("seq 1 must appear first regardless of timestamp", 1L, merged[0].seq)
        assertEquals("server-uuid-1", merged[0].serverMessageId)
        assertEquals("client-uuid-1", merged[0].clientMessageId)
        assertEquals("seq 2 must appear second", 2L, merged[1].seq)
        assertEquals("server-uuid-2", merged[1].serverMessageId)
    }

    @Test
    fun phase1_stableUiKeyPreservesIdentityAcrossLocalToServerReconciliation() {
        val localMsg = AgentMessage(
            id = "msg_user_1234",
            clientMessageId = "client-uuid-stable",
            role = "user",
            content = "Hello",
            seq = 1L,
            status = "sending"
        )
        val promotedMsg = localMsg.copy(
            id = "server-msg-999",
            serverMessageId = "server-msg-999",
            status = "completed"
        )

        assertEquals(
            "User message stableUiKey must stay pinned to clientMessageId across promotion",
            localMsg.stableUiKey,
            promotedMsg.stableUiKey
        )
    }

    @Test
    fun phase1_http409RunInProgressIsDistinctFromIdempotencyConflict() = runBlocking {
        val fakeApi = object : BaseFakeAgentApiService() {
            override suspend fun startRun(
                request: AgentStartRequest,
                headers: Map<String, String>
            ): Response<AgentRun> {
                val body = """{"error":{"code":"RUN_IN_PROGRESS","message":"This chat already has a reply in progress."}}"""
                    .toResponseBody("application/json".toMediaType())
                return Response.error(409, body)
            }
        }
        val (_, coordinator) = buildCoordinator(fakeApi)

        coordinator.startRun(prompt = "Second message while active", currentRoute = "home")

        val state = coordinator.state.value
        assertEquals("RUN_IN_PROGRESS", state.errorCode)
        assertTrue(
            state.errorMessage?.contains("progress", ignoreCase = true) == true
        )
    }

    @Test
    fun phase1_openingHistoryThreadLoadsByThreadIdAndNeverSendsStart() = runBlocking {
        var startCalls = 0
        var requestedThreadId: String? = null
        var requestedAfterSeq: Long? = null
        val threadUuid = "11111111-2222-3333-4444-555555555555"

        val fakeApi = object : BaseFakeAgentApiService() {
            override suspend fun startRun(
                request: AgentStartRequest,
                headers: Map<String, String>
            ): Response<AgentRun> {
                startCalls++
                error("startRun must NEVER be called when opening a history thread")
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
                requestedThreadId = threadId
                requestedAfterSeq = afterSeq
                return Response.success(
                    AgentThreadStatusResponse(
                        ok = true,
                        threadId = threadId,
                        thread = AgentThreadMetadata(
                            id = threadId,
                            title = "Mortgage Refinance",
                            lastMessageAtIso = "2026-11-28T10:00:00Z"
                        ),
                        messages = listOf(
                            AgentMessage(
                                id = "srv-m1",
                                serverMessageId = "srv-m1",
                                seq = 1L,
                                role = "user",
                                content = "Compare 15 vs 30 year mortgage",
                                status = "completed",
                                createdAt = 1_764_323_940_000L
                            ),
                            AgentMessage(
                                id = "srv-m2",
                                serverMessageId = "srv-m2",
                                seq = 2L,
                                role = "assistant",
                                content = "A 15-year mortgage saves significant interest.",
                                status = "completed",
                                createdAt = 1_764_324_000_000L
                            )
                        )
                    )
                )
            }
        }

        val (_, coordinator) = buildCoordinator(fakeApi)
        coordinator.openAndSyncConversationThread(threadUuid)

        assertEquals("Opening a history thread must NEVER invoke /start", 0, startCalls)
        assertEquals(threadUuid, requestedThreadId)
        assertEquals("Initial uncached open passes explicit afterSeq=0", 0L, requestedAfterSeq)
        assertEquals(2, coordinator.state.value.messages.size)
        assertEquals(1L, coordinator.state.value.messages[0].seq)
        assertEquals(2L, coordinator.state.value.messages[1].seq)

        // Second open of the cached thread must request incremental delta with afterSeq = 2
        coordinator.openAndSyncConversationThread(threadUuid)
        assertEquals("Re-opening a cached thread must never invoke /start", 0, startCalls)
        assertEquals("Re-opening a cached thread must send incremental afterSeq", 2L, requestedAfterSeq)
    }

    @Test
    fun phase1_greenLinkStyleAndSourceSheetPreviewResolution() {
        val green = dexCalcLinkGreen()
        assertTrue("Link accent must be green-dominant, not blue", green.green > green.blue)

        val citations = listOf(
            AgentCitationSource(
                id = "c1",
                title = "Federal Reserve Mortgage Rates",
                url = "https://www.federalreserve.gov/rates",
                domain = "federalreserve.gov"
            )
        )
        val preview = resolveSourceLinkPreview(
            url = "https://www.federalreserve.gov/rates",
            linkLabel = "Fed rates",
            citations = citations
        )
        assertEquals("Federal Reserve Mortgage Rates", preview.title)
        assertEquals("federalreserve.gov", preview.domain)
        assertEquals("https://www.federalreserve.gov/rates", preview.url)
    }

    @Test
    fun phase2_chatHistoryTimeLabelFormattingCoversAllBuckets() {
        val cal = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            set(2026, Calendar.NOVEMBER, 28, 12, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val now = cal.timeInMillis

        assertEquals("Just now", formatChatHistoryTimeLabel(now - 20_000L, now))
        assertEquals("1 minute ago", formatChatHistoryTimeLabel(now - 65_000L, now))
        assertEquals("14 minutes ago", formatChatHistoryTimeLabel(now - 14 * 60_000L, now))
        assertEquals("1 hour ago", formatChatHistoryTimeLabel(now - 3_700_000L, now))
        assertEquals("5 hours ago", formatChatHistoryTimeLabel(now - 5 * 3_600_000L, now))
        assertEquals("1 day ago", formatChatHistoryTimeLabel(now - 26 * 3_600_000L, now))
        assertEquals("5 days ago", formatChatHistoryTimeLabel(now - 5 * 86_400_000L, now))

        val olderCal = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            set(2026, Calendar.NOVEMBER, 18, 12, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }
        assertEquals("Nov 18, 2026", formatChatHistoryTimeLabel(olderCal.timeInMillis, now))
    }

    @Test
    fun phase2_typedPreviewResponseParsesAllArtifactTypesTolerantly() {
        val adapter = moshi.adapter(AgentArtifactTypedPreviewResponse::class.java)
        val payloads = listOf(
            """{"artifactId":"a1","previewType":"pdf","title":"Report","fileName":"report.pdf","mimeType":"application/pdf","pageCount":4,"downloadUrl":"https://dexcalc.app/a1.pdf","unknownFutureField":true}""",
            """{"artifactId":"a2","previewType":"markdown","title":"Notes","markdown":"# Heading\nBody"}""",
            """{"artifactId":"a3","previewType":"table","title":"Budget","sheets":[{"name":"Sheet1","headers":["Item","Cost"],"rows":[["Rent","1800"]],"totalRows":1,"truncated":false}]}""",
            """{"artifactId":"a4","previewType":"slides","title":"Deck","slideCount":2,"slides":[{"index":0,"title":"Intro","bullets":["Point 1"]}]}""",
            """{"artifactId":"a5","previewType":"website","title":"Site","previewUrl":"https://sandbox.dexcalc.app/p/a5"}""",
            """{"artifactId":"a6","previewType":"code","title":"Data","language":"json","text":"{\"ok\":true}"}""",
            """{"artifactId":"a7","previewType":"image","title":"Chart","imageUrl":"https://dexcalc.app/a7.png"}"""
        )

        payloads.forEach { json ->
            val parsed = adapter.fromJson(json)
            assertNotNull("Typed preview payload should parse cleanly: $json", parsed)
            assertFalse(parsed!!.effectivePreviewType.isBlank())
        }
    }

    @Test
    fun phase2_chatsHistoryScreenRendersFlatRowsAndOpensByThreadId() {
        var selectedId: String? = null
        var newChatClicked = false
        val threads = listOf(
            AgentConversationThread(
                conversationId = "thread-abc",
                title = "AI calculator integration rendering sync",
                subtitle = "SHOULD_NOT_BE_RENDERED_IN_V12",
                updatedAt = System.currentTimeMillis() - 5 * 3_600_000L
            )
        )

        composeTestRule.setContent {
            AgentChatsHistoryScreen(
                threads = threads,
                onBackClick = {},
                onSelectThread = { selectedId = it },
                onNewChatClick = { newChatClicked = true }
            )
        }

        composeTestRule.onNodeWithText("Chats").assertIsDisplayed()
        composeTestRule.onNodeWithText("AI calculator integration rendering sync").assertIsDisplayed()
        composeTestRule.onNodeWithText("5 hours ago").assertIsDisplayed()
        // Spec v1.2 §3.3: no response preview text on history rows
        composeTestRule.onNodeWithText("SHOULD_NOT_BE_RENDERED_IN_V12").assertDoesNotExist()

        composeTestRule.onNodeWithTag("agent_history_row_thread-abc").performClick()
        assertEquals("thread-abc", selectedId)

        composeTestRule.onNodeWithTag("agent_chats_new_chat_btn").performClick()
        assertTrue(newChatClicked)
    }

    @Test
    fun phase2_fullScreenArtifactViewerFloatingPencilTriggersAskAiToChange() {
        var attachedRef: AgentDocumentReferenceData? = null
        val target = AgentArtifactViewerTarget(
            artifactId = "art-99",
            title = "Q4 Budget Summary",
            fileName = "q4_budget.md",
            mimeType = "text/markdown",
            format = "md",
            inlineContent = "# Q4 Summary\nTotal savings: $12,400."
        )

        composeTestRule.setContent {
            AgentFullScreenArtifactViewer(
                target = target,
                artifactRepository = null,
                onDismiss = {},
                onAskAiToChange = { attachedRef = it }
            )
        }

        composeTestRule.onNodeWithTag("agent_full_screen_artifact_viewer").assertIsDisplayed()
        composeTestRule.onNodeWithTag("artifact_viewer_ask_ai_fab").assertIsDisplayed().performClick()

        assertNotNull(attachedRef)
        assertEquals("art-99", attachedRef?.artifactId)
        assertEquals("Q4 Budget Summary", attachedRef?.title)
    }
}
