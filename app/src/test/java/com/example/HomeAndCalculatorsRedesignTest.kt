package com.example

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.example.data.calendar.CalendarItem
import com.example.data.calendar.CalendarItemSource
import com.example.data.db.CalculationHistory
import com.example.data.db.Plan
import com.example.data.db.PlanStatus
import com.example.data.db.PlanType
import com.example.data.db.ScheduleType
import com.example.data.repository.PlanWithProgress
import com.example.ui.navigation.BottomNavBar
import com.example.ui.navigation.NavRoutes
import com.example.ui.screens.CalculatorsGridScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.theme.DexCalcTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class HomeAndCalculatorsRedesignTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun homeScreen_emptyState_displaysApprovedHierarchyAndActions() {
        var navigatedRoute: String? = null
        var searchOpened = false
        var notificationsOpened = false

        composeTestRule.setContent {
            DexCalcTheme(darkTheme = true) {
                HomeScreen(
                    recentHistory = emptyList(),
                    favoriteKeys = setOf("SALARY", "COMPOUND", "TAX"),
                    onNavigateTo = { navigatedRoute = it },
                    onOpenSearch = { searchOpened = true },
                    onOpenNotifications = { notificationsOpened = true }
                )
            }
        }

        // Top section interactions
        composeTestRule.onNodeWithTag("home_header_title").assertTextEquals("DexCalc")
        composeTestRule.onNodeWithText("Search calculators, history, guides").assertIsDisplayed()
        composeTestRule.onNodeWithTag("home_search_bar").performClick()
        assertTrue(searchOpened)

        composeTestRule.onNodeWithTag("home_notifications_button").performClick()
        assertTrue(notificationsOpened)

        composeTestRule.onNodeWithTag("home_calculate_button").performClick()
        assertEquals(NavRoutes.CALCULATE, navigatedRoute)

        composeTestRule.onNodeWithTag("home_new_plan_button").performClick()
        assertEquals(NavRoutes.CREATE_PLAN, navigatedRoute)

        composeTestRule.onNodeWithTag("home_upcoming_empty").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText("Nothing coming up").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("home_goals_card").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText("Set your first financial goal").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("home_recent_empty").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun homeScreen_populatedUpcomingGoalsAndRecentWork_bindsRealDataAndCallbacks() {
        val now = System.currentTimeMillis()
        val upcoming = listOf(
            CalendarItem(
                id = "schedule_1",
                rawId = 1L,
                type = ScheduleType.FINANCIAL_DATE,
                source = CalendarItemSource.SCHEDULE_ENTRY,
                title = "Business loan repayment",
                description = "",
                startAt = now + TimeUnit.DAYS.toMillis(3),
                endAt = null,
                allDay = true,
                isCompleted = false,
                recurrence = "NONE",
                amount = 850.0,
                currencyCode = "USD"
            ),
            CalendarItem(
                id = "schedule_2",
                rawId = 2L,
                type = ScheduleType.FINANCIAL_DATE,
                source = CalendarItemSource.SCHEDULE_ENTRY,
                title = "Quarterly tax payment",
                description = "",
                startAt = now + TimeUnit.DAYS.toMillis(9),
                endAt = null,
                allDay = true,
                isCompleted = false,
                recurrence = "NONE",
                amount = 1240.0,
                currencyCode = "USD"
            ),
            CalendarItem(
                id = "schedule_3",
                rawId = 3L,
                type = ScheduleType.REMINDER,
                source = CalendarItemSource.SCHEDULE_ENTRY,
                title = "Savings goal check-in",
                description = "",
                startAt = now + TimeUnit.DAYS.toMillis(15),
                endAt = null,
                allDay = true,
                isCompleted = false,
                recurrence = "NONE"
            )
        )

        val activePlan = PlanWithProgress(
            plan = Plan(
                id = 42L,
                title = "Emergency Reserve",
                description = "",
                type = PlanType.SAVINGS_PLAN.name,
                status = PlanStatus.ACTIVE.name
            ),
            totalActionable = 4,
            completedActionable = 2,
            progressFraction = 0.5f,
            progressSummary = "2/4 completed",
            hasActionable = true
        )

        val history = listOf(
            CalculationHistory(
                id = 1L,
                calculatorType = "SALARY",
                calculatorTitle = "Salary Calculator",
                inputsJson = "Gross $6,000 / mo",
                resultSummary = "Net: $4,828.33",
                resultJson = "$4,828.33",
                timestamp = now - 3_600_000L
            ),
            CalculationHistory(
                id = 2L,
                calculatorType = "COMPOUND",
                calculatorTitle = "Compound Interest",
                inputsJson = "$1,000 · 10 yrs @ 8.5%",
                resultSummary = "Final: $59,365.38",
                resultJson = "$59,365.38",
                timestamp = now - 7_200_000L
            ),
            CalculationHistory(
                id = 3L,
                calculatorType = "TAX",
                calculatorTitle = "Tax Calculator",
                inputsJson = "$85,000 / yr",
                resultSummary = "Tax: $14,200.00",
                resultJson = "$14,200.00",
                timestamp = now - 10_800_000L
            )
        )

        var completedItemId: String? = null
        var agendaOpened = false
        var navigatedRoute: String? = null

        composeTestRule.setContent {
            DexCalcTheme(darkTheme = false) {
                HomeScreen(
                    recentHistory = history,
                    activePlans = listOf(activePlan),
                    upcomingItems = upcoming,
                    favoriteKeys = setOf("SALARY", "COMPOUND"),
                    totalHistoryCount = 4,
                    onNavigateTo = { navigatedRoute = it },
                    onOpenSearch = {},
                    onOpenCalendarAgenda = { agendaOpened = true },
                    onToggleScheduleComplete = { item, _ -> completedItemId = item.id }
                )
            }
        }

        composeTestRule.onNodeWithTag("home_upcoming_see_all").performScrollTo().performClick()
        assertTrue(agendaOpened)

        composeTestRule.onNodeWithText("Business loan repayment").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText("$850.00").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("home_upcoming_complete_button").performScrollTo().performClick()
        assertEquals("schedule_1", completedItemId)

        composeTestRule.onNodeWithText("Quarterly tax payment").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText("Savings goal check-in").performScrollTo().assertIsDisplayed()

        composeTestRule.onNodeWithText("Emergency Reserve").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("home_recent_see_all_tile").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText("See all 4").assertExists()

        composeTestRule.onNodeWithTag("home_recent_see_all_tile").performClick()
        assertEquals(NavRoutes.HISTORY, navigatedRoute)
    }

    @Test
    fun calculatorsScreen_filteringFavoritesAndNavigationWork() {
        var toggledKey: String? = null
        var navigatedRoute: String? = null

        composeTestRule.setContent {
            DexCalcTheme(darkTheme = true) {
                CalculatorsGridScreen(
                    favoriteKeys = setOf("CURRENCY", "SALARY"),
                    onToggleFavorite = { toggledKey = it },
                    onNavigateTo = { navigatedRoute = it }
                )
            }
        }

        composeTestRule.onNodeWithTag("calculators_header_title").assertTextEquals("Calculators")
        composeTestRule.onNodeWithTag("calculators_favorites_row").assertIsDisplayed()
        composeTestRule.onNodeWithTag("calculator_row_currency").assertIsDisplayed()

        // Filter by category pill: Business
        composeTestRule.onNodeWithTag("calculators_pill_business").performClick()
        composeTestRule.onNodeWithTag("calculator_row_loan").assertIsDisplayed()
        composeTestRule.onNodeWithTag("calculator_row_currency").assertDoesNotExist()

        // Search inside All
        composeTestRule.onNodeWithTag("calculators_pill_all").performClick()
        composeTestRule.onNodeWithTag("calculators_search_input").performTextInput("Mortgage")
        composeTestRule.onNodeWithTag("calculator_row_mortgage").assertIsDisplayed()
        composeTestRule.onNodeWithTag("calculator_row_loan").assertDoesNotExist()

        // Toggle favorite
        composeTestRule.onNodeWithTag("calculator_fav_toggle_mortgage").performClick()
        assertEquals("MORTGAGE", toggledKey)

        // Open calculator
        composeTestRule.onNodeWithTag("calculator_row_mortgage").performClick()
        assertEquals(NavRoutes.CALC_MORTGAGE, navigatedRoute)
    }

    @Test
    fun bottomNavBar_preservesAllFiveDestinations() {
        var selectedRoute: String? = null
        composeTestRule.setContent {
            DexCalcTheme(darkTheme = true) {
                BottomNavBar(
                    currentRoute = NavRoutes.HOME,
                    onNavigate = { selectedRoute = it }
                )
            }
        }

        composeTestRule.onNodeWithTag("bottom_nav_home").assertIsDisplayed()
        composeTestRule.onNodeWithTag("bottom_nav_calculate").assertIsDisplayed()
        composeTestRule.onNodeWithTag("bottom_nav_plans").assertIsDisplayed()
        composeTestRule.onNodeWithTag("bottom_nav_calendar").assertIsDisplayed()
        composeTestRule.onNodeWithTag("bottom_nav_more").assertIsDisplayed()

        composeTestRule.onNodeWithTag("bottom_nav_calculate").performClick()
        assertEquals(NavRoutes.CALCULATE, selectedRoute)
    }
}
