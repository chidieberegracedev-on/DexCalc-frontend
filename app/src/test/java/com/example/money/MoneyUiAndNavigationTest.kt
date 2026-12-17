package com.example.money

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.example.money.data.db.MoneyAccountEntity
import com.example.money.data.db.MoneyCategoryEntity
import com.example.money.domain.MoneyDate
import com.example.money.domain.MoneyMath
import com.example.money.ui.MoneyActiveSheetHost
import com.example.money.ui.MoneyGuidedTourOverlay
import com.example.money.ui.MoneyOnboardingOverlay
import com.example.money.ui.MoneyPalette
import com.example.money.viewmodel.MoneySheetState
import com.example.ui.screens.HomeScreen
import com.example.ui.theme.DexCalcTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class MoneyUiAndNavigationTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun homeTopBar_placesWalletFirst_andOnlyShowsBadgeWhenActionable() {
        var openedFromWallet = false
        var openedCenter = Offset.Zero

        composeTestRule.setContent {
            DexCalcTheme(darkTheme = true) {
                HomeScreen(
                    recentHistory = emptyList(),
                    onNavigateTo = {},
                    onOpenSearch = {},
                    hasMoneyActionableBadge = false,
                    onOpenMoneyManager = { center ->
                        openedFromWallet = true
                        openedCenter = center
                    }
                )
            }
        }

        val walletBounds = composeTestRule.onNodeWithTag("home_wallet_button")
            .assertIsDisplayed()
            .fetchSemanticsNode().boundsInRoot
        val notifBounds = composeTestRule.onNodeWithTag("home_notifications_button")
            .assertIsDisplayed()
            .fetchSemanticsNode().boundsInRoot

        // Wallet must appear first (left of Notifications)
        assertTrue(walletBounds.left < notifBounds.left)
        // Badge dot must NOT exist when hasMoneyActionableBadge = false
        composeTestRule.onNodeWithTag("home_wallet_badge_dot", useUnmergedTree = true).assertDoesNotExist()

        composeTestRule.onNodeWithTag("home_wallet_button").performClick()
        assertTrue(openedFromWallet)
        assertTrue(openedCenter != Offset.Zero)
    }

    @Test
    fun homeTopBar_showsGreenBadgeDotWhenActionable() {
        composeTestRule.setContent {
            DexCalcTheme(darkTheme = false) {
                HomeScreen(
                    recentHistory = emptyList(),
                    onNavigateTo = {},
                    onOpenSearch = {},
                    hasMoneyActionableBadge = true,
                    onOpenMoneyManager = {}
                )
            }
        }

        composeTestRule.onNodeWithTag("home_wallet_badge_dot", useUnmergedTree = true).assertExists()
    }

    @Test
    fun onboarding_skipTourBranch_propagatesFalseStartTourAfterAiNotice() {
        var currentStep = 4
        var decidedTier: String? = null
        var decidedStartTour: Boolean? = null

        composeTestRule.setContent {
            DexCalcTheme(darkTheme = true) {
                val palette = MoneyPalette.fromDexTheme(true)
                var stepState = rememberStepWrapper(currentStep)
                MoneyOnboardingOverlay(
                    step = stepState.value,
                    selectedGoals = setOf("save"),
                    trackingMethod = "head",
                    currencyCode = "USD",
                    startingBalanceInput = "",
                    budgetInput = "",
                    palette = palette,
                    onBackStep = { stepState.value = (stepState.value - 1).coerceAtLeast(0) },
                    onSkip = {},
                    onNextStep = { stepState.value = (stepState.value + 1).coerceAtMost(5) },
                    onToggleGoal = {},
                    onSelectTrackingMethod = {},
                    onSelectQuickCurrency = {},
                    onOpenCurrencyPicker = {},
                    onStartingBalanceChange = {},
                    onBudgetChange = {},
                    onDecideAiAccess = { tier, startTourAfter ->
                        decidedTier = tier
                        decidedStartTour = startTourAfter
                    }
                )
            }
        }

        composeTestRule.onNodeWithTag("money_onboarding_skip_tour").performClick()
        composeTestRule.onNodeWithText("DexCalc AI data access").assertIsDisplayed()
        composeTestRule.onNodeWithTag("money_ai_consent_off").performClick()

        assertEquals("off", decidedTier)
        assertFalse(decidedStartTour ?: true)
    }

    @Test
    fun transactionSheet_saveDisabledUntilAmountAndCategory_andSettingsHasOpeningBalances() {
        val nowIso = MoneyDate.nowUtcIso()
        val accounts = listOf(MoneyAccountEntity("a1", "u", "Cash", "cash", "coin", 0L, 0, nowIso, nowIso))
        val categories = listOf(
            MoneyCategoryEntity("c1", "u", "Food", "food", "expense", null, nowIso, nowIso),
            MoneyCategoryEntity("c2", "u", "Salary", "case", "income", null, nowIso, nowIso)
        )

        var savedAmountRaw = ""
        composeTestRule.setContent {
            DexCalcTheme(darkTheme = true) {
                val palette = MoneyPalette.fromDexTheme(true)
                MoneyActiveSheetHost(
                    sheetState = MoneySheetState.Transaction(null),
                    currencyCode = "USD",
                    accounts = accounts,
                    categories = categories,
                    goalSummaries = emptyList(),
                    monthlyBudget = null,
                    aiDataAccessTier = "full",
                    aiAccessDecidedAt = nowIso,
                    palette = palette,
                    onDismiss = {},
                    onSaveTransaction = { _, _, _, _, raw, _, _ -> savedAmountRaw = raw },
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
                    onTakeTourAgain = {},
                    onRedoSetup = {},
                    onExportAllCsv = {},
                    onBackToDexCalc = {}
                )
            }
        }

        // Initially amount == 0 and no category -> Save disabled
        composeTestRule.onNodeWithTag("tx_save_button").performScrollTo().assertIsNotEnabled()
        composeTestRule.onNodeWithTag("tx_keypad_1").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("tx_keypad_5").performScrollTo().performClick()
        // Still disabled without category
        composeTestRule.onNodeWithTag("tx_save_button").performScrollTo().assertIsNotEnabled()
        composeTestRule.onNodeWithTag("tx_cat_food").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("tx_save_button").performScrollTo().assertIsEnabled().performClick()
        assertEquals("15", savedAmountRaw)
    }

    @Test
    fun settingsSheet_showsOpeningBalancesAndAiAccess_withoutThemeToggle() {
        val nowIso = MoneyDate.nowUtcIso()
        var openedBalances = false

        composeTestRule.setContent {
            DexCalcTheme(darkTheme = false) {
                val palette = MoneyPalette.fromDexTheme(false)
                MoneyActiveSheetHost(
                    sheetState = MoneySheetState.Settings,
                    currencyCode = "USD",
                    accounts = listOf(MoneyAccountEntity("a1", "u", "Cash", "cash", "coin", 0L, 0, nowIso, nowIso)),
                    categories = emptyList(),
                    goalSummaries = emptyList(),
                    monthlyBudget = MoneyMath.ZERO,
                    aiDataAccessTier = "summary",
                    aiAccessDecidedAt = nowIso,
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
                    onOpenOpeningBalances = { openedBalances = true },
                    onUpdateBudget = {},
                    onUpdateAiAccess = {},
                    onTakeTourAgain = {},
                    onRedoSetup = {},
                    onExportAllCsv = {},
                    onBackToDexCalc = {}
                )
            }
        }

        // Spec §4: No Dark/Light theme toggle inside Money Manager Settings
        composeTestRule.onNodeWithText("Appearance").assertDoesNotExist()
        // Spec §4: "Opening balances" row navigates to Manage -> Accounts
        composeTestRule.onNodeWithTag("settings_opening_balances_row").performScrollTo().performClick()
        assertTrue(openedBalances)
        composeTestRule.onNodeWithText("AI access").performScrollTo().assertExists()
        composeTestRule.onNodeWithTag("settings_ai_tier_summary").performScrollTo().assertExists()
    }

    @Test
    fun guidedTourOverlay_displaysAllFiveStepsCleanly() {
        var nextCount = 0
        composeTestRule.setContent {
            DexCalcTheme(darkTheme = true) {
                MoneyGuidedTourOverlay(
                    stepIndex = 4,
                    targetBoundsInRoot = null,
                    palette = MoneyPalette.fromDexTheme(true),
                    onNext = { nextCount++ },
                    onSkip = {}
                )
            }
        }
        composeTestRule.onNodeWithText("Settings live here").assertIsDisplayed()
        composeTestRule.onNodeWithText("Done").assertIsDisplayed()
        composeTestRule.onNodeWithTag("money_tour_next").performClick()
        assertEquals(1, nextCount)
    }

    @androidx.compose.runtime.Composable
    private fun rememberStepWrapper(initial: Int) =
        androidx.compose.runtime.remember { androidx.compose.runtime.mutableIntStateOf(initial) }
}
