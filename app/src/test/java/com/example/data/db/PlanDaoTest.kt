package com.example.data.db

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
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

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PlanDaoTest {

    private lateinit var db: DexCalcDatabase
    private lateinit var planDao: PlanDao
    private lateinit var planItemDao: PlanItemDao
    private lateinit var planChecklistDao: PlanChecklistItemDao
    private lateinit var savedCalcDao: SavedCalculationDao
    private lateinit var repository: PlanRepository

    @Before
    fun createDb() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, DexCalcDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        planDao = db.planDao()
        planItemDao = db.planItemDao()
        planChecklistDao = db.planChecklistItemDao()
        savedCalcDao = db.savedCalculationDao()
        repository = PlanRepository(planDao, planItemDao, planChecklistDao, savedCalcDao)
    }

    @After
    fun closeDb() {
        db.close()
    }

    @Test
    fun testCreateAndRetrievePlan() = runBlocking {
        val plan = Plan(
            title = "2027 Tax Plan",
            description = "Prepare information for tax filing",
            type = PlanType.TAX_PLAN.name,
            status = PlanStatus.ACTIVE.name
        )
        val id = planDao.insert(plan)
        assertTrue(id > 0)

        val retrieved = planDao.getPlanById(id)
        assertNotNull(retrieved)
        assertEquals("2027 Tax Plan", retrieved?.title)
        assertEquals("Prepare information for tax filing", retrieved?.description)
        assertEquals(PlanType.TAX_PLAN.name, retrieved?.type)
        assertEquals(PlanStatus.ACTIVE.name, retrieved?.status)
    }

    @Test
    fun testRenameAndArchivePlan() = runBlocking {
        val planId = repository.createPlan("Initial Plan", "Desc", PlanType.FINANCIAL_PLAN.name)
        assertNotNull(repository.getPlanById(planId))

        // Rename
        repository.renamePlan(planId, "Renamed Financial Plan")
        var retrieved = repository.getPlanById(planId)
        assertEquals("Renamed Financial Plan", retrieved?.title)

        // Archive
        repository.updatePlanStatus(planId, PlanStatus.ARCHIVED)
        retrieved = repository.getPlanById(planId)
        assertEquals(PlanStatus.ARCHIVED.name, retrieved?.status)

        // Unarchive
        repository.updatePlanStatus(planId, PlanStatus.ACTIVE)
        retrieved = repository.getPlanById(planId)
        assertEquals(PlanStatus.ACTIVE.name, retrieved?.status)
    }

    @Test
    fun testPlanItemsAndActionableProgress() = runBlocking {
        val planId = repository.createPlan("Comprehensive Plan", "Desc", PlanType.SAVINGS_PLAN.name)

        // 1. Initial State: No items -> zero actionable
        var detail = repository.getPlanDetail(planId).first()
        assertNotNull(detail)
        assertFalse(detail!!.hasActionable)
        assertEquals(0, detail.totalActionable)
        assertEquals(0, detail.completedActionable)
        assertEquals(0f, detail.progressFraction, 0.001f)

        // 2. Add a Note (Non-actionable)
        repository.addNote(planId, "Important Notes", "Review before end of quarter")

        detail = repository.getPlanDetail(planId).first()
        assertEquals(1, detail!!.items.size)
        assertFalse(detail.hasActionable)

        // 3. Add a Task (Actionable)
        val taskId = repository.addTask(planId, "Gather tax receipts", "From bank app", System.currentTimeMillis() + 86400000)

        detail = repository.getPlanDetail(planId).first()
        assertTrue(detail!!.hasActionable)
        assertEquals(1, detail.totalActionable)
        assertEquals(0, detail.completedActionable)
        assertEquals(0f, detail.progressFraction, 0.001f)

        // 4. Add a Checklist with 2 items (Actionable)
        val checklistParentId = repository.addChecklist(planId, "Documents", listOf("W-2 Form", "1099 Form"))

        detail = repository.getPlanDetail(planId).first()
        assertEquals(3, detail!!.totalActionable) // 1 task + 2 checklist items
        assertEquals(0, detail.completedActionable)

        // 5. Complete task
        repository.toggleTask(taskId, planId, true)

        detail = repository.getPlanDetail(planId).first()
        assertEquals(1, detail!!.completedActionable)
        assertEquals(1f / 3f, detail.progressFraction, 0.01f)

        // 6. Complete one checklist item
        val checklistItems = planChecklistDao.getItemsForParent(checklistParentId).first()
        assertEquals(2, checklistItems.size)
        repository.toggleChecklistItem(checklistItems[0].id, planId, true)

        detail = repository.getPlanDetail(planId).first()
        assertEquals(2, detail!!.completedActionable)
        assertEquals(2f / 3f, detail.progressFraction, 0.01f)
        assertEquals("2 of 3 complete", detail.progressSummary)
    }

    @Test
    fun testAttachSavedCalculationAndIndependentDeletion() = runBlocking {
        // 1. Create a SavedCalculation in the library
        val saved = SavedCalculation(
            title = "Mortgage — New Home",
            calculatorId = "MORTGAGE",
            calculatorTitle = "Mortgage Calculator",
            inputState = "MORTGAGE|price=350000|down=70000",
            inputsSummary = "$350,000 • 20% down",
            resultState = "$1,842.52",
            resultSummary = "Monthly Payment: $1,842.52",
            currencyContext = "$"
        )
        val savedId = savedCalcDao.insert(saved)
        assertTrue(savedId > 0)

        // 2. Create Plan and attach calculation by ID
        val planId = repository.createPlan("House Buying Plan", "Save and budget for home", PlanType.FINANCIAL_PLAN.name)
        val planItemId = repository.addCalculationReference(planId, savedId)
        assertTrue(planItemId > 0)

        // 3. Verify Plan Detail resolves the referenced calculation
        val detail = repository.getPlanDetail(planId).first()
        assertNotNull(detail)
        val calcItem = detail!!.items.find { it.item.type == PlanItemType.CALCULATION.name }
        assertNotNull(calcItem)
        assertEquals(savedId, calcItem?.savedCalculation?.id)
        assertEquals("Mortgage — New Home", calcItem?.savedCalculation?.title)
        assertEquals("$1,842.52", calcItem?.savedCalculation?.resultState)

        // 4. Delete the Plan
        repository.deletePlan(planId)
        assertNull(repository.getPlanById(planId))

        // 5. CRITICAL: Referenced SavedCalculation MUST still exist in database
        val savedAfterPlanDeletion = savedCalcDao.getById(savedId)
        assertNotNull(savedAfterPlanDeletion)
        assertEquals("Mortgage — New Home", savedAfterPlanDeletion?.title)
    }

    @Test
    fun testSearchPlans() = runBlocking {
        repository.createPlan("Emergency Fund Target", "6 months buffer", PlanType.SAVINGS_PLAN.name)
        repository.createPlan("Retail Launch Budget", "Store inventory and fitout", PlanType.BUSINESS_PLAN.name)

        val results = planDao.searchPlans("Emergency").first()
        assertEquals(1, results.size)
        assertEquals("Emergency Fund Target", results[0].title)

        val businessResults = planDao.searchPlans("Retail").first()
        assertEquals(1, businessResults.size)
        assertEquals("Retail Launch Budget", businessResults[0].title)
    }
}
