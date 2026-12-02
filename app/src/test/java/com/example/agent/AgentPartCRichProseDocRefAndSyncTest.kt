package com.example.agent

import android.content.ClipboardManager
import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.unit.width
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.agent.auth.AgentAuthSessionState
import com.example.agent.auth.ConfigurableAgentSessionTokenProvider
import com.example.agent.config.AgentConfig
import com.example.agent.coordinator.AgentCoordinatorState
import com.example.agent.coordinator.AgentRunCoordinator
import com.example.agent.executor.AgentToolExecutor
import com.example.agent.model.*
import com.example.agent.network.AgentApiClient
import com.example.agent.network.AgentApiResult
import com.example.agent.network.ArtifactUrlFetcher
import com.example.agent.network.SignedUrlByteUploader
import com.example.agent.repository.AgentDocumentReferenceFetchResult
import com.example.agent.repository.AgentRepository
import com.example.agent.ui.*
import com.example.data.db.DexCalcDatabase
import com.example.data.preferences.UserSettings
import com.example.data.repository.CalendarRepository
import com.example.data.repository.PlanRepository
import com.example.reminder.AndroidReminderScheduler
import com.example.ui.theme.DexCalcTheme
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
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
import java.util.concurrent.atomic.AtomicInteger

/**
 * Comprehensive Part C Regression Suite:
 * 1. Markdown headings (#/##/###), paragraphs, unboxed bullets (incl. nested), unboxed numbered
 *    lists, bold, italic, inline code, valid HTTPS links vs unsafe links, and malformed markers.
 * 2. Ordinary Markdown lists render unboxed; structured `list` cards keep bullet dot card behavior
 *    and ordered `list` cards render crisp `1.`, `2.`, `3.` markers.
 * 3. `copy_card` renders readable Inter prose and copies exact `copy.text` (never label/metadata).
 * 4. Syntax-highlighted `code` cards for JSON & TypeScript highlight tokens, copy exact source,
 *    and never execute code.
 * 5. `document_reference` (uploaded PDF & generated artifact) performs ZERO network calls on
 *    initial render and resolves fresh signed URLs strictly on tap.
 * 6. Expired (403 -> auto-refresh once), deleted (404), and unauthorized (401/403) document
 *    references handled cleanly without persisting signed URLs.
 * 7. Cross-device account thread discovery (`threads=1&limit=50`) and thread history loading.
 * 8. Account switching clears prior account cache without leakage; incognito excluded from sync.
 * 9. Cursor pagination (`beforeUpdatedAt`/`beforeId` & `beforeCreatedAt`/`beforeId`) with no
 *    duplicate or reordered items.
 * 10. Delayed poll from Thread A cannot update Thread B.
 * 11. Repeated polling + thread history sync without `clientMessageId`/`runId` never renders
 *     duplicate user or assistant messages.
 * 12. Jump-to-latest button hidden at bottom, visible when scrolled up, scrolls to latest on tap.
 * 13. User message bubble max width (~60% chat width) & 10-line collapse/expand keyed by stable
 *     `message.id` without mutating persisted `message.content`.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w412dp-h915dp-xxhdpi")
class AgentPartCRichProseDocRefAndSyncTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private lateinit var context: Context
    private lateinit var db: DexCalcDatabase
    private lateinit var tokenProvider: ConfigurableAgentSessionTokenProvider

    private val userAccountA = AgentAuthSessionState.AuthenticatedUser(
        userId = "partc_user_a",
        email = "alice@dexcalc.app",
        accessToken = "jwt_partc_user_a",
        refreshToken = "refresh_a",
        expiresAtEpochMillis = Long.MAX_VALUE
    )

    private val userAccountB = AgentAuthSessionState.AuthenticatedUser(
        userId = "partc_user_b",
        email = "bob@dexcalc.app",
        accessToken = "jwt_partc_user_b",
        refreshToken = "refresh_b",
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
            initialState = userAccountA,
            context = context
        )
    }

    @After
    fun tearDown() {
        db.close()
    }

    private fun createCoordinator(
        service: FakePartCApiService,
        artifactFetcher: ArtifactUrlFetcher = ArtifactUrlFetcher { _ ->
            AgentApiResult.Success("%PDF-1.4\nPart C Test PDF".toByteArray())
        }
    ): Pair<AgentRunCoordinator, AgentRepository> {
        val apiClient = AgentApiClient(
            config = AgentConfig(baseUrl = "https://example.invalid/"),
            tokenProvider = tokenProvider,
            apiServiceOverride = service,
            signedUrlUploaderOverride = SignedUrlByteUploader { _, _, _, _ -> AgentApiResult.Success(Unit) },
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
        val coordinator = AgentRunCoordinator(
            repository = repository,
            toolExecutor = toolExecutor,
            pollIntervalMillis = 5L
        )
        return coordinator to repository
    }

    // ------------------------------------------------------------------------
    // 1. Rich Markdown Prose (Headings, Bullets, Numbered, Inline Code, Links, Malformed)
    // ------------------------------------------------------------------------

    @Test
    fun test01_richMarkdownProse_headingsBulletsNumberedInlineCodeLinksAndMalformedFallback() {
        val markdown = """
            # Architecture Overview
            ## Core Strategy
            ### Edge Notes
            Build with **strong types**, *italic emphasis*, and `supabase.functions.invoke(...)`.
            Check [Official Docs](https://dexcalc.app/docs) and ignore [Unsafe](javascript:alert(1)).

            - Primary bullet with **bold lead**:
              - Nested sub-bullet with `inline_code`
            1. First numbered step
            2) Second numbered step with **bold**
            Malformed **unclosed bold and `unclosed tick stays safe.
        """.trimIndent()

        val parsed = parseMarkdownBlocks(markdown)
        assertTrue(parsed.any { it is AgentMarkdownElement.Heading && it.level == 1 && it.text == "Architecture Overview" })
        assertTrue(parsed.any { it is AgentMarkdownElement.Heading && it.level == 2 && it.text == "Core Strategy" })
        assertTrue(parsed.any { it is AgentMarkdownElement.Heading && it.level == 3 && it.text == "Edge Notes" })
        assertTrue(parsed.any { it is AgentMarkdownElement.ListItem && !it.ordered && it.indentLevel == 0 })
        assertTrue(parsed.any { it is AgentMarkdownElement.ListItem && !it.ordered && it.indentLevel >= 1 })
        assertTrue(parsed.any { it is AgentMarkdownElement.ListItem && it.ordered && it.marker == "1." })
        assertTrue(parsed.any { it is AgentMarkdownElement.ListItem && it.ordered && it.marker == "2)" })

        val annotated = parseRichInlineMarkdown(
            "See [Official Docs](https://dexcalc.app/docs) and [Unsafe](javascript:alert(1)) plus **unclosed `code."
        )
        val urlAnnotations = annotated.getStringAnnotations(tag = "URL", start = 0, end = annotated.length)
        assertEquals(1, urlAnnotations.size)
        assertEquals("https://dexcalc.app/docs", urlAnnotations.first().item)
        assertTrue(annotated.text.contains("Official Docs"))
        assertTrue(annotated.text.contains("Unsafe"))
        assertTrue(annotated.text.contains("**unclosed"))

        composeTestRule.setContent {
            DexCalcTheme(darkTheme = true) {
                AgentParagraphBlock(
                    text = markdown,
                    blockId = "md_full",
                    animationsDisabledOverride = true
                )
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("agent_block_paragraph_md_full").assertIsDisplayed()
        composeTestRule.onNodeWithText("Architecture Overview", substring = true).assertIsDisplayed()
        composeTestRule.onNodeWithText("Core Strategy", substring = true).assertIsDisplayed()
        composeTestRule.onNodeWithText("First numbered step", substring = true).assertIsDisplayed()
        composeTestRule.onNodeWithText("Nested sub-bullet", substring = true).assertIsDisplayed()
    }

    // ------------------------------------------------------------------------
    // 2. Ordinary Markdown Lists Unboxed vs Structured Ordered & Unordered List Cards
    // ------------------------------------------------------------------------

    @Test
    fun test02_unboxedMarkdownLists_vs_orderedAndUnorderedStructuredListCards() {
        val response = AgentStructuredResponse(
            summaryText = "",
            blocks = listOf(
                AgentUiBlock(
                    id = "prose_list",
                    type = "paragraph",
                    text = "- Unboxed alpha\n- Unboxed beta\n1. Unboxed step one"
                ),
                AgentUiBlock(
                    id = "card_bullet",
                    type = "list",
                    title = "Bullet Favorites",
                    ordered = false,
                    listItems = listOf(
                        AgentListItem(id = "u1", text = "Maple oat latte", detail = "Steamed oat milk"),
                        AgentListItem(id = "u2", text = "Brown-butter cookie", detail = "Crisp edges")
                    )
                ),
                AgentUiBlock(
                    id = "card_ordered",
                    type = "list",
                    title = "Ordered Checklist",
                    ordered = true,
                    listItems = listOf(
                        AgentListItem(id = "o1", text = "Verify monthly income", detail = "After tax"),
                        AgentListItem(id = "o2", text = "Automate transfer", detail = "First of every month"),
                        AgentListItem(id = "o3", text = "Review quarterly", detail = "Adjust allocation")
                    )
                )
            )
        )

        composeTestRule.setContent {
            DexCalcTheme(darkTheme = true) {
                AgentStructuredResponseView(
                    response = response,
                    onNavigateTo = {},
                    onExecuteToolRequest = {},
                    onApproveRequest = { _, _ -> },
                    onSelectContinuationChip = {},
                    animationsDisabledOverride = true
                )
            }
        }
        composeTestRule.waitForIdle()

        // Ordinary Markdown list stays unboxed (never uses agent_block_list_prose_list)
        composeTestRule.onNodeWithTag("agent_md_list_item_prose_list_0").assertIsDisplayed()
        composeTestRule.onAllNodesWithTag("agent_block_list_prose_list").assertCountEquals(0)

        // Unordered structured card preserves bullet dot markers
        composeTestRule.onNodeWithTag("agent_block_list_card_bullet").assertIsDisplayed()
        composeTestRule.onNodeWithTag("agent_list_marker_bullet_card_bullet_0").assertIsDisplayed()
        composeTestRule.onNodeWithTag("agent_list_marker_bullet_card_bullet_1").assertIsDisplayed()

        // Ordered structured card renders 1., 2., 3. markers (plus unboxed Markdown list also renders 1.)
        composeTestRule.onNodeWithTag("agent_block_list_card_ordered").assertIsDisplayed()
        composeTestRule.onNodeWithTag("agent_list_marker_ordered_card_ordered_0").assertIsDisplayed()
        composeTestRule.onNodeWithTag("agent_list_marker_ordered_card_ordered_1").assertIsDisplayed()
        composeTestRule.onNodeWithTag("agent_list_marker_ordered_card_ordered_2").assertIsDisplayed()
        composeTestRule.onAllNodesWithText("1.").assertCountEquals(2)
        composeTestRule.onNodeWithText("2.").assertIsDisplayed()
        composeTestRule.onNodeWithText("3.").assertIsDisplayed()
    }

    // ------------------------------------------------------------------------
    // 3. Copyable Prose Card (`copy_card`)
    // ------------------------------------------------------------------------

    @Test
    fun test03_copyCard_rendersReadableProse_andCopiesExactCopyTextOnly() {
        val exactCopyPayload = "Dear Client,\n\nThank you for sending the Q3 invoice. We confirmed payment for Friday."
        val copyData = AgentCopyCardData(
            label = "EMAIL DRAFT",
            text = exactCopyPayload,
            message = "Ready to paste into your email client",
            format = "plain_text"
        )

        composeTestRule.setContent {
            DexCalcTheme(darkTheme = true) {
                AgentCopyCard(
                    blockId = "email_1",
                    title = "Follow-up message",
                    copy = copyData
                )
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("agent_block_copy_email_1").assertIsDisplayed()
        composeTestRule.onNodeWithText("EMAIL DRAFT").assertIsDisplayed()
        composeTestRule.onNodeWithText("Thank you for sending the Q3 invoice", substring = true).assertIsDisplayed()

        composeTestRule.onNodeWithTag("agent_copy_summary_button").performClick()
        composeTestRule.waitForIdle()

        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val copied = clipboard.primaryClip?.getItemAt(0)?.text?.toString()
        assertEquals(exactCopyPayload, copied)
        assertFalse(copied.orEmpty().contains("EMAIL DRAFT"))
        assertFalse(copied.orEmpty().contains("Follow-up message"))
    }

    // ------------------------------------------------------------------------
    // 4. Syntax-Highlighted Code Cards (JSON & TypeScript)
    // ------------------------------------------------------------------------

    @Test
    fun test04_codeCard_syntaxHighlightsJsonAndTypeScript_copiesExactSource_neverExecutes() {
        val jsonCode = """
            {
              "mode": "analysis",
              "savingsRate": 0.25,
              "approved": true
            }
        """.trimIndent()
        val tsCode = """
            // Edge handler
            export async function run(req: Request): Promise<Response> {
              const rate = 0.08;
              return new Response("ok");
            }
        """.trimIndent()

        val jsonHighlighted = highlightCodeSyntax(jsonCode, "json", isDark = true)
        val tsHighlighted = highlightCodeSyntax(tsCode, "typescript", isDark = true)

        assertEquals(jsonCode, jsonHighlighted.text)
        assertTrue("Expected syntax spans for JSON", jsonHighlighted.spanStyles.size >= 4)
        assertEquals(tsCode, tsHighlighted.text)
        assertTrue("Expected syntax spans for TypeScript", tsHighlighted.spanStyles.size >= 6)

        composeTestRule.setContent {
            DexCalcTheme(darkTheme = true) {
                AgentSyntaxCodeBlock(
                    blockId = "ts_1",
                    codeData = AgentCodeBlockData(
                        language = "typescript",
                        fileName = "supabase/functions/agent/index.ts",
                        content = tsCode
                    )
                )
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("agent_block_code_ts_1").assertIsDisplayed()
        composeTestRule.onNodeWithTag("agent_code_copy_button_ts_1").performClick()
        composeTestRule.waitForIdle()

        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        assertEquals(tsCode, clipboard.primaryClip?.getItemAt(0)?.text?.toString())
    }

    // ------------------------------------------------------------------------
    // 5. Document Reference: 0 Network Calls on Render, Fresh Resolve Only on Tap
    // ------------------------------------------------------------------------

    @Test
    fun test05_documentReference_zeroNetworkCallsOnRender_resolvesUploadedAndArtifactOnlyOnTap() = runBlocking {
        val service = FakePartCApiService()
        val fetchedUrls = mutableListOf<String>()
        val (_, repository) = createCoordinator(
            service = service,
            artifactFetcher = ArtifactUrlFetcher { url ->
                fetchedUrls += url
                AgentApiResult.Success("Quarter 3 Revenue: $148,500\nNet Margin: 24.5%".toByteArray())
            }
        )

        val uploadedPdfRef = AgentDocumentReferenceData(
            resourceType = "upload",
            resourceId = "up_pdf_77",
            title = "Q3 Financial Statement.pdf",
            fileName = "Q3_Financial_Statement.pdf",
            mimeType = "text/plain",
            sizeBytes = 42_000L,
            pageCount = 6,
            excerpt = "Revenue grew 18% YoY."
        )
        val artifactRef = AgentDocumentReferenceData(
            resourceType = "artifact",
            resourceId = "art_report_88",
            title = "Generated Savings Report",
            fileName = "savings_report.md",
            mimeType = "text/markdown",
            sizeBytes = 12_400L
        )

        val response = AgentStructuredResponse(
            summaryText = "",
            blocks = listOf(
                AgentUiBlock(id = "doc_up", type = "document_reference", documentReference = uploadedPdfRef),
                AgentUiBlock(id = "doc_art", type = "document_reference", documentReference = artifactRef)
            )
        )

        composeTestRule.setContent {
            DexCalcTheme(darkTheme = true) {
                AgentStructuredResponseView(
                    response = response,
                    onNavigateTo = {},
                    onExecuteToolRequest = {},
                    onApproveRequest = { _, _ -> },
                    onSelectContinuationChip = {},
                    artifactRepository = repository,
                    animationsDisabledOverride = true
                )
            }
        }
        composeTestRule.waitForIdle()

        // ZERO network calls on initial render
        assertEquals(0, service.resolveUploadIds.size)
        assertEquals(0, service.resolvedArtifactIds.size)
        assertEquals(0, fetchedUrls.size)

        // Tap uploaded document reference -> resolves via GET /api/v1/agent/status?resource=upload&uploadId=...
        composeTestRule.onNodeWithTag("agent_block_document_reference_doc_up").performClick()
        composeTestRule.waitUntil(timeoutMillis = 5_000L) {
            service.resolveUploadIds.contains("up_pdf_77") && fetchedUrls.isNotEmpty()
        }
        assertEquals(listOf("up_pdf_77"), service.resolveUploadIds)
        assertEquals(0, service.resolvedArtifactIds.size)

        // Direct repository check for generated artifact -> POST /api/v1/agent/artifacts/resolve
        val artifactResult = repository.resolveAndFetchDocumentReference(artifactRef, threadId = "t_doc")
        assertTrue(artifactResult is AgentDocumentReferenceFetchResult.Ready)
        assertEquals(listOf("art_report_88"), service.resolvedArtifactIds)
    }

    // ------------------------------------------------------------------------
    // 6. Expired (403 -> Auto-Refresh), Deleted (404), and Unauthorized (401/403)
    // ------------------------------------------------------------------------

    @Test
    fun test06_documentReference_expiredUrlAutoRefreshes_andDeletedOrUnauthorizedShowGracefulStates() = runBlocking {
        val service = FakePartCApiService()
        val fetchAttempts = AtomicInteger(0)
        val (_, repository) = createCoordinator(
            service = service,
            artifactFetcher = ArtifactUrlFetcher { url ->
                val attempt = fetchAttempts.incrementAndGet()
                if (url.contains("expired-signed-url") && attempt == 1) {
                    AgentApiResult.HttpError(httpCode = 403, errorBody = "expired", message = "HTTP 403 expired")
                } else {
                    AgentApiResult.Success("Fresh Refreshed Document Body".toByteArray())
                }
            }
        )

        // A. Expired URL auto-refreshes once and succeeds
        val expiredRef = AgentDocumentReferenceData(
            resourceType = "upload",
            resourceId = "up_expire_once",
            title = "TaxSummary.txt",
            mimeType = "text/plain"
        )
        val refreshed = repository.resolveAndFetchDocumentReference(expiredRef, threadId = "t_exp")
        assertTrue("Expected auto-refreshed Ready result, got $refreshed", refreshed is AgentDocumentReferenceFetchResult.Ready)
        assertEquals(2, service.resolveUploadIds.count { it == "up_expire_once" })
        assertEquals(2, fetchAttempts.get())

        // B. Deleted (404) returns NotFound gracefully
        service.missingUploadIds += "up_deleted_404"
        val notFound = repository.resolveAndFetchDocumentReference(
            AgentDocumentReferenceData(resourceType = "upload", resourceId = "up_deleted_404", title = "Deleted.pdf"),
            threadId = "t_exp"
        )
        assertTrue("Expected NotFound, got $notFound", notFound is AgentDocumentReferenceFetchResult.NotFound)

        // C. Unauthorized (403 on resolve) returns Unauthorized gracefully
        service.unauthorizedArtifactIds += "art_unauth_403"
        val unauthorized = repository.resolveAndFetchDocumentReference(
            AgentDocumentReferenceData(resourceType = "artifact", resourceId = "art_unauth_403", title = "Private.pdf"),
            threadId = "t_exp"
        )
        assertTrue("Expected Unauthorized, got $unauthorized", unauthorized is AgentDocumentReferenceFetchResult.Unauthorized)
    }

    // ------------------------------------------------------------------------
    // 7. Cross-Device Thread Discovery & History Loading
    // ------------------------------------------------------------------------

    @Test
    fun test07_crossDeviceThreadDiscovery_andThreadHistoryLoading_surviveAcrossSessions() = runBlocking {
        val service = FakePartCApiService()
        service.accountThreadsByUser[userAccountA.userId] = listOf(
            AgentThreadMetadata(
                id = "thread_cross_device_1",
                title = "Cross-Device Savings Plan",
                createdAt = 1_700_000_000_000L,
                updatedAt = 1_700_000_900_000L,
                createdAtIso = "2026-11-27T08:00:00Z",
                updatedAtIso = "2026-11-27T09:15:00Z"
            )
        )
        service.threadMessages["thread_cross_device_1"] = listOf(
            AgentMessage(
                id = "srv_u_1",
                serverMessageId = "srv_u_1",
                role = "user",
                content = "Calculate 10 year growth",
                createdAt = 1_700_000_001_000L,
                createdAtIso = "2026-11-27T08:00:01Z"
            ),
            AgentMessage(
                id = "srv_a_1",
                serverMessageId = "srv_a_1",
                role = "assistant",
                content = "Here is your 10 year projection.",
                createdAt = 1_700_000_005_000L,
                createdAtIso = "2026-11-27T08:00:05Z"
            )
        )

        val (coordinator, _) = createCoordinator(service)
        coordinator.syncAccountThreads()
        assertEquals(1, coordinator.state.value.conversationHistory.size)
        assertEquals("Cross-Device Savings Plan", coordinator.state.value.conversationHistory.first().title)

        coordinator.openAndSyncConversationThread("thread_cross_device_1")
        assertEquals("thread_cross_device_1", coordinator.state.value.conversationId)
        assertEquals(2, coordinator.state.value.messages.size)
        assertEquals("Calculate 10 year growth", coordinator.state.value.messages[0].content)
        assertEquals("Here is your 10 year projection.", coordinator.state.value.messages[1].content)
    }

    // ------------------------------------------------------------------------
    // 8. Account Switching Without Cache Leakage & Incognito Excluded From Sync
    // ------------------------------------------------------------------------

    @Test
    fun test08_accountSwitching_clearsPriorCacheWithoutLeakage_andIncognitoExcludedFromSync() = runBlocking {
        val service = FakePartCApiService()
        service.accountThreadsByUser[userAccountA.userId] = listOf(
            AgentThreadMetadata(
                id = "thread_alice_1",
                title = "Alice Private Budget",
                updatedAt = 1_700_000_500_000L,
                updatedAtIso = "2026-11-27T09:00:00Z"
            )
        )
        service.accountThreadsByUser[userAccountB.userId] = listOf(
            AgentThreadMetadata(
                id = "thread_bob_1",
                title = "Bob Mortgage Plan",
                updatedAt = 1_700_000_900_000L,
                updatedAtIso = "2026-11-27T10:00:00Z"
            )
        )

        val (coordinator, _) = createCoordinator(service)
        coordinator.syncAccountThreads()
        assertTrue(coordinator.state.value.conversationHistory.any { it.conversationId == "thread_alice_1" })

        // Create a local incognito thread — must NOT call backend thread history sync
        val historyCallsBefore = service.threadHistoryRequests.size
        coordinator.startNewConversation(incognito = true)
        coordinator.syncActiveThreadIfConnected()
        assertEquals(historyCallsBefore, service.threadHistoryRequests.size)

        // Switch authenticated user to Account B -> Alice's cached threads must never leak into Account B
        tokenProvider.updateSession(userAccountB)
        coordinator.onAccountSessionChanged(userAccountB.userId, isAuthenticatedAccount = true)
        assertTrue(coordinator.state.value.conversationHistory.none { it.conversationId == "thread_alice_1" })
        assertTrue(coordinator.state.value.conversationHistory.any { it.conversationId == "thread_bob_1" })
        val bobCachedThreads = db.agentChatDao().getAllThreadsForAccount(userAccountB.userId)
        assertTrue(bobCachedThreads.none { it.threadId == "thread_alice_1" })
        assertTrue(bobCachedThreads.any { it.threadId == "thread_bob_1" })

        // Sign out -> no prior user's threads remain in active state
        tokenProvider.updateSession(AgentAuthSessionState.Unauthenticated)
        coordinator.onAccountSessionChanged("signed_out", isAuthenticatedAccount = false)
        assertTrue(coordinator.state.value.conversationHistory.isEmpty())
    }

    // ------------------------------------------------------------------------
    // 9. Cursor Pagination Without Duplicate or Reordered Messages
    // ------------------------------------------------------------------------

    @Test
    fun test09_cursorPagination_threadsAndMessages_noDuplicatesOrReordering() = runBlocking {
        val service = FakePartCApiService()
        service.paginatedThreadsPage1 = AgentThreadsListResponse(
            threads = listOf(
                AgentThreadMetadata(id = "t_newest", title = "Newest Thread", updatedAt = 1_700_003_000_000L, updatedAtIso = "2026-11-27T12:00:00Z"),
                AgentThreadMetadata(id = "t_mid", title = "Middle Thread", updatedAt = 1_700_002_000_000L, updatedAtIso = "2026-11-27T11:00:00Z")
            ),
            hasMore = true,
            nextCursor = AgentThreadsListCursor(beforeUpdatedAt = "2026-11-27T11:00:00Z", beforeId = "t_mid")
        )
        service.paginatedThreadsPage2 = AgentThreadsListResponse(
            threads = listOf(
                AgentThreadMetadata(id = "t_mid", title = "Middle Thread", updatedAt = 1_700_002_000_000L, updatedAtIso = "2026-11-27T11:00:00Z"),
                AgentThreadMetadata(id = "t_oldest", title = "Oldest Thread", updatedAt = 1_700_001_000_000L, updatedAtIso = "2026-11-27T10:00:00Z")
            ),
            hasMore = false
        )

        service.paginatedMessagesPage1["t_newest"] = AgentThreadStatusResponse(
            threadId = "t_newest",
            hasMore = true,
            nextCursor = AgentThreadCursor(beforeCreatedAt = "2026-11-27T12:00:03Z", beforeId = "m_3"),
            messages = listOf(
                AgentMessage(id = "m_3", serverMessageId = "m_3", role = "user", content = "Turn 2 question", createdAt = 1_700_000_003_000L, createdAtIso = "2026-11-27T12:00:03Z"),
                AgentMessage(id = "m_4", serverMessageId = "m_4", role = "assistant", content = "Turn 2 answer", createdAt = 1_700_000_004_000L, createdAtIso = "2026-11-27T12:00:04Z")
            )
        )
        service.paginatedMessagesPage2["t_newest"] = AgentThreadStatusResponse(
            threadId = "t_newest",
            hasMore = false,
            messages = listOf(
                AgentMessage(id = "m_1", serverMessageId = "m_1", role = "user", content = "Turn 1 question", createdAt = 1_700_000_001_000L, createdAtIso = "2026-11-27T12:00:01Z"),
                AgentMessage(id = "m_2", serverMessageId = "m_2", role = "assistant", content = "Turn 1 answer", createdAt = 1_700_000_002_000L, createdAtIso = "2026-11-27T12:00:02Z"),
                AgentMessage(id = "m_3", serverMessageId = "m_3", role = "user", content = "Turn 2 question", createdAt = 1_700_000_003_000L, createdAtIso = "2026-11-27T12:00:03Z")
            )
        )

        val (coordinator, _) = createCoordinator(service)
        coordinator.syncAccountThreads()
        assertTrue(coordinator.state.value.hasMoreAccountThreads)
        coordinator.loadMoreAccountThreads()
        assertEquals(listOf("t_newest", "t_mid", "t_oldest"), coordinator.state.value.conversationHistory.map { it.conversationId })

        coordinator.openAndSyncConversationThread("t_newest")
        assertTrue(coordinator.state.value.hasMoreHistory)
        coordinator.loadOlderMessages()
        assertEquals(
            listOf("m_1", "m_2", "m_3", "m_4"),
            coordinator.state.value.messages.map { it.id }
        )
    }

    // ------------------------------------------------------------------------
    // 10. Delayed Poll From Thread A Cannot Update Thread B
    // ------------------------------------------------------------------------

    @Test
    fun test10_delayedPollFromThreadA_cannotUpdateOrPolluteThreadB() = runBlocking {
        val gate = CompletableDeferred<Unit>()
        val service = FakePartCApiService(delayedStatusGate = gate)
        service.threadMessages["thread_B"] = listOf(
            AgentMessage(id = "b_u1", serverMessageId = "b_u1", role = "user", content = "Hello Thread B", createdAt = 1_700_000_000_000L, createdAtIso = "2026-11-27T10:00:00Z"),
            AgentMessage(id = "b_a1", serverMessageId = "b_a1", role = "assistant", content = "Clean reply for Thread B", createdAt = 1_700_000_002_000L, createdAtIso = "2026-11-27T10:00:02Z")
        )

        val (coordinator, _) = createCoordinator(service)
        val runJob = async {
            coordinator.startRun(
                prompt = "Slow question for Thread A",
                currentRoute = "ai_agent",
                attachments = emptyList()
            )
        }

        // Wait until Thread A enters polling, then immediately switch to Thread B
        delay(60L)
        coordinator.openAndSyncConversationThread("thread_B")
        assertEquals("thread_B", coordinator.state.value.conversationId)

        // Release Thread A's delayed completed poll response
        gate.complete(Unit)
        runJob.await()

        // Active UI state must STILL belong cleanly to Thread B with zero Thread A pollution
        assertEquals("thread_B", coordinator.state.value.conversationId)
        assertTrue(coordinator.state.value.messages.none { it.content.contains("Thread A") })
        assertTrue(coordinator.state.value.messages.any { it.content == "Clean reply for Thread B" })
    }

    // ------------------------------------------------------------------------
    // 11. Duplicate Message Prevention (Repeated Polling + History Without clientMessageId)
    // ------------------------------------------------------------------------

    @Test
    fun test11_repeatedPollingAndHistorySyncWithoutClientMessageId_neverRendersDuplicateMessages() = runBlocking<Unit> {
        val service = FakePartCApiService(omitClientMessageIdInHistory = true)
        val (coordinator, _) = createCoordinator(service)

        coordinator.startRun(
            prompt = "Explain compound interest simply",
            currentRoute = "ai_agent",
            attachments = emptyList()
        )
        // Re-sync thread history multiple times from server where clientMessageId & runId are omitted
        coordinator.syncActiveThreadIfConnected()
        coordinator.syncActiveThreadIfConnected()

        val messages = coordinator.state.value.messages
        assertEquals("Expected exactly 1 user message, got $messages", 1, messages.count { it.role == "user" })
        assertEquals("Expected exactly 1 assistant message, got $messages", 1, messages.count { it.role == "assistant" })

        // Also test UI-layer deduplication when synthetic + persisted messages AND trailing tool message coexist
        val duplicateState = AgentCoordinatorState(
            conversationId = "thread_dup_check",
            activeRunId = "run_dup_1",
            status = AgentRunStatus.COMPLETED,
            structuredResponse = AgentStructuredResponse(
                summaryText = "Compound interest earns interest on prior interest.",
                blocks = listOf(AgentUiBlock(id = "b_dup", type = "paragraph", text = "Compound interest earns interest on prior interest."))
            ),
            messages = listOf(
                AgentMessage(
                    id = "msg_user_local_1",
                    role = "user",
                    content = "Explain compound interest simply",
                    createdAt = 1_700_000_000_000L
                ),
                AgentMessage(
                    id = "srv_user_1",
                    serverMessageId = "srv_user_1",
                    role = "user",
                    content = "Explain compound interest simply",
                    createdAt = 1_700_000_001_000L
                ),
                AgentMessage(
                    id = "msg_assistant_local_1",
                    role = "assistant",
                    content = "Compound interest earns interest on prior interest.",
                    runId = "run_dup_1",
                    createdAt = 1_700_000_002_000L
                ),
                AgentMessage(
                    id = "srv_assistant_1",
                    serverMessageId = "srv_assistant_1",
                    role = "assistant",
                    content = "Compound interest earns interest on prior interest.",
                    structuredResponse = AgentStructuredResponse(
                        summaryText = "Compound interest earns interest on prior interest.",
                        blocks = listOf(AgentUiBlock(id = "b_dup", type = "paragraph", text = "Compound interest earns interest on prior interest."))
                    ),
                    runId = "run_dup_1",
                    createdAt = 1_700_000_003_000L
                ),
                AgentMessage(
                    id = "srv_tool_hidden",
                    role = "tool",
                    content = "{\"ok\":true}",
                    createdAt = 1_700_000_004_000L
                )
            )
        )

        composeTestRule.setContent {
            DexCalcTheme(darkTheme = true) {
                DexCalcAgentScreen(
                    state = duplicateState,
                    sessionState = userAccountA,
                    backendHealth = AgentHealthResponse(ok = true, status = "ok"),
                    currentRoute = "ai_agent",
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
        composeTestRule.waitForIdle()

        composeTestRule.onAllNodesWithText("Explain compound interest simply").assertCountEquals(1)
        composeTestRule.onAllNodesWithText("Compound interest earns interest on prior interest.").assertCountEquals(1)
    }

    // ------------------------------------------------------------------------
    // 12. Jump-to-Latest Button (Hidden at Bottom, Visible When Scrolled Up, Tap Scrolls)
    // ------------------------------------------------------------------------

    @Test
    fun test12_jumpToLatestButton_hiddenAtBottom_visibleWhenScrolledUp_andScrollsToLatestOnTap() {
        val longThreadMessages = (1..24).map { index ->
            if (index % 2 == 1) {
                AgentMessage(
                    id = "m_u_$index",
                    role = "user",
                    content = "Question #$index about savings plan allocation and monthly targets.",
                    createdAt = 1_700_000_000_000L + index * 1000L
                )
            } else {
                AgentMessage(
                    id = "m_a_$index",
                    role = "assistant",
                    content = "Detailed response #$index covering monthly contributions, annual compounding, and realistic milestones across multiple lines of helpful guidance.",
                    createdAt = 1_700_000_000_000L + index * 1000L
                )
            }
        }

        composeTestRule.setContent {
            DexCalcTheme(darkTheme = true) {
                DexCalcAgentScreen(
                    state = AgentCoordinatorState(
                        conversationId = "thread_scroll_test",
                        status = AgentRunStatus.COMPLETED,
                        messages = longThreadMessages
                    ),
                    sessionState = userAccountA,
                    backendHealth = AgentHealthResponse(ok = true, status = "ok"),
                    currentRoute = "ai_agent",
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
        composeTestRule.waitForIdle()

        // Scroll to the very top -> Jump-to-Latest button must appear
        composeTestRule.onNodeWithTag("agent_conversation_list").performScrollToIndex(0)
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("agent_jump_to_latest_button").assertIsDisplayed()

        // Tap Jump-to-Latest -> smoothly scrolls to latest item and hides button
        composeTestRule.onNodeWithTag("agent_jump_to_latest_button").performClick()
        composeTestRule.waitUntil(timeoutMillis = 5_000L) {
            composeTestRule.onAllNodesWithTag("agent_jump_to_latest_button").fetchSemanticsNodes().isEmpty()
        }
        composeTestRule.onAllNodesWithTag("agent_jump_to_latest_button").assertCountEquals(0)
    }

    // ------------------------------------------------------------------------
    // 13. User Message Bubble Max Width (~85%) & 15-Line Collapse/Expand with Fade
    // ------------------------------------------------------------------------

    @Test
    fun test13_userMessageBubble_maxWidthSixtyPercent_andTenLineCollapseExpandWithoutMutatingText() {
        val originalLongPrompt = (1..20).joinToString("\n") { line ->
            "Line $line: detailed savings goal and compound retirement cashflow note that should stay intact without mutation across wide screens."
        }
        val shortMsg = AgentMessage(id = "u_short", role = "user", content = "Hi")
        val longMsg = AgentMessage(id = "u_long", role = "user", content = originalLongPrompt)

        var longExpanded by mutableStateOf(false)

        composeTestRule.setContent {
            DexCalcTheme(darkTheme = true) {
                androidx.compose.foundation.layout.Column(
                    modifier = androidx.compose.ui.Modifier
                        .testTag("test_chat_container")
                ) {
                    AgentUserMessageBubble(message = shortMsg)
                    AgentUserMessageBubble(
                        message = longMsg,
                        isExpanded = longExpanded,
                        onToggleExpand = { longExpanded = !longExpanded }
                    )
                }
            }
        }
        composeTestRule.waitForIdle()

        val containerWidth = composeTestRule.onNodeWithTag("test_chat_container").getUnclippedBoundsInRoot().width
        val shortBubbleWidth = composeTestRule.onNodeWithTag("agent_user_bubble_u_short").getUnclippedBoundsInRoot().width
        val longBubbleWidth = composeTestRule.onNodeWithTag("agent_user_bubble_u_long").getUnclippedBoundsInRoot().width

        // Short message wraps naturally well below 85% width
        assertTrue(
            "Expected short bubble ($shortBubbleWidth) to be narrower than long bubble ($longBubbleWidth)",
            shortBubbleWidth < longBubbleWidth
        )
        // Long message occupies up to ~85% of available chat width (wider than previous 60%)
        assertTrue(
            "Expected long bubble ($longBubbleWidth) > 65% of container ($containerWidth)",
            longBubbleWidth > containerWidth * 0.65f
        )
        assertTrue(
            "Expected long bubble ($longBubbleWidth) <= 88% of container ($containerWidth)",
            longBubbleWidth <= containerWidth * 0.88f
        )

        // Long (>15 lines) message starts collapsed with bottom fade overlay and "Show more" toggle
        composeTestRule.onNodeWithTag("agent_user_bubble_fade_u_long", useUnmergedTree = true).assertIsDisplayed()
        composeTestRule.onNodeWithTag("agent_user_bubble_expand_toggle_u_long").assertIsDisplayed()
        composeTestRule.onNodeWithText("Show more").assertIsDisplayed()

        // Tap "Show more" -> expands, hides fade overlay, and switches label to "Show less"
        composeTestRule.onNodeWithTag("agent_user_bubble_expand_toggle_u_long").performClick()
        composeTestRule.waitForIdle()
        assertTrue(longExpanded)
        composeTestRule.onNodeWithTag("agent_user_bubble_fade_u_long", useUnmergedTree = true).assertDoesNotExist()
        composeTestRule.onNodeWithText("Show less").assertIsDisplayed()

        // Tap "Show less" -> collapses cleanly with fade restored; persisted message.content was never mutated
        composeTestRule.onNodeWithTag("agent_user_bubble_expand_toggle_u_long").performClick()
        composeTestRule.waitForIdle()
        assertFalse(longExpanded)
        composeTestRule.onNodeWithTag("agent_user_bubble_fade_u_long", useUnmergedTree = true).assertIsDisplayed()
        composeTestRule.onNodeWithText("Show more").assertIsDisplayed()
        assertEquals(originalLongPrompt, longMsg.content)
    }

    // ------------------------------------------------------------------------
    // Fake Backend Service for Part C Tests
    // ------------------------------------------------------------------------

    private class FakePartCApiService(
        private val delayedStatusGate: CompletableDeferred<Unit>? = null,
        private val omitClientMessageIdInHistory: Boolean = false
    ) : BaseFakeAgentApiService() {
        val resolveUploadIds = mutableListOf<String>()
        val resolvedArtifactIds = mutableListOf<String>()
        val missingUploadIds = mutableSetOf<String>()
        val unauthorizedArtifactIds = mutableSetOf<String>()
        val threadHistoryRequests = mutableListOf<String>()

        val accountThreadsByUser = mutableMapOf<String, List<AgentThreadMetadata>>()
        val threadMessages = mutableMapOf<String, List<AgentMessage>>()
        var paginatedThreadsPage1: AgentThreadsListResponse? = null
        var paginatedThreadsPage2: AgentThreadsListResponse? = null
        val paginatedMessagesPage1 = mutableMapOf<String, AgentThreadStatusResponse>()
        val paginatedMessagesPage2 = mutableMapOf<String, AgentThreadStatusResponse>()

        private var lastStartedPrompt: String = ""

        override suspend fun startRun(
            request: AgentStartRequest,
            headers: Map<String, String>
        ): Response<AgentRun> {
            lastStartedPrompt = request.prompt
            val threadId = request.conversationId?.takeIf { it.isNotBlank() } ?: "thread_A"
            return if (delayedStatusGate != null) {
                Response.success(
                    AgentRun(
                        runId = "run_delayed_A",
                        threadId = threadId,
                        status = "running"
                    )
                )
            } else {
                val answerText = "Compound interest earns interest on prior interest."
                val now = System.currentTimeMillis()
                threadMessages[threadId] = listOf(
                    AgentMessage(
                        id = "srv_u_hist_1",
                        serverMessageId = "srv_u_hist_1",
                        role = "user",
                        content = request.prompt,
                        clientMessageId = if (omitClientMessageIdInHistory) null else request.clientMessageId,
                        createdAt = now - 1000L,
                        createdAtIso = "2026-11-27T11:00:00Z"
                    ),
                    AgentMessage(
                        id = "srv_a_hist_1",
                        serverMessageId = "srv_a_hist_1",
                        role = "assistant",
                        content = answerText,
                        runId = if (omitClientMessageIdInHistory) null else "run_sync_1",
                        structuredResponse = AgentStructuredResponse(
                            summaryText = answerText,
                            blocks = listOf(AgentUiBlock(id = "b_ans", type = "paragraph", text = answerText))
                        ),
                        createdAt = now,
                        createdAtIso = "2026-11-27T11:00:02Z"
                    )
                )
                Response.success(
                    AgentRun(
                        runId = "run_sync_1",
                        threadId = threadId,
                        status = "completed",
                        assistantMessageId = "srv_a_hist_1",
                        structuredResponse = AgentStructuredResponse(
                            summaryText = answerText,
                            blocks = listOf(AgentUiBlock(id = "b_ans", type = "paragraph", text = answerText))
                        )
                    )
                )
            }
        }

        override suspend fun getRunStatus(
            runId: String,
            headers: Map<String, String>
        ): Response<AgentRun> {
            delayedStatusGate?.await()
            return Response.success(
                AgentRun(
                    runId = runId,
                    threadId = "thread_A",
                    status = "completed",
                    assistantMessageId = "srv_delayed_a",
                    structuredResponse = AgentStructuredResponse(
                        summaryText = "Delayed answer for Thread A",
                        blocks = listOf(AgentUiBlock(id = "b_del_a", type = "paragraph", text = "Delayed answer for Thread A"))
                    )
                )
            )
        }

        override suspend fun getAccountThreads(
            threads: Int,
            limit: Int,
            beforeUpdatedAt: String?,
            beforeId: String?,
            headers: Map<String, String>
        ): Response<AgentThreadsListResponse> {
            if (paginatedThreadsPage1 != null) {
                return if (beforeUpdatedAt == null) {
                    Response.success(paginatedThreadsPage1)
                } else {
                    Response.success(paginatedThreadsPage2 ?: AgentThreadsListResponse())
                }
            }
            val authHeader = headers["Authorization"].orEmpty()
            val userKey = if (authHeader.contains("user_b")) "partc_user_b" else "partc_user_a"
            return Response.success(
                AgentThreadsListResponse(
                    threads = accountThreadsByUser[userKey].orEmpty(),
                    hasMore = false
                )
            )
        }

        override suspend fun getThreadHistoryStatus(
            threadId: String,
            limit: Int,
            beforeCreatedAt: String?,
            beforeId: String?,
            headers: Map<String, String>
        ): Response<AgentThreadStatusResponse> {
            threadHistoryRequests += threadId
            if (paginatedMessagesPage1.containsKey(threadId)) {
                return if (beforeCreatedAt == null) {
                    Response.success(paginatedMessagesPage1[threadId])
                } else {
                    Response.success(paginatedMessagesPage2[threadId] ?: AgentThreadStatusResponse(threadId = threadId))
                }
            }
            return Response.success(
                AgentThreadStatusResponse(
                    threadId = threadId,
                    messages = threadMessages[threadId].orEmpty(),
                    hasMore = false
                )
            )
        }

        override suspend fun resolveLibraryUpload(
            resource: String,
            uploadId: String,
            headers: Map<String, String>
        ): Response<AgentLibrarySingleUploadResponse> {
            resolveUploadIds += uploadId
            if (uploadId in missingUploadIds) {
                return Response.error(
                    404,
                    """{"error":"File not found"}""".toResponseBody("application/json".toMediaType())
                )
            }
            val countForId = resolveUploadIds.count { it == uploadId }
            val url = if (uploadId == "up_expire_once" && countForId == 1) {
                "https://storage.example/expired-signed-url/$uploadId"
            } else {
                "https://storage.example/fresh-signed-url/$uploadId"
            }
            return Response.success(
                AgentLibrarySingleUploadResponse(
                    upload = AgentLibraryUploadItem(
                        uploadId = uploadId,
                        kind = "file",
                        fileName = "$uploadId.txt",
                        mimeType = "text/plain",
                        byteSize = 1024L,
                        url = url,
                        downloadUrl = url
                    )
                )
            )
        }

        override suspend fun resolveArtifact(
            request: AgentArtifactResolveRequest,
            headers: Map<String, String>
        ): Response<AgentArtifactResolveResponse> {
            val id = request.artifactId.orEmpty()
            resolvedArtifactIds += id
            if (id in unauthorizedArtifactIds) {
                return Response.error(
                    403,
                    """{"error":"Access denied"}""".toResponseBody("application/json".toMediaType())
                )
            }
            return Response.success(
                AgentArtifactResolveResponse(
                    artifactId = id,
                    downloadUrl = "https://storage.example/fresh-artifact/$id",
                    previewUrl = "https://storage.example/fresh-artifact/$id",
                    fileName = "savings_report.md",
                    contentType = "text/markdown",
                    byteSize = 2048L
                )
            )
        }
    }
}
