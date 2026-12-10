package com.example.agent

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.room.Room
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.example.agent.auth.AgentAuthSessionState
import com.example.agent.auth.ConfigurableAgentSessionTokenProvider
import com.example.agent.config.AgentConfig
import com.example.agent.coordinator.AgentRunCoordinator
import com.example.agent.executor.AgentToolExecutor
import com.example.agent.model.AgentConversationThread
import com.example.agent.model.AgentMessage
import com.example.agent.model.AgentProject
import com.example.agent.model.AgentProjectsListResponse
import com.example.agent.model.AgentThreadActionRequest
import com.example.agent.model.AgentThreadActionResponse
import com.example.agent.model.AgentThreadMetadata
import com.example.agent.model.AgentThreadMutationResult
import com.example.agent.model.AgentThreadSearchResponse
import com.example.agent.model.AgentThreadsListResponse
import com.example.agent.network.AgentApiClient
import com.example.agent.repository.AgentRepository
import com.example.agent.model.AgentArtifactListItem
import com.example.agent.ui.AgentArtifactsLibraryPanel
import com.example.agent.ui.AgentChatsHistoryScreen
import com.example.agent.ui.partitionPinnedAndRegularActiveThreads
import com.example.agent.ui.resolvedArtifactsBackgroundColor
import com.example.agent.ui.resolvedArtifactsCardColor
import com.example.agent.ui.resolvedHistoryBackgroundColor
import com.example.ui.theme.DexCalcTheme
import com.example.data.db.AgentProjectEntity
import com.example.data.db.AgentThreadEntity
import com.example.data.db.DexCalcDatabase
import com.example.data.preferences.UserSettings
import com.example.data.repository.CalendarRepository
import com.example.data.repository.PlanRepository
import com.example.reminder.AndroidReminderScheduler
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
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

