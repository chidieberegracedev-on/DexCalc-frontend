package com.example.money

import android.content.Context
import android.os.Looper
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.agent.auth.AgentAuthSessionState
import com.example.agent.auth.ConfigurableAgentSessionTokenProvider
import com.example.agent.config.AgentConfig
import com.example.data.db.DexCalcDatabase
import com.example.money.data.db.MoneyProfileEntity
import com.example.money.data.remote.MoneyAgentActionDto
import com.example.money.data.remote.MoneyAccountDto
import com.example.money.data.remote.MoneyCategoryDto
import com.example.money.data.remote.MoneyCheckinDto
import com.example.money.data.remote.MoneyGoalContributionDto
import com.example.money.data.remote.MoneyGoalDto
import com.example.money.data.remote.MoneyInsightDto
import com.example.money.data.remote.MoneyJsonbText
import com.example.money.data.remote.MoneyProfileDto
import com.example.money.data.remote.MoneyScoreSnapshotDto
import com.example.money.data.remote.MoneySoftDeletePatchDto
import com.example.money.data.remote.MoneySubscriptionDto
import com.example.money.data.remote.MoneySupabaseJson
import com.example.money.data.remote.MoneySupabaseRemoteDataSource
import com.example.money.data.remote.MoneyTransactionDto
import com.example.money.data.repository.MoneyRepository
import com.example.money.domain.MoneyDate
import com.example.money.domain.MoneyMath
import com.example.money.sync.MoneySyncEngine
import com.example.money.sync.MoneySyncMetadataStore
import com.example.money.sync.MoneySyncOutcome
import com.squareup.moshi.Types
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.IOException
import java.math.BigDecimal

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class MoneySyncEngineTest {

    private lateinit var context: Context
    private lateinit var db: DexCalcDatabase
    private lateinit var repo: MoneyRepository
    private lateinit var metadataStore: MoneySyncMetadataStore

    private val testConfig = AgentConfig(
        supabaseUrl = "https://dexcalc-test.supabase.co",
        supabaseAnonPublicKey = "sb_publishable_test_key_12345"
    )

    private val userAToken = "eyJhbGciOiJIUzI1NiJ9.eyJzdWIiOiJ1c2VyX2EifQ.sigA"
    private val userARefreshedToken = "eyJhbGciOiJIUzI1NiJ9.eyJzdWIiOiJ1c2VyX2EifQ.sigA2"
    private val userBToken = "eyJhbGciOiJIUzI1NiJ9.eyJzdWIiOiJ1c2VyX2IifQ.sigB"

    private val userASession = AgentAuthSessionState.AuthenticatedUser(
        userId = "user_a",
        email = "usera@dexcalc.app",
        accessToken = userAToken,
        refreshToken = "refresh_a",
        expiresAtEpochMillis = Long.MAX_VALUE
    )

    private val userBSession = AgentAuthSessionState.AuthenticatedUser(
        userId = "user_b",
        email = "userb@dexcalc.app",
        accessToken = userBToken,
        refreshToken = "refresh_b",
        expiresAtEpochMillis = Long.MAX_VALUE
    )

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences(ConfigurableAgentSessionTokenProvider.PREFS_NAME, Context.MODE_PRIVATE)
            .edit().clear().commit()
        context.getSharedPreferences(MoneySyncMetadataStore.PREFS_NAME, Context.MODE_PRIVATE)
            .edit().clear().commit()

        db = Room.inMemoryDatabaseBuilder(context, DexCalcDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repo = MoneyRepository(db.moneyDao())
        metadataStore = MoneySyncMetadataStore(context)
    }

    @After
    fun tearDown() {
        shadowOf(Looper.getMainLooper()).idle()
        db.close()
    }

    @Test
    fun syncEngine_roundtripsAllUserTables_enforcesHeadersAndFilters_andStripsRoomMetadata() = runBlocking {
        val fakeServer = FakeSupabaseServerInterceptor(expectedAnonKey = testConfig.supabaseAnonPublicKey)
        val tokenProvider = ConfigurableAgentSessionTokenProvider(
            initialState = userASession,
            context = context,
            config = testConfig
        )
        val engine = buildEngine(fakeServer, tokenProvider)

        // Seed starter data + complete onboarding + create all 8 user-managed table rows locally
        repo.ensureStarterData("user_a", "USD")
        repo.saveOnboardingStep3Setup(
            userId = "user_a",
            goalKeys = listOf("save", "debt"),
            trackingMethod = "budget",
            currencyCode = "GBP",
            startingBalanceCents = 1500_25L,
            monthlyBudgetCents = 2400_50L
        )
        repo.completeOnboardingWithAiConsent("user_a", "summary")
        repo.markTourCompleted("user_a")

        val wsInitial = repo.observeWorkspaceData("user_a").first()
        val cashAccount = wsInitial.accounts.first { it.name == "Cash" }
        val foodCat = wsInitial.categories.first { it.name == "Food" }

        repo.saveGoal("user_a", null, "Emergency Fund", "6 months", "bank", 5000_00L, "2027-06-01")
        val goal = repo.observeWorkspaceData("user_a").first().goals.first()
        repo.addGoalContribution("user_a", goal.id, 325_75L, cashAccount.id, "GBP", 0L, goal.targetAmountCents)

        repo.saveSubscription("user_a", null, "Cloud Music", 14_99L, "monthly", "2027-01-15", 3)
        repo.saveTransaction("user_a", null, cashAccount.id, foodCat.id, "expense", 42_50L, "2026-12-10", "Lunch")
        repo.recordCheckinAnswer("user_a", "sub_check", "using_it", subjectId = null, usedDaysOverride = null)

        val outcome = engine.syncUser("user_a")
        assertTrue(outcome is MoneySyncOutcome.Success)
        assertEquals(0, (outcome as MoneySyncOutcome.Success).pendingCount)
        assertEquals(0, db.moneyDao().countPendingDirty("user_a"))

        // Verify all requests carried apikey, Bearer JWT, and user_id=eq.user_a filters
        assertTrue(fakeServer.recordedRequests.isNotEmpty())
        fakeServer.recordedRequests.forEach { req ->
            assertEquals(testConfig.supabaseAnonPublicKey, req.apikey)
            assertEquals("Bearer $userAToken", req.authorization)
            if (req.method == "GET" || req.method == "PATCH") {
                assertEquals("eq.user_a", req.userIdQuery)
            }
            assertFalse("Must never execute HTTP DELETE", req.method == "DELETE")
            req.bodyJson?.let { json ->
                assertFalse("Room dirty field leaked in ${req.table}", json.contains("\"dirty\""))
                assertFalse("Room syncedAt leaked in ${req.table}", json.contains("\"syncedAt\""))
                assertFalse("Room synced_at leaked in ${req.table}", json.contains("\"synced_at\""))
                if (req.table == "money_profiles") {
                    assertFalse("money_profiles must not contain id", json.contains("\"id\""))
                    assertFalse("money_profiles must not contain deleted_at", json.contains("\"deleted_at\""))
                    assertTrue(json.contains("\"onboarding_goals\":[\"save\",\"debt\"]"))
                    assertTrue(json.contains("\"monthly_budget\":2400.5"))
                }
            }
        }

        // Verify FK parent-before-child push ordering: profile -> accounts & categories -> goals & subs -> children
        val pushTables = fakeServer.recordedRequests.filter { it.method == "POST" }.map { it.table }
        val idxProfile = pushTables.indexOf("money_profiles")
        val idxAccount = pushTables.indexOf("money_accounts")
        val idxCategory = pushTables.indexOf("money_categories")
        val idxGoal = pushTables.indexOf("money_goals")
        val idxTx = pushTables.indexOf("money_transactions")
        val idxContrib = pushTables.indexOf("money_goal_contributions")
        assertTrue(idxProfile in 0 until idxAccount)
        assertTrue(idxAccount < idxTx)
        assertTrue(idxCategory < idxTx)
        assertTrue(idxGoal < idxContrib)

        // Verify all 8 tables reached cloud store with BigDecimal amounts preserved
        assertEquals(BigDecimal("2400.50"), fakeServer.profiles["user_a"]?.monthly_budget)
        assertEquals(listOf("save", "debt"), fakeServer.profiles["user_a"]?.onboarding_goals)
        assertEquals(1, fakeServer.accounts.values.count { it.user_id == "user_a" })
        assertTrue(fakeServer.categories.values.count { it.user_id == "user_a" } >= 10) // 9 + debt
        assertEquals(1, fakeServer.goals.values.count { it.user_id == "user_a" })
        assertEquals(1, fakeServer.contributions.values.count { it.user_id == "user_a" })
        assertEquals(1, fakeServer.subscriptions.values.count { it.user_id == "user_a" })
        assertEquals(1, fakeServer.transactions.values.count { it.user_id == "user_a" }) // Lunch
        assertEquals(1, fakeServer.checkins.values.count { it.user_id == "user_a" })

        // Verify server-managed tables were NEVER written
        val serverTables = setOf("money_score_snapshots", "money_insights", "money_agent_actions")
        assertTrue(fakeServer.recordedRequests.none { it.table in serverTables && it.method != "GET" })

        // Repeating sync immediately should be a 0-write no-op (cursor prevents redundant transfers)
        fakeServer.recordedRequests.clear()
        val secondOutcome = engine.syncUser("user_a")
        assertTrue(secondOutcome is MoneySyncOutcome.Success)
        assertEquals(0, (secondOutcome as MoneySyncOutcome.Success).pushedCount)
        assertTrue(fakeServer.recordedRequests.none { it.method == "POST" || it.method == "PATCH" })
    }

    @Test
    fun syncEngine_retries401OnceViaRefreshToken_andHandlesUnrecoverable401Gracefully() = runBlocking {
        val fakeServer = FakeSupabaseServerInterceptor(expectedAnonKey = testConfig.supabaseAnonPublicKey)
        fakeServer.failTokenWith401 = userAToken

        var refreshCalled = 0
        val tokenProvider = ConfigurableAgentSessionTokenProvider(
            initialState = userASession,
            context = context,
            config = testConfig,
            tokenRefreshCallback = {
                refreshCalled++
                userASession.copy(accessToken = userARefreshedToken)
            }
        )
        val engine = buildEngine(fakeServer, tokenProvider)
        repo.ensureStarterData("user_a", "USD")
        val ws = repo.observeWorkspaceData("user_a").first()
        repo.saveTransaction(
            "user_a",
            null,
            ws.accounts.first().id,
            ws.categories.first().id,
            "expense",
            19_99L,
            "2026-12-11",
            "Coffee Beans"
        )

        // First call gets 401 -> refreshes token -> retries cleanly
        val ok = engine.syncUser("user_a")
        assertTrue(ok is MoneySyncOutcome.Success)
        assertEquals(1, refreshCalled)
        assertEquals(0, db.moneyDao().countPendingDirty("user_a"))

        // Now reject even the refreshed token and make refresh return null -> session transitions to Expired & dirty data stays safe
        fakeServer.failTokenWith401 = userARefreshedToken
        val failingProvider = ConfigurableAgentSessionTokenProvider(
            initialState = userASession.copy(accessToken = userARefreshedToken),
            context = context,
            config = testConfig,
            tokenRefreshCallback = { null }
        )
        val failingEngine = buildEngine(fakeServer, failingProvider)
        repo.saveTransaction(
            "user_a",
            null,
            ws.accounts.first().id,
            ws.categories.first().id,
            "expense",
            7_50L,
            "2026-12-12",
            "Tea"
        )

        val authOutcome = failingEngine.syncUser("user_a")
        assertTrue(authOutcome is MoneySyncOutcome.AuthExpired)
        assertTrue(failingProvider.sessionState.value is AgentAuthSessionState.Expired)
        assertTrue("Local dirty transaction must remain preserved", db.moneyDao().countPendingDirty("user_a") >= 1)
    }

    @Test
    fun guestMode_staysStrictlyLocal_andNeverReassignsToSignedInUser() = runBlocking {
        val fakeServer = FakeSupabaseServerInterceptor(expectedAnonKey = testConfig.supabaseAnonPublicKey)
        val guestSession = AgentAuthSessionState.GuestSession(
            guestSessionId = "guest_device_1",
            accessToken = "eyJhbGciOiJIUzI1NiJ9.eyJzdWIiOiJndWVzdCJ9.sigG",
            expiresAtEpochMillis = Long.MAX_VALUE
        )
        val tokenProvider = ConfigurableAgentSessionTokenProvider(
            initialState = guestSession,
            context = context,
            config = testConfig
        )
        val engine = buildEngine(fakeServer, tokenProvider)

        // Populate guest transactions under both LOCAL_USER_ID and guest:*
        repo.ensureStarterData(MoneyRepository.LOCAL_USER_ID, "USD")
        val localWs = repo.observeWorkspaceData(MoneyRepository.LOCAL_USER_ID).first()
        repo.saveTransaction(
            MoneyRepository.LOCAL_USER_ID,
            null,
            localWs.accounts.first().id,
            localWs.categories.first().id,
            "expense",
            55_00L,
            "2026-12-09",
            "Guest Dinner"
        )

        val guestOutcome1 = engine.syncUser(MoneyRepository.LOCAL_USER_ID)
        val guestOutcome2 = engine.syncUser("guest:guest_device_1")
        assertTrue(guestOutcome1 is MoneySyncOutcome.SkippedUnauthenticated && guestOutcome1.isGuest)
        assertTrue(guestOutcome2 is MoneySyncOutcome.SkippedUnauthenticated && guestOutcome2.isGuest)
        assertEquals(0, fakeServer.recordedRequests.size)

        // Now sign in as userA and sync: guest records MUST NOT move to userA or hit cloud
        tokenProvider.updateSession(userASession)
        repo.ensureStarterData("user_a", "USD")
        val authOutcome = engine.syncUser("user_a")
        assertTrue(authOutcome is MoneySyncOutcome.Success)

        val localAfter = repo.observeWorkspaceData(MoneyRepository.LOCAL_USER_ID).first()
        val userAAfter = repo.observeWorkspaceData("user_a").first()
        assertEquals(1, localAfter.transactions.size)
        assertEquals("Guest Dinner", localAfter.transactions.first().note)
        assertTrue("Guest data must NEVER upload to user_a", userAAfter.transactions.isEmpty())
        assertTrue(fakeServer.transactions.values.none { it.note == "Guest Dinner" })
    }

    @Test
    fun offlineCreateEditAndSoftDelete_syncIdempotentlyWithoutHttpDelete() = runBlocking {
        val fakeServer = FakeSupabaseServerInterceptor(expectedAnonKey = testConfig.supabaseAnonPublicKey)
        val tokenProvider = ConfigurableAgentSessionTokenProvider(
            initialState = userASession,
            context = context,
            config = testConfig
        )
        val engine = buildEngine(fakeServer, tokenProvider)

        repo.ensureStarterData("user_a", "USD")
        val ws = repo.observeWorkspaceData("user_a").first()
        val cash = ws.accounts.first()
        val food = ws.categories.first()

        // Create transaction while offline
        fakeServer.simulateOffline = true
        repo.saveTransaction("user_a", null, cash.id, food.id, "expense", 18_00L, "2026-12-10", "Offline Bagel")
        val txId = repo.observeWorkspaceData("user_a").first().transactions.first().id

        val offlineOutcome = engine.syncUser("user_a")
        assertTrue(offlineOutcome is MoneySyncOutcome.Offline)
        assertTrue(offlineOutcome.let { it as MoneySyncOutcome.Offline }.pendingCount >= 1)

        // Reconnect -> sync pushes create using same UUID
        fakeServer.simulateOffline = false
        val reconnectOutcome = engine.syncUser("user_a")
        assertTrue(reconnectOutcome is MoneySyncOutcome.Success)
        assertEquals("Offline Bagel", fakeServer.transactions[txId]?.note)
        assertEquals(null, fakeServer.transactions[txId]?.deleted_at)

        // Soft delete synced transaction offline -> reconnect -> PATCH sets deleted_at without HTTP DELETE
        fakeServer.recordedRequests.clear()
        repo.softDeleteTransaction(txId)
        val deleteSync = engine.syncUser("user_a")
        assertTrue(deleteSync is MoneySyncOutcome.Success)
        val patchReq = fakeServer.recordedRequests.firstOrNull {
            it.method == "PATCH" && it.table == "money_transactions"
        }
        assertNotNull(patchReq)
        assertTrue(fakeServer.recordedRequests.none { it.method == "DELETE" })
        assertNotNull(fakeServer.transactions[txId]?.deleted_at)
        assertTrue(repo.observeWorkspaceData("user_a").first().transactions.isEmpty())
    }

    @Test
    fun lwwConflictResolution_preservesNewerDirtyLocal_andAcceptsNewerRemoteAcrossTimezones() = runBlocking {
        val fakeServer = FakeSupabaseServerInterceptor(expectedAnonKey = testConfig.supabaseAnonPublicKey)
        val tokenProvider = ConfigurableAgentSessionTokenProvider(
            initialState = userASession,
            context = context,
            config = testConfig
        )
        val engine = buildEngine(fakeServer, tokenProvider)

        repo.ensureStarterData("user_a", "USD")
        val ws = repo.observeWorkspaceData("user_a").first()
        val cash = ws.accounts.first()
        val food = ws.categories.first()
        repo.saveTransaction("user_a", null, cash.id, food.id, "expense", 10_00L, "2026-12-10", "Initial Note")
        assertTrue(engine.syncUser("user_a") is MoneySyncOutcome.Success)

        val txId = repo.observeWorkspaceData("user_a").first().transactions.first().id

        // Case 1: Remote has OLDER timestamp (with +00:00 microseconds) vs dirty newer local -> local wins & pushes!
        val localTx = db.moneyDao().getTransactionById(txId)!!
        val newerLocal = localTx.copy(
            note = "Local Winner",
            updatedAt = "2026-12-15T12:00:05.000Z",
            dirty = true
        )
        db.moneyDao().upsertTransaction(newerLocal)
        fakeServer.transactions[txId] = fakeServer.transactions[txId]!!.copy(
            note = "Stale Remote",
            updated_at = "2026-12-15T12:00:01.123456+00:00"
        )
        metadataStore.setTableCursor("user_a", MoneySyncEngine.TABLE_TRANSACTIONS, "2026-12-15T12:00:00.000Z")

        assertTrue(engine.syncUser("user_a") is MoneySyncOutcome.Success)
        assertEquals("Local Winner", db.moneyDao().getTransactionById(txId)?.note)
        assertEquals("Local Winner", fakeServer.transactions[txId]?.note)

        // Case 2: Remote is strictly newer than clean local -> remote overwrites local!
        fakeServer.transactions[txId] = fakeServer.transactions[txId]!!.copy(
            note = "Newer Remote Edit",
            amount = BigDecimal("99.95"),
            updated_at = "2026-12-15T12:05:00.000000+00:00"
        )
        assertTrue(engine.syncUser("user_a") is MoneySyncOutcome.Success)
        val afterPull = db.moneyDao().getTransactionById(txId)!!
        assertEquals("Newer Remote Edit", afterPull.note)
        assertEquals(99_95L, afterPull.amountCents)
        assertFalse(afterPull.dirty)
    }

    @Test
    fun serverManagedTables_pullJsonbCleanly_andMultiUserAccountsStayIsolated() = runBlocking {
        val fakeServer = FakeSupabaseServerInterceptor(expectedAnonKey = testConfig.supabaseAnonPublicKey)
        // Seed user_a and user_b server records
        fakeServer.profiles["user_a"] = MoneyProfileDto(
            user_id = "user_a",
            currency_code = "EUR",
            timezone = "Europe/London",
            monthly_budget = BigDecimal("1800.00"),
            onboarding_goals = listOf("save"),
            tracking_method = "budget",
            onboarding_completed_at = "2026-12-01T10:00:00Z",
            tour_completed_at = "2026-12-01T10:05:00Z",
            ai_data_access = "off",
            ai_access_decided_at = "2026-12-01T10:02:00Z",
            created_at = "2026-12-01T10:00:00Z",
            updated_at = "2026-12-01T10:05:00Z"
        )
        fakeServer.accounts["acc_cloud_a"] = MoneyAccountDto(
            id = "acc_cloud_a",
            user_id = "user_a",
            name = "Cloud Euro Bank",
            type = "bank",
            icon = "bank",
            opening_balance = BigDecimal("420.50"),
            sort_order = 0,
            created_at = "2026-12-01T10:00:00Z",
            updated_at = "2026-12-01T10:05:00Z"
        )
        fakeServer.categories["cat_cloud_a"] = MoneyCategoryDto(
            id = "cat_cloud_a",
            user_id = "user_a",
            name = "Dining",
            icon = "food",
            kind = "expense",
            system_key = "food",
            created_at = "2026-12-01T10:00:00Z",
            updated_at = "2026-12-01T10:05:00Z"
        )
        fakeServer.scoreSnapshots.add(
            MoneyScoreSnapshotDto(
                user_id = "user_a",
                as_of = "2026-12-16",
                score = 84,
                confidence = "high",
                components = MoneyJsonbText("[{\"key\":\"savings_rate\",\"score\":90}]"),
                ruleset_version = 1,
                created_at = "2026-12-16T07:00:00Z"
            )
        )
        fakeServer.insights.add(
            MoneyInsightDto(
                id = "ins_a1",
                user_id = "user_a",
                kind = "cashflow",
                severity = "info",
                title = "Strong savings pace",
                body = "Saved 22% this month",
                data = MoneyJsonbText("{\"pct\":22}"),
                impact_amount = BigDecimal("350.00"),
                dedupe_key = "cashflow_2026_12",
                generated_for = "2026-12-16",
                status = "new",
                created_at = "2026-12-16T07:00:00Z"
            )
        )
        fakeServer.actions.add(
            MoneyAgentActionDto(
                id = "act_a1",
                user_id = "user_a",
                type = "adjust_budget",
                title = "Raise groceries cap",
                rationale = "Matches seasonal holiday spend",
                payload = MoneyJsonbText("{\"budget\":600}"),
                status = "pending",
                created_at = "2026-12-16T07:01:00Z"
            )
        )
        // Return raw JSON objects/arrays in PostgREST server-managed responses
        fakeServer.emitRawJsonbObjects = true

        fakeServer.profiles["user_b"] = MoneyProfileDto(
            user_id = "user_b",
            currency_code = "JPY",
            timezone = "Asia/Tokyo",
            created_at = "2026-12-01T10:00:00Z",
            updated_at = "2026-12-01T10:05:00Z"
        )

        val tokenProvider = ConfigurableAgentSessionTokenProvider(
            initialState = userASession,
            context = context,
            config = testConfig
        )
        val engine = buildEngine(fakeServer, tokenProvider)

        // Ensure fresh starter placeholders for user_a exist locally before sync
        repo.ensureStarterData("user_a", "USD")
        assertTrue(engine.syncUser("user_a") is MoneySyncOutcome.Success)

        val wsA = repo.observeWorkspaceData("user_a").first()
        assertEquals("EUR", wsA.profile?.currencyCode)
        // Unreferenced starter placeholder Cash should have been pruned cleanly in favor of Cloud Euro Bank!
        assertEquals(listOf("Cloud Euro Bank"), wsA.accounts.map { it.name })
        assertEquals(420_50L, wsA.accounts.first().openingBalanceCents)
        assertFalse("ai_data_access = off must stay disallowed", repo.isAiDataAccessPermitted(wsA.profile))
        assertEquals(84, wsA.latestScore?.score)
        assertTrue(wsA.latestScore?.componentsJson?.contains("savings_rate") == true)
        assertEquals(1, wsA.insights.size)
        assertTrue(wsA.insights.first().dataJson.contains("22"))
        assertEquals(1, wsA.pendingActions.size)
        assertTrue(wsA.pendingActions.first().payloadJson.contains("600"))

        // Switch to user_b -> user_a data stays completely isolated from user_b
        tokenProvider.updateSession(userBSession)
        repo.ensureStarterData("user_b", "USD")
        assertTrue(engine.syncUser("user_b") is MoneySyncOutcome.Success)

        val wsB = repo.observeWorkspaceData("user_b").first()
        assertEquals("JPY", wsB.profile?.currencyCode)
        assertTrue(wsB.insights.isEmpty())
        assertTrue(wsB.pendingActions.isEmpty())
        assertEquals("EUR", repo.observeWorkspaceData("user_a").first().profile?.currencyCode)
    }

    private fun buildEngine(
        fakeServer: FakeSupabaseServerInterceptor,
        tokenProvider: ConfigurableAgentSessionTokenProvider
    ): MoneySyncEngine {
        val okHttp = OkHttpClient.Builder()
            .addInterceptor(fakeServer)
            .build()
        val remote = MoneySupabaseRemoteDataSource(
            config = testConfig,
            tokenProvider = tokenProvider,
            okHttpClientOverride = okHttp
        )
        return MoneySyncEngine(
            dao = db.moneyDao(),
            remote = remote,
            metadataStore = metadataStore
        )
    }
}

