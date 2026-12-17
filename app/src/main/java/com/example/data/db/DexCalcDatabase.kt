package com.example.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

import com.example.money.data.db.MoneyAccountEntity
import com.example.money.data.db.MoneyAgentActionEntity
import com.example.money.data.db.MoneyCategoryEntity
import com.example.money.data.db.MoneyCheckinEntity
import com.example.money.data.db.MoneyDao
import com.example.money.data.db.MoneyGoalContributionEntity
import com.example.money.data.db.MoneyGoalEntity
import com.example.money.data.db.MoneyInsightEntity
import com.example.money.data.db.MoneyProfileEntity
import com.example.money.data.db.MoneyScoreSnapshotEntity
import com.example.money.data.db.MoneySubscriptionEntity
import com.example.money.data.db.MoneyTransactionEntity

@Database(
    entities = [
        CalculationHistory::class,
        SavedCalculation::class,
        Plan::class,
        PlanItem::class,
        PlanChecklistItem::class,
        ScheduleEntry::class,
        AgentThreadEntity::class,
        AgentProjectEntity::class,
        AgentMessageEntity::class,
        AgentArtifactEntity::class,
        AgentActiveRunEntity::class,
        MoneyProfileEntity::class,
        MoneyAccountEntity::class,
        MoneyCategoryEntity::class,
        MoneyTransactionEntity::class,
        MoneyGoalEntity::class,
        MoneyGoalContributionEntity::class,
        MoneySubscriptionEntity::class,
        MoneyCheckinEntity::class,
        MoneyScoreSnapshotEntity::class,
        MoneyInsightEntity::class,
        MoneyAgentActionEntity::class
    ],
    version = 11,
    exportSchema = false
)
abstract class DexCalcDatabase : RoomDatabase() {

    abstract fun historyDao(): CalculationHistoryDao
    abstract fun savedCalculationDao(): SavedCalculationDao
    abstract fun planDao(): PlanDao
    abstract fun planItemDao(): PlanItemDao
    abstract fun planChecklistItemDao(): PlanChecklistItemDao
    abstract fun scheduleDao(): ScheduleDao
    abstract fun agentChatDao(): AgentChatDao
    abstract fun moneyDao(): MoneyDao

