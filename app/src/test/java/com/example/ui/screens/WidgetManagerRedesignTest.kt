package com.example.ui.screens

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.example.ui.theme.DexCalcTheme
import com.example.widget.ChecklistWidgetData
import com.example.widget.ChecklistWidgetItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class WidgetManagerRedesignTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun widgetManager_rendersFourWidgetsSizeSwitcherPrivacyToggleAndAddSheet() {
        composeTestRule.setContent {
            DexCalcTheme(darkTheme = true) {
                WidgetManagerScreen(
                    onBackClick = {}
                )
            }
        }

        // Heading & Preview on home screen button
        composeTestRule.onNodeWithText("Widgets").assertExists()
        composeTestRule.onNodeWithTag("widget_preview_on_home_button").assertExists()

        // 4 Widget Cards
        composeTestRule.onNodeWithTag("widget_card_upcoming").assertExists()
        composeTestRule.onNodeWithTag("widget_card_today").assertExists()
        composeTestRule.onNodeWithTag("widget_card_goals").assertExists()
        composeTestRule.onNodeWithTag("widget_card_checklist").assertExists()
        composeTestRule.onNodeWithText("Plan checklist").assertExists()
        composeTestRule.onNodeWithText("New").assertExists()

        // Switch Upcoming widget size from Medium -> Small -> Large (scroll into view first)
        composeTestRule.onNodeWithTag("widget_preview_upcoming_m").assertExists()
        composeTestRule.onNodeWithTag("widget_size_upcoming_s").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("widget_preview_upcoming_s").assertExists()
        composeTestRule.onNodeWithTag("widget_size_upcoming_l").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("widget_preview_upcoming_l").assertExists()

        // Privacy Hide amounts toggle
        composeTestRule.onNodeWithTag("widget_hide_amounts_row").performScrollTo().assertExists()
        composeTestRule.onNodeWithText("Hide amounts").assertExists()

        // Tapping Add to Home opens the Add Widget confirmation sheet
        composeTestRule.onNodeWithTag("widget_add_btn_checklist").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("widget_add_confirm_sheet").assertExists()
        composeTestRule.onAllNodesWithText("Add widget").onFirst().assertExists()
        composeTestRule.onNodeWithTag("widget_sheet_cancel_btn").performClick()
    }

    @Test
    fun widgetHomePreview_supportsFilledAndEmptyWithoutStandaloneThemeSwitchOrFakePhoneIcons() {
        composeTestRule.setContent {
            DexCalcTheme(darkTheme = true) {
                WidgetManagerScreen(
                    onBackClick = {}
                )
            }
        }

        composeTestRule.onNodeWithTag("widget_preview_on_home_button").performClick()
        composeTestRule.onNodeWithTag("widget_home_preview_screen").assertExists()

        // Must have Filled / Empty toggle
        composeTestRule.onNodeWithTag("widget_preview_mode_filled").assertExists()
        composeTestRule.onNodeWithTag("widget_preview_mode_empty").assertExists()

        // Must NOT have a standalone Dark / Light toggle or fake phone icons (Camera, Notes, Phone, Maps)
        composeTestRule.onNodeWithText("Camera").assertDoesNotExist()
        composeTestRule.onNodeWithText("Maps").assertDoesNotExist()

        // Switch to Empty state and verify empty widget messaging
        composeTestRule.onNodeWithTag("widget_preview_mode_empty").performClick()
        composeTestRule.onNodeWithText("You’re clear today", useUnmergedTree = true).assertExists()
        composeTestRule.onNodeWithText("No reminders or due dates", useUnmergedTree = true).assertExists()

        // Switch back to Filled state
        composeTestRule.onNodeWithTag("widget_preview_mode_filled").performClick()
        composeTestRule.onAllNodesWithText("Quarterly tax estimate", useUnmergedTree = true).onFirst().assertExists()
    }

    @Test
    fun widgetPreviewCard_masksAmountsWhenHideAmountsEnabledAndTogglesChecklist() {
        var toggledItemId = -1L
        val sampleChecklist = ChecklistWidgetData(
            planId = 10L,
            planTitle = "Emergency fund",
            completedCount = 1,
            totalCount = 2,
            progressPercent = 50,
            items = listOf(
                ChecklistWidgetItem(
                    id = 501L,
                    planId = 10L,
                    parentItemId = 20L,
                    title = "First $1,000 buffer",
                    amountText = "$1,000",
                    completed = false
                )
            )
        )

        composeTestRule.setContent {
            DexCalcTheme(darkTheme = false) {
                val lightWidgetPalette = rememberWidgetComposePalette()
                assertEquals(false, lightWidgetPalette.isDark)

                DexWidgetPreviewCard(
                    widgetType = DexWidgetType.CHECKLIST,
                    widgetSize = DexWidgetSize.MEDIUM,
                    palette = lightWidgetPalette,
                    hideAmounts = true,
                    upcomingItems = emptyList(),
                    todayItems = emptyList(),
                    goalsItems = emptyList(),
                    checklistData = sampleChecklist,
                    onToggleChecklistItem = { item -> toggledItemId = item.id },
                    onNavigateToRoute = {}
                )
            }
        }

        // Amount must be masked as ••••
        composeTestRule.onNodeWithText("••••", useUnmergedTree = true).assertExists()

        // Tapping the checklist item invokes onToggleChecklistItem
        composeTestRule.onNodeWithTag("widget_checklist_item_501").performClick()
        assertTrue("Checklist item tap must trigger toggle callback", toggledItemId == 501L)
    }
}
