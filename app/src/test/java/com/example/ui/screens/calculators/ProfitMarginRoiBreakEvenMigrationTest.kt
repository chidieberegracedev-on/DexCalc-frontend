package com.example.ui.screens.calculators

import android.content.ClipboardManager
import android.content.Context
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ApplicationProvider
import com.example.data.db.SavedCalculation
import com.example.engine.BreakEvenEngine
import com.example.engine.ProfitMarginEngine
import com.example.engine.RoiEngine
import com.example.ui.theme.DexCalcTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi")
class ProfitMarginRoiBreakEvenMigrationTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun profitMargin_rendersHtmlDesign_handlesLossZeroCost_andCompactAccordion() {
        var historyCalls = 0
        var lastSignature = ""
        var savedTitle: String? = null
        var favState: Boolean? = null

        composeTestRule.setContent {
            DexCalcTheme(darkTheme = true) {
                ProfitMarginScreen(
                    currencySymbol = "€",
                    numberFormat = "1,234.56",
                    autoSaveCalculations = true,
                    useDexNumericPad = true,
                    onBackClick = {},
                    onPerformCalculation = { _, sig, _, onId ->
                        historyCalls++
                        lastSignature = sig
                        onId(801L)
                    },
                    onToggleFavorite = { _, fav -> favState = fav },
                    onSaveCalculation = { title, _, _, _, _ -> savedTitle = title }
                )
            }
        }

        // Default €15,000 rev, €9,000 cost -> 40.0%, Healthy range, 66.7% markup
        composeTestRule.onNodeWithText("Profit margin").assertIsDisplayed()
        composeTestRule.onNodeWithTag("margin_status_chip").assertTextContains("Healthy range")
        composeTestRule.onNodeWithTag("margin_result_value").assertTextContains("40.0%")
        composeTestRule.onNodeWithTag("margin_result_meta").assertTextContains("€6,000.00 gross profit on €15,000.00 revenue")

        composeTestRule.onNodeWithTag("margin_revenue_distribution_card").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("margin_comparison_card").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("margin_breakdown_card").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText("66.7%").assertIsDisplayed()

        // Compact HTML How this was calculated accordion
        composeTestRule.onNodeWithTag("margin_how_calculated_toggle").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("margin_how_calculated_body").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText("Margin = (revenue − cost) ÷ revenue").assertIsDisplayed()
        composeTestRule.onNodeWithText("(€15,000.00 − €9,000.00) ÷ €15,000.00 = 40.0%.", substring = true).assertIsDisplayed()

        // Update COGS to 20,000 via Dex pad -> Operating at a loss (-33.3%)
        composeTestRule.onNodeWithTag("margin_cogs_field").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("margin_dex_keypad").assertIsDisplayed()
        repeat(4) { composeTestRule.onNodeWithTag("margin_key_del").performClick() }
        composeTestRule.onNodeWithTag("margin_key_2").performClick()
        composeTestRule.onNodeWithTag("margin_key_0").performClick()
        composeTestRule.onNodeWithTag("margin_key_0").performClick()
        composeTestRule.onNodeWithTag("margin_key_0").performClick()
        composeTestRule.onNodeWithTag("margin_key_0").performClick()
        composeTestRule.onNodeWithTag("margin_key_go").performClick()
        composeTestRule.waitForIdle()

        assertEquals(1, historyCalls)
        assertTrue(lastSignature.contains("cost=20000.0"))
        composeTestRule.onNodeWithTag("margin_status_chip").assertTextContains("Operating at a loss")
        composeTestRule.onNodeWithTag("margin_result_value").assertTextContains("−33.3%")

        // Tapping Calculate again deduplicates history
        composeTestRule.onNodeWithTag("margin_calculate_button").performScrollTo().performClick()
        assertEquals(1, historyCalls)

        // Copy, Share, and Save actions only — no Favorite button
        assertEquals(0, composeTestRule.onAllNodesWithTag("margin_favorite_button").fetchSemanticsNodes().size)
        composeTestRule.onNodeWithTag("margin_share_button").performScrollTo().assertIsDisplayed()

        composeTestRule.onNodeWithTag("margin_copy_button").performScrollTo().performClick()
        val context = ApplicationProvider.getApplicationContext<Context>()
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        assertEquals("−33.3%", clipboard.primaryClip?.getItemAt(0)?.text?.toString())

