package com.example.data.db

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query

const val DEFAULT_AGENT_ACCOUNT_ID = "local_unauthenticated"

/**
 * Room entity caching a DexCalc AI Agent conversation thread scoped strictly to [accountUserId].
 * Composite primary key (`accountUserId`, `threadId`) guarantees strict multi-account isolation
 * while persisting server-assigned titles, incognito flags, and pagination cursors across restarts.
 */
@Entity(
    tableName = "agent_threads",
    primaryKeys = ["accountUserId", "threadId"],
    indices = [
        Index(value = ["accountUserId", "isIncognito", "updatedAt"]),
        Index(value = ["accountUserId", "isIncognito", "archivedAt", "updatedAt"]),
        Index(value = ["accountUserId", "isIncognito", "pinnedAt"]),
        Index(value = ["accountUserId", "isIncognito", "projectId", "updatedAt"])
    ]
)
data class AgentThreadEntity(
    val accountUserId: String = DEFAULT_AGENT_ACCOUNT_ID,
    val threadId: String,
    val title: String,
    val hasServerTitle: Boolean = false,
    val subtitle: String,
    val isIncognito: Boolean = false,
    val interactionId: String? = null,
    val lastRunId: String? = null,
    val createdAt: Long = 0L,
    val updatedAt: Long,
    val lastSyncedAt: Long = 0L,
    val hasMoreHistory: Boolean = false,
    val nextCursorBeforeCreatedAt: String? = null,
    val nextCursorBeforeId: String? = null,
    val elapsedSeconds: Int? = null,
    val lastStructuredResponseJson: String? = null,
    val archivedAt: Long? = null,
    val pinnedAt: Long? = null,
    val projectId: String? = null
)

/**
 * Room entity caching a DexCalc AI Agent chat organization project/folder scoped strictly to [accountUserId].
 * Composite primary key (`accountUserId`, `projectId`) prevents cross-account leakage.
 */
@Entity(
    tableName = "agent_projects",
    primaryKeys = ["accountUserId", "projectId"],
    indices = [
        Index(value = ["accountUserId", "updatedAt"])
    ]
)
data class AgentProjectEntity(
    val accountUserId: String = DEFAULT_AGENT_ACCOUNT_ID,
    val projectId: String,
    val name: String,
    val createdAt: Long = 0L,
    val updatedAt: Long = 0L,
    val threadCount: Int = 0
)

/**
 * Room entity caching individual messages within an Agent conversation thread scoped to [accountUserId].
 * Composite primary key (`accountUserId`, `threadId`, `id`) prevents cross-account leakage and supports
 * idempotent reconciliation across `serverMessageId`, `clientMessageId`, and `runId`.
 */
@Entity(
    tableName = "agent_messages",
    primaryKeys = ["accountUserId", "threadId", "id"],
    indices = [
        Index(value = ["accountUserId", "threadId", "createdAt", "id"]),
        Index(value = ["accountUserId", "threadId", "seq"]),
        Index(value = ["accountUserId", "serverMessageId"]),
        Index(value = ["accountUserId", "clientMessageId"])
    ]
)
data class AgentMessageEntity(
    val accountUserId: String = DEFAULT_AGENT_ACCOUNT_ID,
    val id: String,
    val threadId: String,
    val serverMessageId: String? = null,
    val clientMessageId: String? = null,
    val runId: String? = null,
    val role: String,
    val content: String,
    val createdAt: Long,
    val createdAtIso: String? = null,
    val isPendingLocal: Boolean = false,
    val structuredResponseJson: String? = null,
    val attachmentsJson: String? = null,
    val elapsedSeconds: Int? = null,
    val completedStepsJson: String? = null,
    val feedbackRating: String? = null,
    val seq: Long = 0L,
    val status: String = "completed"
)

/**
 * Room entity storing stable artifact metadata (`artifactId`, title, type, entry file, sizes)
 * scoped to [accountUserId] so preview and download links are always resolved fresh on demand
 * via `POST /api/v1/agent/artifacts/resolve` instead of relying on expiring signed URLs.
 */
