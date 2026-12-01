package com.example.ui.screens.calculators

import android.content.ClipboardManager
import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ApplicationProvider
import com.example.data.currency.CachedRatesData
import com.example.data.currency.CurrencyRepository
import com.example.data.currency.api.FrankfurterHistoricalApiService
import com.example.data.currency.api.FrankfurterRateItem
import com.example.data.db.SavedCalculation
import com.example.engine.DiscountEngine
import com.example.engine.MortgageEngine
import com.example.engine.PercentageEngine
import com.example.engine.PercentageMode
import com.example.ui.theme.DexCalcTheme
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import retrofit2.Response

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi")
class DiscountPercentageMortgageMigrationTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun discount_rendersHtmlDesign_quickChipsComparisonTableValidation_andCopyShareSaveOnly() {
        var historyCalls = 0
        var lastSignature = ""
        var savedTitle: String? = null

        composeTestRule.setContent {
            DexCalcTheme(darkTheme = true) {
                DiscountCalculatorScreen(
                    currencySymbol = "$",
                    numberFormat = "1,234.56",
                    autoSaveCalculations = true,
                    useDexNumericPad = true,
                    onBackClick = {},
                    onPerformCalculation = { _, sig, _, onId ->
                        historyCalls++
                        lastSignature = sig
                        onId(1101L)
                    },
                    onSaveCalculation = { title, _, _, _, _ -> savedTitle = title }
                )
            }
        }

        // Default $120 at 25% off -> $90.00, 25% off pill, You save $30.00 on $120.00
        composeTestRule.onNodeWithText("Your savings and final price after a markdown.").assertIsDisplayed()
        composeTestRule.onNodeWithTag("discount_status_chip").assertTextContains("25% off")
        composeTestRule.onNodeWithTag("discount_result_value").assertTextContains("$90.00")
        composeTestRule.onNodeWithTag("discount_result_meta").assertTextContains("You save $30.00 on $120.00")

        // Result card has Copy, Share, Save ONLY — no Favorite button
        assertEquals(0, composeTestRule.onAllNodesWithTag("discount_favorite_button").fetchSemanticsNodes().size)
        composeTestRule.onNodeWithTag("discount_copy_button").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("discount_share_button").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("discount_save_button").performScrollTo().assertIsDisplayed()

        // Pay vs Save bar and highlighted comparison level row
        composeTestRule.onNodeWithTag("discount_pay_save_card").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("discount_levels_card").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("discount_level_row_active").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("discount_breakdown_card").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText("75% of list price").assertIsDisplayed()

        // Tap quick chip 30% -> marks dirty, Calculate commits $84.00 and adds custom/existing row highlight
        composeTestRule.onNodeWithTag("discount_chip_30").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("discount_dirty_hint").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("discount_calculate_button").performScrollTo().performClick()
        composeTestRule.waitForIdle()

        assertEquals(1, historyCalls)
        assertTrue(lastSignature.contains("discount=30.0"))
        composeTestRule.onNodeWithTag("discount_status_chip").assertTextContains("30% off")
        composeTestRule.onNodeWithTag("discount_result_value").assertTextContains("$84.00")

        // Duplicate tap deduplicates
        composeTestRule.onNodeWithTag("discount_calculate_button").performScrollTo().performClick()
        assertEquals(1, historyCalls)

        // Compact HTML How this was calculated accordion
        composeTestRule.onNodeWithTag("discount_how_calculated_toggle").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("discount_how_calculated_body").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText("Final price = price − (price × discount ÷ 100)").assertIsDisplayed()
        composeTestRule.onNodeWithText("$120.00 × 30% = $36.00 saved. $120.00 − $36.00 = $84.00.").assertIsDisplayed()

        // Copy writes to ClipboardManager and Save sheet saves independently
        composeTestRule.onNodeWithTag("discount_status_chip").performScrollTo()
        composeTestRule.onNodeWithTag("discount_copy_button").performScrollTo().performClick()
        composeTestRule.waitForIdle()
        val context = ApplicationProvider.getApplicationContext<Context>()
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        assertEquals("$84.00", clipboard.primaryClip?.getItemAt(0)?.text?.toString())

        composeTestRule.onNodeWithTag("discount_save_button").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("currency_save_confirm_button").performClick()
        assertEquals("Discount: $84.00", savedTitle)

