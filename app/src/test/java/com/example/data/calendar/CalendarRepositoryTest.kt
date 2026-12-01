package com.example.data.calendar

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.db.*
import com.example.data.repository.CalendarRepository
import com.example.data.repository.PlanRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Calendar

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class CalendarRepositoryTest {

    private lateinit var db: DexCalcDatabase
    private lateinit var scheduleDao: ScheduleDao
    private lateinit var planDao: PlanDao
    private lateinit var planItemDao: PlanItemDao
    private lateinit var planChecklistDao: PlanChecklistItemDao
    private lateinit var savedCalcDao: SavedCalculationDao
    private lateinit var calendarRepository: CalendarRepository
    private lateinit var planRepository: PlanRepository
    private val reminderScheduler = NoOpReminderScheduler()

    @Before
    fun createDb() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, DexCalcDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        scheduleDao = db.scheduleDao()
        planDao = db.planDao()
        planItemDao = db.planItemDao()
        planChecklistDao = db.planChecklistItemDao()
        savedCalcDao = db.savedCalculationDao()
        calendarRepository = CalendarRepository(
            scheduleDao = scheduleDao,
            planItemDao = planItemDao,
            planDao = planDao,
            savedCalculationDao = savedCalcDao,
            reminderScheduler = reminderScheduler
        )
        planRepository = PlanRepository(planDao, planItemDao, planChecklistDao, savedCalcDao)
    }

    @After
    fun closeDb() {
        db.close()
    }

    @Test
    fun testScheduleEntryCrud() = runBlocking {
        val startMillis = System.currentTimeMillis()
        val id = calendarRepository.createScheduleEntry(
            type = ScheduleType.FINANCIAL_DATE,
            title = "Quarterly Tax Payment",
            description = "IRS estimated tax Q4",
            startAt = startMillis,
            amount = 1250.0,
            currencyCode = "$",
            category = "Tax"
        )
        assertTrue(id > 0)

        // Read through unified calendar stream
        val allItems = calendarRepository.observeAllUnifiedItems().first()
        val item = allItems.find { it.id == "schedule_$id" }
        assertNotNull(item)
        assertEquals("Quarterly Tax Payment", item?.title)
        assertEquals(ScheduleType.FINANCIAL_DATE, item?.type)
        assertEquals(1250.0, item?.amount)
        assertFalse(item!!.isCompleted)

        // Toggle completion
        calendarRepository.toggleScheduleCompletion(id, true)
        val updatedItems = calendarRepository.observeAllUnifiedItems().first()
        val updatedItem = updatedItems.find { it.id == "schedule_$id" }
        assertTrue(updatedItem!!.isCompleted)

        // Delete entry
        calendarRepository.deleteScheduleEntry(id)
        val afterDeleteItems = calendarRepository.observeAllUnifiedItems().first()
        assertNull(afterDeleteItems.find { it.id == "schedule_$id" })
    }

    @Test
    fun testPlanTaskProjectedIntoCalendarWithoutDuplication() = runBlocking {
        // 1. Create a Plan
        val planId = planRepository.createPlan("2027 Tax Plan", "Tax planning", PlanType.TAX_PLAN.name)

        // 2. Add task WITH due date
        val dueTime = System.currentTimeMillis() + 86400_000L
        val taskId = planRepository.addTask(planId, "Prepare tax estimate", "Gather 1099s", dueTime)

        // 3. Verify Calendar repository automatically projects this task
        val allItems = calendarRepository.observeAllUnifiedItems().first()
        val calendarTask = allItems.find { it.id == "plan_task_$taskId" }
        assertNotNull(calendarTask)
        assertEquals("Prepare tax estimate", calendarTask?.title)
        assertEquals(CalendarItemSource.PLAN_TASK, calendarTask?.source)
        assertEquals(ScheduleType.TASK, calendarTask?.type)
        assertEquals(planId, calendarTask?.linkedPlanId)
        assertEquals("2027 Tax Plan", calendarTask?.linkedPlanTitle)
        assertFalse(calendarTask!!.isCompleted)

        // 4. Complete task in Calendar -> MUST update underlying PlanItem
        calendarRepository.togglePlanTaskCompletion(taskId, true)

        val planDetail = planRepository.getPlanDetail(planId).first()
        val updatedTaskInPlan = planDetail?.items?.find { it.item.id == taskId }
        assertNotNull(updatedTaskInPlan)
        assertTrue(updatedTaskInPlan!!.item.completed)

        // 5. Calendar projection reflects completion
        val refreshedCalendarItems = calendarRepository.observeAllUnifiedItems().first()
        val refreshedCalTask = refreshedCalendarItems.find { it.id == "plan_task_$taskId" }
        assertTrue(refreshedCalTask!!.isCompleted)

        // 6. Complete task in Plan -> Calendar reflects it
        planRepository.toggleTask(taskId, planId, false)
        val toggledBackItems = calendarRepository.observeAllUnifiedItems().first()
        val toggledBackCalTask = toggledBackItems.find { it.id == "plan_task_$taskId" }
        assertFalse(toggledBackCalTask!!.isCompleted)
    }

    @Test
    fun testRecurrenceExpansion() = runBlocking {
        val startCal = Calendar.getInstance().apply {
            set(2026, Calendar.OCTOBER, 1, 10, 0, 0)
        }
        val startMillis = startCal.timeInMillis

        // Recurring daily entry
        val entry = CalendarItem(
            id = "schedule_100",
            rawId = 100L,
            type = ScheduleType.REMINDER,
            source = CalendarItemSource.SCHEDULE_ENTRY,
            title = "Daily Portfolio Check",
            startAt = startMillis,
            recurrence = "DAILY",
            recurrenceInterval = 1
        )

        // Query a 5-day range (Oct 1 to Oct 5)
        val endCal = Calendar.getInstance().apply {
            set(2026, Calendar.OCTOBER, 5, 23, 59, 59)
        }
        val expanded = RecurrenceResolver.expandItemForRange(entry, startMillis, endCal.timeInMillis)
        assertEquals(5, expanded.size)
        assertEquals("Daily Portfolio Check", expanded[0].title)
        assertEquals(startMillis, expanded[0].startAt)
        assertFalse(expanded[0].isOccurrence)
        assertTrue(expanded[1].isOccurrence)
    }

    @Test
    fun testWeeklyRecurrence() = runBlocking {
        val startCal = Calendar.getInstance().apply {
            set(2026, Calendar.OCTOBER, 4, 10, 0, 0) // Sunday
        }
        val startMillis = startCal.timeInMillis

        val entry = CalendarItem(
            id = "schedule_200",
            rawId = 200L,
            type = ScheduleType.EVENT,
            source = CalendarItemSource.SCHEDULE_ENTRY,
            title = "Weekly Financial Review",
            startAt = startMillis,
            recurrence = "WEEKLY",
            recurrenceInterval = 1
        )

        // Query 4 weeks
        val endCal = Calendar.getInstance().apply {
            timeInMillis = startMillis
            add(Calendar.WEEK_OF_YEAR, 3)
            set(Calendar.HOUR_OF_DAY, 23)
        }
        val expanded = RecurrenceResolver.expandItemForRange(entry, startMillis, endCal.timeInMillis)
        assertEquals(4, expanded.size)
    }

    @Test
    fun testRecurrenceLimitsWithMaxOccurrences() = runBlocking {
        val startMillis = System.currentTimeMillis()
        val entry = CalendarItem(
            id = "schedule_300",
            rawId = 300L,
            type = ScheduleType.FINANCIAL_DATE,
            source = CalendarItemSource.SCHEDULE_ENTRY,
            title = "Loan Installment",
            startAt = startMillis,
            recurrence = "MONTHLY",
            recurrenceInterval = 1,
            recurrenceOccurrences = 3 // Only 3 payments
        )

        val farFuture = startMillis + (365L * 86400_000L)
        val expanded = RecurrenceResolver.expandItemForRange(entry, startMillis, farFuture)
        assertEquals(3, expanded.size)
    }

    @Test
    fun testLinkSavedCalculationAndPlan() = runBlocking {
        // Create saved calculation
        val saved = SavedCalculation(
            title = "Retirement Plan 2040",
            calculatorId = "COMPOUND",
            calculatorTitle = "Compound Interest Calculator",
            inputState = "COMPOUND|initial=10000|rate=8",
            inputsSummary = "$10,000 initial • 8%",
            resultState = "$242,500",
            resultSummary = "Total: $242,500",
            currencyContext = "$"
        )
        val savedId = savedCalcDao.insert(saved)

        // Create plan
        val planId = planRepository.createPlan("Retirement Roadmap", "Long term", PlanType.SAVINGS_PLAN.name)

        // Create schedule linked to both
        val scheduleId = calendarRepository.createScheduleEntry(
            type = ScheduleType.REMINDER,
            title = "Review retirement contribution",
            startAt = System.currentTimeMillis(),
            linkedPlanId = planId,
            linkedSavedCalculationId = savedId
        )

        val allItems = calendarRepository.observeAllUnifiedItems().first()
        val item = allItems.find { it.id == "schedule_$scheduleId" }
        assertNotNull(item)
        assertEquals(planId, item?.linkedPlanId)
        assertEquals("Retirement Roadmap", item?.linkedPlanTitle)
        assertEquals(savedId, item?.linkedSavedCalculationId)
        assertEquals("Retirement Plan 2040", item?.linkedSavedCalculationTitle)
    }

    @Test
    fun testObserveEntriesForPlanAndCalculation() = runBlocking {
        val planId = planRepository.createPlan("Expansion 2027", "Business plan", PlanType.FINANCIAL_PLAN.name)
        val saved = SavedCalculation(
            title = "Office Lease ROI",
            calculatorId = "ROI",
            calculatorTitle = "ROI Calculator",
            inputState = "ROI|cost=50000|gain=85000",
            inputsSummary = "Cost: $50,000",
            resultState = "70.0%",
            resultSummary = "ROI: 70.0%",
            currencyContext = "$"
        )
        val savedId = savedCalcDao.insert(saved)

        val schedId1 = calendarRepository.createScheduleEntry(
            type = ScheduleType.FINANCIAL_DATE,
            title = "First Lease Payment",
            startAt = System.currentTimeMillis() + 86400_000L,
            linkedPlanId = planId,
            linkedSavedCalculationId = savedId
        )

        val schedId2 = calendarRepository.createScheduleEntry(
            type = ScheduleType.REMINDER,
            title = "Sign Lease Agreement",
            startAt = System.currentTimeMillis() + 43200_000L,
            linkedPlanId = planId
        )

        val planEntries = calendarRepository.observeEntriesForPlan(planId).first()
        assertEquals(2, planEntries.size)

        val calcEntries = calendarRepository.observeEntriesForSavedCalculation(savedId).first()
        assertEquals(1, calcEntries.size)
        assertEquals("First Lease Payment", calcEntries[0].title)
    }

    @Test
    fun testNoOpReminderSchedulerAbstraction() {
        // Verify contract works seamlessly without throwing exceptions or calling OS alarms
        reminderScheduler.scheduleReminder(1L, System.currentTimeMillis(), 15)
        reminderScheduler.cancelReminder(1L)
    }
}
