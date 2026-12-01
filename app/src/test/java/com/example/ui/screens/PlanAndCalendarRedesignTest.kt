package com.example.ui.screens

import android.app.Application
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.core.app.ApplicationProvider
import com.example.data.calendar.CustomRecurrenceRule
import com.example.data.calendar.RecurrenceFrequency
import com.example.data.db.DexCalcDatabase
import com.example.data.db.PlanType
import com.example.data.db.ScheduleType
import com.example.ui.components.CustomRecurrenceSheet
import com.example.ui.navigation.NavRoutes
import com.example.ui.theme.DexCalcTheme
import com.example.viewmodel.MainViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper
import java.util.Calendar

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h915dp-420dpi")
class PlanAndCalendarRedesignTest {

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
    fun plansScreen_emptyAndPopulatedFlows_renderSearchFilterMetricsAndSheets() {
        var navigatedRoute: String? = null

        composeTestRule.setContent {
            DexCalcTheme(darkTheme = true) {
                PlansScreen(
                    viewModel = viewModel,
                    onNavigateTo = { navigatedRoute = it }
                )
            }
        }

        // Empty state initially
        composeTestRule.onNodeWithTag("plans_header").assertIsDisplayed()
        composeTestRule.onNodeWithTag("plans_empty_state").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText("No plans yet").assertIsDisplayed()

        // Top + CTA triggers navigation to CreatePlan
        composeTestRule.onNodeWithTag("plans_top_add_button").performClick()
        assertEquals(NavRoutes.CREATE_PLAN, navigatedRoute)

        // Create two plans directly via repository
        val plan1Id = runBlocking {
            viewModel.planRepository.createPlan(
                title = "Emergency Reserve",
                description = "Six-month runway goal",
                type = PlanType.SAVINGS_PLAN.name
            )
        }
        val plan2Id = runBlocking {
            val id = viewModel.planRepository.createPlan(
                title = "2026 Tax Return",
                description = "Quarterly prep",
                type = PlanType.TAX_PLAN.name
            )
            viewModel.planRepository.updatePlanStatus(id, com.example.data.db.PlanStatus.ARCHIVED)
            id
        }

        composeTestRule.waitUntil(5_000L) {
            composeTestRule.onAllNodesWithTag("plan_card_$plan1Id").fetchSemanticsNodes().isNotEmpty()
        }

        // Overview metric tiles + Active & Archived sections visible
        composeTestRule.onNodeWithText("Active plans").assertIsDisplayed()
        composeTestRule.onNodeWithTag("plan_card_$plan1Id").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("plan_card_$plan2Id").performScrollTo().assertIsDisplayed()

        // Filter to Active hides Archived
        composeTestRule.onNodeWithTag("plans_filter_active").performScrollTo().performClick()
        composeTestRule.waitUntil(5_000L) {
            composeTestRule.onAllNodesWithTag("plan_card_$plan2Id").fetchSemanticsNodes().isEmpty()
        }
        composeTestRule.onNodeWithTag("plan_card_$plan1Id").assertIsDisplayed()

        // Switch back to All and open card overflow -> Rename sheet
        composeTestRule.onNodeWithTag("plans_filter_all").performClick()
        composeTestRule.waitUntil(5_000L) {
            composeTestRule.onAllNodesWithTag("plan_card_more_$plan1Id").fetchSemanticsNodes().isNotEmpty()
        }
        composeTestRule.onNodeWithTag("plan_card_more_$plan1Id").performClick()
        composeTestRule.onNodeWithTag("plan_option_rename").assertIsDisplayed().performClick()

        composeTestRule.onNodeWithTag("rename_plan_input").assertIsDisplayed().performTextReplacement("Home Down Payment")
        composeTestRule.onNodeWithTag("rename_plan_confirm").performClick()

        composeTestRule.waitUntil(5_000L) {
            composeTestRule.onAllNodesWithText("Home Down Payment").fetchSemanticsNodes().isNotEmpty()
        }

        // Open card overflow -> Delete sheet
        composeTestRule.onNodeWithTag("plan_card_more_$plan1Id").performClick()
        composeTestRule.onNodeWithTag("plan_option_delete").performClick()
        composeTestRule.onNodeWithTag("confirm_delete_button").assertIsDisplayed().performClick()

        composeTestRule.waitUntil(5_000L) {
            composeTestRule.onAllNodesWithTag("plan_card_$plan1Id").fetchSemanticsNodes().isEmpty()
        }
    }