    companion object {
        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE calculation_history ADD COLUMN inputState TEXT NOT NULL DEFAULT ''"
                )
            }
        }

        val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `agent_threads` (
                        `threadId` TEXT NOT NULL,
                        `title` TEXT NOT NULL,
                        `subtitle` TEXT NOT NULL,
                        `interactionId` TEXT,
                        `lastRunId` TEXT,
                        `updatedAt` INTEGER NOT NULL,
                        `lastSyncedAt` INTEGER NOT NULL,
                        `hasMoreHistory` INTEGER NOT NULL,
                        `nextCursorBeforeCreatedAt` TEXT,
                        `nextCursorBeforeId` TEXT,
                        `elapsedSeconds` INTEGER,
                        `lastStructuredResponseJson` TEXT,
                        PRIMARY KEY(`threadId`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `agent_messages` (
                        `id` TEXT NOT NULL,
                        `threadId` TEXT NOT NULL,
                        `serverMessageId` TEXT,
                        `clientMessageId` TEXT,
                        `runId` TEXT,
                        `role` TEXT NOT NULL,
                        `content` TEXT NOT NULL,
                        `createdAt` INTEGER NOT NULL,
                        `createdAtIso` TEXT,
                        `isPendingLocal` INTEGER NOT NULL,
                        `structuredResponseJson` TEXT,
                        `attachmentsJson` TEXT,
                        `elapsedSeconds` INTEGER,
                        `completedStepsJson` TEXT,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_agent_messages_threadId_createdAt_id` ON `agent_messages` (`threadId`, `createdAt`, `id`)"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_agent_messages_serverMessageId` ON `agent_messages` (`serverMessageId`)"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_agent_messages_clientMessageId` ON `agent_messages` (`clientMessageId`)"
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `agent_artifacts` (
                        `artifactId` TEXT NOT NULL,
                        `threadId` TEXT NOT NULL,
                        `messageId` TEXT NOT NULL,
                        `artifactType` TEXT NOT NULL,
                        `title` TEXT NOT NULL,
                        `entryFile` TEXT,
                        `fileCount` INTEGER,
                        `byteSize` INTEGER,
                        `createdAt` INTEGER NOT NULL,
                        PRIMARY KEY(`artifactId`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_agent_artifacts_threadId` ON `agent_artifacts` (`threadId`)"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_agent_artifacts_messageId` ON `agent_artifacts` (`messageId`)"
                )
            }
        }

        val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // 1. Rebuild agent_threads with composite primary key (accountUserId, threadId) + hasServerTitle + isIncognito + createdAt
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `agent_threads_new` (
                        `accountUserId` TEXT NOT NULL,
                        `threadId` TEXT NOT NULL,
                        `title` TEXT NOT NULL,
                        `hasServerTitle` INTEGER NOT NULL,
                        `subtitle` TEXT NOT NULL,
                        `isIncognito` INTEGER NOT NULL,
                        `interactionId` TEXT,
                        `lastRunId` TEXT,
                        `createdAt` INTEGER NOT NULL,
                        `updatedAt` INTEGER NOT NULL,
                        `lastSyncedAt` INTEGER NOT NULL,
                        `hasMoreHistory` INTEGER NOT NULL,
                        `nextCursorBeforeCreatedAt` TEXT,
                        `nextCursorBeforeId` TEXT,
                        `elapsedSeconds` INTEGER,
                        `lastStructuredResponseJson` TEXT,
                        PRIMARY KEY(`accountUserId`, `threadId`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    INSERT OR REPLACE INTO `agent_threads_new` (
                        `accountUserId`, `threadId`, `title`, `hasServerTitle`, `subtitle`, `isIncognito`,
                        `interactionId`, `lastRunId`, `createdAt`, `updatedAt`, `lastSyncedAt`,
                        `hasMoreHistory`, `nextCursorBeforeCreatedAt`, `nextCursorBeforeId`,
                        `elapsedSeconds`, `lastStructuredResponseJson`
                    )
                    SELECT '$DEFAULT_AGENT_ACCOUNT_ID', `threadId`, `title`, 0, `subtitle`, 0,
                        `interactionId`, `lastRunId`, `updatedAt`, `updatedAt`, `lastSyncedAt`,
                        `hasMoreHistory`, `nextCursorBeforeCreatedAt`, `nextCursorBeforeId`,
                        `elapsedSeconds`, `lastStructuredResponseJson`
                    FROM `agent_threads`
                    """.trimIndent()
                )
                db.execSQL("DROP TABLE `agent_threads`")
                db.execSQL("ALTER TABLE `agent_threads_new` RENAME TO `agent_threads`")
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_agent_threads_accountUserId_isIncognito_updatedAt` ON `agent_threads` (`accountUserId`, `isIncognito`, `updatedAt`)"
                )

                // 2. Rebuild agent_messages with composite primary key (accountUserId, threadId, id)
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `agent_messages_new` (
                        `accountUserId` TEXT NOT NULL,
                        `id` TEXT NOT NULL,
                        `threadId` TEXT NOT NULL,
                        `serverMessageId` TEXT,
                        `clientMessageId` TEXT,
                        `runId` TEXT,
                        `role` TEXT NOT NULL,
                        `content` TEXT NOT NULL,
                        `createdAt` INTEGER NOT NULL,
                        `createdAtIso` TEXT,
                        `isPendingLocal` INTEGER NOT NULL,
                        `structuredResponseJson` TEXT,
                        `attachmentsJson` TEXT,
                        `elapsedSeconds` INTEGER,
                        `completedStepsJson` TEXT,
                        PRIMARY KEY(`accountUserId`, `threadId`, `id`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    INSERT OR REPLACE INTO `agent_messages_new` (
                        `accountUserId`, `id`, `threadId`, `serverMessageId`, `clientMessageId`, `runId`,
                        `role`, `content`, `createdAt`, `createdAtIso`, `isPendingLocal`,
                        `structuredResponseJson`, `attachmentsJson`, `elapsedSeconds`, `completedStepsJson`
                    )
                    SELECT '$DEFAULT_AGENT_ACCOUNT_ID', `id`, `threadId`, `serverMessageId`, `clientMessageId`, `runId`,
                        `role`, `content`, `createdAt`, `createdAtIso`, `isPendingLocal`,
                        `structuredResponseJson`, `attachmentsJson`, `elapsedSeconds`, `completedStepsJson`
                    FROM `agent_messages`
                    """.trimIndent()
                )
                db.execSQL("DROP TABLE `agent_messages`")
                db.execSQL("ALTER TABLE `agent_messages_new` RENAME TO `agent_messages`")
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_agent_messages_accountUserId_threadId_createdAt_id` ON `agent_messages` (`accountUserId`, `threadId`, `createdAt`, `id`)"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_agent_messages_accountUserId_serverMessageId` ON `agent_messages` (`accountUserId`, `serverMessageId`)"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_agent_messages_accountUserId_clientMessageId` ON `agent_messages` (`accountUserId`, `clientMessageId`)"
                )

                // 3. Rebuild agent_artifacts with composite primary key (accountUserId, artifactId)
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `agent_artifacts_new` (
                        `accountUserId` TEXT NOT NULL,
                        `artifactId` TEXT NOT NULL,
                        `threadId` TEXT NOT NULL,
                        `messageId` TEXT NOT NULL,
                        `artifactType` TEXT NOT NULL,
                        `title` TEXT NOT NULL,
                        `entryFile` TEXT,
                        `fileCount` INTEGER,
                        `byteSize` INTEGER,
                        `createdAt` INTEGER NOT NULL,
                        PRIMARY KEY(`accountUserId`, `artifactId`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    INSERT OR REPLACE INTO `agent_artifacts_new` (
                        `accountUserId`, `artifactId`, `threadId`, `messageId`, `artifactType`,
                        `title`, `entryFile`, `fileCount`, `byteSize`, `createdAt`
                    )
                    SELECT '$DEFAULT_AGENT_ACCOUNT_ID', `artifactId`, `threadId`, `messageId`, `artifactType`,
                        `title`, `entryFile`, `fileCount`, `byteSize`, `createdAt`
                    FROM `agent_artifacts`
                    """.trimIndent()
                )
                db.execSQL("DROP TABLE `agent_artifacts`")
                db.execSQL("ALTER TABLE `agent_artifacts_new` RENAME TO `agent_artifacts`")
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_agent_artifacts_accountUserId_threadId` ON `agent_artifacts` (`accountUserId`, `threadId`)"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_agent_artifacts_accountUserId_messageId` ON `agent_artifacts` (`accountUserId`, `messageId`)"
                )

                // 4. Create agent_active_runs for durable polling persistence across restarts
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `agent_active_runs` (
                        `accountUserId` TEXT NOT NULL,
                        `runId` TEXT NOT NULL,
                        `threadId` TEXT,
                        `clientMessageId` TEXT,
                        `interactionId` TEXT,
                        `prompt` TEXT NOT NULL,
                        `status` TEXT NOT NULL,
                        `updatedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`accountUserId`, `runId`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_agent_active_runs_accountUserId_threadId` ON `agent_active_runs` (`accountUserId`, `threadId`)"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_agent_active_runs_accountUserId_updatedAt` ON `agent_active_runs` (`accountUserId`, `updatedAt`)"
                )
            }
        }

        val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE `agent_messages` ADD COLUMN `feedbackRating` TEXT"
                )
            }
        }

        val MIGRATION_8_9 = object : Migration(8, 9) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE `agent_messages` ADD COLUMN `seq` INTEGER NOT NULL DEFAULT 0"
                )
                db.execSQL(
                    "ALTER TABLE `agent_messages` ADD COLUMN `status` TEXT NOT NULL DEFAULT 'completed'"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_agent_messages_accountUserId_threadId_seq` ON `agent_messages` (`accountUserId`, `threadId`, `seq`)"
                )
                // Preserve existing order by seeding seq monotonically from row order for pre-v1.2 rows
                db.execSQL(
                    """
                    UPDATE `agent_messages`
                    SET `seq` = `rowid`,
                        `status` = CASE WHEN `isPendingLocal` = 1 THEN 'sending' ELSE 'completed' END
                    WHERE `seq` = 0
                    """.trimIndent()
                )
            }
        }

        val MIGRATION_9_10 = object : Migration(9, 10) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE `agent_threads` ADD COLUMN `archivedAt` INTEGER"
                )
                db.execSQL(
                    "ALTER TABLE `agent_threads` ADD COLUMN `pinnedAt` INTEGER"
                )
                db.execSQL(
                    "ALTER TABLE `agent_threads` ADD COLUMN `projectId` TEXT"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_agent_threads_accountUserId_isIncognito_archivedAt_updatedAt` ON `agent_threads` (`accountUserId`, `isIncognito`, `archivedAt`, `updatedAt`)"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_agent_threads_accountUserId_isIncognito_pinnedAt` ON `agent_threads` (`accountUserId`, `isIncognito`, `pinnedAt`)"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_agent_threads_accountUserId_isIncognito_projectId_updatedAt` ON `agent_threads` (`accountUserId`, `isIncognito`, `projectId`, `updatedAt`)"
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `agent_projects` (
                        `accountUserId` TEXT NOT NULL,
                        `projectId` TEXT NOT NULL,
                        `name` TEXT NOT NULL,
                        `createdAt` INTEGER NOT NULL,
                        `updatedAt` INTEGER NOT NULL,
                        `threadCount` INTEGER NOT NULL,
                        PRIMARY KEY(`accountUserId`, `projectId`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_agent_projects_accountUserId_updatedAt` ON `agent_projects` (`accountUserId`, `updatedAt`)"
                )
            }
        }

        val MIGRATION_10_11 = object : Migration(10, 11) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `money_profiles` (
                        `user_id` TEXT NOT NULL,
                        `currency_code` TEXT NOT NULL,
                        `timezone` TEXT NOT NULL,
                        `monthly_budget_cents` INTEGER,
                        `onboarding_goals` TEXT NOT NULL,
                        `tracking_method` TEXT,
                        `onboarding_completed_at` TEXT,
                        `tour_completed_at` TEXT,
                        `ai_data_access` TEXT NOT NULL,
                        `ai_access_decided_at` TEXT,
                        `ai_proactive_enabled` INTEGER NOT NULL,
                        `brief_local_hour` INTEGER NOT NULL,
                        `created_at` TEXT NOT NULL,
                        `updated_at` TEXT NOT NULL,
                        `dirty` INTEGER NOT NULL,
                        `synced_at` TEXT,
                        PRIMARY KEY(`user_id`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `money_accounts` (
                        `id` TEXT NOT NULL,
                        `user_id` TEXT NOT NULL,
                        `name` TEXT NOT NULL,
                        `type` TEXT NOT NULL,
                        `icon` TEXT NOT NULL,
                        `opening_balance_cents` INTEGER NOT NULL,
                        `sort_order` INTEGER NOT NULL,
                        `created_at` TEXT NOT NULL,
                        `updated_at` TEXT NOT NULL,
                        `deleted_at` TEXT,
                        `dirty` INTEGER NOT NULL,
                        `synced_at` TEXT,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_money_accounts_user_id_updated_at` ON `money_accounts` (`user_id`, `updated_at`)"
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `money_categories` (
                        `id` TEXT NOT NULL,
                        `user_id` TEXT NOT NULL,
                        `name` TEXT NOT NULL,
                        `icon` TEXT NOT NULL,
                        `kind` TEXT NOT NULL,
                        `system_key` TEXT,
                        `created_at` TEXT NOT NULL,
                        `updated_at` TEXT NOT NULL,
                        `deleted_at` TEXT,
                        `dirty` INTEGER NOT NULL,
                        `synced_at` TEXT,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_money_categories_user_id_updated_at` ON `money_categories` (`user_id`, `updated_at`)"
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `money_transactions` (
                        `id` TEXT NOT NULL,
                        `user_id` TEXT NOT NULL,
                        `account_id` TEXT NOT NULL,
                        `category_id` TEXT NOT NULL,
                        `kind` TEXT NOT NULL,
                        `amount_cents` INTEGER NOT NULL,
                        `occurred_on` TEXT NOT NULL,
                        `note` TEXT NOT NULL,
                        `source` TEXT NOT NULL,
                        `subscription_id` TEXT,
                        `created_at` TEXT NOT NULL,
                        `updated_at` TEXT NOT NULL,
                        `deleted_at` TEXT,
                        `dirty` INTEGER NOT NULL,
                        `synced_at` TEXT,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_money_transactions_user_id_occurred_on` ON `money_transactions` (`user_id`, `occurred_on`)"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_money_transactions_user_id_category_id_occurred_on` ON `money_transactions` (`user_id`, `category_id`, `occurred_on`)"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_money_transactions_user_id_account_id` ON `money_transactions` (`user_id`, `account_id`)"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_money_transactions_user_id_updated_at` ON `money_transactions` (`user_id`, `updated_at`)"
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `money_goals` (
                        `id` TEXT NOT NULL,
                        `user_id` TEXT NOT NULL,
                        `name` TEXT NOT NULL,
                        `note` TEXT NOT NULL,
                        `icon` TEXT NOT NULL,
                        `target_amount_cents` INTEGER NOT NULL,
                        `target_date` TEXT,
                        `created_at` TEXT NOT NULL,
                        `updated_at` TEXT NOT NULL,
                        `deleted_at` TEXT,
                        `dirty` INTEGER NOT NULL,
                        `synced_at` TEXT,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_money_goals_user_id_updated_at` ON `money_goals` (`user_id`, `updated_at`)"
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `money_goal_contributions` (
                        `id` TEXT NOT NULL,
                        `user_id` TEXT NOT NULL,
                        `goal_id` TEXT NOT NULL,
                        `account_id` TEXT,
                        `amount_cents` INTEGER NOT NULL,
                        `occurred_on` TEXT NOT NULL,
                        `source` TEXT NOT NULL,
                        `created_at` TEXT NOT NULL,
                        `updated_at` TEXT NOT NULL,
                        `deleted_at` TEXT,
                        `dirty` INTEGER NOT NULL,
                        `synced_at` TEXT,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_money_goal_contributions_goal_id` ON `money_goal_contributions` (`goal_id`)"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_money_goal_contributions_user_id_updated_at` ON `money_goal_contributions` (`user_id`, `updated_at`)"
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `money_subscriptions` (
                        `id` TEXT NOT NULL,
                        `user_id` TEXT NOT NULL,
                        `name` TEXT NOT NULL,
                        `amount_cents` INTEGER NOT NULL,
                        `cycle` TEXT NOT NULL,
                        `next_due_on` TEXT NOT NULL,
                        `last_used_on` TEXT,
                        `status` TEXT NOT NULL,
                        `cancelled_on` TEXT,
                        `category_id` TEXT,
                        `account_id` TEXT,
                        `created_at` TEXT NOT NULL,
                        `updated_at` TEXT NOT NULL,
                        `deleted_at` TEXT,
                        `dirty` INTEGER NOT NULL,
                        `synced_at` TEXT,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_money_subscriptions_user_id_next_due_on` ON `money_subscriptions` (`user_id`, `next_due_on`)"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_money_subscriptions_user_id_updated_at` ON `money_subscriptions` (`user_id`, `updated_at`)"
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `money_checkins` (
                        `id` TEXT NOT NULL,
                        `user_id` TEXT NOT NULL,
                        `question_key` TEXT NOT NULL,
                        `answer_key` TEXT NOT NULL,
                        `subject_id` TEXT,
                        `answered_at` TEXT NOT NULL,
                        `created_at` TEXT NOT NULL,
                        `updated_at` TEXT NOT NULL,
                        `deleted_at` TEXT,
                        `dirty` INTEGER NOT NULL,
                        `synced_at` TEXT,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_money_checkins_user_id_updated_at` ON `money_checkins` (`user_id`, `updated_at`)"
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `money_score_snapshots` (
                        `user_id` TEXT NOT NULL,
                        `as_of` TEXT NOT NULL,
                        `score` INTEGER NOT NULL,
                        `confidence` TEXT NOT NULL,
                        `components` TEXT NOT NULL,
                        `ruleset_version` INTEGER NOT NULL,
                        `created_at` TEXT NOT NULL,
                        PRIMARY KEY(`user_id`, `as_of`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `money_insights` (
                        `id` TEXT NOT NULL,
                        `user_id` TEXT NOT NULL,
                        `kind` TEXT NOT NULL,
                        `severity` TEXT NOT NULL,
                        `title` TEXT NOT NULL,
                        `body` TEXT NOT NULL,
                        `data` TEXT NOT NULL,
                        `impact_amount_cents` INTEGER,
                        `proposed_action_id` TEXT,
                        `dedupe_key` TEXT NOT NULL,
                        `generated_for` TEXT NOT NULL,
                        `status` TEXT NOT NULL,
                        `seen_at` TEXT,
                        `expires_at` TEXT,
                        `created_at` TEXT NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_money_insights_user_id_status_generated_for` ON `money_insights` (`user_id`, `status`, `generated_for`)"
                )
                db.execSQL(
                    "CREATE UNIQUE INDEX IF NOT EXISTS `index_money_insights_user_id_dedupe_key` ON `money_insights` (`user_id`, `dedupe_key`)"
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `money_agent_actions` (
                        `id` TEXT NOT NULL,
                        `user_id` TEXT NOT NULL,
                        `type` TEXT NOT NULL,
                        `title` TEXT NOT NULL,
                        `rationale` TEXT NOT NULL,
                        `payload` TEXT NOT NULL,
                        `status` TEXT NOT NULL,
                        `source_insight_id` TEXT,
                        `created_at` TEXT NOT NULL,
                        `decided_at` TEXT,
                        `applied_at` TEXT,
                        `expires_at` TEXT,
                        `result` TEXT,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_money_agent_actions_user_id_status_created_at` ON `money_agent_actions` (`user_id`, `status`, `created_at`)"
                )
            }
        }

        @Volatile
        private var INSTANCE: DexCalcDatabase? = null

        fun getDatabase(context: Context): DexCalcDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    DexCalcDatabase::class.java,
                    "dexcalc_database"
                )
                    .addMigrations(
                        MIGRATION_4_5,
                        MIGRATION_5_6,
                        MIGRATION_6_7,
                        MIGRATION_7_8,
                        MIGRATION_8_9,
                        MIGRATION_9_10,
                        MIGRATION_10_11
                    )
                    .fallbackToDestructiveMigration()
                    .build()
                INSTANCE = instance
                instance
            }
        }
    }
}
