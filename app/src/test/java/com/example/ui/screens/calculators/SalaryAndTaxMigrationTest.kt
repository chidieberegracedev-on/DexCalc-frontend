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
import com.example.data.db.SavedCalculation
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
class SalaryAndTaxMigrationTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun salaryCalculator_rendersHtmlLayoutAndCalculatesMonthlyAndAnnualCorrectly() {
        var historyCalls = 0
        var lastSignature = ""

        composeTestRule.setContent {
            DexCalcTheme(darkTheme = true) {
                SalaryCalculatorScreen(
                    currencySymbol = "$",
                    numberFormat = "1,234.56",
                    autoSaveCalculations = true,
                    useDexNumericPad = true,
                    onBackClick = {},
                    onPerformCalculation = { _, sig, _, onId ->
                        historyCalls++
                        lastSignature = sig
                        onId(101L)
                    },
                    onToggleFavorite = { _, _ -> }
                )
            }
        }

        // Verify title & Monthly/Annual segmented control exist, and NO top-level Salary/Tax switch exists
        composeTestRule.onNodeWithText("Salary calculator").assertIsDisplayed()
        composeTestRule.onNodeWithTag("salary_mode_m").assertIsDisplayed()
        composeTestRule.onNodeWithTag("salary_mode_a").assertIsDisplayed()
        assertEquals(0, composeTestRule.onAllNodesWithTag("tax_country_selector").fetchSemanticsNodes().size)

        // Default monthly gross ($6,000, 15% tax, 8% pension, $2,500 bonus) -> $4,828.33 / mo, $57,940.00 net a year
        composeTestRule.onNodeWithTag("salary_result_value").assertTextContains("$4,828.33 / mo")
        composeTestRule.onNodeWithTag("salary_result_meta").assertTextContains("$57,940.00 net a year")

        // Verify Where your pay goes & Breakdown cards
        composeTestRule.onNodeWithTag("salary_pay_distribution_card").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("salary_breakdown_card").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText("Monthly tax (15%)").assertIsDisplayed()
        composeTestRule.onNodeWithText("Monthly pension (8%)").assertIsDisplayed()

        // Expand How this was calculated
        composeTestRule.onNodeWithTag("salary_how_calculated_toggle").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("salary_how_calculated_body").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText(
            "($6,000.00 − $900.00 − $480.00) × 12 + $2,500.00 = $57,940.00"
        ).assertIsDisplayed()

        // Switch to Annual gross mode -> dirty hint appears until Calculate is tapped
        composeTestRule.onNodeWithTag("salary_mode_a").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("salary_dirty_hint").performScrollTo().assertIsDisplayed()

        // Tap Calculate
        composeTestRule.onNodeWithTag("salary_calculate_button").performScrollTo().performClick()
        assertEquals(1, historyCalls)
        assertTrue(lastSignature.contains("isMonthly=false"))