    @Test
    fun createPlanScreen_categorySelectionAndSubmit_createsPlan() {
        var createdId: Long? = null
        var backClicked = false

        composeTestRule.setContent {
            DexCalcTheme(darkTheme = true) {
                CreatePlanScreen(
                    viewModel = viewModel,
                    onPlanCreated = { createdId = it },
                    onBackClick = { backClicked = true }
                )
            }
        }

        composeTestRule.onNodeWithTag("create_plan_header").assertIsDisplayed()
        composeTestRule.onNodeWithTag("create_plan_submit_button").performScrollTo().assertIsNotEnabled()

        composeTestRule.onNodeWithTag("create_plan_type_savings_plan").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("create_plan_name_input").performScrollTo().performTextInput("Retirement Nest Egg")
        composeTestRule.onNodeWithTag("create_plan_description_input").performScrollTo().performTextInput("Long-term index contributions")
        composeTestRule.onNodeWithTag("create_plan_submit_button").performScrollTo().assertIsEnabled().performClick()

        composeTestRule.waitUntil(5_000L) {
            ShadowLooper.idleMainLooper()
            createdId != null
        }
        assertNotNull(createdId)

        composeTestRule.onNodeWithTag("create_plan_back_button").performClick()
        assertTrue(backClicked)
    }

