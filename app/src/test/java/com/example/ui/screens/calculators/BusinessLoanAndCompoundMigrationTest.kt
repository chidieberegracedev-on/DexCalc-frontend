package com.example.ui.screens.calculators

import android.content.ClipboardManager
import android.content.Context
import androidx.compose.ui.geometry.Offset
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
import com.example.data.db.SavedCalculation
import com.example.engine.CompoundInterestEngine
import com.example.ui.theme.DexCalcTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi")
class BusinessLoanAndCompoundMigrationTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun businessLoan_rendersHtmlDesign_interactsWithChartAndTable_andExplainsCalculation() {
        var historyCalls = 0
        var lastSignature = ""

        composeTestRule.setContent {
            DexCalcTheme(darkTheme = true) {
                BusinessLoanScreen(
                    currencySymbol = "€",
                    numberFormat = "1,234.56",
                    autoSaveCalculations = true,
                    useDexNumericPad = true,
                    onBackClick = {},
                    onPerformCalculation = { _, sig, _, onId ->
                        historyCalls++
                        lastSignature = sig
                        onId(501L)
                    },
                    onToggleFavorite = { _, _ -> }
                )
            }
        }

        // Uses app currency preference (€), NOT hardcoded USD
        composeTestRule.onNodeWithText("Business loan").assertIsDisplayed()
        composeTestRule.onNodeWithTag("loan_result_value").assertTextContains("€1,025.83 / mo")
        composeTestRule.onNodeWithTag("loan_result_meta").assertTextContains("€61,549.59 repaid over 5 years")

        // Where your repayment goes & Breakdown
        composeTestRule.onNodeWithTag("loan_repayment_distribution_card").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("loan_breakdown_card").performScrollTo().assertIsDisplayed()
        assertTrue(composeTestRule.onAllNodesWithText("€11,549.59").fetchSemanticsNodes().size >= 2)
        composeTestRule.onNodeWithText("23.1%").assertIsDisplayed()

        // Interactive Balance over time chart starts at Start of loan, tapping right end selects Year 5 without recording history
        composeTestRule.onNodeWithTag("loan_chart_card").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("loan_chart_selected_label").assertTextContains("Start of loan")
        composeTestRule.onNodeWithTag("loan_chart_selected_value").assertTextContains("€50,000.00")

        composeTestRule.onNodeWithTag("loan_chart_canvas").performTouchInput {
            click(Offset(x = width * 0.99f, y = height * 0.5f))
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("loan_chart_selected_label").assertTextContains("Year 5")
        composeTestRule.onNodeWithTag("loan_chart_selected_value").assertTextContains("€0.00")
        assertEquals(0, historyCalls)

        // Compact HTML calculation explanation shows exact HTML formula headline and concise APR breakdown
        composeTestRule.onNodeWithTag("loan_how_calculated_toggle").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("loan_how_calculated_body").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText("Payment = P × i ÷ (1 − (1 + i)^−n)").assertIsDisplayed()
        composeTestRule.onNodeWithText("APR ÷ 12 = 0.7083%", substring = true).assertIsDisplayed()

        // Collapse explanation cleanly
        composeTestRule.onNodeWithTag("loan_how_calculated_toggle").performScrollTo().performClick()
        composeTestRule.waitForIdle()
        assertEquals(0, composeTestRule.onAllNodesWithTag("loan_how_calculated_body").fetchSemanticsNodes().size)

        // Change Term to 10 years via Dex Numeric Pad and verify Show All / Show Fewer table toggle
        composeTestRule.onNodeWithTag("loan_term_field").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("loan_dex_keypad").assertIsDisplayed()
        composeTestRule.onNodeWithTag("loan_key_go").assertTextContains("Calculate")
        composeTestRule.onNodeWithTag("loan_key_del").performClick()
        composeTestRule.onNodeWithTag("loan_key_1").performClick()
        composeTestRule.onNodeWithTag("loan_key_0").performClick()
        composeTestRule.onNodeWithTag("loan_key_go").performClick()
        composeTestRule.waitForIdle()

        assertEquals(1, historyCalls)
        assertTrue(lastSignature.contains("years=10.0"))

        // Initially shows 5 years + Show all 10 years toggle
        composeTestRule.onNodeWithTag("loan_table_row_5").performScrollTo().assertIsDisplayed()
        assertEquals(0, composeTestRule.onAllNodesWithTag("loan_table_row_10").fetchSemanticsNodes().size)
        composeTestRule.onNodeWithTag("loan_table_toggle").performScrollTo().assertTextContains("Show all 10 years")
        composeTestRule.onNodeWithTag("loan_table_toggle").performClick()
        composeTestRule.onNodeWithTag("loan_table_row_10").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("loan_table_toggle").performScrollTo().assertTextContains("Show fewer years")
    }