        // Validation: discount rate > 100% triggers toast and does not save
        composeTestRule.onNodeWithTag("discount_rate_field").performScrollTo().performClick()
        repeat(2) { composeTestRule.onNodeWithTag("discount_key_del").performClick() }
        composeTestRule.onNodeWithTag("discount_key_1").performClick()
        composeTestRule.onNodeWithTag("discount_key_2").performClick()
        composeTestRule.onNodeWithTag("discount_key_0").performClick()
        composeTestRule.onNodeWithTag("discount_key_go").performClick()
        composeTestRule.onNodeWithText("A discount cannot be above 100%").assertIsDisplayed()
        assertEquals(1, historyCalls)
    }

    @Test
    fun discount_restoresSavedState_andDexPadNextProgression() {
        var historyCalls = 0
        val restored = SavedCalculation(
            id = 88L,
            title = "Jacket Sale",
            calculatorId = "DISCOUNT",
            calculatorTitle = "Discount Calculator",
            inputState = "DISCOUNT|price=200.0|discount=15.0",
            inputsSummary = "Price: $200 | Discount: 15%",
            resultState = "$170.00",
            resultSummary = "Final Discounted Price: $170.00",
            currencyContext = "$"
        )

        composeTestRule.setContent {
            DexCalcTheme(darkTheme = true) {
                DiscountCalculatorScreen(
                    currencySymbol = "$",
                    numberFormat = "1,234.56",
                    autoSaveCalculations = true,
                    useDexNumericPad = true,
                    restoredState = restored,
                    onBackClick = {},
                    onPerformCalculation = { _, _, _, onId ->
                        historyCalls++
                        onId(1102L)
                    }
                )
            }
        }

        assertEquals(1, historyCalls)
        composeTestRule.onNodeWithTag("discount_result_value").assertTextContains("$170.00")

        composeTestRule.onNodeWithTag("discount_price_field").performClick()
        composeTestRule.onNodeWithTag("discount_keypad_title").assertTextContains("Original list price")
        composeTestRule.onNodeWithTag("discount_key_go").assertTextContains("Next")
        composeTestRule.onNodeWithTag("discount_key_go").performClick()
        composeTestRule.onNodeWithTag("discount_keypad_title").assertTextContains("Discount rate")
        composeTestRule.onNodeWithTag("discount_key_go").assertTextContains("Calculate")
    }

    @Test
    fun percentage_supportsAll3ModesInSingleScreen_handlesZeroDenominatorAsNotDefined_andCopyShareSaveOnly() {
        var historyCalls = 0
        var lastSignature = ""
        var savedTitle: String? = null

        composeTestRule.setContent {
            DexCalcTheme(darkTheme = true) {
                PercentageCalculatorScreen(
                    currencySymbol = "$",
                    numberFormat = "1,234.56",
                    autoSaveCalculations = true,
                    useDexNumericPad = true,
                    onBackClick = {},
                    onPerformCalculation = { _, sig, _, onId ->
                        historyCalls++
                        lastSignature = sig
                        onId(1201L)
                    },
                    onSaveCalculation = { title, _, _, _, _ -> savedTitle = title }
                )
            }
        }

        // Mode 1: What is 15% of 250? -> 37.50
        composeTestRule.onNodeWithText("Percentage").assertIsDisplayed()
        composeTestRule.onNodeWithTag("percentage_mode_selector_card").assertIsDisplayed()
        composeTestRule.onNodeWithTag("percentage_result_value").assertTextContains("37.50")
        composeTestRule.onNodeWithTag("percentage_result_meta").assertTextContains("250.00 plus 15.00% is 287.50")
        assertEquals(0, composeTestRule.onAllNodesWithTag("percentage_favorite_button").fetchSemanticsNodes().size)
        composeTestRule.onNodeWithTag("percentage_copy_button").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("percentage_share_button").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("percentage_save_button").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("percentage_visual_card").performScrollTo().assertIsDisplayed()

        // Compact accordion in Mode 1
        composeTestRule.onNodeWithTag("percentage_how_calculated_toggle").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("percentage_how_calculated_body").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText("Portion = (X ÷ 100) × Y").assertIsDisplayed()

        // Switch to Mode 2: X is what % of Y? (default 35 out of 140 -> 25.00%)
        composeTestRule.onNodeWithTag("percentage_mode_X_IS_WHAT_PERCENT").performScrollTo().performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("percentage_result_value").assertTextContains("25.00%")
        composeTestRule.onNodeWithTag("percentage_result_meta").assertTextContains("105.00 remains, which is 75.00% of the whole")

        // Set Whole (Y) to 0 via Dex pad -> "Not defined", visual card hidden
        composeTestRule.onNodeWithTag("percentage_y_field").performScrollTo().performClick()
        repeat(3) { composeTestRule.onNodeWithTag("percentage_key_del").performClick() }
        composeTestRule.onNodeWithTag("percentage_key_0").performClick()
        composeTestRule.onNodeWithTag("percentage_key_go").performClick()
        composeTestRule.waitForIdle()

        assertEquals(1, historyCalls)
        assertTrue(lastSignature.contains("mode=X_IS_WHAT_PERCENT"))
        composeTestRule.onNodeWithTag("percentage_result_value").assertTextContains("Not defined")
        composeTestRule.onNodeWithTag("percentage_result_meta").assertTextContains("The whole (Y) cannot be zero.")
        assertEquals(0, composeTestRule.onAllNodesWithTag("percentage_visual_card").fetchSemanticsNodes().size)

        // Switch to Mode 3: % increase or decrease (default 200 to 280 -> +40.0%)
        composeTestRule.onNodeWithTag("percentage_mode_PERCENT_CHANGE").performScrollTo().performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("percentage_result_value").assertTextContains("+40.0%")
        composeTestRule.onNodeWithTag("percentage_result_meta").assertTextContains("80.00 higher than where you started")
        composeTestRule.onNodeWithTag("percentage_visual_card").performScrollTo().assertIsDisplayed()

        // Copy & Save
        composeTestRule.onNodeWithTag("percentage_copy_button").performScrollTo().performClick()
        val context = ApplicationProvider.getApplicationContext<Context>()
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        assertEquals("+40.0%", clipboard.primaryClip?.getItemAt(0)?.text?.toString())

        composeTestRule.onNodeWithTag("percentage_save_button").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("currency_save_confirm_button").performClick()
        assertTrue(savedTitle?.contains("+40.0%") == true)
    }

    @Test
    fun percentage_restoresSavedModeAndInputs() {
        val restored = SavedCalculation(
            id = 89L,
            title = "Revenue Drop",
            calculatorId = "PERCENTAGE",
            calculatorTitle = "Percentage Calculator",
            inputState = "PERCENTAGE|mode=PERCENT_CHANGE|x=250.0|y=200.0",
            inputsSummary = "X: 250 | Y: 200",
            resultState = "−20.0%",
            resultSummary = "Decrease from 250.00 to 200.00: −20.0%",
            currencyContext = "$"
        )

        composeTestRule.setContent {
            DexCalcTheme(darkTheme = true) {
                PercentageCalculatorScreen(
                    restoredState = restored,
                    onBackClick = {},
                    onPerformCalculation = { _, _, _, onId -> onId(1202L) }
                )
            }
        }

        composeTestRule.onNodeWithTag("percentage_result_value").assertTextContains("−20.0%")
        composeTestRule.onNodeWithTag("percentage_result_meta").assertTextContains("50.00 lower than where you started")
    }

    @Test
    fun mortgage_rendersHtmlDesign_escrowExtraPaymentChartTable_andCopyShareSaveOnly() {
        var historyCalls = 0
        var savedTitle: String? = null

        composeTestRule.setContent {
            DexCalcTheme(darkTheme = true) {
                MortgageCalculatorScreen(
                    currencySymbol = "$",
                    numberFormat = "1,234.56",
                    autoSaveCalculations = true,
                    useDexNumericPad = true,
                    onBackClick = {},
                    onPerformCalculation = { _, _, _, onId ->
                        historyCalls++
                        onId(1301L)
                    },
                    onSaveCalculation = { title, _, _, _, _ -> savedTitle = title }
                )
            }
        }

        // Default $400k home, $80k down (20.0%), 6.5% APR, 30 yrs -> $2,522.62 / mo
        composeTestRule.onNodeWithText("Mortgage").assertIsDisplayed()
        composeTestRule.onNodeWithTag("mortgage_down_meta").assertTextContains("20.0% of the home price")
        composeTestRule.onNodeWithTag("mortgage_result_value").performScrollTo().assertTextContains("$2,522.62 / mo")
        composeTestRule.onNodeWithTag("mortgage_result_meta").performScrollTo().assertTextContains("Principal and interest $2,022.62", substring = true)

        // Copy, Share, Save ONLY — no Favorite button
        assertEquals(0, composeTestRule.onAllNodesWithTag("mortgage_favorite_button").fetchSemanticsNodes().size)
        composeTestRule.onNodeWithTag("mortgage_copy_button").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("mortgage_share_button").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("mortgage_save_button").performScrollTo().assertIsDisplayed()

        // Monthly distribution & interactive chart (starts at Start of loan -> $320,000.00; tap right -> Year 30 / $0.00)
        composeTestRule.onNodeWithTag("mortgage_distribution_card").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("mortgage_chart_card").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("mortgage_chart_selected_label").assertTextContains("Start of loan")
        composeTestRule.onNodeWithTag("mortgage_chart_selected_value").assertTextContains("$320,000.00")

        composeTestRule.onNodeWithTag("mortgage_chart_canvas").performTouchInput {
            click(Offset(x = width * 0.99f, y = height * 0.5f))
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("mortgage_chart_selected_label").assertTextContains("Year 30")
        composeTestRule.onNodeWithTag("mortgage_chart_selected_value").assertTextContains("$0.00")
        assertEquals(0, historyCalls)

        // Affordability & Term comparison
        composeTestRule.onNodeWithTag("mortgage_affordability_card").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("mortgage_term_comparison_card").performScrollTo().assertIsDisplayed()
        composeTestRule.onAllNodesWithText("15 years").assertCountEquals(2)

        // Annual amortization schedule initially shows 5 rows; Show all 30 years reveals row 30
        composeTestRule.onNodeWithTag("mortgage_table_row_5").performScrollTo().assertIsDisplayed()
        assertEquals(0, composeTestRule.onAllNodesWithTag("mortgage_table_row_30").fetchSemanticsNodes().size)
        composeTestRule.onNodeWithTag("mortgage_table_toggle").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("mortgage_table_row_30").performScrollTo().assertIsDisplayed()

        // Expand Escrow & Taxes drawer, pick 10% down ($40,000 -> triggers PMI), add $200 extra principal, Calculate
        composeTestRule.onNodeWithTag("mortgage_down_chip_10").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("mortgage_escrow_toggle").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("mortgage_extra_field").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("mortgage_key_2").performClick()
        composeTestRule.onNodeWithTag("mortgage_key_0").performClick()
        composeTestRule.onNodeWithTag("mortgage_key_0").performClick()
        composeTestRule.onNodeWithTag("mortgage_key_go").performClick()
        composeTestRule.waitForIdle()

        assertEquals(1, historyCalls)
        composeTestRule.onNodeWithTag("mortgage_result_meta").performScrollTo().assertTextContains("Plus $200.00 extra principal", substring = true)
        composeTestRule.onNodeWithTag("mortgage_breakdown_card").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText("Interest saved by extra payments").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("mortgage_tip_note").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText("after about", substring = true).assertIsDisplayed()

        // Expand How this was calculated accordion
        composeTestRule.onNodeWithTag("mortgage_how_calculated_toggle").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("mortgage_how_calculated_body").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText("Payment = L × i ÷ (1 − (1 + i)^−n)").assertIsDisplayed()

        // Copy & Save
        composeTestRule.onNodeWithTag("mortgage_result_value").performScrollTo()
        composeTestRule.onNodeWithTag("mortgage_copy_button").performScrollTo().performClick()
        composeTestRule.waitForIdle()
        val context = ApplicationProvider.getApplicationContext<Context>()
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        assertTrue(clipboard.primaryClip?.getItemAt(0)?.text?.toString()?.endsWith("/ mo") == true)

        composeTestRule.onNodeWithTag("mortgage_save_button").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("currency_save_confirm_button").performClick()
        assertTrue(savedTitle?.startsWith("Mortgage:") == true)
    }

    @Test
    fun all11CalculatorResultCards_showCopyShareSaveOnly_noFavoriteButton() {
        CurrencyRepository.resetForTesting()
        CurrencyRepository.setCacheForTesting(
            CachedRatesData(
                baseCurrency = "USD",
                rateDate = "2026-11-17",
                fetchTimestamp = System.currentTimeMillis(),
                provider = "Frankfurter (Blended Reference Rates)",
                rates = mapOf("USD" to 1.0, "NGN" to 1354.8, "EUR" to 0.92)
            )
        )
        CurrencyRepository.setHistoricalApiServiceForTesting(object : FrankfurterHistoricalApiService {
            override suspend fun getHistoricalRates(
                startDate: String,
                endDate: String,
                base: String,
                quotes: String
            ): Response<List<FrankfurterRateItem>> =
                Response.error(503, "offline".toResponseBody("text/plain".toMediaType()))
        })

        var screenIndex by mutableIntStateOf(0)

        composeTestRule.setContent {
            DexCalcTheme(darkTheme = true) {
                when (screenIndex) {
                    0 -> CurrencyConverterScreen(
                        autoRefreshRates = false,
                        onBackClick = {},
                        onPerformCalculation = { _, _, _, cb -> cb(1L) },
                        onToggleFavorite = { _, _ -> }
                    )
                    1 -> SalaryCalculatorScreen(
                        onBackClick = {},
                        onPerformCalculation = { _, _, _, cb -> cb(2L) },
                        onToggleFavorite = { _, _ -> }
                    )
                    2 -> TaxCalculatorScreen(
                        onBackClick = {},
                        onPerformCalculation = { _, _, _, cb -> cb(3L) },
                        onToggleFavorite = { _, _ -> }
                    )
                    3 -> BusinessLoanScreen(
                        onBackClick = {},
                        onPerformCalculation = { _, _, _, cb -> cb(4L) },
                        onToggleFavorite = { _, _ -> }
                    )
                    4 -> CompoundInterestScreen(
                        onBackClick = {},
                        onPerformCalculation = { _, _, _, cb -> cb(5L) },
                        onToggleFavorite = { _, _ -> }
                    )
                    5 -> ProfitMarginScreen(
                        onBackClick = {},
                        onPerformCalculation = { _, _, _, cb -> cb(6L) },
                        onToggleFavorite = { _, _ -> }
                    )
                    6 -> RoiCalculatorScreen(
                        onBackClick = {},
                        onPerformCalculation = { _, _, _, cb -> cb(7L) },
                        onToggleFavorite = { _, _ -> }
                    )
                    7 -> BreakEvenScreen(
                        onBackClick = {},
                        onPerformCalculation = { _, _, _, cb -> cb(8L) },
                        onToggleFavorite = { _, _ -> }
                    )
                    8 -> DiscountCalculatorScreen(
                        onBackClick = {},
                        onPerformCalculation = { _, _, _, cb -> cb(9L) }
                    )
                    9 -> PercentageCalculatorScreen(
                        onBackClick = {},
                        onPerformCalculation = { _, _, _, cb -> cb(10L) }
                    )
                    else -> MortgageCalculatorScreen(
                        onBackClick = {},
                        onPerformCalculation = { _, _, _, cb -> cb(11L) }
                    )
                }
            }
        }

        val prefixes = listOf(
            "currency", "salary", "tax", "loan", "compound",
            "margin", "roi", "breakeven", "discount", "percentage", "mortgage"
        )

        prefixes.forEachIndexed { idx, prefix ->
            screenIndex = idx
            composeTestRule.waitForIdle()
            assertEquals(
                "Unexpected favorite button on $prefix",
                0,
                composeTestRule.onAllNodesWithTag("${prefix}_favorite_button").fetchSemanticsNodes().size
            )
            composeTestRule.onNodeWithTag("${prefix}_copy_button").performScrollTo().assertIsDisplayed()
            composeTestRule.onNodeWithTag("${prefix}_share_button").performScrollTo().assertIsDisplayed()
            composeTestRule.onNodeWithTag("${prefix}_save_button").performScrollTo().assertIsDisplayed()
        }
    }

    @Test
    fun engines_finalThreeCalculators_detailedOutputsAreExact() {
        val disc = DiscountEngine.computeDiscountDetailed(120.0, 25.0)
        assertEquals(90.0, disc.finalPrice, 0.01)
        assertEquals(30.0, disc.savingsAmount, 0.01)
        assertTrue(disc.comparisonLevels.any { it.ratePercent == 25.0 && it.isCurrentRate })

        val pctUndef2 = PercentageEngine.computePercentageDetailed(PercentageMode.X_IS_WHAT_PERCENT, 10.0, 0.0)
        assertFalse(pctUndef2.isDefined)
        assertNull(pctUndef2.resultValue)

        val pctUndef3 = PercentageEngine.computePercentageDetailed(PercentageMode.PERCENT_CHANGE, 0.0, 50.0)
        assertFalse(pctUndef3.isDefined)
        assertNull(pctUndef3.resultValue)

        val mort = MortgageEngine.computeMortgageDetailed(
            homePrice = 400000.0,
            downPayment = 80000.0,
            loanTermYears = 30,
            annualInterestRatePercent = 6.5,
            propertyTaxAnnual = 4800.0,
            insuranceAnnual = 1200.0,
            hoaMonthly = 0.0,
            pmiRatePercent = 0.75,
            extraMonthlyPayment = 0.0
        )
        assertEquals(2522.62, mort.totalMonthlyPITI, 0.05)
        assertEquals(0.0, mort.monthlyPMI, 0.01)
        assertEquals(31, mort.remainingBalanceSeries.size)
        assertEquals(30, mort.schedule.size)
    }
}