        // Tapping Calculate again with unchanged inputs deduplicates history
        composeTestRule.onNodeWithTag("salary_calculate_button").performScrollTo().performClick()
        assertEquals(1, historyCalls)
    }

    @Test
    fun salaryCalculator_dexPadNextAndCalculateFlow_favoriteSaveAndCopyWork() {
        var favToggledId: Long? = null
        var favToggledState: Boolean? = null
        var savedTitle: String? = null
        var savedResult: String? = null

        composeTestRule.setContent {
            DexCalcTheme(darkTheme = true) {
                SalaryCalculatorScreen(
                    currencySymbol = "$",
                    numberFormat = "1,234.56",
                    autoSaveCalculations = true,
                    useDexNumericPad = true,
                    onBackClick = {},
                    onPerformCalculation = { _, _, _, onId -> onId(202L) },
                    onToggleFavorite = { id, fav ->
                        favToggledId = id
                        favToggledState = fav
                    },
                    onSaveCalculation = { title, _, _, resState, _ ->
                        savedTitle = title
                        savedResult = resState
                    }
                )
            }
        }

        // Tap gross field to open Dex Numeric Pad
        composeTestRule.onNodeWithTag("salary_gross_field").performClick()
        composeTestRule.onNodeWithTag("salary_dex_keypad").assertIsDisplayed()
        composeTestRule.onNodeWithTag("salary_keypad_title").assertTextContains("Monthly gross salary")
        composeTestRule.onNodeWithTag("salary_key_go").assertTextContains("Next")

        // Step through GROSS -> TAX -> PENSION -> BONUS using Next
        composeTestRule.onNodeWithTag("salary_key_go").performClick()
        composeTestRule.onNodeWithTag("salary_keypad_title").assertTextContains("Tax rate")
        composeTestRule.onNodeWithTag("salary_key_go").assertTextContains("Next")

        composeTestRule.onNodeWithTag("salary_key_go").performClick()
        composeTestRule.onNodeWithTag("salary_keypad_title").assertTextContains("Pension")
        composeTestRule.onNodeWithTag("salary_key_go").assertTextContains("Next")

        composeTestRule.onNodeWithTag("salary_key_go").performClick()
        composeTestRule.onNodeWithTag("salary_keypad_title").assertTextContains("Annual bonus or allowance")
        composeTestRule.onNodeWithTag("salary_key_go").assertTextContains("Calculate")

        // Append "0" to bonus (2500 -> 25000) and tap Calculate on keypad
        composeTestRule.onNodeWithTag("salary_key_0").performClick()
        composeTestRule.onNodeWithTag("salary_key_go").performClick()

        // ($6,000 - $900 - $480) * 12 + $25,000 = $80,440 / yr -> $6,703.33 / mo
        composeTestRule.onNodeWithTag("salary_result_value").assertTextContains("$6,703.33 / mo")

        // Result card displays Copy, Share, Save only — no Favorite button
        assertEquals(0, composeTestRule.onAllNodesWithTag("salary_favorite_button").fetchSemanticsNodes().size)
        composeTestRule.onNodeWithTag("salary_share_button").performScrollTo().assertIsDisplayed()

        // Copy action copies to ClipboardManager
        composeTestRule.onNodeWithTag("salary_copy_button").performScrollTo().performClick()
        val context = ApplicationProvider.getApplicationContext<Context>()
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        assertEquals("$6,703.33 / mo", clipboard.primaryClip?.getItemAt(0)?.text?.toString())

        // Save action opens Save sheet and saves to My Calculations
        composeTestRule.onNodeWithTag("salary_save_button").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("currency_save_confirm_button").performClick()
        assertEquals("Salary: $6,703.33 / mo", savedTitle)
        assertEquals("$6,703.33 / mo", savedResult)
    }

    @Test
    fun taxCalculator_rendersNigeriaHtmlReferenceAndProgressiveBands() {
        composeTestRule.setContent {
            DexCalcTheme(darkTheme = true) {
                TaxCalculatorScreen(
                    initialCountry = "Nigeria",
                    numberFormat = "1,234.56",
                    autoSaveCalculations = true,
                    useDexNumericPad = true,
                    onBackClick = {},
                    onPerformCalculation = { _, _, _, onId -> onId(301L) },
                    onToggleFavorite = { _, _ -> }
                )
            }
        }

        // Verify Tax calculator header & Country selector
        composeTestRule.onNodeWithText("Tax calculator").assertIsDisplayed()
        composeTestRule.onNodeWithTag("tax_country_selector").assertIsDisplayed()
        composeTestRule.onNodeWithText("Nigeria (NGN)").assertIsDisplayed()

        // Default Nigeria ₦12,000,000 gross -> ₦1,817,600.00 total tax, 15.15% effective rate · ₦9,222,400.00 net
        composeTestRule.onNodeWithTag("tax_result_value").assertTextContains("₦1,817,600.00")
        composeTestRule.onNodeWithTag("tax_result_meta").assertTextContains("15.15% effective rate · ₦9,222,400.00 net")
        assertEquals(0, composeTestRule.onAllNodesWithTag("tax_favorite_button").fetchSemanticsNodes().size)
        composeTestRule.onNodeWithTag("tax_copy_button").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("tax_share_button").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("tax_save_button").performScrollTo().assertIsDisplayed()

        // Verify progressive Tax by band rows
        composeTestRule.onNodeWithTag("tax_bands_card").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("tax_band_row_0").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText("7% on ₦300,000").assertIsDisplayed()
        composeTestRule.onNodeWithText("24% on ₦5,240,000").performScrollTo().assertIsDisplayed()

        // Verify Breakdown rows (Consolidated relief, Pension (8%), Total deductions, Taxable base)
        composeTestRule.onNodeWithTag("tax_breakdown_card").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText("Consolidated relief").assertIsDisplayed()
        composeTestRule.onNodeWithText("−₦2,600,000.00").assertIsDisplayed()
        composeTestRule.onNodeWithText("Pension (8%)").assertIsDisplayed()
        composeTestRule.onNodeWithText("−₦960,000.00").assertIsDisplayed()
        composeTestRule.onNodeWithText("₦8,440,000.00").assertIsDisplayed()

        // Expand How this was calculated
        composeTestRule.onNodeWithTag("tax_how_calculated_toggle").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("tax_how_calculated_body").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText("₦12,000,000 − ₦3,560,000 = ₦8,440,000 taxable").assertIsDisplayed()
    }

    @Test
    fun taxCalculator_countrySelectionSheet_switchesToUnitedStatesAndGenericModeAndRestoresState() {
        var selectedCountryCallback: String? = null
        var historyCount = 0

        val restored = SavedCalculation(
            id = 55L,
            title = "US Joint Tax",
            calculatorId = "TAX",
            calculatorTitle = "Tax Calculator",
            inputState = "TAX|country=United States|filingStatus=JOINT|income=150000.0|manualRate=AUTO|manualDed=5000.0",
            inputsSummary = "United States (USD) • Income: $150000",
            resultState = "$15,999.00",
            resultSummary = "Estimated Total Tax: $15,999.00",
            currencyContext = "$",
            createdAt = 1000L,
            updatedAt = 1000L
        )

        composeTestRule.setContent {
            DexCalcTheme(darkTheme = true) {
                TaxCalculatorScreen(
                    initialCountry = "Nigeria",
                    numberFormat = "1,234.56",
                    autoSaveCalculations = true,
                    useDexNumericPad = true,
                    restoredState = restored,
                    onSelectTaxCountry = { selectedCountryCallback = it },
                    onBackClick = {},
                    onPerformCalculation = { _, _, _, onId ->
                        historyCount++
                        onId(401L)
                    },
                    onToggleFavorite = { _, _ -> }
                )
            }
        }

        // Restored state should switch country to United States, filing status to Joint, income 150,000, deduction 5,000
        composeTestRule.onNodeWithText("United States (USD)").assertIsDisplayed()
        assertEquals("United States", selectedCountryCallback)
        composeTestRule.onNodeWithTag("tax_filing_status_JOINT").assertIsDisplayed()
        composeTestRule.onNodeWithText("Standard deduction (Married Filing Jointly)").performScrollTo().assertIsDisplayed()

        // Open country bottom sheet and switch to Generic Mode
        composeTestRule.onNodeWithTag("tax_country_selector").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("tax_country_sheet").assertIsDisplayed()
        composeTestRule.onNodeWithTag("tax_country_search").performTextInput("Generic")
        composeTestRule.onNodeWithTag("tax_country_option_GEN").performClick()

        // Generic mode shows Custom tax rate field
        composeTestRule.onNodeWithTag("tax_rate_field").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("tax_calculate_button").performScrollTo().performClick()

        // 150,000 gross - 5,000 additional deductions = 145,000 taxable @ 15% = $21,750.00 tax
        composeTestRule.onNodeWithTag("tax_result_value").performScrollTo().assertTextContains("$21,750.00")
        assertTrue(historyCount >= 2)
    }
}
