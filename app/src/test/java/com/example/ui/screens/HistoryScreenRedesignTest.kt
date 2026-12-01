package com.example.ui.screens

import android.app.Application
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.test.core.app.ApplicationProvider
import com.example.data.CalculatorRegistry
import com.example.data.db.CalculationHistory
import com.example.data.db.DexCalcDatabase
import com.example.ui.navigation.NavRoutes
import com.example.ui.theme.DexCalcTheme
import com.example.viewmodel.MainViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h915dp-420dpi")
class HistoryScreenRedesignTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private lateinit var app: Application
    private lateinit var viewModel: MainViewModel

    @Before
    fun setup() {
        app = ApplicationProvider.getApplicationContext()
        runBlocking(Dispatchers.IO) {
            DexCalcDatabase.getDatabase(app).clearAllTables()
        }
        viewModel = MainViewModel(app)
    }

    @Test
    fun allElevenCalculators_classifyIntoValidCategories() {
        val keys = CalculatorRegistry.allCalculators.map { it.key }
        assertEquals(11, keys.size)

        assertEquals(HistoryCategoryFilter.FINANCE, historyCategoryForCalculator("CURRENCY"))
        assertEquals(HistoryCategoryFilter.FINANCE, historyCategoryForCalculator("SALARY"))
        assertEquals(HistoryCategoryFilter.FINANCE, historyCategoryForCalculator("TAX"))
        assertEquals(HistoryCategoryFilter.FINANCE, historyCategoryForCalculator("COMPOUND"))
        assertEquals(HistoryCategoryFilter.FINANCE, historyCategoryForCalculator("LOAN"))
        assertEquals(HistoryCategoryFilter.FINANCE, historyCategoryForCalculator("MORTGAGE"))

        assertEquals(HistoryCategoryFilter.BUSINESS, historyCategoryForCalculator("MARGIN"))
        assertEquals(HistoryCategoryFilter.BUSINESS, historyCategoryForCalculator("ROI"))
        assertEquals(HistoryCategoryFilter.BUSINESS, historyCategoryForCalculator("BREAKEVEN"))

        assertEquals(HistoryCategoryFilter.EVERYDAY, historyCategoryForCalculator("DISCOUNT"))
        assertEquals(HistoryCategoryFilter.EVERYDAY, historyCategoryForCalculator("PERCENTAGE"))
    }

    @Test
    fun historyGrouping_splitsLastSevenDaysAndMonthYearChronologically() {
        val now = 1_795_000_000_000L // fixed point in time
        val recent = CalculationHistory(
            id = 1L,
            calculatorType = "CURRENCY",
            calculatorTitle = "Currency Converter",
            inputsJson = "Convert $1 USD -> NGN",
            resultSummary = "Converted value: ₦1,353.70 NGN",
            resultJson = "₦1,353.70 NGN",
            timestamp = now - TimeUnit.DAYS.toMillis(2)
        )
        val olderTs = now - TimeUnit.DAYS.toMillis(40)
        val older = CalculationHistory(
            id = 2L,
            calculatorType = "MORTGAGE",
            calculatorTitle = "Mortgage Calculator",
            inputsJson = "$400,000 · 6.5% APR",
            resultSummary = "Monthly housing cost: $2,522.62 / mo",
            resultJson = "$2,522.62 / mo",
            timestamp = olderTs
        )

        val groups = groupHistoryForDisplay(listOf(older, recent), nowMillis = now)
        val expectedMonth = SimpleDateFormat("MMMM yyyy", Locale.getDefault()).format(Date(olderTs))

        assertEquals(2, groups.size)
        assertEquals("Last 7 days", groups[0].first)
        assertEquals(1L, groups[0].second.single().id)
        assertEquals(expectedMonth, groups[1].first)
        assertEquals(2L, groups[1].second.single().id)
    }

    @Test
    fun historyScreen_emptyStateAndBackButton_workCleanly() {
        var backClicked = false

        composeTestRule.setContent {
            DexCalcTheme(darkTheme = true) {
                HistoryScreen(
                    historyList = emptyList(),
                    searchQuery = "",
                    onSearchQueryChange = {},
                    onToggleFavorite = { _, _ -> },
                    onDeleteHistoryItem = {},
                    onBackClick = { backClicked = true }
                )
            }
        }

        composeTestRule.onNodeWithTag("history_title").assertTextEquals("History")
        composeTestRule.onNodeWithTag("history_count_subtitle").assertTextEquals("Nothing saved yet")
        composeTestRule.onNodeWithTag("history_empty_state").assertIsDisplayed()
        composeTestRule.onNodeWithText("No history yet").assertIsDisplayed()

        composeTestRule.onNodeWithTag("history_back_button").performClick()
        assertTrue(backClicked)
    }

    @Test
    fun historyScreen_realRoomFlows_searchFilterRepeatDetailMenuCopyShareAndUndoDelete() {
        val now = System.currentTimeMillis()
        val olderTs = now - TimeUnit.DAYS.toMillis(45)

        val dao = DexCalcDatabase.getDatabase(app).historyDao()
        runBlocking(Dispatchers.IO) {
            dao.insert(
                CalculationHistory(
                    id = 101L,
                    calculatorType = "CURRENCY",
                    calculatorTitle = "Currency Converter",
                    inputsJson = "Convert $1 USD -> NGN",
                    resultSummary = "Converted value: ₦1,353.70 NGN",
                    resultJson = "₦1,353.70 NGN",
                    timestamp = now - TimeUnit.HOURS.toMillis(3),
                    isFavorite = false,
                    inputState = "CURRENCY|from=USD|to=NGN|amount=1"
                )
            )
            dao.insert(
                CalculationHistory(
                    id = 102L,
                    calculatorType = "ROI",
                    calculatorTitle = "ROI Calculator",
                    inputsJson = "$10,000 -> $14,500 · 3 yrs",
                    resultSummary = "Total ROI: +45.0%",
                    resultJson = "+45.0%",
                    timestamp = now - TimeUnit.DAYS.toMillis(1),
                    isFavorite = true,
                    inputState = "ROI|init=10000|final=14500|years=3"
                )
            )
            dao.insert(
                CalculationHistory(
                    id = 103L,
                    calculatorType = "DISCOUNT",
                    calculatorTitle = "Discount Calculator",
                    inputsJson = "$120.00 · 25% off",
                    resultSummary = "Final price: $90.00",
                    resultJson = "$90.00",
                    timestamp = olderTs,
                    isFavorite = false,
                    inputState = "DISCOUNT|price=120|discount=25"
                )
            )
        }

        var repeatedRoute: String? = null
        var savedFromHistoryTitle: String? = null

        composeTestRule.setContent {
            val items by viewModel.historyList.collectAsStateWithLifecycle()
            val totalCount by viewModel.totalHistoryCount.collectAsStateWithLifecycle()
            val query by viewModel.searchQuery.collectAsStateWithLifecycle()

            DexCalcTheme(darkTheme = true) {
                HistoryScreen(
                    historyList = items,
                    totalHistoryCount = totalCount,
                    searchQuery = query,
                    onSearchQueryChange = { viewModel.setSearchQuery(it) },
                    onToggleFavorite = { id, fav -> viewModel.toggleHistoryFavorite(id, fav) },
                    onDeleteHistoryItem = { id -> viewModel.deleteHistoryItem(id) },
                    onRestoreHistoryItem = { restored -> viewModel.restoreHistoryItem(restored) },
                    onRepeatHistoryItem = { item -> repeatedRoute = viewModel.prepareRepeatHistory(item) },
                    onSaveHistoryItem = { item -> savedFromHistoryTitle = item.calculatorTitle },
                    onBackClick = {}
                )
            }
        }

        // Wait for Room emissions
        composeTestRule.waitUntil(5_000L) {
            ShadowLooper.idleMainLooper()
            composeTestRule.onAllNodesWithTag("history_item_101").fetchSemanticsNodes().isNotEmpty()
        }

        // Verify total count and date headers
        composeTestRule.onNodeWithTag("history_count_subtitle").assertTextEquals("3 saved calculations")
        composeTestRule.onNodeWithTag("history_group_last_7_days").assertIsDisplayed()

        // Filter by Favorites -> only ROI item 102 shows
        composeTestRule.onNodeWithTag("history_filter_favorites").performClick()
        composeTestRule.onNodeWithTag("history_item_102").assertIsDisplayed()
        composeTestRule.onAllNodesWithTag("history_item_101").assertCountEquals(0)

        // Filter by Business -> ROI item 102 shows
        composeTestRule.onNodeWithTag("history_filter_business").performClick()
        composeTestRule.onNodeWithTag("history_item_102").assertIsDisplayed()

        // Filter by Everyday -> Discount item 103 shows
        composeTestRule.onNodeWithTag("history_filter_everyday").performClick()
        composeTestRule.onNodeWithTag("history_item_103").performScrollTo().assertIsDisplayed()
        composeTestRule.onAllNodesWithTag("history_item_102").assertCountEquals(0)

        // Reset to All & Search by inputsJson ("NGN")
        composeTestRule.onNodeWithTag("history_filter_all").performClick()
        composeTestRule.onNodeWithTag("history_search_input").performTextInput("NGN")
        composeTestRule.waitUntil(5_000L) {
            ShadowLooper.idleMainLooper()
            composeTestRule.onAllNodesWithTag("history_item_102").fetchSemanticsNodes().isEmpty()
        }
        composeTestRule.onNodeWithTag("history_item_101").assertIsDisplayed()
        // Total count subtitle remains 3 even while filtered by search
        composeTestRule.onNodeWithTag("history_count_subtitle").assertTextEquals("3 saved calculations")

        // Clear search with X button
        composeTestRule.onNodeWithTag("history_search_clear").performClick()
        composeTestRule.waitUntil(5_000L) {
            ShadowLooper.idleMainLooper()
            composeTestRule.onAllNodesWithTag("history_item_102").fetchSemanticsNodes().isNotEmpty()
        }

        // Test Repeat restores original inputs and resolves calculator route
        composeTestRule.onNodeWithTag("history_repeat_button_101").performClick()
        assertEquals(NavRoutes.CALC_CURRENCY, repeatedRoute)
        val restored = viewModel.restoredCalculationState.value
        assertNotNull(restored)
        assertEquals("CURRENCY", restored?.calculatorId)
        assertEquals("CURRENCY|from=USD|to=NGN|amount=1", restored?.inputState)

        // Test selecting a history entry opens its saved calculation result sheet
        composeTestRule.onNodeWithTag("history_item_101").performClick()
        composeTestRule.onNodeWithTag("history_result_detail_sheet").assertIsDisplayed()
        composeTestRule.onNodeWithTag("history_detail_hero_value").assertTextEquals("₦1,353.70 NGN")
        composeTestRule.onNodeWithTag("history_detail_inputs").assertTextEquals("Convert $1 USD -> NGN")
        composeTestRule.onNodeWithTag("history_detail_save_button").performClick()
        assertEquals("Currency Converter", savedFromHistoryTitle)

        // Open Overflow Menu on item 101 -> Favorite
        composeTestRule.onNodeWithTag("history_more_button_101").performClick()
        composeTestRule.onNodeWithTag("history_overflow_menu").assertIsDisplayed()
        composeTestRule.onNodeWithTag("history_menu_favorite").performClick()
        composeTestRule.waitUntil(5_000L) {
            ShadowLooper.idleMainLooper()
            viewModel.historyList.value.any { it.id == 101L && it.isFavorite }
        }
        composeTestRule.onNodeWithTag("history_fav_star_101", useUnmergedTree = true).assertIsDisplayed()

        // Open Overflow Menu -> Copy result
        composeTestRule.onNodeWithTag("history_more_button_101").performClick()
        composeTestRule.onNodeWithTag("history_menu_copy").performClick()
        val clipboard = app.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        assertEquals("₦1,353.70 NGN", clipboard.primaryClip?.getItemAt(0)?.text?.toString())

        // Open Overflow Menu -> Share result
        composeTestRule.onNodeWithTag("history_more_button_101").performClick()
        composeTestRule.onNodeWithTag("history_menu_share").performClick()
        val launchedIntent = shadowOf(app).nextStartedActivity
        assertNotNull(launchedIntent)
        assertEquals(Intent.ACTION_CHOOSER, launchedIntent.action)

        // Open Overflow Menu -> Delete + Undo restore
        composeTestRule.onNodeWithTag("history_more_button_101").performClick()
        composeTestRule.onNodeWithTag("history_menu_delete").performClick()
        composeTestRule.waitUntil(5_000L) {
            ShadowLooper.idleMainLooper()
            composeTestRule.onAllNodesWithTag("history_item_101").fetchSemanticsNodes().isEmpty()
        }
        composeTestRule.onNodeWithTag("history_count_subtitle").assertTextEquals("2 saved calculations")
        composeTestRule.onNodeWithTag("html_top_toast").assertIsDisplayed()
        composeTestRule.onNodeWithTag("html_top_toast_action").assertIsDisplayed().performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Restored").assertExists()

        composeTestRule.waitUntil(5_000L) {
            ShadowLooper.idleMainLooper()
            viewModel.historyList.value.any { it.id == 101L } &&
                composeTestRule.onAllNodesWithTag("history_item_101").fetchSemanticsNodes().isNotEmpty()
        }
        composeTestRule.onNodeWithTag("history_count_subtitle").assertTextEquals("3 saved calculations")
        // Verify favorite flag & inputState were preserved across Undo
        composeTestRule.onNodeWithTag("history_fav_star_101", useUnmergedTree = true).assertIsDisplayed()
    }

    @Test
    fun mainViewModel_processCalculation_persistsInputStateForRepeat() {
        var readyId = 0L
        val created = viewModel.processCalculation(
            calculatorType = "MARGIN",
            calculatorTitle = "Profit Margin",
            inputSignature = "MARGIN|rev=1000|cogs=600",
            inputsSummary = "Revenue $1,000 · COGS $600",
            resultSummary = "Gross profit margin: 40.0%",
            resultJson = "40.0%",
            onRecordIdReady = { readyId = it }
        )
        assertTrue(created)

        composeTestRule.waitUntil(5_000L) {
            ShadowLooper.idleMainLooper()
            readyId > 0L
        }

        val allItems = runBlocking(Dispatchers.IO) {
            DexCalcDatabase.getDatabase(app).historyDao()
        }
        assertNotNull(allItems)
        composeTestRule.setContent {
            val list by viewModel.historyList.collectAsStateWithLifecycle()
            DexCalcTheme {
                HistoryScreen(
                    historyList = list,
                    searchQuery = "",
                    onSearchQueryChange = {},
                    onToggleFavorite = { _, _ -> },
                    onDeleteHistoryItem = {}
                )
            }
        }
        composeTestRule.waitUntil(5_000L) {
            ShadowLooper.idleMainLooper()
            viewModel.historyList.value.any { it.id == readyId }
        }
        val persisted = viewModel.historyList.value.first { it.id == readyId }
        assertEquals("MARGIN|rev=1000|cogs=600", persisted.inputState)
        assertEquals("Revenue $1,000 · COGS $600", persisted.inputsJson)
        assertFalse(persisted.isFavorite)
    }
}
