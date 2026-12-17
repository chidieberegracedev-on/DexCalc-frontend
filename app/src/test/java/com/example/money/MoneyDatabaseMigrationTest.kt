package com.example.money

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.db.DexCalcDatabase
import com.example.money.data.db.MoneyAgentActionEntity
import com.example.money.data.db.MoneyInsightEntity
import com.example.money.data.db.MoneySubscriptionEntity
import com.example.money.data.repository.MoneyMutationResult
import com.example.money.data.repository.MoneyRepository
import com.example.money.domain.MoneyDate
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class MoneyDatabaseMigrationTest {

    private lateinit var context: Context
    private lateinit var inMemoryDb: DexCalcDatabase
    private lateinit var repo: MoneyRepository
    private val tempDbFiles = mutableListOf<File>()

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        inMemoryDb = Room.inMemoryDatabaseBuilder(context, DexCalcDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repo = MoneyRepository(inMemoryDb.moneyDao())
    }

    @After
    fun tearDown() {
        inMemoryDb.close()
        tempDbFiles.forEach { it.delete() }
    }

    @Test
    fun migration10To11_preservesV10DataAndPassesSchemaValidation() = runBlocking {
        val dbFile = context.getDatabasePath("test_migration_10_11.db")
        dbFile.parentFile?.mkdirs()
        if (dbFile.exists()) dbFile.delete()
        tempDbFiles.add(dbFile)

        // 1. Build a real SQLite v10 database matching DexCalc v10 schema and insert sample rows
        val v10Helper = object : SQLiteOpenHelper(context, dbFile.name, null, 10) {
            override fun onCreate(db: SQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS `calculation_history` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `calculatorType` TEXT NOT NULL, `calculatorTitle` TEXT NOT NULL, `inputsJson` TEXT NOT NULL, `resultSummary` TEXT NOT NULL, `resultJson` TEXT NOT NULL, `timestamp` INTEGER NOT NULL, `isFavorite` INTEGER NOT NULL, `inputState` TEXT NOT NULL)")
                db.execSQL("CREATE TABLE IF NOT EXISTS `saved_calculations` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `title` TEXT NOT NULL, `calculatorId` TEXT NOT NULL, `calculatorTitle` TEXT NOT NULL, `calculatorVersion` INTEGER NOT NULL, `createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, `inputState` TEXT NOT NULL, `inputsSummary` TEXT NOT NULL, `resultState` TEXT NOT NULL, `resultSummary` TEXT NOT NULL, `currencyContext` TEXT NOT NULL, `metadata` TEXT NOT NULL)")
                db.execSQL("CREATE TABLE IF NOT EXISTS `plans` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `title` TEXT NOT NULL, `description` TEXT NOT NULL, `type` TEXT NOT NULL, `status` TEXT NOT NULL, `createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, `sortOrder` INTEGER NOT NULL)")
                db.execSQL("CREATE TABLE IF NOT EXISTS `plan_items` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `planId` INTEGER NOT NULL, `type` TEXT NOT NULL, `title` TEXT NOT NULL, `body` TEXT NOT NULL, `sortOrder` INTEGER NOT NULL, `createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, `dueDate` INTEGER, `completed` INTEGER NOT NULL, `value` TEXT NOT NULL, `unit` TEXT NOT NULL, `savedCalculationId` INTEGER, `metadataJson` TEXT NOT NULL)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_plan_items_planId` ON `plan_items` (`planId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_plan_items_savedCalculationId` ON `plan_items` (`savedCalculationId`)")
                db.execSQL("CREATE TABLE IF NOT EXISTS `plan_checklist_items` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `planId` INTEGER NOT NULL, `parentItemId` INTEGER NOT NULL, `text` TEXT NOT NULL, `completed` INTEGER NOT NULL, `sortOrder` INTEGER NOT NULL, `createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_plan_checklist_items_planId` ON `plan_checklist_items` (`planId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_plan_checklist_items_parentItemId` ON `plan_checklist_items` (`parentItemId`)")
                db.execSQL("CREATE TABLE IF NOT EXISTS `schedule_entries` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `type` TEXT NOT NULL, `title` TEXT NOT NULL, `description` TEXT NOT NULL, `startAt` INTEGER NOT NULL, `endAt` INTEGER, `allDay` INTEGER NOT NULL, `recurrence` TEXT NOT NULL, `recurrenceInterval` INTEGER NOT NULL, `recurrenceEndAt` INTEGER, `recurrenceOccurrences` INTEGER, `status` TEXT NOT NULL, `completedAt` INTEGER, `linkedPlanId` INTEGER, `linkedPlanItemId` INTEGER, `linkedSavedCalculationId` INTEGER, `amount` REAL, `currencyCode` TEXT, `category` TEXT, `reminderOffsetMinutes` INTEGER, `createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_schedule_entries_startAt` ON `schedule_entries` (`startAt`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_schedule_entries_status` ON `schedule_entries` (`status`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_schedule_entries_type` ON `schedule_entries` (`type`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_schedule_entries_linkedPlanId` ON `schedule_entries` (`linkedPlanId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_schedule_entries_linkedSavedCalculationId` ON `schedule_entries` (`linkedSavedCalculationId`)")
                db.execSQL("CREATE TABLE IF NOT EXISTS `agent_threads` (`accountUserId` TEXT NOT NULL, `threadId` TEXT NOT NULL, `title` TEXT NOT NULL, `hasServerTitle` INTEGER NOT NULL, `subtitle` TEXT NOT NULL, `isIncognito` INTEGER NOT NULL, `interactionId` TEXT, `lastRunId` TEXT, `createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, `lastSyncedAt` INTEGER NOT NULL, `hasMoreHistory` INTEGER NOT NULL, `nextCursorBeforeCreatedAt` TEXT, `nextCursorBeforeId` TEXT, `elapsedSeconds` INTEGER, `lastStructuredResponseJson` TEXT, `archivedAt` INTEGER, `pinnedAt` INTEGER, `projectId` TEXT, PRIMARY KEY(`accountUserId`, `threadId`))")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_agent_threads_accountUserId_isIncognito_updatedAt` ON `agent_threads` (`accountUserId`, `isIncognito`, `updatedAt`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_agent_threads_accountUserId_isIncognito_archivedAt_updatedAt` ON `agent_threads` (`accountUserId`, `isIncognito`, `archivedAt`, `updatedAt`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_agent_threads_accountUserId_isIncognito_pinnedAt` ON `agent_threads` (`accountUserId`, `isIncognito`, `pinnedAt`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_agent_threads_accountUserId_isIncognito_projectId_updatedAt` ON `agent_threads` (`accountUserId`, `isIncognito`, `projectId`, `updatedAt`)")
                db.execSQL("CREATE TABLE IF NOT EXISTS `agent_projects` (`accountUserId` TEXT NOT NULL, `projectId` TEXT NOT NULL, `name` TEXT NOT NULL, `createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, `threadCount` INTEGER NOT NULL, PRIMARY KEY(`accountUserId`, `projectId`))")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_agent_projects_accountUserId_updatedAt` ON `agent_projects` (`accountUserId`, `updatedAt`)")
                db.execSQL("CREATE TABLE IF NOT EXISTS `agent_messages` (`accountUserId` TEXT NOT NULL, `id` TEXT NOT NULL, `threadId` TEXT NOT NULL, `serverMessageId` TEXT, `clientMessageId` TEXT, `runId` TEXT, `role` TEXT NOT NULL, `content` TEXT NOT NULL, `createdAt` INTEGER NOT NULL, `createdAtIso` TEXT, `isPendingLocal` INTEGER NOT NULL, `structuredResponseJson` TEXT, `attachmentsJson` TEXT, `elapsedSeconds` INTEGER, `completedStepsJson` TEXT, `feedbackRating` TEXT, `seq` INTEGER NOT NULL, `status` TEXT NOT NULL, PRIMARY KEY(`accountUserId`, `threadId`, `id`))")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_agent_messages_accountUserId_threadId_createdAt_id` ON `agent_messages` (`accountUserId`, `threadId`, `createdAt`, `id`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_agent_messages_accountUserId_threadId_seq` ON `agent_messages` (`accountUserId`, `threadId`, `seq`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_agent_messages_accountUserId_serverMessageId` ON `agent_messages` (`accountUserId`, `serverMessageId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_agent_messages_accountUserId_clientMessageId` ON `agent_messages` (`accountUserId`, `clientMessageId`)")
                db.execSQL("CREATE TABLE IF NOT EXISTS `agent_artifacts` (`accountUserId` TEXT NOT NULL, `artifactId` TEXT NOT NULL, `threadId` TEXT NOT NULL, `messageId` TEXT NOT NULL, `artifactType` TEXT NOT NULL, `title` TEXT NOT NULL, `entryFile` TEXT, `fileCount` INTEGER, `byteSize` INTEGER, `createdAt` INTEGER NOT NULL, PRIMARY KEY(`accountUserId`, `artifactId`))")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_agent_artifacts_accountUserId_threadId` ON `agent_artifacts` (`accountUserId`, `threadId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_agent_artifacts_accountUserId_messageId` ON `agent_artifacts` (`accountUserId`, `messageId`)")
                db.execSQL("CREATE TABLE IF NOT EXISTS `agent_active_runs` (`accountUserId` TEXT NOT NULL, `runId` TEXT NOT NULL, `threadId` TEXT, `clientMessageId` TEXT, `interactionId` TEXT, `prompt` TEXT NOT NULL, `status` TEXT NOT NULL, `updatedAt` INTEGER NOT NULL, PRIMARY KEY(`accountUserId`, `runId`))")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_agent_active_runs_accountUserId_threadId` ON `agent_active_runs` (`accountUserId`, `threadId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_agent_active_runs_accountUserId_updatedAt` ON `agent_active_runs` (`accountUserId`, `updatedAt`)")
            }

            override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
        }

        val rawV10 = v10Helper.writableDatabase
        rawV10.execSQL(
            "INSERT INTO calculation_history (id, calculatorType, calculatorTitle, inputsJson, resultSummary, resultJson, timestamp, isFavorite, inputState) " +
                "VALUES (99, 'TAX', 'Tax Calculator', '$80k', 'Net $64k', '$64,000', 1700000000000, 1, 'TAX|80000')"
        )
        rawV10.execSQL(
            "INSERT INTO plans (id, title, description, type, status, createdAt, updatedAt, sortOrder) " +
                "VALUES (55, 'House Deposit', 'Save 20%', 'SAVINGS_PLAN', 'ACTIVE', 1700000000000, 1700000000000, 0)"
        )
        rawV10.close()
        v10Helper.close()

        // 2. Open with Room at v11 WITHOUT fallbackToDestructiveMigration so Room validates every table & index
        val migratedDb = Room.databaseBuilder(context, DexCalcDatabase::class.java, dbFile.name)
            .addMigrations(DexCalcDatabase.MIGRATION_10_11)
            .allowMainThreadQueries()
            .build()

        try {
            val existingHistory = migratedDb.historyDao().getAllHistory().first()
            assertEquals(1, existingHistory.size)
            assertEquals("Tax Calculator", existingHistory.first().calculatorTitle)

            val existingPlan = migratedDb.planDao().getPlanById(55L)
            assertNotNull(existingPlan)
            assertEquals("House Deposit", existingPlan?.title)

            // Also verify newly created Money Manager tables work cleanly
            val migratedRepo = MoneyRepository(migratedDb.moneyDao())
            migratedRepo.ensureStarterData("migrated_user", "USD")
            val ws = migratedRepo.observeWorkspaceData("migrated_user").first()
            assertEquals(9, ws.categories.size)
            assertEquals(1, ws.accounts.size)
            assertEquals(0, ws.transactions.size)
        } finally {
            migratedDb.close()
        }
    }

    @Test
    fun starterSeeding_containsZeroFakeSampleData_andOnlyNineCategoriesPlusCashZero() = runBlocking {
        repo.ensureStarterData("new_user", "EUR")
        val ws = repo.observeWorkspaceData("new_user").first()

        assertEquals("EUR", ws.profile?.currencyCode)
        assertEquals(9, ws.categories.size)
        assertEquals(6, ws.categories.count { it.kind == "expense" })
        assertEquals(3, ws.categories.count { it.kind == "income" })

        assertEquals(1, ws.accounts.size)
        assertEquals("Cash", ws.accounts.first().name)
        assertEquals(0L, ws.accounts.first().openingBalanceCents)

        // Strict no-demo-data rule
        assertTrue(ws.transactions.isEmpty())
        assertTrue(ws.goals.isEmpty())
        assertTrue(ws.goalContributions.isEmpty())
        assertTrue(ws.subscriptions.isEmpty())

        // No fake actionable dot for a fresh user
        assertFalse(repo.observeHasActionableItems("new_user").first())
    }

    @Test
    fun aiConsentGate_blocksBeforeConfirmationOrWhenOff_andAllowsFullOrSummary() = runBlocking {
        repo.ensureStarterData("consent_user", "USD")
        var profile = repo.observeWorkspaceData("consent_user").first().profile
        assertFalse(repo.isAiDataAccessPermitted(profile))

        repo.completeOnboardingWithAiConsent("consent_user", "off")
        profile = repo.observeWorkspaceData("consent_user").first().profile
        assertFalse(repo.isAiDataAccessPermitted(profile))

        repo.updateAiDataAccess("consent_user", "summary")
        profile = repo.observeWorkspaceData("consent_user").first().profile
        assertTrue(repo.isAiDataAccessPermitted(profile))

        repo.updateAiDataAccess("consent_user", "full")
        profile = repo.observeWorkspaceData("consent_user").first().profile
        assertTrue(repo.isAiDataAccessPermitted(profile))
    }

    @Test
    fun onboardingGoalSeedsDebtAndBusiness_andDeleteRulesAreEnforced() = runBlocking {
        val uid = "rules_user"
        repo.ensureStarterData(uid, "USD")
        repo.saveOnboardingStep3Setup(
            userId = uid,
            goalKeys = listOf("debt", "biz"),
            trackingMethod = "sheet",
            currencyCode = "USD",
            startingBalanceCents = 250_00L,
            monthlyBudgetCents = 1500_00L
        )
        var ws = repo.observeWorkspaceData(uid).first()
        assertEquals(250_00L, ws.accounts.first().openingBalanceCents)
        assertEquals(1500_00L, ws.profile?.monthlyBudgetCents)
        assertTrue(ws.categories.any { it.systemKey == "debt" })
        assertTrue(ws.categories.any { it.systemKey == "business_costs" })

        val cashAccount = ws.accounts.first()
        val foodCat = ws.categories.first { it.name == "Food" }

        // Add a transaction on Cash + Food
        val txRes = repo.saveTransaction(uid, null, cashAccount.id, foodCat.id, "expense", 12_50L, MoneyDate.todayIso(), "Coffee")
        assertTrue(txRes is MoneyMutationResult.Success)

        // Cannot delete account with transactions
        val delAccWithTx = repo.softDeleteAccount(uid, cashAccount.id)
        assertEquals(MoneyMutationResult.Error("Move its transactions first"), delAccWithTx)

        // Cannot delete category with transactions
        val delCatWithTx = repo.softDeleteCategory(uid, foodCat.id)
        assertEquals(MoneyMutationResult.Error("Move its transactions first"), delCatWithTx)

        // Even with empty new account, cannot delete the sole remaining account
        val bankSave = repo.saveAccount(uid, null, "Main Bank", "bank", 0L)
        assertTrue(bankSave is MoneyMutationResult.Success)
        ws = repo.observeWorkspaceData(uid).first()
        val bankAcc = ws.accounts.first { it.name == "Main Bank" }
        assertTrue(repo.softDeleteAccount(uid, bankAcc.id) is MoneyMutationResult.Success)

        // Delete the transaction so Cash has 0 txs, then Cash still cannot be deleted because it's the last account
        val txId = ws.transactions.first().id
        assertTrue(repo.softDeleteTransaction(txId) is MoneyMutationResult.Success)
        assertEquals(MoneyMutationResult.Error("Keep at least one account"), repo.softDeleteAccount(uid, cashAccount.id))
    }

    @Test
    fun actionableBadge_onlyAppearsForActionableItems() = runBlocking {
        val uid = "badge_user"
        repo.ensureStarterData(uid, "USD")
        assertFalse(repo.observeHasActionableItems(uid).first())

        val nowIso = MoneyDate.nowUtcIso()
        val todayIso = MoneyDate.todayIso()
        // Flagged unused subscription (last used 45 days ago) triggers badge
        inMemoryDb.moneyDao().upsertSubscription(
            MoneySubscriptionEntity(
                id = "sub_1",
                userId = uid,
                name = "Unused Stream",
                amountCents = 12_99L,
                cycle = "monthly",
                nextDueOn = MoneyDate.addDays(todayIso, 5),
                lastUsedOn = MoneyDate.isoDaysAgo(45, todayIso),
                status = "active",
                createdAt = nowIso,
                updatedAt = nowIso
            )
        )
        assertTrue(repo.observeHasActionableItems(uid).first())

        // Keeping it resets lastUsedOn to 3 days ago -> clears badge
        repo.keepSubscription("sub_1")
        assertFalse(repo.observeHasActionableItems(uid).first())

        // Unread non-expired insight triggers badge
        inMemoryDb.moneyDao().upsertInsights(
            listOf(
                MoneyInsightEntity(
                    id = "ins_1",
                    userId = uid,
                    kind = "spending_spike",
                    severity = "warn",
                    title = "Dining spike",
                    body = "Dining up 40%",
                    dedupeKey = "spike_1",
                    generatedFor = todayIso,
                    status = "new",
                    expiresAt = "2099-01-01T00:00:00Z",
                    createdAt = nowIso
                )
            )
        )
        assertTrue(repo.observeHasActionableItems(uid).first())

        // Pending agent action also triggers badge
        inMemoryDb.moneyDao().upsertInsights(
            listOf(
                MoneyInsightEntity(
                    id = "ins_1",
                    userId = uid,
                    kind = "spending_spike",
                    severity = "warn",
                    title = "Dining spike",
                    body = "Dining up 40%",
                    dedupeKey = "spike_1",
                    generatedFor = todayIso,
                    status = "dismissed",
                    createdAt = nowIso
                )
            )
        )
        assertFalse(repo.observeHasActionableItems(uid).first())

        inMemoryDb.moneyDao().upsertAgentActions(
            listOf(
                MoneyAgentActionEntity(
                    id = "act_1",
                    userId = uid,
                    type = "set_budget",
                    title = "Set monthly budget",
                    rationale = "Helps cap spending",
                    payloadJson = "{}",
                    status = "pending",
                    createdAt = nowIso
                )
            )
        )
        assertTrue(repo.observeHasActionableItems(uid).first())
    }
}
