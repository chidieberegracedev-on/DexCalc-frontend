package com.example.ui.screens

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.example.agent.auth.AgentAuthSessionState
import com.example.ui.navigation.NavRoutes
import com.example.ui.theme.DexCalcTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class MoreAndSettingsMigrationTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun moreScreen_rendersHtmlStructure_andDispatchesNavigation() {
        val navigatedRoutes = mutableListOf<String>()

        composeTestRule.setContent {
            DexCalcTheme(darkTheme = true) {
                MoreScreen(
                    onNavigateTo = { route -> navigatedRoutes.add(route) },
                    agentSessionState = AgentAuthSessionState.AuthenticatedUser(
                        userId = "user-123",
                        email = "chidieberekalu34@gmail.com",
                        accessToken = "jwt-token",
                        refreshToken = "refresh-token",
                        expiresAtEpochMillis = System.currentTimeMillis() + 3_600_000L
                    )
                )
            }
        }

        composeTestRule.onNodeWithText("More").assertIsDisplayed()
        composeTestRule.onNodeWithText("History, resources and support.").assertIsDisplayed()

        // 3 Quick-access tiles
        composeTestRule.onNodeWithTag("more_tile_my_calculations").assertIsDisplayed().performClick()
        composeTestRule.onNodeWithTag("more_tile_history").assertIsDisplayed().performClick()
        composeTestRule.onNodeWithTag("more_tile_learn").assertIsDisplayed().performClick()

        assertEquals(
            listOf(NavRoutes.MY_CALCULATIONS, NavRoutes.HISTORY, NavRoutes.LEARN),
            navigatedRoutes
        )

        // Account card shows Profile title, real signed-in email/name subtitle, and opens Account screen
        composeTestRule.onNodeWithText("Profile").assertIsDisplayed()
        composeTestRule.onNodeWithText("chidieberekalu34@gmail.com").assertIsDisplayed()
        composeTestRule.onNodeWithTag("more_item_account").performClick()
        assertEquals(NavRoutes.ACCOUNT, navigatedRoutes.last())

        // App section -> Settings
        composeTestRule.onNodeWithTag("more_item_settings").performScrollTo().performClick()
        assertEquals(NavRoutes.SETTINGS, navigatedRoutes.last())

        // Support section
        composeTestRule.onNodeWithTag("more_item_help_center").performScrollTo().performClick()
        assertEquals(NavRoutes.HELP_CENTER, navigatedRoutes.last())

        composeTestRule.onNodeWithTag("more_item_feedback").performScrollTo().performClick()
        assertEquals(NavRoutes.FEEDBACK, navigatedRoutes.last())

        composeTestRule.onNodeWithTag("more_item_calculator_request").performScrollTo().performClick()
        assertEquals(NavRoutes.CALCULATOR_REQUEST, navigatedRoutes.last())
    }

    @Test
    fun settingsScreen_rendersSections_andConnectsPickersSwitchesAndSheets() {
        var currentTheme = "SYSTEM"
        var currentCurrency = "USD"
        var currentTax = "United States"
        var currentNumberFormat = "1,234.56"
        var dexPadEnabled = true
        var livePreviewEnabled = false
        var historyCleared = false
        var backClicked = false

        composeTestRule.setContent {
            DexCalcTheme(darkTheme = true) {
                SettingsScreen(
                    themeMode = currentTheme,
                    defaultCurrency = currentCurrency,
                    selectedTaxCountry = currentTax,
                    numberFormat = currentNumberFormat,
                    useDexNumericPad = dexPadEnabled,
                    liveResultPreview = livePreviewEnabled,
                    onSetThemeMode = { currentTheme = it },
                    onSetDefaultCurrency = { currentCurrency = it },
                    onSetTaxCountry = { currentTax = it },
                    onSetNumberFormat = { currentNumberFormat = it },
                    onSetUseDexNumericPad = { dexPadEnabled = it },
                    onSetLiveResultPreview = { livePreviewEnabled = it },
                    onClearHistory = { historyCleared = true },
                    onBackClick = { backClicked = true }
                )
            }
        }

        // Header & Back button
        composeTestRule.onNodeWithText("Settings").assertIsDisplayed()
        composeTestRule.onNodeWithText("Calculation, appearance and privacy.").assertIsDisplayed()
        composeTestRule.onNodeWithTag("settings_back_button").performClick()
        assertTrue(backClicked)

        // Appearance segmented control
        composeTestRule.onNodeWithTag("theme_segment_dark").performClick()
        assertEquals("DARK", currentTheme)

        // Calculation pickers: Number format sheet
        composeTestRule.onNodeWithTag("settings_number_format_card").performScrollTo().performClick()
        composeTestRule.onNodeWithText("How money and metrics are written").assertIsDisplayed()
        composeTestRule.onNodeWithTag("number_format_option_1 234,56").performClick()
        assertEquals("1 234,56", currentNumberFormat)

        // Behavior toggles
        composeTestRule.onNodeWithTag("switch_dex_numeric_pad").performScrollTo().performClick()
        assertEquals(false, dexPadEnabled)

        composeTestRule.onNodeWithTag("switch_live_preview").performScrollTo().performClick()
        assertEquals(true, livePreviewEnabled)

        // Upgrade card
        composeTestRule.onNodeWithTag("settings_pro_upgrade_card").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText("DexCalc Pro").assertIsDisplayed()
        composeTestRule.onNodeWithText("Upgrade to Pro · Early Access").assertIsDisplayed()

        // Clear all history confirmation sheet
        composeTestRule.onNodeWithTag("settings_clear_history_card").performScrollTo().performClick()
        composeTestRule.onNodeWithText("Clear all history?").assertIsDisplayed()
        composeTestRule.onNodeWithTag("confirm_clear_history_btn").performClick()
        assertTrue(historyCleared)
    }
}
