package com.example.money

import android.app.Application
import android.content.Context
import android.os.Looper
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.agent.auth.AgentAuthSessionState
import com.example.agent.auth.ConfigurableAgentSessionTokenProvider
import com.example.agent.config.AgentConfig
import com.example.data.db.DexCalcDatabase
import com.example.money.data.db.MoneyAccountEntity
import com.example.money.data.remote.MoneySupabaseRemoteDataSource
import com.example.money.data.remote.MoneyTransactionDto
import com.example.money.data.repository.MoneyRepository
import com.example.money.domain.MoneyDate
import com.example.money.domain.MoneyMath
import com.example.money.sync.MoneySyncMetadataStore
import com.example.money.sync.MoneySyncStatus
import com.example.money.ui.MoneyActiveSheetHost
import com.example.money.ui.MoneyPalette
import com.example.money.ui.MoneySyncStatusPill
import com.example.money.viewmodel.MoneySheetState
import com.example.money.viewmodel.MoneyViewModel
import com.example.ui.theme.DexCalcTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.math.BigDecimal

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class MoneySyncViewModelAndUiTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private lateinit var app: Application
    private lateinit var db: DexCalcDatabase

    private val testConfig = AgentConfig(
        supabaseUrl = "https://dexcalc-test.supabase.co",
        supabaseAnonPublicKey = "sb_publishable_test_key_12345"
    )

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        app.getSharedPreferences(ConfigurableAgentSessionTokenProvider.PREFS_NAME, Context.MODE_PRIVATE)
            .edit().clear().commit()
        app.getSharedPreferences(MoneySyncMetadataStore.PREFS_NAME, Context.MODE_PRIVATE)
            .edit().clear().commit()

        db = Room.inMemoryDatabaseBuilder(app, DexCalcDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun viewModel_guestIsolation_andAuthSessionSwitchSyncsOnlySignedInUser() = runBlocking {
        val fakeServer = FakeSupabaseServerInterceptor(expectedAnonKey = testConfig.supabaseAnonPublicKey)
        fakeServer.accounts["cloud_acc_1"] = com.example.money.data.remote.MoneyAccountDto(
            id = "cloud_acc_1",
            user_id = "user_cloud",
            name = "Checking",
            type = "bank",
            icon = "bank",
            opening_balance = BigDecimal("100.00"),
            sort_order = 0,
            created_at = "2026-12-01T00:00:00Z",
            updated_at = "2026-12-01T00:00:00Z"
        )
        fakeServer.categories["cloud_cat_1"] = com.example.money.data.remote.MoneyCategoryDto(
            id = "cloud_cat_1",
            user_id = "user_cloud",
            name = "Food",
            icon = "food",
            kind = "expense",
            system_key = "food",
            created_at = "2026-12-01T00:00:00Z",
            updated_at = "2026-12-01T00:00:00Z"
        )
        fakeServer.transactions["cloud_tx_1"] = MoneyTransactionDto(
            id = "cloud_tx_1",
            user_id = "user_cloud",
            account_id = "cloud_acc_1",
            category_id = "cloud_cat_1",
            kind = "expense",
            amount = BigDecimal("24.50"),
            occurred_on = "2026-12-10",
            note = "Cloud Groceries",
            created_at = "2026-12-10T10:00:00Z",
            updated_at = "2026-12-10T10:00:00Z"
        )

        val guestSession = AgentAuthSessionState.GuestSession(
            guestSessionId = "guest:local_guest",
            accessToken = "eyJhbGciOiJIUzI1NiJ9.eyJzdWIiOiJndWVzdCJ9.sigG",
            expiresAtEpochMillis = Long.MAX_VALUE
        )
        val tokenProvider = ConfigurableAgentSessionTokenProvider(
            initialState = guestSession,
            context = app,
            config = testConfig
        )
        val remote = MoneySupabaseRemoteDataSource(
            config = testConfig,
            tokenProvider = tokenProvider,
            okHttpClientOverride = OkHttpClient.Builder().addInterceptor(fakeServer).build()
        )
        val vm = MoneyViewModel(app)
        vm.configureSyncForTest(
            testDao = db.moneyDao(),
            testTokenProvider = tokenProvider,
            testRemoteDataSource = remote,
            testMetadataStore = MoneySyncMetadataStore(app),
            enableBackgroundWorkerScheduling = false
        )
        val collectorJob = launch { vm.uiState.collect {} }

        try {
            awaitCondition { vm.uiState.value.userId == "guest:local_guest" }
            assertTrue(vm.uiState.value.syncStatus is MoneySyncStatus.LocalOnly)

            val guestWs = vm.repository.observeWorkspaceData("guest:local_guest").first()
            vm.saveTransaction(
                existingId = null,
                accountId = guestWs.accounts.first().id,
                categoryId = guestWs.categories.first().id,
                kind = "expense",
                amountRaw = "15",
                occurredOn = "2026-12-11",
                note = "Guest Coffee"
            )
            vm.syncNow()
            shadowOf(Looper.getMainLooper()).idle()
            delay(100)
            shadowOf(Looper.getMainLooper()).idle()
            assertEquals(0, fakeServer.recordedRequests.size)
            assertTrue(vm.uiState.value.syncStatus is MoneySyncStatus.LocalOnly)

            // Forward AuthenticatedUser from AgentViewModel -> triggers automatic pull/sync for user_cloud
            val authSession = AgentAuthSessionState.AuthenticatedUser(
                userId = "user_cloud",
                email = "cloud@dexcalc.app",
                accessToken = "eyJhbGciOiJIUzI1NiJ9.eyJzdWIiOiJ1c2VyX2Nsb3VkIn0.sigC",
                refreshToken = "refresh_cloud",
                expiresAtEpochMillis = Long.MAX_VALUE
            )
            vm.onAuthSessionChanged(authSession)
            awaitCondition {
                vm.uiState.value.userId == "user_cloud" && vm.uiState.value.syncStatus is MoneySyncStatus.Synced
            }

            // Guest data stays local and untouched; user_cloud receives only cloud transactions
            val guestTxNotes = vm.repository.observeWorkspaceData("guest:local_guest").first().transactions.map { it.note }
            val cloudTxNotes = vm.repository.observeWorkspaceData("user_cloud").first().transactions.map { it.note }
            assertEquals(listOf("Guest Coffee"), guestTxNotes)
            assertEquals(listOf("Cloud Groceries"), cloudTxNotes)
            assertTrue(fakeServer.transactions.values.none { it.note == "Guest Coffee" })
        } finally {
            collectorJob.cancel()
        }
    }

    @Test
    fun syncStatusPill_rendersStatesCorrectly_andMeets48dpTouchTarget() {
        var clickedCount = 0
        val currentStatus = androidx.compose.runtime.mutableStateOf<MoneySyncStatus>(MoneySyncStatus.LocalOnly)
        val pendingCount = androidx.compose.runtime.mutableStateOf(0)
        val userId = androidx.compose.runtime.mutableStateOf(MoneyRepository.LOCAL_USER_ID)

        composeTestRule.setContent {
            DexCalcTheme(darkTheme = true) {
                val palette = MoneyPalette.fromDexTheme(true)
                MoneySyncStatusPill(
                    syncStatus = currentStatus.value,
                    pendingSyncCount = pendingCount.value,
                    userId = userId.value,
                    palette = palette,
                    onClick = { clickedCount++ }
                )
            }
        }

        val pillBounds = composeTestRule.onNodeWithTag("money_sync_status_pill")
            .assertIsDisplayed()
            .assertTextContains("Local only")
            .getUnclippedBoundsInRoot()
        assertTrue((pillBounds.bottom - pillBounds.top) >= 48.dp)

        composeTestRule.runOnIdle {
            userId.value = "user_1"
            pendingCount.value = 2
            currentStatus.value = MoneySyncStatus.Offline(2)
        }
        composeTestRule.onNodeWithTag("money_sync_status_pill")
            .assertTextContains("Offline · 2")
            .performClick()
        assertEquals(1, clickedCount)

        composeTestRule.runOnIdle {
            pendingCount.value = 0
            currentStatus.value = MoneySyncStatus.Synced("2026-12-17T02:00:00Z", 0)
        }
        composeTestRule.onNodeWithTag("money_sync_status_pill").assertTextContains("Synced")

        composeTestRule.runOnIdle {
            currentStatus.value = MoneySyncStatus.Error("Network error", 1, true)
        }
        composeTestRule.onNodeWithTag("money_sync_status_pill")
            .assertTextContains("Sync paused · Retry")
            .performClick()
        assertEquals(2, clickedCount)
    }

    @Test
    fun settingsSheet_showsCloudSyncRow_andTriggersSyncNowWhenAuthenticated() {
        val nowIso = MoneyDate.nowUtcIso()
        var syncNowCalls = 0
        val syncStatusState = androidx.compose.runtime.mutableStateOf<MoneySyncStatus>(
            MoneySyncStatus.Offline(pendingCount = 3)
        )
        val userIdState = androidx.compose.runtime.mutableStateOf("user_auth_1")

        composeTestRule.setContent {
            DexCalcTheme(darkTheme = false) {
                val palette = MoneyPalette.fromDexTheme(false)
                MoneyActiveSheetHost(
                    sheetState = MoneySheetState.Settings,
                    currencyCode = "USD",
                    accounts = listOf(MoneyAccountEntity("a1", "user_auth_1", "Cash", "cash", "coin", 0L, 0, nowIso, nowIso)),
                    categories = emptyList(),
                    goalSummaries = emptyList(),
                    monthlyBudget = MoneyMath.ZERO,
                    aiDataAccessTier = "full",
                    aiAccessDecidedAt = nowIso,
                    syncStatus = syncStatusState.value,
                    pendingSyncCount = 3,
                    userId = userIdState.value,
                    palette = palette,
                    onDismiss = {},
                    onSaveTransaction = { _, _, _, _, _, _, _ -> },
                    onDeleteTransaction = {},
                    onSaveAccount = { _, _, _, _ -> },
                    onDeleteAccount = {},
                    onSaveGoal = { _, _, _, _, _, _ -> },
                    onAddGoalContribution = { _, _, _ -> },
                    onDeleteGoal = {},
                    onSaveSubscription = { _, _, _, _, _, _ -> },
                    onDeleteSubscription = {},
                    onSaveCategory = { _, _, _, _ -> },
                    onDeleteCategory = {},
                    onSelectQuickCurrency = {},
                    onOpenCurrencyPicker = {},
                    onOpenOpeningBalances = {},
                    onUpdateBudget = {},
                    onUpdateAiAccess = {},
                    onSyncNow = { syncNowCalls++ },
                    onTakeTourAgain = {},
                    onRedoSetup = {},
                    onExportAllCsv = {},
                    onBackToDexCalc = {}
                )
            }
        }

        composeTestRule.onNodeWithTag("settings_sync_status_row").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText("Offline — 3 changes queued").performScrollTo().assertIsDisplayed()

        val btn = composeTestRule.onNodeWithTag("settings_sync_now_button").performScrollTo()
        val btnBounds = btn.getUnclippedBoundsInRoot()
        assertTrue((btnBounds.bottom - btnBounds.top) >= 48.dp)
        btn.performClick()
        assertEquals(1, syncNowCalls)

        // Switching to guest hides upload button and shows local-only message
        composeTestRule.runOnIdle {
            userIdState.value = MoneyRepository.LOCAL_USER_ID
            syncStatusState.value = MoneySyncStatus.LocalOnly
        }
        composeTestRule.onNodeWithText("Guest mode stays on this device. Sign in to back up and sync.")
            .performScrollTo()
            .assertIsDisplayed()
        composeTestRule.onNodeWithTag("settings_sync_now_button").assertDoesNotExist()
    }

    private suspend fun awaitCondition(timeoutMs: Long = 5_000L, predicate: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            shadowOf(Looper.getMainLooper()).idle()
            if (predicate()) return
            delay(25)
        }
        shadowOf(Looper.getMainLooper()).idle()
        assertTrue("Condition timed out after ${timeoutMs}ms", predicate())
    }
}
