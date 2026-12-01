package com.example.reminder

import android.app.Activity
import android.app.AlarmManager
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.calendar.RecurrenceResolver
import com.example.data.db.*
import com.example.ui.screens.findActivity
import com.example.widget.DexCalcWidgetUpdater
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ReminderAndWidgetTest {

    private lateinit var context: Context
    private lateinit var db: DexCalcDatabase
    private lateinit var scheduleDao: ScheduleDao

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, DexCalcDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        scheduleDao = db.scheduleDao()
    }

    @After
    fun teardown() {
        db.close()
    }

    @Test
    fun testDeterministicRequestCode() {
        val scheduleId = 42L
        val code1 = AndroidReminderScheduler.getRequestCode(scheduleId)
        val code2 = AndroidReminderScheduler.getRequestCode(scheduleId)

        assertEquals("Request code must be deterministic for the same schedule ID", code1, code2)
        assertTrue("Request code must be a non-negative integer", code1 >= 0)

        val distinctId = 999L
        val codeDistinct = AndroidReminderScheduler.getRequestCode(distinctId)
        assertNotEquals("Distinct IDs should yield different request codes", code1, codeDistinct)
    }

    @Test
    fun testAndroidReminderSchedulerSchedulingCancellationAndNearTermClamping() {
        val scheduler = AndroidReminderScheduler(context)
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val shadowAlarmManager = Shadows.shadowOf(alarmManager)

        val futureTime = System.currentTimeMillis() + 3600_000L // 1 hour in future
        scheduler.scheduleReminder(101L, futureTime, 15)
        assertTrue("Future alarm must be scheduled", shadowAlarmManager.scheduledAlarms.isNotEmpty())

        scheduler.cancelReminder(101L)

        // Near-term clamping: event is 5 minutes from now, but offset is 15 minutes before
        // (rawTriggerMillis is 10 minutes in the past, while event is still in the future)
        val fiveMinutesFromNow = System.currentTimeMillis() + 300_000L
        scheduler.scheduleReminder(202L, fiveMinutesFromNow, 15)
        assertTrue(
            "Near-term reminder within offset window must be clamped and scheduled, not dropped",
            shadowAlarmManager.scheduledAlarms.isNotEmpty()
        )
        scheduler.cancelReminder(202L)

        // Snooze reminder
        val snoozedTrigger = scheduler.snoozeReminder(303L, snoozeMinutes = 10)
        assertTrue("Snoozed trigger must be ~10 minutes in the future", snoozedTrigger > System.currentTimeMillis() + 500_000L)
        scheduler.cancelReminder(303L)
    }

    @Test
    fun testLocalizedContextWrapperPreservesFindActivity() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val configContext = activity.createConfigurationContext(activity.resources.configuration)

        // Standalone createConfigurationContext loses Activity hierarchy:
        assertNull("Raw createConfigurationContext detaches Activity", configContext.findActivity())

        // Wrapped ContextWrapper around Activity preserves findActivity():
        val wrappedLocalizedContext = object : ContextWrapper(activity) {
            override fun getResources() = configContext.resources
            override fun getAssets() = configContext.assets
        }
        assertSame("Wrapped localized context must resolve to Activity", activity, wrappedLocalizedContext.findActivity())
    }

    @Test
    fun testRecurrenceNextOccurrenceCalculation() {
        val baseTime = System.currentTimeMillis()

        val nextDaily = RecurrenceResolver.getNextOccurrence(baseTime, "DAILY", 1, baseTime)
        assertNotNull(nextDaily)
        assertTrue("Next daily must be strictly in the future", nextDaily!! > baseTime)

        val nextWeekly = RecurrenceResolver.getNextOccurrence(baseTime, "WEEKLY", 1, baseTime)
        assertNotNull(nextWeekly)
        assertTrue("Next weekly must be in the future", nextWeekly!! > baseTime)

        val nextMonthly = RecurrenceResolver.getNextOccurrence(baseTime, "MONTHLY", 1, baseTime)
        assertNotNull(nextMonthly)
        assertTrue("Next monthly must be in the future", nextMonthly!! > baseTime)

        val nextNone = RecurrenceResolver.getNextOccurrence(baseTime, "NONE", 1, baseTime)
        assertNull("NONE recurrence must not yield next occurrence", nextNone)
    }

    @Test
    fun testBootReceiverReschedulingLogic(): Unit = runBlocking {
        val futureTime = System.currentTimeMillis() + 7200_000L
        val entry = ScheduleEntry(
            id = 1L,
            type = ScheduleType.TASK.name,
            title = "Tax Audit Preparation",
            startAt = futureTime,
            status = ScheduleStatus.ACTIVE.name,
            reminderOffsetMinutes = 30
        )
        scheduleDao.insert(entry)

        val activeWithReminder = scheduleDao.getActiveSchedulesWithReminder()
        assertEquals(1, activeWithReminder.size)
        assertEquals("Tax Audit Preparation", activeWithReminder[0].title)

        val receiver = BootCompletedReceiver()
        val intent = Intent(Intent.ACTION_BOOT_COMPLETED)
        receiver.onReceive(context, intent)
    }

    @Test
    fun testCompletedTaskExcludedFromReminderDeliveries(): Unit = runBlocking {
        val entry = ScheduleEntry(
            id = 2L,
            type = ScheduleType.TASK.name,
            title = "Completed Invoice Review",
            startAt = System.currentTimeMillis() + 1800_000L,
            status = ScheduleStatus.COMPLETED.name,
            completedAt = System.currentTimeMillis(),
            reminderOffsetMinutes = 15
        )
        scheduleDao.insert(entry)

        val activeWithReminder = scheduleDao.getActiveSchedulesWithReminder()
        assertTrue("Completed tasks must not be in active reminder list", activeWithReminder.isEmpty())
    }

    @Test
    fun testWidgetDataLoadersIncludeRecurrencePlanTasksAndHumanReadableGoals(): Unit = runBlocking {
        val now = System.currentTimeMillis()
        val entry1 = ScheduleEntry(
            id = 10L,
            type = ScheduleType.FINANCIAL_DATE.name,
            title = "Property Tax Installment",
            startAt = now + 3600_000L,
            amount = 1250.0,
            currencyCode = "$",
            status = ScheduleStatus.ACTIVE.name
        )
        scheduleDao.insert(entry1)

        // Insert a Plan with a Task and Checklist to verify Goals widget loader & Upcoming plan task integration
        val planId = db.planDao().insert(
            Plan(
                title = "Home Down Payment",
                description = "Save 20% down payment",
                type = PlanType.SAVINGS_PLAN.name,
                status = PlanStatus.ACTIVE.name
            )
        )
        db.planItemDao().insert(
            PlanItem(
                planId = planId,
                type = PlanItemType.TASK.name,
                title = "Transfer monthly savings",
                completed = true,
                dueDate = now + 7200_000L
            )
        )
        db.planItemDao().insert(
            PlanItem(
                planId = planId,
                type = PlanItemType.TASK.name,
                title = "Review high-yield rate",
                completed = false,
                dueDate = now + 7200_000L
            )
        )

        val upcoming = DexCalcWidgetUpdater.loadUpcomingWidgetItems(context, now, dbOverride = db)
        assertEquals("Upcoming widget must include active schedule + incomplete plan task", 2, upcoming.size)
        assertEquals("Property Tax Installment", upcoming[0].title)
        assertEquals("Review high-yield rate", upcoming[1].title)

        val goals = DexCalcWidgetUpdater.loadGoalsWidgetItems(context, dbOverride = db)
        assertEquals(1, goals.size)
        val goal = goals.first()
        assertEquals("Home Down Payment", goal.title)
        assertEquals("Savings Plan", goal.typeDisplayName) // Not raw SAVINGS_PLAN enum!
        assertEquals(1, goal.completedActionable)
        assertEquals(2, goal.totalActionable)
        assertEquals(50, goal.progressPercent)

        // Add a Checklist to the plan and verify loadChecklistWidgetData & toggleChecklistItemFromWidget
        val checklistParentId = db.planItemDao().insert(
            PlanItem(
                planId = planId,
                type = PlanItemType.CHECKLIST.name,
                title = "Down Payment Milestones"
            )
        )
        val ch1Id = db.planChecklistItemDao().insert(
            PlanChecklistItem(
                planId = planId,
                parentItemId = checklistParentId,
                text = "Open high-yield account",
                completed = true,
                sortOrder = 0
            )
        )
        val ch2Id = db.planChecklistItemDao().insert(
            PlanChecklistItem(
                planId = planId,
                parentItemId = checklistParentId,
                text = "Transfer $2,500 reserve",
                completed = false,
                sortOrder = 1
            )
        )

        val checklistBefore = DexCalcWidgetUpdater.loadChecklistWidgetData(context, dbOverride = db)
        assertNotNull("Checklist widget data must be loaded for active plan with checklist items", checklistBefore)
        assertEquals("Home Down Payment", checklistBefore!!.planTitle)
        assertEquals(1, checklistBefore.completedCount)
        assertEquals(2, checklistBefore.totalCount)
        assertEquals(50, checklistBefore.progressPercent)
        assertEquals("$2,500", checklistBefore.items[1].amountText)

        // Toggle second checklist item from widget
        DexCalcWidgetUpdater.toggleChecklistItemFromWidget(
            context = context,
            checklistItemId = ch2Id,
            planId = planId,
            completed = true,
            dbOverride = db
        )

        val checklistAfter = DexCalcWidgetUpdater.loadChecklistWidgetData(context, dbOverride = db)
        assertNotNull(checklistAfter)
        assertEquals(2, checklistAfter!!.completedCount)
        assertEquals(2, checklistAfter.totalCount)
        assertEquals(100, checklistAfter.progressPercent)
        assertTrue(checklistAfter.items.first { it.id == ch2Id }.completed)

        DexCalcWidgetUpdater.updateAll(context)
    }
}