    @Test
    fun planDetailScreen_addsChecklistTaskNoteAndMetric_andUpdatesProgressRing() {
        val planId = runBlocking {
            viewModel.planRepository.createPlan(
                title = "Debt Payoff Roadmap",
                description = "Eliminate high-APR balances",
                type = PlanType.DEBT_PAYOFF.name
            )
        }

        composeTestRule.setContent {
            DexCalcTheme(darkTheme = true) {
                PlanDetailScreen(
                    planId = planId,
                    viewModel = viewModel,
                    onNavigateToSavedCalculation = {},
                    onNavigateToSchedule = {},
                    onNavigateToScheduleDetail = {},
                    onBackClick = {}
                )
            }
        }

        composeTestRule.waitUntil(5_000L) {
            composeTestRule.onAllNodesWithText("Debt Payoff Roadmap").fetchSemanticsNodes().isNotEmpty()
        }
        composeTestRule.onNodeWithTag("plan_detail_empty").performScrollTo().assertIsDisplayed()

        // 1. Add Note via + Add to plan
        composeTestRule.onNodeWithTag("plan_detail_add_button").performClick()
        composeTestRule.onNodeWithTag("add_plan_type_note").performScrollTo().assertIsDisplayed().performClick()
        composeTestRule.onNodeWithTag("note_title_input").performScrollTo().performTextInput("Snowball order")
        composeTestRule.onNodeWithTag("note_body_input").performScrollTo().performTextInput("Focus extra payments on the 22% APR card first.")
        composeTestRule.onNodeWithTag("note_save_button").performScrollTo().performClick()

        composeTestRule.waitUntil(5_000L) {
            ShadowLooper.idleMainLooper()
            composeTestRule.onAllNodesWithText("Snowball order").fetchSemanticsNodes().isNotEmpty()
        }

        // 2. Add Task
        composeTestRule.onNodeWithTag("plan_detail_add_button").performClick()
        composeTestRule.onNodeWithTag("add_plan_type_task").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("task_title_input").performScrollTo().performTextInput("Call lender for rate reduction")
        composeTestRule.onNodeWithTag("task_save_button").performScrollTo().performClick()

        composeTestRule.waitUntil(5_000L) {
            ShadowLooper.idleMainLooper()
            composeTestRule.onAllNodesWithText("Call lender for rate reduction").fetchSemanticsNodes().isNotEmpty()
        }
        composeTestRule.onNodeWithTag("plan_progress_card").assertIsDisplayed()
        composeTestRule.onNodeWithText("0 of 1 complete").assertIsDisplayed()

        // 3. Add Metric
        composeTestRule.onNodeWithTag("plan_detail_add_button").performClick()
        composeTestRule.onNodeWithTag("add_plan_type_metric").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("metric_label_input").performScrollTo().performTextInput("Target monthly payment")
        composeTestRule.onNodeWithTag("metric_value_input").performScrollTo().performTextInput("650")
        composeTestRule.onNodeWithTag("metric_unit_input").performScrollTo().performTextInput("$")
        composeTestRule.onNodeWithTag("metric_save_button").performScrollTo().performClick()

        composeTestRule.waitUntil(5_000L) {
            ShadowLooper.idleMainLooper()
            composeTestRule.onAllNodesWithText("Target monthly payment").fetchSemanticsNodes().isNotEmpty()
        }
        composeTestRule.onNodeWithText("$650").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun calendarScreen_switchesModesFiltersAndExpandsSpeedDial() {
        var navigatedRoute: String? = null

        composeTestRule.setContent {
            DexCalcTheme(darkTheme = true) {
                CalendarScreen(
                    viewModel = viewModel,
                    onNavigateTo = { navigatedRoute = it }
                )
            }
        }

        composeTestRule.onNodeWithTag("calendar_header").assertIsDisplayed()
        composeTestRule.onNodeWithTag("calendar_month_grid").assertIsDisplayed()
        composeTestRule.onNodeWithTag("calendar_empty_state").performScrollTo().assertIsDisplayed()

        // Switch through Week, Day, Agenda, and back to Month
        composeTestRule.onNodeWithTag("calendar_mode_week").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("calendar_mode_day").performClick()
        composeTestRule.onNodeWithTag("calendar_mode_agenda").performClick()
        composeTestRule.onNodeWithTag("calendar_mode_month").performClick()

        // Filter chip & Today pill
        composeTestRule.onNodeWithTag("calendar_filter_dates").performClick()
        composeTestRule.onNodeWithTag("calendar_filter_all").performClick()
        composeTestRule.onNodeWithTag("calendar_today_button").performClick()

        // Speed dial FAB opens glass menu and navigates to CreateSchedule for Financial Date
        composeTestRule.onNodeWithTag("calendar_fab").performClick()
        composeTestRule.onNodeWithText("Financial Date").assertIsDisplayed().performClick()
        assertNotNull(navigatedRoute)
        assertTrue(navigatedRoute!!.contains("FINANCIAL_DATE"))
    }

    @Test
    fun createScheduleScreen_createsFinancialDateWithRecurrence() {
        var createdScheduleId: Long? = null

        composeTestRule.setContent {
            DexCalcTheme(darkTheme = true) {
                CreateScheduleScreen(
                    initialType = ScheduleType.TASK,
                    viewModel = viewModel,
                    onScheduleCreated = { createdScheduleId = it },
                    onBackClick = {}
                )
            }
        }

        // Submit disabled until title entered
        composeTestRule.onNodeWithTag("create_schedule_submit_button").performScrollTo().assertIsNotEnabled()

        // Switch type to Financial Date reveals amount & category inputs
        composeTestRule.onNodeWithTag("create_schedule_type_financial_date").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("create_schedule_amount_input").performScrollTo().performTextInput("425.00")
        composeTestRule.onNodeWithTag("create_schedule_category_input").performScrollTo().performTextInput("Auto Loan")
        composeTestRule.onNodeWithTag("create_schedule_title_input").performScrollTo().performTextInput("Car loan installment")
        composeTestRule.onNodeWithTag("create_schedule_description_input").performScrollTo().performTextInput("Monthly autopay from checking")

        // Open Repeat sheet & pick Every month
        composeTestRule.onNodeWithTag("create_schedule_repeat_row").performScrollTo().performClick()
        composeTestRule.onNodeWithText("Every month").performScrollTo().assertIsDisplayed().performClick()

        // Save
        composeTestRule.onNodeWithTag("create_schedule_submit_button").performScrollTo().assertIsEnabled().performClick()
        composeTestRule.waitUntil(5_000L) {
            ShadowLooper.idleMainLooper()
            createdScheduleId != null
        }
        assertNotNull(createdScheduleId)
    }

    @Test
    fun scheduleDetailScreen_displaysHeroAmountToggleAndDeleteSheet() {
        val createdScheduleId = runBlocking {
            viewModel.calendarRepository.createScheduleEntry(
                type = ScheduleType.FINANCIAL_DATE,
                title = "Car loan installment",
                description = "Monthly autopay from checking",
                startAt = System.currentTimeMillis() + 86_400_000L,
                recurrence = "MONTHLY",
                amount = 425.0,
                currencyCode = "$",
                category = "Auto Loan"
            )
        }
        val compoundId = "schedule_$createdScheduleId"
        var backAfterDelete = false

        composeTestRule.setContent {
            DexCalcTheme(darkTheme = true) {
                ScheduleDetailScreen(
                    compoundId = compoundId,
                    viewModel = viewModel,
                    onNavigateToPlan = {},
                    onNavigateToSavedCalculation = {},
                    onBackClick = { backAfterDelete = true }
                )
            }
        }

        composeTestRule.waitUntil(5_000L) {
            ShadowLooper.idleMainLooper()
            composeTestRule.onAllNodesWithText("Car loan installment").fetchSemanticsNodes().isNotEmpty()
        }
        composeTestRule.onNodeWithText("$425.00").assertIsDisplayed()
        composeTestRule.onNodeWithText("Auto Loan").assertIsDisplayed()
        composeTestRule.onNodeWithText("Every month").assertIsDisplayed()
        composeTestRule.onNodeWithText("Monthly autopay from checking").performScrollTo().assertIsDisplayed()

        // Toggle completion
        composeTestRule.onNodeWithTag("schedule_detail_toggle_complete").performScrollTo().performClick()
        composeTestRule.onNodeWithText("Completed").assertIsDisplayed()
        composeTestRule.onNodeWithText("Mark as incomplete").assertIsDisplayed()

        // Open options -> Delete confirmation
        composeTestRule.onNodeWithTag("schedule_detail_more_button").performClick()
        composeTestRule.onNodeWithText("Delete schedule item").performClick()
        composeTestRule.onNodeWithTag("confirm_delete_button").performClick()

        composeTestRule.waitUntil(5_000L) {
            ShadowLooper.idleMainLooper()
            backAfterDelete
        }
        assertTrue(backAfterDelete)
    }

    @Test
    fun customRecurrenceSheet_buildsValidRuleAndFormatsSummary() {
        var confirmedRule: CustomRecurrenceRule? = null
        val anchorMillis = Calendar.getInstance().apply {
            set(2026, Calendar.MAY, 15, 9, 0, 0)
        }.timeInMillis

        composeTestRule.setContent {
            DexCalcTheme(darkTheme = true) {
                CustomRecurrenceSheet(
                    initialRule = CustomRecurrenceRule.defaultForDate(anchorMillis),
                    startAtMillis = anchorMillis,
                    onDismiss = {},
                    onSaveRule = { confirmedRule = it }
                )
            }
        }

        composeTestRule.onNodeWithText("Custom repeat").assertIsDisplayed()
        composeTestRule.onNodeWithText("Wk").performClick()
        composeTestRule.onNodeWithText("Done").performScrollTo().performClick()

        assertNotNull(confirmedRule)
        assertEquals(RecurrenceFrequency.WEEKS, confirmedRule!!.frequency)
    }
}