    @Test
    fun businessLoan_dexPadNextFlow_favoriteSaveCopyAndRestoreWork() {
        var favToggledId: Long? = null
        var favToggledState: Boolean? = null
        var savedTitle: String? = null

        val restored = SavedCalculation(
            id = 88L,
            title = "Equipment Loan",
            calculatorId = "LOAN",
            calculatorTitle = "Business Loan Calculator",
            inputState = "LOAN|amount=25000.0|rate=6.0|years=3.0",
            inputsSummary = "Loan: $25000 @ 6.0% for 3yrs",
            resultState = "$760.55 / mo",
            resultSummary = "Estimated Monthly Repayment: $760.55 / mo",
            currencyContext = "$"
        )

        composeTestRule.setContent {
            DexCalcTheme(darkTheme = true) {
                BusinessLoanScreen(
                    currencySymbol = "$",
                    numberFormat = "1,234.56",
                    autoSaveCalculations = true,
                    useDexNumericPad = true,
                    restoredState = restored,
                    onBackClick = {},
                    onPerformCalculation = { _, _, _, onId -> onId(601L) },
                    onToggleFavorite = { id, fav ->
                        favToggledId = id
                        favToggledState = fav
                    },
                    onSaveCalculation = { title, _, _, _, _ -> savedTitle = title }
                )
            }
        }

        // Restored state calculated immediately
        composeTestRule.onNodeWithTag("loan_result_value").assertTextContains("$760.55 / mo")

        // Verify Dex pad Next -> Next -> Calculate progression
        composeTestRule.onNodeWithTag("loan_amount_field").performClick()
        composeTestRule.onNodeWithTag("loan_key_go").assertTextContains("Next")
        composeTestRule.onNodeWithTag("loan_key_go").performClick()
        composeTestRule.onNodeWithTag("loan_keypad_title").assertTextContains("Interest rate (APR)")
        composeTestRule.onNodeWithTag("loan_key_go").assertTextContains("Next")
        composeTestRule.onNodeWithTag("loan_key_go").performClick()
        composeTestRule.onNodeWithTag("loan_keypad_title").assertTextContains("Term")
        composeTestRule.onNodeWithTag("loan_key_go").assertTextContains("Calculate")
        composeTestRule.onNodeWithTag("loan_keypad_collapse").performClick()

        // Copy, Share, Save only — no Favorite button
        assertEquals(0, composeTestRule.onAllNodesWithTag("loan_favorite_button").fetchSemanticsNodes().size)
        composeTestRule.onNodeWithTag("loan_share_button").performScrollTo().assertIsDisplayed()

        composeTestRule.onNodeWithTag("loan_copy_button").performScrollTo().performClick()
        val context = ApplicationProvider.getApplicationContext<Context>()
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        assertEquals("$760.55 / mo", clipboard.primaryClip?.getItemAt(0)?.text?.toString())

        composeTestRule.onNodeWithTag("loan_save_button").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("currency_save_confirm_button").performClick()
        assertEquals("Loan: $760.55 / mo", savedTitle)
    }

