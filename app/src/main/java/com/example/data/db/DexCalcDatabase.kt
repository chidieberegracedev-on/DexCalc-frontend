package com.example.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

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
        AgentActiveRunEntity::class
    ],
    version = 10,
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
                        MIGRATION_9_10
                    )
                    .fallbackToDestructiveMigration()
                    .build()
                INSTANCE = instance
                instance
            }
        }
    }
}