internal class FakeSupabaseServerInterceptor(
    private val expectedAnonKey: String
) : Interceptor {

    data class RecordedRequest(
        val method: String,
        val table: String,
        val userIdQuery: String?,
        val updatedAtQuery: String?,
        val apikey: String?,
        val authorization: String?,
        val bodyJson: String?
    )

    private val moshi = MoneySupabaseJson.buildMoshi()

    var simulateOffline: Boolean = false
    var failTokenWith401: String? = null
    var emitRawJsonbObjects: Boolean = false

    val recordedRequests = mutableListOf<RecordedRequest>()

    val profiles = linkedMapOf<String, MoneyProfileDto>()
    val accounts = linkedMapOf<String, MoneyAccountDto>()
    val categories = linkedMapOf<String, MoneyCategoryDto>()
    val goals = linkedMapOf<String, MoneyGoalDto>()
    val contributions = linkedMapOf<String, MoneyGoalContributionDto>()
    val subscriptions = linkedMapOf<String, MoneySubscriptionDto>()
    val transactions = linkedMapOf<String, MoneyTransactionDto>()
    val checkins = linkedMapOf<String, MoneyCheckinDto>()

    val scoreSnapshots = mutableListOf<MoneyScoreSnapshotDto>()
    val insights = mutableListOf<MoneyInsightDto>()
    val actions = mutableListOf<MoneyAgentActionDto>()

    override fun intercept(chain: Interceptor.Chain): Response {
        if (simulateOffline) {
            throw IOException("Simulated network offline")
        }
        val req = chain.request()
        val url = req.url
        val table = url.pathSegments.lastOrNull().orEmpty()
        val apikey = req.header("apikey")
        val auth = req.header("Authorization")
        val bodyJson = req.body?.let { body ->
            val buf = Buffer()
            body.writeTo(buf)
            buf.readUtf8()
        }

        recordedRequests.add(
            RecordedRequest(
                method = req.method,
                table = table,
                userIdQuery = url.queryParameter("user_id"),
                updatedAtQuery = url.queryParameter("updated_at"),
                apikey = apikey,
                authorization = auth,
                bodyJson = bodyJson
            )
        )

        if (apikey != expectedAnonKey || auth.isNullOrBlank() || !auth.startsWith("Bearer ")) {
            return response(req, 401, """{"message":"Invalid auth headers"}""")
        }
        val bearer = auth.removePrefix("Bearer ").trim()
        if (failTokenWith401 != null && bearer == failTokenWith401) {
            return response(req, 401, """{"message":"JWT expired"}""")
        }

        val userFilter = url.queryParameter("user_id")?.removePrefix("eq.")
        val updatedGt = url.queryParameter("updated_at")?.removePrefix("gt.")

        return when (table) {
            "money_profiles" -> handleProfiles(req, req.method, userFilter, updatedGt, bodyJson)
            "money_accounts" -> handleEntityTable(req, userFilter, updatedGt, bodyJson, accounts, MoneyAccountDto::class.java, { it.id }, { it.user_id }, { it.updated_at }) { row, patch ->
                row.copy(deleted_at = patch.deleted_at, updated_at = patch.updated_at)
            }
            "money_categories" -> handleEntityTable(req, userFilter, updatedGt, bodyJson, categories, MoneyCategoryDto::class.java, { it.id }, { it.user_id }, { it.updated_at }) { row, patch ->
                row.copy(deleted_at = patch.deleted_at, updated_at = patch.updated_at)
            }
            "money_goals" -> handleEntityTable(req, userFilter, updatedGt, bodyJson, goals, MoneyGoalDto::class.java, { it.id }, { it.user_id }, { it.updated_at }) { row, patch ->
                row.copy(deleted_at = patch.deleted_at, updated_at = patch.updated_at)
            }
            "money_goal_contributions" -> handleEntityTable(req, userFilter, updatedGt, bodyJson, contributions, MoneyGoalContributionDto::class.java, { it.id }, { it.user_id }, { it.updated_at }) { row, patch ->
                row.copy(deleted_at = patch.deleted_at, updated_at = patch.updated_at)
            }
            "money_subscriptions" -> handleEntityTable(req, userFilter, updatedGt, bodyJson, subscriptions, MoneySubscriptionDto::class.java, { it.id }, { it.user_id }, { it.updated_at }) { row, patch ->
                row.copy(deleted_at = patch.deleted_at, updated_at = patch.updated_at)
            }
            "money_transactions" -> handleEntityTable(req, userFilter, updatedGt, bodyJson, transactions, MoneyTransactionDto::class.java, { it.id }, { it.user_id }, { it.updated_at }) { row, patch ->
                row.copy(deleted_at = patch.deleted_at, updated_at = patch.updated_at)
            }
            "money_checkins" -> handleEntityTable(req, userFilter, updatedGt, bodyJson, checkins, MoneyCheckinDto::class.java, { it.id }, { it.user_id }, { it.updated_at }) { row, patch ->
                row.copy(deleted_at = patch.deleted_at, updated_at = patch.updated_at)
            }
            "money_score_snapshots" -> {
                if (req.method != "GET") return response(req, 403, """{"message":"Read-only"}""")
                val items = scoreSnapshots.filter { userFilter == null || it.user_id == userFilter }
                    .sortedByDescending { it.as_of }
                if (emitRawJsonbObjects && items.isNotEmpty()) {
                    val item = items.first()
                    val json = """[{"user_id":"${item.user_id}","as_of":"${item.as_of}","score":${item.score},"confidence":"${item.confidence}","components":${item.components.raw},"ruleset_version":${item.ruleset_version},"created_at":"${item.created_at}"}]"""
                    return response(req, 200, json)
                }
                val listType = Types.newParameterizedType(List::class.java, MoneyScoreSnapshotDto::class.java)
                response(req, 200, moshi.adapter<List<MoneyScoreSnapshotDto>>(listType).toJson(items))
            }
            "money_insights" -> {
                if (req.method != "GET") return response(req, 403, """{"message":"Read-only"}""")
                val items = insights.filter { (userFilter == null || it.user_id == userFilter) && it.status == "new" }
                if (emitRawJsonbObjects && items.isNotEmpty()) {
                    val item = items.first()
                    val json = """[{"id":"${item.id}","user_id":"${item.user_id}","kind":"${item.kind}","severity":"${item.severity}","title":"${item.title}","body":"${item.body}","data":${item.data.raw},"impact_amount":${item.impact_amount},"dedupe_key":"${item.dedupe_key}","generated_for":"${item.generated_for}","status":"${item.status}","created_at":"${item.created_at}"}]"""
                    return response(req, 200, json)
                }
                val listType = Types.newParameterizedType(List::class.java, MoneyInsightDto::class.java)
                response(req, 200, moshi.adapter<List<MoneyInsightDto>>(listType).toJson(items))
            }
            "money_agent_actions" -> {
                if (req.method != "GET") return response(req, 403, """{"message":"Read-only"}""")
                val items = actions.filter { (userFilter == null || it.user_id == userFilter) && it.status == "pending" }
                if (emitRawJsonbObjects && items.isNotEmpty()) {
                    val item = items.first()
                    val json = """[{"id":"${item.id}","user_id":"${item.user_id}","type":"${item.type}","title":"${item.title}","rationale":"${item.rationale}","payload":${item.payload.raw},"status":"${item.status}","created_at":"${item.created_at}"}]"""
                    return response(req, 200, json)
                }
                val listType = Types.newParameterizedType(List::class.java, MoneyAgentActionDto::class.java)
                response(req, 200, moshi.adapter<List<MoneyAgentActionDto>>(listType).toJson(items))
            }
            else -> response(req, 404, """{"message":"Unknown table $table"}""")
        }
    }

    private fun handleProfiles(
        req: okhttp3.Request,
        method: String,
        userFilter: String?,
        updatedGt: String?,
        bodyJson: String?
    ): Response {
        val listType = Types.newParameterizedType(List::class.java, MoneyProfileDto::class.java)
        val adapter = moshi.adapter<List<MoneyProfileDto>>(listType)
        return when (method) {
            "GET" -> {
                val list = profiles.values.filter {
                    (userFilter == null || it.user_id == userFilter) &&
                        (updatedGt == null || MoneyDate.compareUtcIso(it.updated_at, updatedGt) > 0)
                }
                response(req, 200, adapter.toJson(list))
            }
            "POST" -> {
                val incoming = adapter.fromJson(bodyJson ?: "[]").orEmpty()
                incoming.forEach { profiles[it.user_id] = it }
                response(req, 201, adapter.toJson(incoming))
            }
            else -> response(req, 405, """{"message":"Unsupported"}""")
        }
    }

    private fun <T> handleEntityTable(
        req: okhttp3.Request,
        userFilter: String?,
        updatedGt: String?,
        bodyJson: String?,
        store: MutableMap<String, T>,
        clazz: Class<T>,
        idOf: (T) -> String,
        userOf: (T) -> String,
        updatedAtOf: (T) -> String,
        applyPatch: (T, MoneySoftDeletePatchDto) -> T
    ): Response {
        val listType = Types.newParameterizedType(List::class.java, clazz)
        val listAdapter = moshi.adapter<List<T>>(listType)
        return when (req.method) {
            "GET" -> {
                val limit = req.url.queryParameter("limit")?.toIntOrNull() ?: 200
                val offset = req.url.queryParameter("offset")?.toIntOrNull() ?: 0
                val filtered = store.values
                    .filter {
                        (userFilter == null || userOf(it) == userFilter) &&
                            (updatedGt == null || MoneyDate.compareUtcIso(updatedAtOf(it), updatedGt) > 0)
                    }
                    .sortedWith { a, b -> MoneyDate.compareUtcIso(updatedAtOf(a), updatedAtOf(b)) }
                    .drop(offset)
                    .take(limit)
                response(req, 200, listAdapter.toJson(filtered))
            }
            "POST" -> {
                val incoming = listAdapter.fromJson(bodyJson ?: "[]").orEmpty()
                incoming.forEach { store[idOf(it)] = it }
                response(req, 201, listAdapter.toJson(incoming))
            }
            "PATCH" -> {
                val targetId = req.url.queryParameter("id")?.removePrefix("eq.")
                val patch = moshi.adapter(MoneySoftDeletePatchDto::class.java).fromJson(bodyJson ?: "{}")!!
                val existing = targetId?.let { store[it] }
                if (existing != null && (userFilter == null || userOf(existing) == userFilter)) {
                    val patched = applyPatch(existing, patch)
                    store[targetId] = patched
                    response(req, 200, listAdapter.toJson(listOf(patched)))
                } else {
                    response(req, 200, "[]")
                }
            }
            else -> response(req, 405, """{"message":"Method not allowed"}""")
        }
    }

    private fun response(req: okhttp3.Request, code: Int, jsonBody: String): Response {
        return Response.Builder()
            .request(req)
            .protocol(Protocol.HTTP_1_1)
            .code(code)
            .message(if (code in 200..299) "OK" else "Error")
            .body(jsonBody.toResponseBody("application/json".toMediaType()))
            .build()
    }
}