/**
 * Automated Unit & Robolectric verification suite for the DexCalc AI Chat History redesign
 * (`DexCalc_Chat_History_Android_Implementation_Prompt_Updated.md` + `DexCalc · Chat history.html`
 * + `dexcalculator-backend-` PR #16 contract).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w412dp-h915dp-xxhdpi")
class AgentChatHistoryRedesignTest {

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

    private fun buildCoordinator(
        fakeApi: BaseFakeAgentApiService,
        userId: String = "user-history-test"
    ): Pair<AgentRepository, AgentRunCoordinator> {
        val tokenProvider = ConfigurableAgentSessionTokenProvider(
            initialState = AgentAuthSessionState.AuthenticatedUser(
                userId = userId,
                email = "$userId@dexcalc.app",
                accessToken = "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9.${userId}_jwt.sig",
                refreshToken = "refresh_$userId",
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

    // =========================================================================
    // 1. Room MIGRATION_9_10 & Account Isolation
    // =========================================================================

    @Test
    fun roomMigration9To10_addsArchivedPinnedProjectColumnsAndProjectsTable() {
        val helper = FrameworkSQLiteOpenHelperFactory().create(
            androidx.sqlite.db.SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(null)
                .callback(object : androidx.sqlite.db.SupportSQLiteOpenHelper.Callback(9) {
                    override fun onCreate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                        db.execSQL(
                            """
                            CREATE TABLE IF NOT EXISTS `agent_threads` (
                                `accountUserId` TEXT NOT NULL DEFAULT 'anonymous_local',
                                `threadId` TEXT NOT NULL,
                                `title` TEXT NOT NULL,
                                `createdAt` INTEGER NOT NULL,
                                `updatedAt` INTEGER NOT NULL,
                                `activeRunId` TEXT,
                                `activeRunStatus` TEXT,
                                `lastSyncedSeq` INTEGER NOT NULL DEFAULT 0,
                                `isIncognito` INTEGER NOT NULL DEFAULT 0,
                                `hasMoreOlderHistory` INTEGER NOT NULL DEFAULT 0,
                                `nextBeforeCreatedAt` TEXT,
                                `nextBeforeId` TEXT,
                                PRIMARY KEY(`accountUserId`, `threadId`)
                            )
                            """.trimIndent()
                        )
                        db.execSQL(
                            """
                            INSERT INTO `agent_threads` (`accountUserId`, `threadId`, `title`, `createdAt`, `updatedAt`)
                            VALUES ('user-1', '11111111-1111-4111-8111-111111111111', 'Pre-migration chat', 1000, 2000)
                            """.trimIndent()
                        )
                    }

                    override fun onUpgrade(
                        db: androidx.sqlite.db.SupportSQLiteDatabase,
                        oldVersion: Int,
                        newVersion: Int
                    ) = Unit
                })
                .build()
        )

        val sqliteDb = helper.writableDatabase
        DexCalcDatabase.MIGRATION_9_10.migrate(sqliteDb)

        sqliteDb.query(
            "SELECT threadId, archivedAt, pinnedAt, projectId FROM agent_threads WHERE accountUserId = 'user-1'"
        ).use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals("11111111-1111-4111-8111-111111111111", cursor.getString(0))
            assertTrue(cursor.isNull(1))
            assertTrue(cursor.isNull(2))
            assertTrue(cursor.isNull(3))
        }

        sqliteDb.execSQL(
            """
            INSERT INTO `agent_projects` (`accountUserId`, `projectId`, `name`, `createdAt`, `updatedAt`, `threadCount`)
            VALUES ('user-1', '22222222-2222-4222-8222-222222222222', 'Freelance 2026', 3000, 4000, 3)
            """.trimIndent()
        )
        sqliteDb.query("SELECT name, threadCount FROM agent_projects WHERE accountUserId = 'user-1'").use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals("Freelance 2026", cursor.getString(0))
            assertEquals(3, cursor.getInt(1))
        }
        helper.close()
    }

    @Test
    fun roomQueries_filterActivePinnedArchivedProjectAndIsolateAccounts() = runBlocking {
        val dao = db.agentChatDao()
        val accA = "user-a"
        val accB = "user-b"

        dao.upsertThread(
            AgentThreadEntity(
                accountUserId = accA,
                threadId = "t-active-1",
                title = "Active Unpinned",
                subtitle = "",
                createdAt = 1000L,
                updatedAt = 2000L,
                archivedAt = null,
                pinnedAt = null,
                projectId = "proj-1"
            )
        )
        dao.upsertThread(
            AgentThreadEntity(
                accountUserId = accA,
                threadId = "t-pinned-1",
                title = "Active Pinned",
                subtitle = "",
                createdAt = 1000L,
                updatedAt = 3000L,
                archivedAt = null,
                pinnedAt = 5000L,
                projectId = "proj-1"
            )
        )
        dao.upsertThread(
            AgentThreadEntity(
                accountUserId = accA,
                threadId = "t-archived-1",
                title = "Archived Chat",
                subtitle = "",
                createdAt = 1000L,
                updatedAt = 4000L,
                archivedAt = 6000L,
                pinnedAt = null,
                projectId = "proj-1"
            )
        )
        dao.upsertThread(
            AgentThreadEntity(
                accountUserId = accB,
                threadId = "t-other-account",
                title = "Other Account Chat",
                subtitle = "",
                createdAt = 1000L,
                updatedAt = 9000L
            )
        )
        dao.upsertProject(
            AgentProjectEntity(
                accountUserId = accA,
                projectId = "proj-1",
                name = "Tax Planning",
                createdAt = 1000L,
                updatedAt = 5000L,
                threadCount = 2
            )
        )

        val activeA = dao.getAllThreadsForAccount(accA)
        assertEquals(listOf("t-pinned-1", "t-active-1"), activeA.map { it.threadId })

        val pinnedA = dao.getPinnedThreadsForAccount(accA)
        assertEquals(listOf("t-pinned-1"), pinnedA.map { it.threadId })

        val archivedA = dao.getArchivedThreadsForAccount(accA)
        assertEquals(listOf("t-archived-1"), archivedA.map { it.threadId })

        val projectA = dao.getProjectThreadsForAccount(accA, "proj-1")
        assertEquals(
            "Project threads must exclude archived threads",
            listOf("t-pinned-1", "t-active-1"),
            projectA.map { it.threadId }
        )

        val activeSearch = dao.searchThreadsLocalForAccount(accA, "Chat")
        assertTrue("Active search must exclude archived chats", activeSearch.none { it.threadId == "t-archived-1" })

        val archivedSearch = dao.searchArchivedThreadsLocalForAccount(accA, "Archived")
        assertEquals(listOf("t-archived-1"), archivedSearch.map { it.threadId })

        val activeB = dao.getAllThreadsForAccount(accB)
        assertEquals(listOf("t-other-account"), activeB.map { it.threadId })
        assertTrue(dao.getProjectsForAccount(accB).isEmpty())
    }

    // =========================================================================
    // 2. DTO & JSON Wire Compatibility (Section 4 of Spec)
    // =========================================================================

    @Test
    fun dtoWireSerialization_supportsAllReadModesAndMutationPayloadsIncludingNullProjectId() {
        val listAdapter = moshi.adapter(AgentThreadsListResponse::class.java)
        val rawThreadsJson = """
            {
              "ok": true,
              "mode": "threads",
              "threads": [
                {
                  "id": "11111111-1111-4111-8111-111111111111",
                  "title": "AI calculator integration",
                  "createdAt": 1764583200000,
                  "updatedAt": 1764590400000,
                  "archivedAt": null,
                  "pinnedAt": 1764590700000,
                  "projectId": "22222222-2222-4222-8222-222222222222"
                }
              ],
              "pinnedThreads": [
                {
                  "id": "11111111-1111-4111-8111-111111111111",
                  "title": "AI calculator integration",
                  "createdAt": 1764583200000,
                  "updatedAt": 1764590400000,
                  "archivedAt": null,
                  "pinnedAt": 1764590700000,
                  "projectId": "22222222-2222-4222-8222-222222222222"
                }
              ],
              "hasMore": true,
              "nextCursor": {
                "beforeUpdatedAt": "2026-12-01T12:00:00.000Z",
                "beforeId": "11111111-1111-4111-8111-111111111111"
              },
              "serverTime": "2026-12-01T12:05:00.000Z"
            }
        """.trimIndent()

        val parsedList = listAdapter.fromJson(rawThreadsJson)
        assertNotNull(parsedList)
        assertEquals("threads", parsedList!!.mode)
        assertNull("When backend omits archivedCount, it must deserialize as null (not 0)", parsedList.archivedCount)
        assertEquals(1, parsedList.pinnedThreads.size)
        assertEquals("22222222-2222-4222-8222-222222222222", parsedList.threads.first().effectiveProjectId)
        assertNotNull(parsedList.threads.first().effectivePinnedAtMillis)

        // Verify explicit `"projectId": null` serialization for Remove from project
        val removeSingleJson = AgentApiClient.buildMoveThreadsJsonPayload(
            threadIds = listOf("11111111-1111-4111-8111-111111111111"),
            projectId = null
        )
        assertTrue(
            "Single move_thread with null projectId must serialize explicit \"projectId\":null",
            removeSingleJson.contains("\"projectId\":null") && removeSingleJson.contains("\"move_thread\"")
        )

        val removeBulkJson = AgentApiClient.buildMoveThreadsJsonPayload(
            threadIds = listOf(
                "11111111-1111-4111-8111-111111111111",
                "22222222-2222-4222-8222-222222222222"
            ),
            projectId = null
        )
        assertTrue(
            "Bulk move_threads with null projectId must serialize explicit \"projectId\":null",
            removeBulkJson.contains("\"projectId\":null") && removeBulkJson.contains("\"move_threads\"")
        )
    }

    // =========================================================================
    // 3. Active-List Pinned Deduplication & Cursor Rules
    // =========================================================================

    @Test
    fun activeListPinnedDeduplication_showsPinnedOnceOrderedByPinnedAtAndExcludesFromDateGroups() = runBlocking {
        val pinId1 = "11111111-1111-4111-8111-111111111111"
        val pinId2 = "22222222-2222-4222-8222-222222222222"
        val regId1 = "33333333-3333-4333-8333-333333333333"

        val fakeApi = object : BaseFakeAgentApiService() {
            override suspend fun getThreadsV12(
                mode: String,
                limit: Int,
                beforeUpdatedAt: String?,
                beforeId: String?,
                headers: Map<String, String>
            ): Response<AgentThreadsListResponse> {
                return Response.success(
                    AgentThreadsListResponse(
                        ok = true,
                        mode = "threads",
                        threads = listOf(
                            AgentThreadMetadata(
                                id = pinId1,
                                title = "Older Pin in Threads",
                                createdAt = 1000L,
                                updatedAt = 9000L,
                                pinnedAt = 4000L
                            ),
                            AgentThreadMetadata(
                                id = pinId2,
                                title = "Newer Pin in Threads",
                                createdAt = 1000L,
                                updatedAt = 8000L,
                                pinnedAt = 7000L
                            ),
                            AgentThreadMetadata(
                                id = regId1,
                                title = "Regular Active Chat",
                                createdAt = 1000L,
                                updatedAt = 6000L,
                                pinnedAt = null
                            )
                        ),
                        pinnedThreads = listOf(
                            AgentThreadMetadata(
                                id = pinId2,
                                title = "Newer Pin in Threads",
                                createdAt = 1000L,
                                updatedAt = 8000L,
                                pinnedAt = 7000L
                            ),
                            AgentThreadMetadata(
                                id = pinId1,
                                title = "Older Pin in Threads",
                                createdAt = 1000L,
                                updatedAt = 9000L,
                                pinnedAt = 4000L
                            )
                        ),
                        hasMore = false
                    )
                )
            }
        }

        val (_, coordinator) = buildCoordinator(fakeApi)
        coordinator.syncAccountThreads()

        val state = coordinator.state.value
        assertEquals(
            "Pinned list must be ordered by pinnedAt descending",
            listOf(pinId2, pinId1),
            state.pinnedConversationHistory.map { it.conversationId }
        )

        val (uiPinned, uiRegular) = partitionPinnedAndRegularActiveThreads(
            threads = state.conversationHistory,
            explicitPinnedThreads = state.pinnedConversationHistory,
            pinLimit = 5
        )
        assertEquals(listOf(pinId2, pinId1), uiPinned.map { it.conversationId })
        assertEquals(
            "Regular date-grouped active rows must exclude every pinned thread ID",
            listOf(regId1),
            uiRegular.map { it.conversationId }
        )
        assertNull(
            "When backend omits archivedCount and archived list was not synced, archivedThreadsCount must be null",
            state.archivedThreadsCount
        )
    }

    // =========================================================================
    // 4. Pin Limit (5 Pins) & PIN_LIMIT_REACHED Error Handling
    // =========================================================================

    @Test
    fun pinThread_whenServerReturnsPinLimitReached_keepsThreadUnpinnedAndReturns409ErrorCode() = runBlocking {
        val targetId = "66666666-6666-4666-8666-666666666666"
        val fakeApi = object : BaseFakeAgentApiService() {
            override suspend fun postThreadStatusAction(
                request: AgentThreadActionRequest,
                headers: Map<String, String>
            ): Response<AgentThreadActionResponse> {
                assertEquals("pin_thread", request.action)
                assertEquals(targetId, request.threadId)
                val errBody = """
                    {"error":{"code":"PIN_LIMIT_REACHED","message":"You can pin up to 5 chats."}}
                """.trimIndent().toResponseBody("application/json".toMediaType())
                return Response.error(409, errBody)
            }
        }

        val (repository, coordinator) = buildCoordinator(fakeApi)
        repository.saveThreadToRoom(
            AgentConversationThread(
                conversationId = targetId,
                title = "Sixth Chat Candidate",
                subtitle = "",
                createdAt = 1000L,
                updatedAt = 2000L,
                pinnedAt = null
            )
        )

        val result = coordinator.pinThread(targetId)
        assertTrue("Pinning beyond 5 must fail cleanly", result.isFailure)
        assertTrue(
            "Error message must carry PIN_LIMIT_REACHED",
            result.exceptionOrNull()?.message?.contains("PIN_LIMIT_REACHED") == true
        )

        val stored = repository.loadPinnedThreadsFromRoom()
        assertTrue(
            "Rejected pin must never mark the thread as pinned in Room",
            stored.none { it.conversationId == targetId }
        )
    }

    // =========================================================================
    // 5. Search Behavior (Min 2 Chars, Active vs Local Archived Search)
    // =========================================================================

    @Test
    fun searchThreads_enforcesTwoCharMinimumForRemoteAndNeverSendsArchivedScope() = runBlocking {
        var remoteSearchCalls = 0
        val activeId = "11111111-1111-4111-8111-111111111111"
        val archivedId = "22222222-2222-4222-8222-222222222222"

        val fakeApi = object : BaseFakeAgentApiService() {
            override suspend fun searchThreads(
                mode: String,
                query: String,
                limit: Int,
                headers: Map<String, String>
            ): Response<AgentThreadSearchResponse> {
                remoteSearchCalls++
                assertEquals("search", mode)
                return Response.success(
                    AgentThreadSearchResponse(
                        ok = true,
                        query = query,
                        results = listOf(
                            AgentThreadMetadata(
                                id = activeId,
                                title = "Remote Active Budget Chat",
                                createdAt = 1000L,
                                updatedAt = 5000L,
                                archivedAt = null
                            )
                        )
                    )
                )
            }
        }

        val (repository, coordinator) = buildCoordinator(fakeApi)
        repository.saveThreadToRoom(
            AgentConversationThread(
                conversationId = activeId,
                title = "Remote Active Budget Chat",
                subtitle = "",
                createdAt = 1000L,
                updatedAt = 5000L,
                archivedAt = null
            )
        )
        repository.saveThreadToRoom(
            AgentConversationThread(
                conversationId = archivedId,
                title = "Archived Budget 2025",
                subtitle = "",
                createdAt = 1000L,
                updatedAt = 4000L,
                archivedAt = 6000L
            )
        )

        // 1-character query: local only, zero remote calls
        val oneCharResults = coordinator.searchThreads("B")
        assertEquals("1-char query must not call remote search endpoint", 0, remoteSearchCalls)
        assertEquals(listOf(activeId), oneCharResults.map { it.conversationId })

        // 2+ character active query: calls remote search and excludes archived chats
        val twoCharResults = coordinator.searchThreads("Budget")
        assertEquals(1, remoteSearchCalls)
        assertEquals(listOf(activeId), twoCharResults.map { it.conversationId })

        // Archived search: local only, zero additional remote calls
        val archivedResults = coordinator.searchArchivedThreads("Budget")
        assertEquals("Archived search must filter locally without calling remote search", 1, remoteSearchCalls)
        assertEquals(listOf(archivedId), archivedResults.map { it.conversationId })
    }

    // =========================================================================
    // 6. Archive & Undo + Projects & Move (Including Remove from Project)
    // =========================================================================

    @Test
    fun archiveAndUnarchive_clearsPinOnArchiveAndRestoresToActiveOnUndo() = runBlocking {
        val threadId = "11111111-1111-4111-8111-111111111111"
        val actionsCalled = mutableListOf<String>()

        val fakeApi = object : BaseFakeAgentApiService() {
            override suspend fun postThreadStatusAction(
                request: AgentThreadActionRequest,
                headers: Map<String, String>
            ): Response<AgentThreadActionResponse> {
                actionsCalled.add(request.action)
                return when (request.action) {
                    "archive_thread" -> Response.success(
                        AgentThreadActionResponse(
                            ok = true,
                            action = "archive_thread",
                            thread = AgentThreadMetadata(
                                id = threadId,
                                archivedAt = 1764597600000L,
                                pinnedAt = null,
                                updatedAt = 1764597600000L
                            )
                        )
                    )
                    "unarchive_thread" -> Response.success(
                        AgentThreadActionResponse(
                            ok = true,
                            action = "unarchive_thread",
                            thread = AgentThreadMetadata(
                                id = threadId,
                                archivedAt = null,
                                pinnedAt = null,
                                updatedAt = 1764597660000L
                            )
                        )
                    )
                    else -> error("Unexpected action ${request.action}")
                }
            }
        }

        val (repository, coordinator) = buildCoordinator(fakeApi)
        repository.saveThreadToRoom(
            AgentConversationThread(
                conversationId = threadId,
                title = "Pinned Before Archive",
                subtitle = "",
                createdAt = 1000L,
                updatedAt = 2000L,
                pinnedAt = 3000L,
                archivedAt = null
            )
        )
        coordinator.hydrateFromLocalCache()

        val archiveRes = coordinator.archiveThreads(listOf(threadId))
        assertTrue(archiveRes.isSuccess)
        assertTrue(
            "Archived thread must be removed from active conversationHistory",
            coordinator.state.value.conversationHistory.none { it.conversationId == threadId }
        )
        assertTrue(
            "Archived thread must be removed from pinnedConversationHistory",
            coordinator.state.value.pinnedConversationHistory.none { it.conversationId == threadId }
        )
        assertEquals(
            "Archived thread must appear in archivedConversationHistory",
            listOf(threadId),
            coordinator.state.value.archivedConversationHistory.map { it.conversationId }
        )

        // Undo -> unarchiveThreads
        val undoRes = coordinator.unarchiveThreads(listOf(threadId))
        assertTrue(undoRes.isSuccess)
        assertEquals(
            "Unarchived thread must return to active conversationHistory unpinned",
            listOf(threadId),
            coordinator.state.value.conversationHistory.map { it.conversationId }
        )
        assertTrue(coordinator.state.value.pinnedConversationHistory.isEmpty())
        assertTrue(coordinator.state.value.archivedConversationHistory.isEmpty())
        assertEquals(listOf("archive_thread", "unarchive_thread"), actionsCalled)
    }

    @Test
    fun projectsAndMoveToProject_createsProjectMovesThreadsAndRemovesWithExplicitNullProjectId() = runBlocking {
        val threadId = "11111111-1111-4111-8111-111111111111"
        val projectId = "22222222-2222-4222-8222-222222222222"
        val rawPayloads = mutableListOf<String>()

        val fakeApi = object : BaseFakeAgentApiService() {
            override suspend fun postThreadStatusAction(
                request: AgentThreadActionRequest,
                headers: Map<String, String>
            ): Response<AgentThreadActionResponse> {
                if (request.action == "create_project") {
                    return Response.success(
                        AgentThreadActionResponse(
                            ok = true,
                            action = "create_project",
                            project = AgentProject(
                                id = projectId,
                                name = request.name ?: "Freelance pricing",
                                createdAt = "2026-12-01T10:00:00.000Z",
                                updatedAt = "2026-12-01T10:00:00.000Z",
                                threadCount = request.threadIds?.size ?: 0
                            )
                        )
                    )
                }
                error("Unexpected postThreadStatusAction: ${request.action}")
            }

            override suspend fun postThreadStatusActionRaw(
                body: RequestBody,
                headers: Map<String, String>
            ): Response<AgentThreadActionResponse> {
                val buffer = Buffer()
                body.writeTo(buffer)
                val rawJson = buffer.readUtf8()
                rawPayloads.add(rawJson)
                val assigning = rawJson.contains(projectId)
                return Response.success(
                    AgentThreadActionResponse(
                        ok = true,
                        action = "move_thread",
                        projectId = if (assigning) projectId else null,
                        thread = AgentThreadMetadata(
                            id = threadId,
                            projectId = if (assigning) projectId else null,
                            updatedAt = 1764590400000L
                        )
                    )
                )
            }

            override suspend fun getProjects(
                mode: String,
                headers: Map<String, String>
            ): Response<AgentProjectsListResponse> {
                val currentThread = db.agentChatDao().getThreadByIdForAccount("user-history-test", threadId)
                val count = if (currentThread?.projectId == projectId) 1 else 0
                return Response.success(
                    AgentProjectsListResponse(
                        ok = true,
                        mode = "projects",
                        projects = listOf(
                            AgentProject(
                                id = projectId,
                                name = "Freelance pricing",
                                createdAt = "2026-12-01T10:00:00.000Z",
                                updatedAt = "2026-12-01T11:00:00.000Z",
                                threadCount = count
                            )
                        )
                    )
                )
            }
        }

        val (repository, coordinator) = buildCoordinator(fakeApi)
        repository.saveThreadToRoom(
            AgentConversationThread(
                conversationId = threadId,
                title = "Facebook ad budget",
                subtitle = "",
                createdAt = 1000L,
                updatedAt = 2000L
            )
        )
        coordinator.hydrateFromLocalCache()

        // Create project
        val created = coordinator.createProject("Freelance pricing")
        assertTrue(created.isSuccess)
        assertEquals("Freelance pricing", created.getOrNull()?.name)

        // Move thread into project
        val moveIn = coordinator.moveThreadsToProject(listOf(threadId), projectId)
        assertTrue(moveIn.isSuccess)
        assertEquals(
            projectId,
            coordinator.state.value.conversationHistory.first { it.conversationId == threadId }.projectId
        )
        assertEquals(
            1,
            coordinator.state.value.projects.first { it.id == projectId }.threadCount
        )

        // Remove thread from project (projectId = null)
        val removeOut = coordinator.moveThreadsToProject(listOf(threadId), null)
        assertTrue(removeOut.isSuccess)
        assertNull(
            coordinator.state.value.conversationHistory.first { it.conversationId == threadId }.projectId
        )
        assertEquals(
            "Removing the last thread from a project must decrement its cached threadCount back to 0",
            0,
            coordinator.state.value.projects.first { it.id == projectId }.threadCount
        )
        assertTrue(
            "Removing from project must send explicit \"projectId\":null on the wire",
            rawPayloads.last().contains("\"projectId\":null")
        )
    }

    @Test
    fun pinThreadActionRequest_omitsNullThreadIdsOnWire() {
        val apiClient = AgentApiClient(
            config = AgentConfig(),
            tokenProvider = ConfigurableAgentSessionTokenProvider(context = context),
            apiServiceOverride = BaseFakeAgentApiService()
        )
        val adapter = apiClient.moshi.adapter(AgentThreadActionRequest::class.java)

        val pinJson = adapter.toJson(
            AgentThreadActionRequest(
                action = "pin_thread",
                threadId = "11111111-1111-4111-8111-111111111111"
            )
        )
        assertTrue("pin_thread payload must include action", pinJson.contains("\"action\":\"pin_thread\""))
        assertTrue("pin_thread payload must include threadId", pinJson.contains("\"threadId\":\"11111111-1111-4111-8111-111111111111\""))
        assertFalse(
            "pin_thread payload must NOT serialize null threadIds as empty array []: $pinJson",
            pinJson.contains("\"threadIds\"")
        )

        val deleteJson = adapter.toJson(
            AgentThreadActionRequest(
                action = "delete_thread",
                threadId = "11111111-1111-4111-8111-111111111111",
                confirm = true
            )
        )
        assertFalse(
            "delete_thread payload must NOT serialize null threadIds: $deleteJson",
            deleteJson.contains("\"threadIds\"")
        )

        val bulkArchiveJson = adapter.toJson(
            AgentThreadActionRequest(
                action = "archive_threads",
                threadIds = listOf("11111111-1111-4111-8111-111111111111", "22222222-2222-4222-8222-222222222222")
            )
        )
        assertTrue(
            "archive_threads payload must include non-null threadIds",
            bulkArchiveJson.contains("\"threadIds\":[\"11111111-1111-4111-8111-111111111111\",\"22222222-2222-4222-8222-222222222222\"]")
        )
    }

    // =========================================================================
    // 7. Honest Plain-Text Conversation Share Export
    // =========================================================================

    @Test
    fun buildShareableConversationText_exportsVisibleMessagesOnlyWithoutFabricatedUrl() = runBlocking {
        val threadId = "11111111-1111-4111-8111-111111111111"
        val (repository, coordinator) = buildCoordinator(BaseFakeAgentApiService())

        repository.saveThreadToRoom(
            AgentConversationThread(
                conversationId = threadId,
                title = "Mortgage breakdown",
                subtitle = "",
                createdAt = 1000L,
                updatedAt = 3000L,
                messages = listOf(
                    AgentMessage(
                        id = "m1",
                        role = "user",
                        content = "Compare 15yr vs 30yr fixed at 6.2%",
                        seq = 1L,
                        status = "completed"
                    ),
                    AgentMessage(
                        id = "m2",
                        role = "assistant",
                        content = "A 15-year loan saves $142,000 in total interest.",
                        seq = 2L,
                        status = "completed"
                    ),
                    AgentMessage(
                        id = "m3",
                        role = "user",
                        content = "Failed unsent message",
                        seq = 3L,
                        status = "failed"
                    )
                )
            )
        )

        val shareText = coordinator.buildShareableConversationText(threadId)
        assertNotNull(shareText)
        assertTrue(shareText!!.contains("Mortgage breakdown"))
        assertTrue(shareText.contains("You:\nCompare 15yr vs 30yr fixed at 6.2%"))
        assertTrue(shareText.contains("DexCalc AI:\nA 15-year loan saves $142,000 in total interest."))
        assertFalse("Failed messages must not be included in share export", shareText.contains("Failed unsent message"))
        assertFalse("Must never fabricate a dexcalc.app/share link", shareText.contains("dexcalc.app/share"))
    }

    // =========================================================================
    // 8. Compose UI Verification for AgentChatsHistoryScreen
    // =========================================================================

    @Test
    fun composeUi_rendersDrawerExpandPinnedActiveBadgeSelectionContextAndPinLimitSheet() {
        val now = System.currentTimeMillis()
        val pinnedId = "11111111-1111-4111-8111-111111111111"
        val activeOpenId = "22222222-2222-4222-8222-222222222222"
        val olderId = "33333333-3333-4333-8333-333333333333"

        val pinnedThread = AgentConversationThread(
            conversationId = pinnedId,
            title = "AI calculator integration rendering sync",
            subtitle = "",
            createdAt = now - 3_600_000L,
            updatedAt = now - 1_800_000L,
            pinnedAt = now - 600_000L
        )
        val activeOpenThread = AgentConversationThread(
            conversationId = activeOpenId,
            title = "Claude capabilities and response types",
            subtitle = "",
            createdAt = now - 7_200_000L,
            updatedAt = now - 3_600_000L
        )
        val olderThread = AgentConversationThread(
            conversationId = olderId,
            title = "Evaluating a freelancer pdf for $19",
            subtitle = "",
            createdAt = now - 20L * 86_400_000L,
            updatedAt = now - 20L * 86_400_000L
        )

        var selectedThreadCallbackId: String? = null
        var bulkArchivedIds: List<String>? = null

        composeTestRule.setContent {
            AgentChatsHistoryScreen(
                threads = listOf(pinnedThread, activeOpenThread, olderThread),
                pinnedThreads = listOf(pinnedThread),
                archivedThreads = emptyList(),
                archivedCount = 3,
                projects = listOf(
                    AgentProject(
                        id = "proj-1",
                        name = "AI calculator",
                        createdAt = "2026-12-01T00:00:00Z",
                        updatedAt = "2026-12-01T01:00:00Z",
                        threadCount = 2
                    )
                ),
                activeConversationId = activeOpenId,
                pinLimit = 5,
                onBackClick = {},
                onSelectThread = { selectedThreadCallbackId = it },
                onNewChatClick = {},
                onPinThread = { _, onResult ->
                    onResult(Result.failure(IllegalStateException("PIN_LIMIT_REACHED: You can pin up to 5 chats.")))
                },
                onArchiveThreads = { ids, onResult ->
                    bulkArchivedIds = ids
                    onResult(Result.success(ids.size))
                }
            )
        }

        // Verify top entry rows (Projects & Archived), Pinned counter, and Open now indicator
        composeTestRule.onNodeWithTag("agent_history_page").assertIsDisplayed()
        composeTestRule.onNodeWithTag("agent_chats_nav_projects").assertIsDisplayed()
        composeTestRule.onNodeWithTag("agent_chats_nav_archived").assertIsDisplayed()
        composeTestRule.onNodeWithText("1 of 5").assertIsDisplayed()
        composeTestRule.onNodeWithText("Open now").assertIsDisplayed()

        // Verify expand/collapse drawer width toggle button
        composeTestRule.onNodeWithTag("agent_chats_expand_btn").performClick()
        composeTestRule.waitForIdle()

        // Verify long-press opens floating context menu and Pin triggers 5-pin limit sheet on PIN_LIMIT_REACHED
        composeTestRule.onNodeWithTag("agent_history_row_$activeOpenId").performTouchInput {
            longClick()
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("agent_chat_action_pin").assertIsDisplayed().performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("You’ve pinned 5 chats").assertIsDisplayed()
        composeTestRule.onNodeWithTag("agent_pin_limit_dismiss_btn").performClick()
        composeTestRule.waitForIdle()

        // Verify entering Select mode and bulk archiving via bottom glass action bar
        composeTestRule.onNodeWithTag("agent_chats_filter_btn").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("agent_history_row_$olderId").performClick()
        composeTestRule.onNodeWithTag("agent_chats_bulk_archive_btn").performClick()
        composeTestRule.waitForIdle()
        assertEquals(listOf(olderId), bulkArchivedIds)

        // Verify tapping a chat row opens the thread by ID without sending a message
        composeTestRule.onNodeWithTag("agent_history_row_$activeOpenId").performClick()
        assertEquals(activeOpenId, selectedThreadCallbackId)
    }

    @Test
    fun composeUi_showsPinAndChatIcons_andUpdatesImmediatelyOnMoveAndDelete() {
        val now = System.currentTimeMillis()
        val pinnedId = "11111111-1111-4111-8111-111111111111"
        val regularId = "22222222-2222-4222-8222-222222222222"
        val projectId = "proj-tax"

        val pinnedThread = AgentConversationThread(
            conversationId = pinnedId,
            title = "Pinned ROI model",
            subtitle = "",
            createdAt = now - 3_600_000L,
            updatedAt = now - 1_800_000L,
            pinnedAt = now - 600_000L
        )
        val regularThread = AgentConversationThread(
            conversationId = regularId,
            title = "Quarterly tax estimate",
            subtitle = "",
            createdAt = now - 7_200_000L,
            updatedAt = now - 3_600_000L
        )

        val movedCalls = mutableListOf<Pair<List<String>, String?>>()
        val deletedCalls = mutableListOf<Set<String>>()

        composeTestRule.setContent {
            AgentChatsHistoryScreen(
                threads = listOf(pinnedThread, regularThread),
                pinnedThreads = listOf(pinnedThread),
                archivedThreads = emptyList(),
                projects = listOf(
                    AgentProject(
                        id = projectId,
                        name = "Taxes 2026",
                        createdAt = "2026-12-01T00:00:00Z",
                        updatedAt = "2026-12-01T01:00:00Z",
                        threadCount = 0
                    )
                ),
                projectThreadsByProjectId = mapOf(projectId to emptyList()),
                onBackClick = {},
                onSelectThread = {},
                onNewChatClick = {},
                onMoveThreadsToProject = { ids, projId, onResult ->
                    movedCalls.add(ids to projId)
                    onResult(Result.success(Unit))
                },
                onDeleteThreadsWithResult = { ids, onResult ->
                    deletedCalls.add(ids)
                    onResult(Result.success(ids))
                }
            )
        }

        // 1. Pinned row renders pin icon; regular row renders chat icon
        composeTestRule.onNodeWithTag("agent_history_row_pin_icon_$pinnedId", useUnmergedTree = true)
            .assertIsDisplayed()
        composeTestRule.onNodeWithTag("agent_history_row_chat_icon_$regularId", useUnmergedTree = true)
            .assertIsDisplayed()

        // 2. Move regular chat into "Taxes 2026" -> main list row immediately shows project badge
        composeTestRule.onNodeWithTag("agent_history_row_$regularId").performTouchInput { longClick() }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("agent_chat_action_move").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("agent_move_project_item_$projectId").performClick()
        composeTestRule.waitForIdle()

        assertEquals(listOf(listOf(regularId) to projectId), movedCalls)
        composeTestRule.onNodeWithTag("agent_history_row_project_$regularId", useUnmergedTree = true)
            .assertIsDisplayed()

        // 3. Open Projects -> count updated to "1 chat" -> open ProjectDetail -> thread is listed
        composeTestRule.onNodeWithTag("agent_chats_nav_projects").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("1 chat").assertIsDisplayed()
        composeTestRule.onNodeWithTag("agent_project_row_$projectId").performClick()
        composeTestRule.waitForIdle()
        val projectDetailRow = composeTestRule.onNode(
            hasTestTag("agent_history_row_$regularId") and hasAnyAncestor(hasTestTag("agent_project_detail_list"))
        )
        projectDetailRow.assertIsDisplayed()

        // 4. Remove from project inside ProjectDetail -> immediately empty, and ProjectsList drops to "0 chats"
        projectDetailRow.performTouchInput { longClick() }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("agent_chat_action_move").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("agent_move_remove_project_btn").performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("agent_project_detail_empty").assertIsDisplayed()
        composeTestRule.onNodeWithTag("agent_history_sub_back_btn").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("0 chats").assertIsDisplayed()

        // 5. Return to main list and delete the regular chat -> row immediately disappears
        composeTestRule.onNodeWithTag("agent_history_sub_back_btn").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("agent_history_row_$regularId").performTouchInput { longClick() }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("agent_chat_action_delete").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("agent_chat_delete_confirm_btn").performClick()
        composeTestRule.waitForIdle()

        assertEquals(listOf(setOf(regularId)), deletedCalls)
        composeTestRule.onNodeWithTag("agent_history_row_$regularId").assertDoesNotExist()
        composeTestRule.onNodeWithTag("agent_history_row_$pinnedId").assertIsDisplayed()
    }

    @Test
    fun lightThemeHistoryPanelUsesWhiteBackground_whileDarkThemeUsesGray() {
        assertEquals(androidx.compose.ui.graphics.Color.White, resolvedHistoryBackgroundColor(isDarkTheme = false))
        assertEquals(androidx.compose.ui.graphics.Color(0xFF1E1E22), resolvedHistoryBackgroundColor(isDarkTheme = true))

        val thread = AgentConversationThread(
            conversationId = "light-thread-1",
            title = "Tax bracket check",
            subtitle = "Tax calc",
            updatedAt = System.currentTimeMillis() - 120_000L,
            pinnedAt = System.currentTimeMillis() - 60_000L
        )
        composeTestRule.setContent {
            DexCalcTheme(darkTheme = false) {
                AgentChatsHistoryScreen(
                    threads = listOf(thread),
                    pinnedThreads = listOf(thread),
                    onBackClick = {},
                    onSelectThread = {},
                    onNewChatClick = {}
                )
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("agent_history_drawer_panel").assertIsDisplayed()
        composeTestRule.onNodeWithTag("agent_history_row_pin_icon_light-thread-1", useUnmergedTree = true)
            .assertIsDisplayed()
    }

    @Test
    fun artifactsLibraryPanel_supportsDarkAndLightThemesAndFiltering() {
        assertEquals(androidx.compose.ui.graphics.Color(0xFF0E0E0F), resolvedArtifactsBackgroundColor(isDarkTheme = true))
        assertEquals(androidx.compose.ui.graphics.Color(0xFF1B1B1D), resolvedArtifactsCardColor(isDarkTheme = true))
        assertEquals(androidx.compose.ui.graphics.Color(0xFFF7F8FA), resolvedArtifactsBackgroundColor(isDarkTheme = false))
        assertEquals(androidx.compose.ui.graphics.Color.White, resolvedArtifactsCardColor(isDarkTheme = false))

        val now = System.currentTimeMillis()
        val sampleArtifacts = listOf(
            AgentArtifactListItem(
                artifactId = "art_web_1",
                title = "Programming Tutor Bio Link",
                artifactType = "website",
                byteSize = 8_192L,
                createdAt = now - 2 * 86_400_000L
            ),
            AgentArtifactListItem(
                artifactId = "art_pdf_1",
                title = "How to Code: A Beginner's Guide",
                format = "pdf",
                byteSize = 109_363L,
                createdAt = now - 2 * 86_400_000L
            )
        )
        var openedId: String? = null
        composeTestRule.setContent {
            DexCalcTheme(darkTheme = false) {
                AgentArtifactsLibraryPanel(
                    loadArtifacts = { sampleArtifacts },
                    onBack = {},
                    onOpen = { openedId = it.effectiveArtifactId },
                    isDarkTheme = false
                )
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("agent_artifacts_panel").assertIsDisplayed()
        composeTestRule.onNodeWithText("2").assertIsDisplayed()
        composeTestRule.onNodeWithTag("agent_artifact_card_art_web_1").assertIsDisplayed()
        composeTestRule.onNodeWithTag("agent_artifact_card_art_pdf_1").assertIsDisplayed()

        composeTestRule.onNodeWithTag("agent_artifacts_filter_websites").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("agent_artifact_card_art_web_1").assertIsDisplayed()
        composeTestRule.onNodeWithTag("agent_artifact_card_art_pdf_1").assertDoesNotExist()

        composeTestRule.onNodeWithTag("agent_artifact_card_art_web_1").performClick()
        assertEquals("art_web_1", openedId)
    }
}