@Entity(
    tableName = "agent_artifacts",
    primaryKeys = ["accountUserId", "artifactId"],
    indices = [
        Index(value = ["accountUserId", "threadId"]),
        Index(value = ["accountUserId", "messageId"])
    ]
)
data class AgentArtifactEntity(
    val accountUserId: String = DEFAULT_AGENT_ACCOUNT_ID,
    val artifactId: String,
    val threadId: String,
    val messageId: String,
    val artifactType: String, // "website" | "download" | "bundle" | "file_artifact" | "pdf" | "docx" | "xlsx" | "md"
    val title: String,
    val entryFile: String? = null,
    val fileCount: Int? = null,
    val byteSize: Long? = null,
    val createdAt: Long = System.currentTimeMillis()
)

/**
 * Room entity persisting active (non-terminal) Agent runs so polling survives Activity recreation,
 * app backgrounding, connectivity drops, and force-stop recovery without creating duplicate runs.
 */
@Entity(
    tableName = "agent_active_runs",
    primaryKeys = ["accountUserId", "runId"],
    indices = [
        Index(value = ["accountUserId", "threadId"]),
        Index(value = ["accountUserId", "updatedAt"])
    ]
)
data class AgentActiveRunEntity(
    val accountUserId: String = DEFAULT_AGENT_ACCOUNT_ID,
    val runId: String,
    val threadId: String? = null,
    val clientMessageId: String? = null,
    val interactionId: String? = null,
    val prompt: String = "",
    val status: String = "in_progress",
    val updatedAt: Long = System.currentTimeMillis()
)

@Dao
interface AgentChatDao {

    @Query(
        """
        SELECT * FROM agent_threads
        WHERE accountUserId = :accountUserId AND isIncognito = 0 AND (archivedAt IS NULL OR archivedAt <= 0)
        ORDER BY updatedAt DESC
        """
    )
    suspend fun getAllThreadsForAccount(accountUserId: String): List<AgentThreadEntity>

    @Query(
        """
        SELECT * FROM agent_threads
        WHERE accountUserId = :accountUserId AND isIncognito = 0
        ORDER BY updatedAt DESC
        """
    )
    suspend fun getAllThreadsIncludingArchivedForAccount(accountUserId: String): List<AgentThreadEntity>

    @Query(
        """
        SELECT * FROM agent_threads
        WHERE accountUserId = :accountUserId AND isIncognito = 0 AND archivedAt IS NOT NULL AND archivedAt > 0
        ORDER BY archivedAt DESC, updatedAt DESC
        """
    )
    suspend fun getArchivedThreadsForAccount(accountUserId: String): List<AgentThreadEntity>

    @Query(
        """
        SELECT * FROM agent_threads
        WHERE accountUserId = :accountUserId
          AND isIncognito = 0
          AND (archivedAt IS NULL OR archivedAt <= 0)
          AND pinnedAt IS NOT NULL
          AND pinnedAt > 0
        ORDER BY pinnedAt DESC, updatedAt DESC
        """
    )
    suspend fun getPinnedThreadsForAccount(accountUserId: String): List<AgentThreadEntity>

    @Query(
        """
        SELECT * FROM agent_threads
        WHERE accountUserId = :accountUserId
          AND isIncognito = 0
          AND (archivedAt IS NULL OR archivedAt <= 0)
          AND projectId = :projectId
        ORDER BY updatedAt DESC
        """
    )
    suspend fun getProjectThreadsForAccount(
        accountUserId: String,
        projectId: String
    ): List<AgentThreadEntity>

    @Query(
        """
        SELECT * FROM agent_threads
        WHERE accountUserId = :accountUserId AND isIncognito = 0 AND (archivedAt IS NULL OR archivedAt <= 0)
        ORDER BY updatedAt DESC
        """
    )
    fun observeAllThreadsForAccount(accountUserId: String): kotlinx.coroutines.flow.Flow<List<AgentThreadEntity>>

    @Query("SELECT * FROM agent_threads WHERE isIncognito = 0 AND (archivedAt IS NULL OR archivedAt <= 0) ORDER BY updatedAt DESC")
    suspend fun getAllThreads(): List<AgentThreadEntity>