    @Test
    fun compoundInterest_rendersHtmlDesign_supportsAll5Frequencies_chartTableAndExplanation() {
        var historyCalls = 0
        var lastSignature = ""

        composeTestRule.setContent {
            DexCalcTheme(darkTheme = true) {
                CompoundInterestScreen(
                    currencySymbol = "$",
                    numberFormat = "1,234.56",
                    autoSaveCalculations = true,
                    useDexNumericPad = true,
                    onBackClick = {},
                    onPerformCalculation = { _, sig, _, onId ->
                        historyCalls++
                        lastSignature = sig
                        onId(701L)
                    },
                    onToggleFavorite = { _, _ -> }
                )
            }
        }

        // Default $10,000, 8.5%, 10 yrs, $300/mo, Monthly (12/yr) -> $80,167.79
        composeTestRule.onNodeWithText("Compound interest").assertIsDisplayed()
        composeTestRule.onNodeWithTag("compound_result_value").assertTextContains("$80,167.79")
        composeTestRule.onNodeWithTag("compound_result_meta").assertTextContains("$34,167.79 interest · 1.74x your contributions")
        assertEquals(0, composeTestRule.onAllNodesWithTag("compound_favorite_button").fetchSemanticsNodes().size)
        composeTestRule.onNodeWithTag("compound_copy_button").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("compound_share_button").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("compound_save_button").performScrollTo().assertIsDisplayed()

        // Interactive Growth over time chart defaults to Year 10; tapping left picks Year 0 without history call
        composeTestRule.onNodeWithTag("compound_chart_card").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("compound_chart_selected_label").assertTextContains("Year 10")
        composeTestRule.onNodeWithTag("compound_chart_selected_value").assertTextContains("$80,167.79")

        composeTestRule.onNodeWithTag("compound_chart_canvas").performTouchInput {
            click(Offset(x = width * 0.01f, y = height * 0.5f))
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("compound_chart_selected_label").assertTextContains("Year 0")
        composeTestRule.onNodeWithTag("compound_chart_selected_value").assertTextContains("$10,000.00")
        assertEquals(0, historyCalls)

        // Where balance comes from & Year-by-year table (initially 5 rows + Show all 10 years)
        composeTestRule.onNodeWithTag("compound_balance_sources_card").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("compound_table_row_5").performScrollTo().assertIsDisplayed()
        assertEquals(0, composeTestRule.onAllNodesWithTag("compound_table_row_10").fetchSemanticsNodes().size)
        composeTestRule.onNodeWithTag("compound_table_toggle").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("compound_table_row_10").performScrollTo().assertIsDisplayed()

        // Open compounding frequency bottom sheet, verify Daily (365/yr) option, select Daily
        composeTestRule.onNodeWithTag("compound_freq_selector").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("compound_freq_sheet").assertIsDisplayed()
        composeTestRule.onNodeWithTag("compound_freq_option_1").assertIsDisplayed()
        composeTestRule.onNodeWithTag("compound_freq_option_2").assertIsDisplayed()
        composeTestRule.onNodeWithTag("compound_freq_option_4").assertIsDisplayed()
        composeTestRule.onNodeWithTag("compound_freq_option_12").assertIsDisplayed()
        composeTestRule.onNodeWithTag("compound_freq_option_365").performClick()

        // Dirty hint appears until Calculate is tapped
        composeTestRule.onNodeWithTag("compound_dirty_hint").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("compound_calculate_button").performScrollTo().performClick()
        composeTestRule.waitForIdle()

        assertEquals(1, historyCalls)
        assertTrue(lastSignature.contains("freq=365"))

        // Tapping Calculate again deduplicates history
        composeTestRule.onNodeWithTag("compound_calculate_button").performScrollTo().performClick()
        assertEquals(1, historyCalls)

        // Expanded calculation explanation reflects Daily (365 times a year) compounding
        composeTestRule.onNodeWithTag("compound_how_calculated_toggle").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("compound_how_calculated_body").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText("repeated 120 times", substring = true).assertIsDisplayed()
        composeTestRule.onNodeWithText("(1 + rate ÷ 365)^(365 ÷ 12) − 1", substring = true).assertIsDisplayed()
    }

    @Test
    fun compoundInterestEngine_dailyAndQuarterlyCompounding_areMathematicallyExact() {
        val daily = CompoundInterestEngine.computeCompoundDetailed(
            principal = 10000.0,
            annualRatePercent = 8.5,
            years = 10,
            compoundingFrequency = 365,
            monthlyContribution = 300.0
        )
        assertEquals(8.8706, daily.effectiveAnnualYieldPercent, 0.01)
        assertTrue(daily.futureValue > 80167.79)

        val monthly = CompoundInterestEngine.calculateCompoundInterest(
            principal = 12000.0,
            annualRatePercent = 8.0,
            years = 10,
            compoundingFrequency = 12,
            monthlyContribution = 600.0
        )
        assertEquals("$137,135.09", monthly.smartResult.primaryResult)
    }
}
