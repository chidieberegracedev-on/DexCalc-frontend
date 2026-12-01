package com.example.ui.screens.calculators

import android.content.ClipboardManager
import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import com.example.data.currency.CachedRatesData
import com.example.data.currency.CurrencyRepository
import com.example.data.currency.api.FrankfurterApiService
import com.example.data.currency.api.FrankfurterHistoricalApiService
import com.example.data.currency.api.FrankfurterPairResponse
import com.example.data.currency.api.FrankfurterRateItem
import com.example.data.db.SavedCalculation
import com.example.ui.theme.DexCalcTheme
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import retrofit2.Response

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi")
class CurrencyConverterMigrationTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private class FakeLatestApi(
        private val items: List<FrankfurterRateItem> = emptyList(),
        private val shouldFail: Boolean = false
    ) : FrankfurterApiService {
        var latestCalls = 0

        override suspend fun getLatestRates(base: String, quotes: String?): Response<List<FrankfurterRateItem>> {
            latestCalls++
            return if (shouldFail) {
                Response.error(503, "Service Unavailable".toResponseBody("text/plain".toMediaType()))
            } else {
                Response.success(items)
            }
        }

        override suspend fun getPairRate(base: String, quote: String): Response<FrankfurterPairResponse> {
            return Response.error(404, "Not Found".toResponseBody("text/plain".toMediaType()))
        }

        override suspend fun getProviderPairRate(
            provider: String,
            base: String,
            quote: String
        ): Response<FrankfurterPairResponse> {
            return Response.error(404, "Not Found".toResponseBody("text/plain".toMediaType()))
        }
    }

    private class FakeHistoricalApi(
        private val items: List<FrankfurterRateItem> = emptyList(),
        private val shouldFail: Boolean = false
    ) : FrankfurterHistoricalApiService {
        override suspend fun getHistoricalRates(
            startDate: String,
            endDate: String,
            base: String,
            quotes: String
        ): Response<List<FrankfurterRateItem>> {
            return if (shouldFail) {
                Response.error(500, "Error".toResponseBody("text/plain".toMediaType()))
            } else {
                Response.success(items)
            }
        }
    }

    private fun seedRates(
        rateDate: String = "2026-11-17",
        rates: Map<String, Double> = mapOf(
            "USD" to 1.0,
            "NGN" to 1354.8,
            "EUR" to 0.8607,
            "GBP" to 0.7602
        )
    ) {
        CurrencyRepository.setCacheForTesting(
            CachedRatesData(
                baseCurrency = "USD",
                rateDate = rateDate,
                fetchTimestamp = System.currentTimeMillis(),
                provider = "Frankfurter (Blended Reference Rates)",
                rates = rates
            )
        )
    }

    @Before
    fun setUp() {
        CurrencyRepository.resetForTesting()
        CurrencyRepository.setApiServiceForTesting(FakeLatestApi(shouldFail = true))
        CurrencyRepository.setHistoricalApiServiceForTesting(FakeHistoricalApi(shouldFail = true))
    }

    @After
    fun tearDown() {
        CurrencyRepository.resetForTesting()
    }

    @Test
    fun realConversion_rendersResultCardRateDetailsChartAndAccordion() {
        seedRates()
        CurrencyRepository.setHistoricalApiServiceForTesting(
            FakeHistoricalApi(
                items = listOf(
                    FrankfurterRateItem("2026-10-20", "USD", "NGN", 1340.0),
                    FrankfurterRateItem("2026-11-01", "USD", "NGN", 1348.0),
                    FrankfurterRateItem("2026-11-17", "USD", "NGN", 1354.8)
                )
            )
        )

        composeTestRule.setContent {
            DexCalcTheme(darkTheme = true) {
                CurrencyConverterScreen(
                    autoRefreshRates = false,
                    onBackClick = {},
                    onPerformCalculation = { _, _, _, cb -> cb(1L) },
                    onToggleFavorite = { _, _ -> }
                )
            }
        }

        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithText("Currency converter").assertIsDisplayed()
        composeTestRule.onNodeWithTag("currency_result_value")
            .assertIsDisplayed()
            .assertTextContains("₦1,354,800.00")
        composeTestRule.onNodeWithTag("currency_result_rate_meta")
            .assertTextContains("1 USD = 1,354.80 NGN")

        // Rate details card
        composeTestRule.onNodeWithTag("currency_rate_details_card").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText("17 Nov 2026").assertIsDisplayed()
        composeTestRule.onNodeWithText("Frankfurter reference rates").assertIsDisplayed()

        // 30-day chart displays real computed delta (+1.1%) and Canvas
        composeTestRule.onNodeWithTag("currency_chart_card").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("currency_chart_delta").assertTextContains("+1.1%")
        composeTestRule.onNodeWithTag("currency_chart_canvas").assertIsDisplayed()

        // What this means card
        composeTestRule.onNodeWithTag("currency_interpretation_card").performScrollTo().assertIsDisplayed()

        // Expandable How this was calculated accordion
        composeTestRule.onNodeWithTag("currency_how_calculated_toggle").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("currency_how_calculated_body").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText("1,000.00 USD × 1,354.80 = 1,354,800.00 NGN").assertIsDisplayed()
    }

    @Test
    fun historicalUnavailable_rendersHonestUnavailableMessage_withoutFakeChart() {
        seedRates()
        CurrencyRepository.setHistoricalApiServiceForTesting(FakeHistoricalApi(shouldFail = true))

        composeTestRule.setContent {
            DexCalcTheme(darkTheme = true) {
                CurrencyConverterScreen(
                    autoRefreshRates = false,
                    onBackClick = {},
                    onPerformCalculation = { _, _, _, cb -> cb(1L) },
                    onToggleFavorite = { _, _ -> }
                )
            }
        }

        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("currency_chart_card").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("currency_chart_unavailable_badge").assertIsDisplayed()
        composeTestRule.onNodeWithTag("currency_chart_unavailable_text")
            .assertTextContains("unavailable", substring = true, ignoreCase = true)
    }

    @Test
    fun currencyPickerSwapAndConvert_updatesPairAndPersistsHistoryWithDeduplication() {
        seedRates()
        CurrencyRepository.setHistoricalApiServiceForTesting(FakeHistoricalApi(shouldFail = true))

        val performedSignatures = mutableListOf<String>()
        var nextId = 10L

        composeTestRule.setContent {
            DexCalcTheme(darkTheme = true) {
                CurrencyConverterScreen(
                    autoRefreshRates = false,
                    autoSaveCalculations = true,
                    onBackClick = {},
                    onPerformCalculation = { _, sig, _, cb ->
                        performedSignatures.add(sig)
                        cb(nextId++)
                    },
                    onToggleFavorite = { _, _ -> }
                )
            }
        }

        // Open To picker, search EUR, select EUR
        composeTestRule.onNodeWithTag("currency_to_picker_button").performClick()
        composeTestRule.onNodeWithTag("currency_picker_search").performTextInput("EUR")
        composeTestRule.onNodeWithTag("currency_option_EUR").performClick()

        // Dirty hint appears before Convert
        composeTestRule.onNodeWithTag("currency_dirty_hint").performScrollTo().assertIsDisplayed()

        // Tap Convert -> commits USD -> EUR and writes 1 history record
        composeTestRule.onNodeWithTag("currency_convert_button").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("currency_result_value").performScrollTo().assertTextContains("€860.70")
        assertEquals(1, performedSignatures.size)
        assertEquals("CURRENCY|from=USD|to=EUR|amount=1000.0", performedSignatures.last())

        // Tapping Convert again with unchanged inputs deduplicates (no duplicate history entry)
        composeTestRule.onNodeWithTag("currency_convert_button").performScrollTo().performClick()
        assertEquals(1, performedSignatures.size)
        composeTestRule.onNodeWithText("Already up to date").assertIsDisplayed()

        // Tap central swap button -> flips EUR to From and USD to To
        composeTestRule.onNodeWithTag("currency_swap_button").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("currency_from_picker_button").assertTextContains("EUR")
        composeTestRule.onNodeWithTag("currency_to_picker_button").assertTextContains("USD")
    }

    @Test
    fun copyShareSaveOnly_noFavoriteButton_andCopyWritesClipboard() {
        seedRates()
        CurrencyRepository.setHistoricalApiServiceForTesting(FakeHistoricalApi(shouldFail = true))

        val savedTitles = mutableListOf<String>()

        composeTestRule.setContent {
            DexCalcTheme(darkTheme = true) {
                CurrencyConverterScreen(
                    autoRefreshRates = false,
                    onBackClick = {},
                    onPerformCalculation = { _, _, _, cb -> cb(42L) },
                    onToggleFavorite = { _, _ -> },
                    onSaveCalculation = { title, _, _, _, _ -> savedTitles.add(title) }
                )
            }
        }

        // Result card displays Copy, Share, and Save only — no Favorite button
        assertEquals(0, composeTestRule.onAllNodesWithTag("currency_favorite_button").fetchSemanticsNodes().size)
        composeTestRule.onNodeWithTag("currency_copy_button").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("currency_share_button").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("currency_save_button").performScrollTo().assertIsDisplayed()

        // Save calculation action opens sheet and invokes onSaveCalculation
        composeTestRule.onNodeWithTag("currency_save_button").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("currency_save_confirm_button").performClick()
        assertEquals(1, savedTitles.size)
        assertTrue(savedTitles.first().contains("USD"))

        // Copy writes real converted value to ClipboardManager
        composeTestRule.onNodeWithTag("currency_copy_button").performScrollTo().performClick()
        val appContext = ApplicationProvider.getApplicationContext<Context>()
        val clipboard = appContext.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val copied = clipboard.primaryClip?.getItemAt(0)?.text?.toString().orEmpty()
        assertEquals("₦1,354,800.00 NGN", copied)
    }

    @Test
    fun dexNumericPadAndKeyboardSwitchAndQuickChipsWork() {
        seedRates()
        CurrencyRepository.setHistoricalApiServiceForTesting(FakeHistoricalApi(shouldFail = true))

        var padPreferenceChanged: Boolean? = null

        composeTestRule.setContent {
            DexCalcTheme(darkTheme = true) {
                CurrencyConverterScreen(
                    useDexNumericPad = true,
                    autoRefreshRates = false,
                    autoSaveCalculations = false,
                    onSetUseDexNumericPad = { padPreferenceChanged = it },
                    onBackClick = {},
                    onPerformCalculation = { _, _, _, _ -> error("Should not auto-save when autoSaveCalculations=false") },
                    onToggleFavorite = { _, _ -> }
                )
            }
        }

        // Tap quick chip 500 -> updates amount display
        composeTestRule.onNodeWithTag("currency_chip_500").performClick()
        composeTestRule.onNodeWithTag("currency_amount_display", useUnmergedTree = true).assertTextContains("500")

        // Tap From card -> opens floating Dex Numeric Pad
        composeTestRule.onNodeWithTag("currency_from_card").performClick()
        composeTestRule.onNodeWithTag("currency_dex_keypad").assertIsDisplayed()

        // Press 0 -> 5,000, then Convert key on keypad (autoSave=false does NOT call onPerformCalculation)
        composeTestRule.onNodeWithTag("currency_key_0").performClick()
        composeTestRule.onNodeWithTag("currency_amount_display", useUnmergedTree = true).assertTextContains("5,000")
        composeTestRule.onNodeWithTag("currency_key_convert").performClick()
        composeTestRule.onNodeWithTag("currency_result_value").performScrollTo().assertTextContains("₦6,774,000.00")

        // Re-open pad and switch to standard keyboard
        composeTestRule.onNodeWithTag("currency_from_card").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("currency_keypad_switch_keyboard").performClick()
        assertEquals(false, padPreferenceChanged)
        composeTestRule.onNodeWithTag("currency_amount_input", useUnmergedTree = true).assertIsDisplayed()
    }

    @Test
    fun manualRefresh_fetchesRealApiRates_andUpdatesResult() {
        seedRates(
            rateDate = "2026-11-16",
            rates = mapOf("USD" to 1.0, "NGN" to 1300.0)
        )
        val fakeLatest = FakeLatestApi(
            items = listOf(
                FrankfurterRateItem("2026-11-18", "USD", "NGN", 1400.0)
            )
        )
        CurrencyRepository.setApiServiceForTesting(fakeLatest)
        CurrencyRepository.setHistoricalApiServiceForTesting(FakeHistoricalApi(shouldFail = true))

        composeTestRule.setContent {
            DexCalcTheme(darkTheme = true) {
                CurrencyConverterScreen(
                    autoRefreshRates = false,
                    onBackClick = {},
                    onPerformCalculation = { _, _, _, cb -> cb(1L) },
                    onToggleFavorite = { _, _ -> }
                )
            }
        }

        composeTestRule.onNodeWithTag("currency_result_value").assertTextContains("₦1,300,000.00")

        // Tap top-right refresh button
        composeTestRule.onNodeWithTag("currency_refresh_button").performClick()
        composeTestRule.waitForIdle()

        assertEquals(1, fakeLatest.latestCalls)
        composeTestRule.onNodeWithTag("currency_result_value").assertTextContains("₦1,400,000.00")
    }

    @Test
    fun numberFormatDefaultCurrencyRestoredStateAndOfflineUnavailableHandled() {
        // Test European number format ("1.234,56") + defaultCurrency EUR + restored state
        seedRates()
        CurrencyRepository.setHistoricalApiServiceForTesting(FakeHistoricalApi(shouldFail = true))

        var clearedRestored = false
        val restored = SavedCalculation(
            id = 7L,
            title = "Trip budget",
            calculatorId = "CURRENCY",
            calculatorTitle = "Currency Converter",
            inputState = "CURRENCY|from=EUR|to=GBP|amount=200",
            inputsSummary = "Convert €200 EUR → GBP",
            resultState = "£176.65 GBP",
            resultSummary = "Converted Value: £176.65 GBP",
            currencyContext = "€"
        )

        composeTestRule.setContent {
            DexCalcTheme(darkTheme = true) {
                CurrencyConverterScreen(
                    defaultCurrency = "EUR",
                    numberFormat = "1.234,56",
                    autoRefreshRates = false,
                    restoredState = restored,
                    onClearRestoredState = { clearedRestored = true },
                    onBackClick = {},
                    onPerformCalculation = { _, _, _, cb -> cb(7L) },
                    onToggleFavorite = { _, _ -> }
                )
            }
        }

        composeTestRule.waitForIdle()
        assertTrue(clearedRestored)
        composeTestRule.onNodeWithTag("currency_from_picker_button").assertTextContains("EUR")
        composeTestRule.onNodeWithTag("currency_to_picker_button").assertTextContains("GBP")
        // 200 * (0.7602 / 0.8607) = 176.6469... -> £176,65 in 1.234,56 format
        composeTestRule.onNodeWithTag("currency_result_value").assertTextContains("£176,65")
    }

    @Test
    fun offlineNoCache_showsHonestUnavailableState_andEmptyAmountValidation() {
        CurrencyRepository.setCacheForTesting(null)
        CurrencyRepository.setHistoricalApiServiceForTesting(FakeHistoricalApi(shouldFail = true))

        var performedAny = false

        composeTestRule.setContent {
            DexCalcTheme(darkTheme = true) {
                CurrencyConverterScreen(
                    autoRefreshRates = false,
                    onBackClick = {},
                    onPerformCalculation = { _, _, _, _ -> performedAny = true },
                    onToggleFavorite = { _, _ -> }
                )
            }
        }

        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("currency_live_status").assertTextContains("Rates unavailable", substring = true)
        composeTestRule.onNodeWithTag("currency_result_value").assertTextContains("Unavailable")

        // Delete all 4 digits of "1000" via keypad and tap Convert -> validation toast
        composeTestRule.onNodeWithTag("currency_from_card").performClick()
        repeat(4) {
            composeTestRule.onNodeWithTag("currency_key_del").performClick()
        }
        composeTestRule.onNodeWithTag("currency_key_convert").performClick()
        composeTestRule.onNodeWithText("Enter an amount to convert").assertIsDisplayed()
        assertFalse(performedAny)
    }
}