    @Query("SELECT * FROM agent_threads WHERE accountUserId = :accountUserId AND threadId = :threadId LIMIT 1")
    suspend fun getThreadByIdForAccount(accountUserId: String, threadId: String): AgentThreadEntity?

    @Query("SELECT * FROM agent_threads WHERE threadId = :threadId LIMIT 1")
    suspend fun getThreadById(threadId: String): AgentThreadEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertThread(thread: AgentThreadEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertThreads(threads: List<AgentThreadEntity>)

    @Query(
        """
        UPDATE agent_threads
        SET title = :title, hasServerTitle = 1, updatedAt = :updatedAt
        WHERE accountUserId = :accountUserId AND threadId = :threadId
        """
    )
    suspend fun updateThreadTitleForAccount(
        accountUserId: String,
        threadId: String,
        title: String,
        updatedAt: Long
    )

    @Query(
        """
        UPDATE agent_threads
        SET pinnedAt = :pinnedAt, updatedAt = :updatedAt
        WHERE accountUserId = :accountUserId AND threadId = :threadId
        """
    )
    suspend fun updateThreadPinnedAtForAccount(
        accountUserId: String,
        threadId: String,
        pinnedAt: Long?,
        updatedAt: Long = System.currentTimeMillis()
    )

    @Query(
        """
        UPDATE agent_threads
        SET archivedAt = :archivedAt,
            pinnedAt = CASE WHEN :archivedAt IS NOT NULL AND :archivedAt > 0 THEN NULL ELSE pinnedAt END,
            updatedAt = :updatedAt
        WHERE accountUserId = :accountUserId AND threadId IN (:threadIds)
        """
    )
    suspend fun updateThreadsArchivedAtForAccount(
        accountUserId: String,
        threadIds: List<String>,
        archivedAt: Long?,
        updatedAt: Long = System.currentTimeMillis()
    )

    @Query(
        """
        UPDATE agent_threads
        SET projectId = :projectId, updatedAt = :updatedAt
        WHERE accountUserId = :accountUserId AND threadId IN (:threadIds)
        """
    )
    suspend fun updateThreadsProjectIdForAccount(
        accountUserId: String,
        threadIds: List<String>,
        projectId: String?,
        updatedAt: Long = System.currentTimeMillis()
    )

    @Query(
        """
        SELECT DISTINCT t.* FROM agent_threads t
        LEFT JOIN agent_messages m
          ON m.accountUserId = t.accountUserId AND m.threadId = t.threadId
        WHERE t.accountUserId = :accountUserId
          AND t.isIncognito = 0
          AND (t.archivedAt IS NULL OR t.archivedAt <= 0)
          AND (
              t.title LIKE '%' || :query || '%'
              OR m.content LIKE '%' || :query || '%'
          )
        ORDER BY t.updatedAt DESC
        LIMIT :limit
        """
    )
    suspend fun searchThreadsLocalForAccount(
        accountUserId: String,
        query: String,
        limit: Int = 50
    ): List<AgentThreadEntity>

    @Query(
        """
        SELECT DISTINCT t.* FROM agent_threads t
        LEFT JOIN agent_messages m
          ON m.accountUserId = t.accountUserId AND m.threadId = t.threadId
        WHERE t.accountUserId = :accountUserId
          AND t.isIncognito = 0
          AND t.archivedAt IS NOT NULL
          AND t.archivedAt > 0
          AND (
              t.title LIKE '%' || :query || '%'
              OR m.content LIKE '%' || :query || '%'
          )
        ORDER BY t.archivedAt DESC, t.updatedAt DESC
        LIMIT :limit
        """
    )
    suspend fun searchArchivedThreadsLocalForAccount(
        accountUserId: String,
        query: String,
        limit: Int = 50
    ): List<AgentThreadEntity>

    @Query("DELETE FROM agent_threads WHERE accountUserId = :accountUserId AND threadId = :threadId")
    suspend fun deleteThreadForAccount(accountUserId: String, threadId: String)

    @Query("DELETE FROM agent_threads WHERE accountUserId = :accountUserId AND threadId IN (:threadIds)")
    suspend fun deleteThreadsForAccount(accountUserId: String, threadIds: List<String>)

    @Query("DELETE FROM agent_threads WHERE threadId = :threadId")
    suspend fun deleteThread(threadId: String)

    // Projects CRUD
    @Query(
        """
        SELECT * FROM agent_projects
        WHERE accountUserId = :accountUserId
        ORDER BY updatedAt DESC, name COLLATE NOCASE ASC
        """
    )
    suspend fun getProjectsForAccount(accountUserId: String): List<AgentProjectEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertProject(project: AgentProjectEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertProjects(projects: List<AgentProjectEntity>)

    @Query("DELETE FROM agent_projects WHERE accountUserId = :accountUserId")
    suspend fun deleteAllProjectsForAccount(accountUserId: String)

    @Query("DELETE FROM agent_projects WHERE accountUserId = :accountUserId AND projectId = :projectId")
    suspend fun deleteProjectForAccount(accountUserId: String, projectId: String)

    @Query(
        """
        SELECT * FROM agent_messages
        WHERE accountUserId = :accountUserId AND threadId = :threadId
        ORDER BY CASE WHEN serverMessageId IS NULL AND (substr(id, 1, 4) = 'msg_' OR substr(id, 1, 4) = 'run_') THEN 1 ELSE 0 END ASC,
                 CASE WHEN serverMessageId IS NULL AND (substr(id, 1, 4) = 'msg_' OR substr(id, 1, 4) = 'run_') THEN createdAt ELSE seq END ASC,
                 seq ASC,
                 CASE WHEN role = 'user' THEN 0 ELSE 1 END ASC,
                 COALESCE(serverMessageId, id) ASC
        """
    )
    fun observeMessagesForThreadForAccount(
        accountUserId: String,
        threadId: String
    ): kotlinx.coroutines.flow.Flow<List<AgentMessageEntity>>

    @Query(
        """
        SELECT * FROM agent_messages
        WHERE accountUserId = :accountUserId AND threadId = :threadId
        ORDER BY CASE WHEN serverMessageId IS NULL AND (substr(id, 1, 4) = 'msg_' OR substr(id, 1, 4) = 'run_') THEN 1 ELSE 0 END ASC,
                 CASE WHEN serverMessageId IS NULL AND (substr(id, 1, 4) = 'msg_' OR substr(id, 1, 4) = 'run_') THEN createdAt ELSE seq END ASC,
                 seq ASC,
                 CASE WHEN role = 'user' THEN 0 ELSE 1 END ASC,
                 COALESCE(serverMessageId, id) ASC
        """
    )
    suspend fun getMessagesForThreadForAccount(
        accountUserId: String,
        threadId: String
    ): List<AgentMessageEntity>

    @Query(
        """
        SELECT * FROM agent_messages
        WHERE threadId = :threadId
        ORDER BY CASE WHEN serverMessageId IS NULL AND (substr(id, 1, 4) = 'msg_' OR substr(id, 1, 4) = 'run_') THEN 1 ELSE 0 END ASC,
                 CASE WHEN serverMessageId IS NULL AND (substr(id, 1, 4) = 'msg_' OR substr(id, 1, 4) = 'run_') THEN createdAt ELSE seq END ASC,
                 seq ASC,
                 CASE WHEN role = 'user' THEN 0 ELSE 1 END ASC,
                 COALESCE(serverMessageId, id) ASC
        """
    )
    suspend fun getMessagesForThread(threadId: String): List<AgentMessageEntity>

    @Query(
        """
        SELECT MAX(seq) FROM agent_messages
        WHERE accountUserId = :accountUserId AND threadId = :threadId AND isPendingLocal = 0 AND seq > 0
        """
    )
    suspend fun getMaxConfirmedSeqForThread(accountUserId: String, threadId: String): Long?

    @Query(
        """
        SELECT MAX(seq) FROM agent_messages
        WHERE accountUserId = :accountUserId AND threadId = :threadId
        """
    )
    suspend fun getMaxSeqForThread(accountUserId: String, threadId: String): Long?

    @Query(
        """
        DELETE FROM agent_messages
        WHERE accountUserId = :accountUserId AND threadId = :threadId AND clientMessageId = :clientMessageId
        """
    )
    suspend fun deleteMessageByClientIdForAccount(
        accountUserId: String,
        threadId: String,
        clientMessageId: String
    )

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertMessage(message: AgentMessageEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertMessages(messages: List<AgentMessageEntity>)

    @Query(
        """
        DELETE FROM agent_messages
        WHERE accountUserId = :accountUserId AND threadId = :threadId AND id IN (:ids)
        """
    )
    suspend fun deleteMessagesByIdsForAccount(
        accountUserId: String,
        threadId: String,
        ids: List<String>
    )

    @Query("DELETE FROM agent_messages WHERE id IN (:ids)")
    suspend fun deleteMessagesByIds(ids: List<String>)

    @Query("DELETE FROM agent_messages WHERE accountUserId = :accountUserId AND threadId = :threadId")
    suspend fun deleteMessagesForThreadForAccount(accountUserId: String, threadId: String)

    @Query("DELETE FROM agent_messages WHERE threadId = :threadId")
    suspend fun deleteMessagesForThread(threadId: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertArtifacts(artifacts: List<AgentArtifactEntity>)

    @Query(
        """
        SELECT * FROM agent_artifacts
        WHERE accountUserId = :accountUserId AND threadId = :threadId
        ORDER BY createdAt DESC
        """
    )
    suspend fun getArtifactsForThreadForAccount(
        accountUserId: String,
        threadId: String
    ): List<AgentArtifactEntity>

    @Query(
        """
        SELECT * FROM agent_artifacts
        WHERE accountUserId = :accountUserId
        ORDER BY createdAt DESC
        """
    )
    suspend fun getAllArtifactsForAccount(accountUserId: String): List<AgentArtifactEntity>

    @Query("SELECT * FROM agent_artifacts WHERE threadId = :threadId ORDER BY createdAt DESC")
    suspend fun getArtifactsForThread(threadId: String): List<AgentArtifactEntity>

    @Query("SELECT * FROM agent_artifacts WHERE accountUserId = :accountUserId AND artifactId = :artifactId LIMIT 1")
    suspend fun getArtifactByIdForAccount(accountUserId: String, artifactId: String): AgentArtifactEntity?

    @Query("SELECT * FROM agent_artifacts WHERE artifactId = :artifactId LIMIT 1")
    suspend fun getArtifactById(artifactId: String): AgentArtifactEntity?

    @Query("UPDATE agent_artifacts SET title = :title WHERE accountUserId = :accountUserId AND artifactId = :artifactId")
    suspend fun updateArtifactTitleForAccount(accountUserId: String, artifactId: String, title: String)

    @Query("DELETE FROM agent_artifacts WHERE accountUserId = :accountUserId AND artifactId = :artifactId")
    suspend fun deleteArtifactForAccount(accountUserId: String, artifactId: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertActiveRun(run: AgentActiveRunEntity)

    @Query("SELECT * FROM agent_active_runs WHERE accountUserId = :accountUserId ORDER BY updatedAt DESC")
    suspend fun getActiveRunsForAccount(accountUserId: String): List<AgentActiveRunEntity>

    @Query("SELECT * FROM agent_active_runs WHERE accountUserId = :accountUserId AND threadId = :threadId ORDER BY updatedAt DESC")
    suspend fun getActiveRunsForThread(accountUserId: String, threadId: String): List<AgentActiveRunEntity>

    @Query("DELETE FROM agent_active_runs WHERE accountUserId = :accountUserId AND runId = :runId")
    suspend fun deleteActiveRun(accountUserId: String, runId: String)

    @Query("DELETE FROM agent_active_runs WHERE accountUserId = :accountUserId AND threadId = :threadId")
    suspend fun deleteActiveRunsForThread(accountUserId: String, threadId: String)
}