        composeTestRule.onNodeWithTag("margin_save_button").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("currency_save_confirm_button").performClick()
        assertTrue(savedTitle?.contains("−33.3%") == true)
    }

    @Test
    fun roi_rendersHtmlDesign_conditionalChartNegativeReturn_andCompactAccordion() {
        var historyCalls = 0
        var savedTitle: String? = null
        var favToggledId: Long? = null

        composeTestRule.setContent {
            DexCalcTheme(darkTheme = true) {
                RoiCalculatorScreen(
                    currencySymbol = "$",
                    numberFormat = "1,234.56",
                    autoSaveCalculations = true,
                    useDexNumericPad = true,
                    onBackClick = {},
                    onPerformCalculation = { _, _, _, onId ->
                        historyCalls++
                        onId(901L)
                    },
                    onToggleFavorite = { id, _ -> favToggledId = id },
                    onSaveCalculation = { title, _, _, _, _ -> savedTitle = title }
                )
            }
        }

        // Default $10,000 -> $14,500 over 3 years: +45.0%, Gain, +13.2% a year, 1.45x
        composeTestRule.onNodeWithText("Return on investment").assertIsDisplayed()
        composeTestRule.onNodeWithTag("roi_status_chip").assertTextContains("Gain")
        composeTestRule.onNodeWithTag("roi_result_value").assertTextContains("+45.0%")
        composeTestRule.onNodeWithTag("roi_result_meta").assertTextContains("$4,500.00 net gain · +13.2% a year")

        // Growth path chart defaults to Year 3 ($14,500.00); tapping left picks Start ($10,000.00) with no history call
        composeTestRule.onNodeWithTag("roi_chart_card").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("roi_chart_selected_label").assertTextContains("Year 3")
        composeTestRule.onNodeWithTag("roi_chart_selected_value").assertTextContains("$14,500.00")

        composeTestRule.onNodeWithTag("roi_chart_canvas").performTouchInput {
            click(Offset(x = width * 0.01f, y = height * 0.5f))
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("roi_chart_selected_label").assertTextContains("Start")
        composeTestRule.onNodeWithTag("roi_chart_selected_value").assertTextContains("$10,000.00")
        assertEquals(0, historyCalls)

        // Compact HTML How this was calculated accordion
        composeTestRule.onNodeWithTag("roi_how_calculated_toggle").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("roi_how_calculated_body").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText("ROI = (final − initial) ÷ initial").assertIsDisplayed()
        composeTestRule.onNodeWithText("CAGR = (final ÷ initial)^(1 ÷ years) − 1", substring = true).assertIsDisplayed()

        // Change Final value to 7,500 (loss) and clear holding period -> chart disappears & negative return renders cleanly
        composeTestRule.onNodeWithTag("roi_final_field").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("roi_key_go").assertTextContains("Next")
        repeat(5) { composeTestRule.onNodeWithTag("roi_key_del").performClick() }
        composeTestRule.onNodeWithTag("roi_key_7").performClick()
        composeTestRule.onNodeWithTag("roi_key_5").performClick()
        composeTestRule.onNodeWithTag("roi_key_0").performClick()
        composeTestRule.onNodeWithTag("roi_key_0").performClick()
        composeTestRule.onNodeWithTag("roi_key_go").performClick()
        composeTestRule.onNodeWithTag("roi_key_go").assertTextContains("Calculate")
        composeTestRule.onNodeWithTag("roi_key_del").performClick()
        composeTestRule.onNodeWithTag("roi_key_go").performClick()
        composeTestRule.waitForIdle()

        assertEquals(1, historyCalls)
        composeTestRule.onNodeWithTag("roi_status_chip").assertTextContains("Loss")
        composeTestRule.onNodeWithTag("roi_result_value").assertTextContains("−25.0%")
        composeTestRule.onNodeWithTag("roi_result_meta").assertTextContains("−$2,500.00 net loss")
        assertEquals(0, composeTestRule.onAllNodesWithTag("roi_chart_card").fetchSemanticsNodes().size)

        // Copy, Share, and Save actions only — no Favorite button
        assertEquals(0, composeTestRule.onAllNodesWithTag("roi_favorite_button").fetchSemanticsNodes().size)
        composeTestRule.onNodeWithTag("roi_share_button").performScrollTo().assertIsDisplayed()

        composeTestRule.onNodeWithTag("roi_copy_button").performScrollTo().performClick()
        val context = ApplicationProvider.getApplicationContext<Context>()
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        assertEquals("−25.0%", clipboard.primaryClip?.getItemAt(0)?.text?.toString())

        composeTestRule.onNodeWithTag("roi_save_button").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("currency_save_confirm_button").performClick()
        assertTrue(savedTitle?.contains("−25.0%") == true)
    }

    @Test
    fun breakeven_rendersHtmlDesign_chartNotReachableState_andRestore() {
        var historyCalls = 0

        val restored = SavedCalculation(
            id = 77L,
            title = "Coffee Cart",
            calculatorId = "BREAKEVEN",
            calculatorTitle = "Break-Even Calculator",
            inputState = "BREAKEVEN|fixed=12000.0|var=15.0|price=45.0",
            inputsSummary = "Fixed: $12000 | Unit Price: $45",
            resultState = "400 units",
            resultSummary = "Required Break-Even Sales Volume: 400 units",
            currencyContext = "$"
        )

        composeTestRule.setContent {
            DexCalcTheme(darkTheme = true) {
                BreakEvenScreen(
                    currencySymbol = "$",
                    numberFormat = "1,234.56",
                    autoSaveCalculations = true,
                    useDexNumericPad = true,
                    restoredState = restored,
                    onBackClick = {},
                    onPerformCalculation = { _, _, _, onId ->
                        historyCalls++
                        onId(1001L)
                    },
                    onToggleFavorite = { _, _ -> }
                )
            }
        }

        // Restored 12,000 / (45 - 15) = 400 units, $18,000.00 revenue
        assertEquals(1, historyCalls)
        composeTestRule.onNodeWithText("Break-even point").assertIsDisplayed()
        composeTestRule.onNodeWithTag("breakeven_result_value").assertTextContains("400 units")
        composeTestRule.onNodeWithTag("breakeven_result_meta").assertTextContains("$18,000.00 in revenue to cover $12,000.00 of fixed costs")

        // Interactive Revenue vs total cost chart starts at 400 units sold / Break-even; tapping at 75% picks 540 units sold (+$4,200.00)
        composeTestRule.onNodeWithTag("breakeven_chart_card").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("breakeven_chart_selected_label").assertTextContains("400 units sold")
        composeTestRule.onNodeWithTag("breakeven_chart_selected_value").assertTextContains("Break-even")

        composeTestRule.onNodeWithTag("breakeven_chart_canvas").performTouchInput {
            click(Offset(x = width * 0.75f, y = height * 0.5f))
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("breakeven_chart_selected_label").assertTextContains("540 units sold")
        composeTestRule.onNodeWithTag("breakeven_chart_selected_value").assertTextContains("+$4,200.00")
        assertEquals(1, historyCalls)

        // Compact HTML How this was calculated accordion
        composeTestRule.onNodeWithTag("breakeven_how_calculated_toggle").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("breakeven_how_calculated_body").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText("Units = fixed costs ÷ (price − variable cost)").assertIsDisplayed()
        composeTestRule.onNodeWithText("$12,000.00 ÷ ($45.00 − $15.00) = $12,000.00 ÷ $30.00 = 400.00 units.", substring = true).assertIsDisplayed()

        // Make variable cost 50 (> selling price 45) -> Not reachable state without action row or chart
        composeTestRule.onNodeWithTag("breakeven_var_field").performScrollTo().performClick()
        repeat(2) { composeTestRule.onNodeWithTag("breakeven_key_del").performClick() }
        composeTestRule.onNodeWithTag("breakeven_key_5").performClick()
        composeTestRule.onNodeWithTag("breakeven_key_0").performClick()
        composeTestRule.onNodeWithTag("breakeven_calculate_button").performScrollTo().performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("breakeven_result_value").assertTextContains("Not reachable")
        composeTestRule.onNodeWithTag("breakeven_unreachable_note").performScrollTo().assertIsDisplayed()
        assertEquals(0, composeTestRule.onAllNodesWithTag("breakeven_chart_card").fetchSemanticsNodes().size)
        assertEquals(0, composeTestRule.onAllNodesWithTag("breakeven_favorite_button").fetchSemanticsNodes().size)
    }

    @Test
    fun engines_verifyMarkupNullWholeUnitCeiling_andNegativeRoiMath() {
        val marginZeroCost = ProfitMarginEngine.computeMarginDetailed(revenue = 500.0, cost = 0.0)
        assertNull(marginZeroCost.markupPercent)
        assertEquals(100.0, marginZeroCost.marginPercent, 0.01)
        assertEquals("Strong margin", marginZeroCost.statusLabel)

        val roiZeroFinal = RoiEngine.computeRoiDetailed(initialInvestment = 1000.0, finalReturn = 0.0, holdingPeriodYears = 2.0)
        assertEquals(-100.0, roiZeroFinal.roiPercent, 0.01)
        assertEquals(-100.0, roiZeroFinal.cagrPercent!!, 0.01)
        assertEquals("Loss", roiZeroFinal.statusLabel)
        assertEquals(false, roiZeroFinal.showChart)

        val fractionalBreakEven = BreakEvenEngine.computeBreakEvenDetailed(
            fixedCosts = 1000.0,
            variableCostPerUnit = 7.0,
            sellingPricePerUnit = 10.0
        )
        assertTrue(fractionalBreakEven.isReachable)
        assertEquals(333.3333, fractionalBreakEven.exactUnits, 0.01)
        assertEquals(334L, fractionalBreakEven.breakEvenUnits)
    }
}
