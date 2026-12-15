package com.example.agent.repository

import android.content.Context
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Base64
import android.util.Log
import com.example.BuildConfig
import com.example.agent.model.AgentApproveRequest
import com.example.agent.model.AgentArtifactDeleteResponse
import com.example.agent.model.AgentArtifactListResponse
import com.example.agent.model.AgentArtifactRenameResponse
import com.example.agent.model.AgentArtifactResolveFileRequest
import com.example.agent.model.AgentArtifactResolveFileResponse
import com.example.agent.model.AgentArtifactResolveRequest
import com.example.agent.model.AgentArtifactResolveResponse
import com.example.agent.model.AgentArtifactTypedPreviewRequest
import com.example.agent.model.AgentArtifactTypedPreviewResponse
import com.example.agent.model.AgentAttachment
import com.example.agent.model.AgentAttachmentCompleteRequest
import com.example.agent.model.AgentAttachmentCompleteResponse
import com.example.agent.model.AgentAttachmentResolveRequest
import com.example.agent.model.AgentAttachmentResolveResponse
import com.example.agent.model.AgentAttachmentUploadStatus
import com.example.agent.model.AgentAttachmentUploadUrlRequest
import com.example.agent.model.AgentAttachmentUploadUrlResponse
import com.example.agent.model.AgentCancelRequest
import com.example.agent.model.AgentClientContext
import com.example.agent.model.AgentContinueRequest
import com.example.agent.model.AgentConversationHistoryList
import com.example.agent.model.AgentConversationThread
import com.example.agent.model.AgentDownloadBlockData
import com.example.agent.model.AgentFeedbackResponse
import com.example.agent.model.AgentHealthResponse
import com.example.agent.model.AgentLibraryDeleteResponse
import com.example.agent.model.AgentLibraryListResponse
import com.example.agent.model.AgentLibraryUploadCompleteRequest
import com.example.agent.model.AgentLibraryUploadItem
import com.example.agent.model.AgentLibraryUploadReserveRequest
import com.example.agent.model.AgentMessage
import com.example.agent.model.AgentProject
import com.example.agent.model.AgentProjectsListResponse
import com.example.agent.model.AgentRegenerateRequest
import com.example.agent.model.AgentRun
import com.example.agent.model.AgentSkillsResponse
import com.example.agent.model.AgentStartAttachmentRef
import com.example.agent.model.AgentStartRequest
import com.example.agent.model.AgentThreadActionResponse
import com.example.agent.model.AgentThreadCursor
import com.example.agent.model.AgentThreadMetadata
import com.example.agent.model.AgentThreadMutationResult
import com.example.agent.model.AgentThreadSearchResponse
import com.example.agent.model.AgentThreadStatusResponse
import com.example.agent.model.AgentThreadsListCursor
import com.example.agent.model.AgentThreadsListResponse
import com.example.agent.model.AgentToolResult
import com.example.agent.model.AgentDocumentReferenceData
import com.example.agent.model.AgentWebsiteBlockData
import com.example.agent.network.AgentApiClient
import com.example.agent.network.AgentApiResult
import com.example.agent.registry.AgentLocalToolRegistry
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.map
import com.example.agent.ui.AgentAttachmentMediaHelper
import com.example.data.db.AgentActiveRunEntity
import com.example.data.db.AgentArtifactEntity
import com.example.data.db.AgentChatDao
import com.example.data.db.AgentMessageEntity
import com.example.data.db.AgentProjectEntity
import com.example.data.db.AgentThreadEntity
import com.example.data.db.DEFAULT_AGENT_ACCOUNT_ID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.time.Instant
import java.time.OffsetDateTime
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * Outcome of resolving and downloading a `document_reference` block on tap.
 * Signed URLs are strictly transient and never persisted to Room or message history.
 */
sealed class AgentDocumentReferenceFetchResult {
    data class Ready(
        val bytes: ByteArray,
        val fileName: String,
        val mimeType: String,
        val thumbUrl: String? = null
    ) : AgentDocumentReferenceFetchResult()

    data class NotFound(
        val message: String = "This file is no longer available or has been deleted."
    ) : AgentDocumentReferenceFetchResult()

    data class Unauthorized(
        val message: String = "You do not have access to this document. Sign in or refresh and try again."
    ) : AgentDocumentReferenceFetchResult()

    data class Error(
        val message: String,
        val canRetry: Boolean = true
    ) : AgentDocumentReferenceFetchResult()
}

/**
 * Redacted diagnostics for an attachment upload attempt.
 * Strictly excludes signed upload URLs, storage tokens, Bearer JWTs, and file contents.
 */
data class AttachmentUploadDiagnostics(
    val localAttachmentId: String,
    val remoteAttachmentId: String? = null,
    val fileName: String,
    val contentType: String,
    val byteSize: Long = 0L,
    val uploadUrlHttpStatus: Int? = null,
    val storagePutHttpStatus: Int? = null,
    val completeHttpStatus: Int? = null,
    val failedStage: String? = null,
    val errorCode: String? = null,
    val finalStatus: String = AgentAttachmentUploadStatus.SELECTED.wireValue,
    val stageEvents: List<String> = emptyList()
)

/**
 * Outcome of executing the stage-resumable attachment upload & verification flow
 * (`selected -> preparing -> upload_url_ready -> uploading -> completing -> ready`).
 */
data class AttachmentUploadOutcome(
    val attachment: AgentAttachment,
    val resolvedThreadId: String? = null,
    val isSuccess: Boolean,
    val errorCode: String? = null,
    val errorMessage: String? = null,
    val httpStatusCode: Int? = null,
    val failedStage: String? = null,
    val diagnostics: AttachmentUploadDiagnostics? = null
)

/**
 * Resolved website preview target returned on demand by `POST /api/v1/agent/artifacts/resolve`.
 */
data class ResolvedWebsitePreview(
    val previewUrl: String?,
    val inlineHtmlFallback: String? = null,
    val artifactId: String? = null,
    val expiresInSeconds: Int? = null
)

/**
 * Resolved binary download payload with verified filename and MIME type.
 */
data class ResolvedArtifactDownload(
    val bytes: ByteArray,
    val fileName: String,
    val mimeType: String,
    val resolvedUrl: String? = null
)

/**
 * Room-backed snapshot of a cached thread and its pagination state.
 */
data class CachedThreadSnapshot(
    val thread: AgentConversationThread,
    val hasMore: Boolean = false,
    val nextCursor: AgentThreadCursor? = null,
    val lastSyncedAt: Long = 0L
)

/**
 * Reconciled account-wide conversation list returned after syncing `GET /api/v1/agent/status?mode=threads`.
 */
data class AccountThreadsSyncResult(
    val accountUserId: String,
    val threads: List<AgentConversationThread>,
    val pinnedThreads: List<AgentConversationThread> = emptyList(),
    val archivedCount: Int? = null,
    val pinCount: Int = 0,
    val pinLimit: Int = 5,
    val hasMore: Boolean = false,
    val nextCursor: AgentThreadsListCursor? = null,
    val serverTime: String? = null
)

/**
 * Reconciled archived conversation list returned after syncing `GET /api/v1/agent/status?mode=archived`.
 */
data class ArchivedThreadsSyncResult(
    val accountUserId: String,
    val threads: List<AgentConversationThread>,
    val hasMore: Boolean = false,
    val nextCursor: AgentThreadsListCursor? = null,
    val serverTime: String? = null
)

/**
 * Reconciled project conversation list returned after syncing `GET /api/v1/agent/status?mode=project&projectId=<id>`.
 */
data class ProjectThreadsSyncResult(
    val accountUserId: String,
    val projectId: String,
    val threads: List<AgentConversationThread>,
    val hasMore: Boolean = false,
    val nextCursor: AgentThreadsListCursor? = null,
    val serverTime: String? = null
)

/**
 * Repository coordinating communication with the DexCalc Agent backend API and
 * persisting conversation threads, messages, artifacts (Room), and run snapshots for recovery.
 */
class AgentRepository(
    internal val apiClient: AgentApiClient,
    context: Context? = null,
    internal val appContext: Context? = context,
    private val agentChatDao: AgentChatDao? = null,
    private val clockMillis: () -> Long = { System.currentTimeMillis() }
) {

    companion object {
        const val SNAPSHOT_PREFS_NAME = "dexcalc_agent_run_snapshot_prefs"
        private const val KEY_LAST_RUN_JSON = "last_run_json"
        private const val KEY_LAST_CONVERSATION_ID = "last_conversation_id"
        private const val KEY_LAST_INTERACTION_ID = "last_interaction_id"
        private const val KEY_CONVERSATION_HISTORY_JSON = "conversation_history_json"
        private const val KEY_PENDING_SUBMISSION_JSON = "pending_submission_json"
        private const val MAX_PERSISTED_THREADS = 30
        const val MAX_ATTACHMENTS_PER_SEND = 8
        const val MAX_ATTACHMENT_BYTES = 15L * 1024L * 1024L

        val ALLOWED_ATTACHMENT_CONTENT_TYPES = setOf(
            "image/jpeg",
            "image/png",
            "image/webp",
            "application/pdf",
            "text/plain",
            "text/markdown",
            "text/csv",
            "application/rtf",
            "application/msword",
            "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
            "application/vnd.ms-excel",
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
            "application/vnd.ms-powerpoint",
            "application/vnd.openxmlformats-officedocument.presentationml.presentation"
        )

        /**
         * MIME types passed to Android's Storage Access Framework (`OpenDocument`) picker,
         * covering all 13 backend-accepted document & image types plus common Android aliases.
         */
        val SUPPORTED_DOCUMENT_PICKER_MIME_TYPES = arrayOf(
            "image/jpeg",
            "image/png",
            "image/webp",
            "image/*",
            "application/pdf",
            "text/plain",
            "text/markdown",
            "text/x-markdown",
            "text/csv",
            "text/comma-separated-values",
            "application/rtf",
            "text/rtf",
            "application/msword",
            "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
            "application/vnd.ms-excel",
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
            "application/vnd.ms-powerpoint",
            "application/vnd.openxmlformats-officedocument.presentationml.presentation",
            // Plain-text family: JSON, HTML, XML, YAML, CSS/JS and source code. Android often reports
            // source files as octet-stream, so that is included and filtered by extension afterwards.
            "text/*",
            "application/json",
            "application/xml",
            "application/x-yaml",
            "application/javascript",
            "application/octet-stream"
        )

        /** Text-like extensions the backend reads as plain text (sent to it as `text/plain`). */
        val TEXT_LIKE_ATTACHMENT_EXTENSIONS = setOf(
            "json", "html", "htm", "xml", "yaml", "yml", "css", "js", "jsx", "ts", "tsx", "kt", "kts",
            "java", "py", "rb", "go", "rs", "swift", "c", "h", "cpp", "cs", "php", "sql", "sh", "bat",
            "ini", "toml", "env", "log", "tsv", "gradle", "properties"
        )

        private val SYNTHETIC_LOCAL_CONVERSATION_REGEX = Regex("^conv_\\d{13,}$")
        private val CONVERTIBLE_IMAGE_EXTENSIONS = setOf(
            "heic", "heif", "gif", "bmp", "tif", "tiff", "avif"
        )

        /**
         * Strips client-only local draft or legacy synthetic timestamp IDs before sending to the backend.
         * Server-returned canonical IDs (UUIDs or server-assigned IDs) are preserved verbatim.
         */
        fun sanitizeServerConversationId(conversationId: String?): String? {
            val trimmed = conversationId?.trim()?.takeIf { it.isNotEmpty() } ?: return null
            if (trimmed.startsWith("local_draft_", ignoreCase = true)) return null
            if (SYNTHETIC_LOCAL_CONVERSATION_REGEX.matches(trimmed)) return null
            return trimmed
        }

        /**
         * Resolves a canonical backend-accepted MIME type from the MIME header and/or filename extension.
         * Never misclassifies Office documents, Markdown, RTF, or unknown files as `application/pdf`.
         * Returns `null` when the file is not one of the 13 directly accepted backend MIME types.
         */
        fun resolveAttachmentContentType(fileName: String, rawMimeType: String?): String? {
            val cleanMime = rawMimeType
                ?.substringBefore(';')
                ?.trim()
                ?.lowercase(Locale.US)
                .orEmpty()
            val ext = fileName.trim().substringAfterLast('.', "").lowercase(Locale.US)

            val fromMime = when (cleanMime) {
                "image/jpeg", "image/jpg" -> "image/jpeg"
                "image/png" -> "image/png"
                "image/webp" -> "image/webp"
                "application/pdf" -> "application/pdf"
                "text/plain" -> "text/plain"
                "text/markdown", "text/x-markdown", "application/markdown" -> "text/markdown"
                "text/csv", "text/comma-separated-values", "application/csv" -> "text/csv"
                "application/rtf", "text/rtf" -> "application/rtf"
                "application/msword" -> "application/msword"
                "application/vnd.openxmlformats-officedocument.wordprocessingml.document" ->
                    "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
                "application/vnd.ms-excel" -> "application/vnd.ms-excel"
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet" ->
                    "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
                "application/vnd.ms-powerpoint" -> "application/vnd.ms-powerpoint"
                "application/vnd.openxmlformats-officedocument.presentationml.presentation" ->
                    "application/vnd.openxmlformats-officedocument.presentationml.presentation"
                else -> null
            }
            // Prefer exact extension for markdown/csv when Android reports text/plain
            if (fromMime == "text/plain") {
                when (ext) {
                    "md", "markdown" -> return "text/markdown"
                    "csv" -> return "text/csv"
                    "rtf" -> return "application/rtf"
                }
            }
            if (fromMime != null) return fromMime
            // JSON/HTML/XML/YAML and source code: the backend reads them as plain text.
            if (ext in TEXT_LIKE_ATTACHMENT_EXTENSIONS) return "text/plain"

            return when (ext) {
                "jpg", "jpeg" -> "image/jpeg"
                "png" -> "image/png"
                "webp" -> "image/webp"
                "pdf" -> "application/pdf"
                "txt" -> "text/plain"
                "md", "markdown" -> "text/markdown"
                "csv" -> "text/csv"
                "rtf" -> "application/rtf"
                "doc" -> "application/msword"
                "docx" -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
                "xls" -> "application/vnd.ms-excel"
                "xlsx" -> "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
                "ppt" -> "application/vnd.ms-powerpoint"
                "pptx" -> "application/vnd.openxmlformats-officedocument.presentationml.presentation"
                else -> null
            }
        }

        internal fun isUnsupportedImageCandidate(fileName: String, rawMimeType: String?): Boolean {
            val cleanMime = rawMimeType?.substringBefore(';')?.trim()?.lowercase(Locale.US).orEmpty()
            val ext = fileName.trim().substringAfterLast('.', "").lowercase(Locale.US)
            if (cleanMime.startsWith("image/") && resolveAttachmentContentType(fileName, cleanMime) == null) {
                return true
            }
            return ext in CONVERTIBLE_IMAGE_EXTENSIONS
        }

        /**
         * Generates a clean, filesystem-safe ZIP filename for complete website source archives:
         * `<sanitized-title>-source.zip`.
         */
        fun buildWebsiteSourceZipFileName(title: String?): String {
            val slug = title
                ?.trim()
                ?.lowercase(Locale.US)
                ?.replace(Regex("[^a-z0-9]+"), "-")
                ?.trim('-')
                ?.take(64)
                ?.ifBlank { null }
                ?: "website"
            return if (slug.endsWith("-source")) "$slug.zip" else "$slug-source.zip"
        }

        /**
         * Validates that [bytes] begin with the canonical PDF binary signature (`%PDF-`).
         * Prevents renamed plain-text or undecoded Base64 payloads from being accepted as PDFs.
         */
        fun isValidPdfBytes(bytes: ByteArray): Boolean {
            if (bytes.size < 5) return false
            // Allow optional leading whitespace/BOM before %PDF- (some PDF generators emit a leading newline)
            val limit = minOf(bytes.size - 5, 16)
            for (offset in 0..limit) {
                if (bytes[offset] == 0x25.toByte() && // '%'
                    bytes[offset + 1] == 0x50.toByte() && // 'P'
                    bytes[offset + 2] == 0x44.toByte() && // 'D'
                    bytes[offset + 3] == 0x46.toByte() && // 'F'
                    bytes[offset + 4] == 0x2D.toByte() // '-'
                ) {
                    return true
                }
            }
            return false
        }

        /**
         * Decodes a Base64 string into binary bytes safely across Android runtime and Robolectric JVM.
         */
        fun decodeBase64Payload(raw: String): ByteArray? {
            val cleaned = raw.trim()
                .removePrefix("data:application/pdf;base64,")
                .removePrefix("data:application/octet-stream;base64,")
                .trim()
            if (cleaned.isEmpty()) return null
            return runCatching {
                Base64.decode(cleaned, Base64.DEFAULT)
            }.getOrNull() ?: runCatching {
                java.util.Base64.getMimeDecoder().decode(cleaned)
            }.getOrNull()
        }

        /**
         * Parses an ISO-8601 timestamp or numeric epoch into epoch millis, returning 0L if unavailable.
         */
        fun parseTimestampMillis(epochMillis: Long, iso: String?): Long {
            if (epochMillis > 0L) return epochMillis
            val raw = iso?.trim()?.takeIf { it.isNotBlank() } ?: return 0L
            return raw.toLongOrNull()
                ?: runCatching { Instant.parse(raw).toEpochMilli() }.getOrNull()
                ?: runCatching { OffsetDateTime.parse(raw).toInstant().toEpochMilli() }.getOrDefault(0L)
        }

        /**
         * Parses a nullable ISO-8601 timestamp or numeric epoch into nullable epoch millis.
         */
        fun parseNullableTimestampMillis(epochMillis: Long?, iso: String?): Long? {
            if (epochMillis != null && epochMillis > 0L) return epochMillis
            val raw = iso?.trim()?.takeIf { it.isNotBlank() } ?: return null
            return parseTimestampMillis(0L, raw).takeIf { it > 0L }
        }

        /**
         * Reads display name, MIME type, and exact byte size from an Android `content://` or `file://` URI,
         * copying to a bounded app-cache temporary file so retries and Activity recreation remain reliable
         * even if temporary picker permissions expire or `OpenableColumns.SIZE` is unavailable.
         */
        fun prepareLocalAttachmentFromUri(
            context: Context,
            uri: Uri,
            kind: String,
            fallbackName: String,
            takePersistablePermission: Boolean = false
        ): AgentAttachment {
            if (takePersistablePermission && uri.scheme.equals("content", ignoreCase = true)) {
                runCatching {
                    context.contentResolver.takePersistableUriPermission(
                        uri,
                        android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
                    )
                }
            }

            var displayName = fallbackName
            var reportedSizeBytes: Long? = null
            runCatching {
                context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        if (nameIndex >= 0) {
                            val resolved = cursor.getString(nameIndex)
                            if (!resolved.isNullOrBlank()) {
                                displayName = resolved
                            }
                        }
                        val sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE)
                        if (sizeIndex >= 0 && !cursor.isNull(sizeIndex)) {
                            val sz = cursor.getLong(sizeIndex)
                            if (sz > 0L) reportedSizeBytes = sz
                        }
                    }
                }
            }

            val rawMimeType = runCatching { context.contentResolver.getType(uri) }.getOrNull()
            val resolvedMime = resolveAttachmentContentType(displayName, rawMimeType)
                ?: rawMimeType?.takeIf { it.isNotBlank() }
                ?: if (kind == "photo" || kind == "camera") "image/jpeg" else "application/octet-stream"

            val localId = "att_${UUID.randomUUID()}"
            var tempFilePath: String? = null
            var exactByteSize: Long? = reportedSizeBytes
            var readError: String? = null

            runCatching {
                val uploadDir = File(context.cacheDir, "agent_uploads").apply { mkdirs() }
                val rawExt = displayName.substringAfterLast('.', "")
                    .lowercase(Locale.US)
                    .filter { it.isLetterOrDigit() }
                    .take(8)
                val inferredImageExt = if (rawExt.isBlank()) {
                    when (resolvedMime.substringBefore(';').trim().lowercase(Locale.US)) {
                        "image/png" -> "png"
                        "image/jpeg", "image/jpg" -> "jpg"
                        "image/webp" -> "webp"
                        "image/gif" -> "gif"
                        "image/heic" -> "heic"
                        "image/heif" -> "heif"
                        "image/bmp" -> "bmp"
                        "image/avif" -> "avif"
                        "image/tiff" -> "tiff"
                        else -> ""
                    }
                } else {
                    ""
                }
                if (rawExt.isBlank() && inferredImageExt.isNotBlank() && !displayName.contains('.')) {
                    displayName = "$displayName.$inferredImageExt"
                }
                val safeExt = rawExt.ifBlank { inferredImageExt }
                val tempFile = File(
                    uploadDir,
                    if (safeExt.isNotBlank()) "$localId.$safeExt" else "$localId.bin"
                )
                val stream = when (uri.scheme?.lowercase(Locale.US)) {
                    "file" -> uri.path?.let { File(it).takeIf(File::exists)?.inputStream() }
                    else -> context.contentResolver.openInputStream(uri)
                }
                if (stream != null) {
                    val isImageCandidate = kind == "photo" || kind == "camera" ||
                        resolvedMime.startsWith("image/", ignoreCase = true) ||
                        isUnsupportedImageCandidate(displayName, resolvedMime)
                    // Allow oversized images up to 40 MB into temp cache so prepareAttachmentPayload can
                    // proportionally shrink them (max 2048px long side, EXIF applied, no crop) to <= 15 MB.
                    val copyCapBytes = if (isImageCandidate) 40L * 1024L * 1024L else MAX_ATTACHMENT_BYTES
                    var totalCopied = 0L
                    val maxAllowed = copyCapBytes + 1L
                    stream.use { input ->
                        FileOutputStream(tempFile).use { output ->
                            val buffer = ByteArray(16 * 1024)
                            while (true) {
                                val read = input.read(buffer)
                                if (read <= 0) break
                                totalCopied += read
                                if (totalCopied > maxAllowed) {
                                    break
                                }
                                output.write(buffer, 0, read)
                            }
                            output.flush()
                        }
                    }
                    if (totalCopied > copyCapBytes) {
                        tempFile.delete()
                        exactByteSize = totalCopied
                        readError = if (isImageCandidate) {
                            "Image exceeds maximum readable size."
                        } else {
                            "Attachment exceeds 15 MB limit."
                        }
                    } else if (totalCopied > 0L) {
                        tempFilePath = tempFile.absolutePath
                        exactByteSize = totalCopied
                    } else {
                        tempFile.delete()
                        exactByteSize = 0L
                    }
                }
            }.onFailure { err ->
                readError = err.message
            }

            val status = if (readError != null) {
                AgentAttachmentUploadStatus.FAILED.wireValue
            } else {
                AgentAttachmentUploadStatus.SELECTED.wireValue
            }

            return AgentAttachment(
                id = localId,
                name = displayName,
                mimeType = resolvedMime,
                sizeBytes = exactByteSize,
                uriString = uri.toString(),
                kind = kind,
                uploadStatus = status,
                uploadProgress = 0f,
                errorMessage = readError,
                errorCode = if (readError?.contains("15 MB") == true) "ATTACHMENT_TOO_LARGE" else null,
                failedStage = if (readError != null) "preparing" else null,
                localTempFilePath = tempFilePath
            )
        }

        /**
         * Canonical message merge and ordering helper for conversation synchronization.
         *
         * Rules:
         * - Deduplicates by `serverMessageId`, `clientMessageId`, and assistant `effectiveRunId`.
         * - Preserves local unsent pending messages (`isPendingLocal == true`) that the server has not yet acknowledged.
         * - Collapses legacy `assistant` aliases into `structuredResponse`.
         * - Sorts confirmed messages by server `createdAt` ascending with stable ID tie-breaker (never UUID alone).
         */
        fun mergeAndSortThreadMessages(
            localMessages: List<AgentMessage>,
            serverMessages: List<AgentMessage>
        ): List<AgentMessage> {
            val merged = localMessages.map { it.normalized() }.toMutableList()
            val pairedExistingIndices = mutableSetOf<Int>()

            fun comparableAssistantSignature(msg: AgentMessage): String {
                val c = msg.content.trim()
                if (c.isNotEmpty()) return c.replace(Regex("\\s+"), " ")
                val resp = msg.effectiveStructuredResponse ?: return ""
                val sum = resp.summaryText.trim()
                if (sum.isNotEmpty()) return sum.replace(Regex("\\s+"), " ")
                val firstText = resp.blocks.firstNotNullOfOrNull { b ->
                    b.text?.trim()?.takeIf { it.isNotEmpty() }
                        ?: b.markdown?.trim()?.takeIf { it.isNotEmpty() }
                        ?: b.body?.trim()?.takeIf { it.isNotEmpty() }
                }
                return firstText?.replace(Regex("\\s+"), " ").orEmpty()
            }

            for (rawServer in serverMessages) {
                val incoming = rawServer.normalized().copy(
                    serverMessageId = rawServer.serverMessageId?.takeIf { it.isNotBlank() } ?: rawServer.id,
                    isPendingLocal = false
                )
                val incomingServerId = incoming.serverMessageId ?: incoming.id
                val incomingClientId = incoming.clientMessageId?.takeIf { it.isNotBlank() }
                val incomingRunId = incoming.effectiveRunId

                var matchIdx = merged.indexOfFirst { existing ->
                    existing.id == incomingServerId ||
                        (!existing.serverMessageId.isNullOrBlank() && existing.serverMessageId == incomingServerId) ||
                        (incomingClientId != null &&
                            (existing.clientMessageId == incomingClientId ||
                                existing.id == "msg_user_$incomingClientId" ||
                                existing.id == incomingClientId)) ||
                        (!existing.clientMessageId.isNullOrBlank() && existing.clientMessageId == incomingServerId) ||
                        (incoming.role == "assistant" &&
                            existing.role == "assistant" &&
                            incomingRunId != null &&
                            (existing.effectiveRunId == incomingRunId || existing.id == "msg_assistant_$incomingRunId"))
                }

                // Fallback reconciliation when backend thread history omits `clientMessageId` or `runId`:
                // pair an unpaired local synthetic message (no serverMessageId yet) with the incoming server message
                // instead of duplicating it in the conversation list.
                if (matchIdx < 0 && incoming.role == "user") {
                    val normInc = incoming.content.trim()
                    matchIdx = merged.indices.firstOrNull { idx ->
                        if (idx in pairedExistingIndices) return@firstOrNull false
                        val existing = merged[idx]
                        val isLocalSynthetic = existing.effectiveServerMessageId.isNullOrBlank() &&
                            (existing.isPendingLocal || existing.id.startsWith("msg_user_"))
                        existing.role == "user" &&
                            isLocalSynthetic &&
                            (existing.content.trim() == normInc ||
                                (normInc.isEmpty() && existing.attachments.isNotEmpty()))
                    } ?: -1
                } else if (matchIdx < 0 && incoming.role == "assistant") {
                    val incSig = comparableAssistantSignature(incoming)
                    if (incSig.isNotEmpty()) {
                        matchIdx = merged.indices.firstOrNull { idx ->
                            if (idx in pairedExistingIndices) return@firstOrNull false
                            val existing = merged[idx]
                            val isLocalSynthetic = existing.effectiveServerMessageId.isNullOrBlank() &&
                                (existing.isPendingLocal || existing.id.startsWith("msg_assistant_"))
                            existing.role == "assistant" &&
                                isLocalSynthetic &&
                                comparableAssistantSignature(existing) == incSig
                        } ?: -1
                    }
                }

                if (matchIdx >= 0) {
                    pairedExistingIndices.add(matchIdx)
                    val existing = merged[matchIdx]
                    merged[matchIdx] = existing.copy(
                        id = if (existing.isPendingLocal || existing.id.startsWith("msg_user_") || existing.id.startsWith("msg_assistant_")) {
                            incomingServerId
                        } else {
                            existing.id
                        },
                        role = incoming.role,
                        content = incoming.content.ifBlank { existing.content },
                        createdAt = if (incoming.createdAt > 0L) incoming.createdAt else existing.createdAt,
                        createdAtIso = incoming.createdAtIso ?: existing.createdAtIso,
                        structuredResponse = incoming.structuredResponse ?: existing.structuredResponse,
                        assistant = null,
                        attachments = if (incoming.attachments.isNotEmpty()) incoming.attachments else existing.attachments,
                        elapsedSeconds = incoming.elapsedSeconds ?: existing.elapsedSeconds,
                        completedSteps = if (incoming.completedSteps.isNotEmpty()) incoming.completedSteps else existing.completedSteps,
                        clientMessageId = existing.clientMessageId ?: incoming.clientMessageId,
                        serverMessageId = incomingServerId,
                        turnRunId = incomingRunId ?: existing.effectiveRunId,
                        runId = incomingRunId ?: existing.effectiveRunId,
                        isPendingLocal = false,
                        feedbackRating = incoming.effectiveFeedbackRating ?: existing.effectiveFeedbackRating,
                        seq = incoming.seq?.takeIf { it > 0L } ?: existing.seq,
                        status = incoming.status?.takeIf { it.isNotBlank() } ?: "completed"
                    )
                } else {
                    merged.add(
                        incoming.copy(
                            id = incomingServerId,
                            serverMessageId = incomingServerId,
                            isPendingLocal = false,
                            status = incoming.status?.takeIf { it.isNotBlank() } ?: "completed"
                        )
                    )
                }
            }

            // Collapse any remaining duplicate assistant rows where one has turnRunId/runId and another has serverMessageId for the same run
            val runIdsWithPromotedServerId = merged
                .filter { it.role == "assistant" && !it.effectiveRunId.isNullOrBlank() && !it.effectiveServerMessageId.isNullOrBlank() }
                .mapNotNull { it.effectiveRunId }
                .toSet()

            val clientIdsWithPromotedServerId = merged
                .filter { it.role == "user" && !it.clientMessageId.isNullOrBlank() && !it.effectiveServerMessageId.isNullOrBlank() }
                .mapNotNull { it.clientMessageId }
                .toSet()

            val deduplicated = merged
                .filterNot { msg ->
                    (msg.role == "assistant" &&
                        msg.effectiveServerMessageId.isNullOrBlank() &&
                        !msg.effectiveRunId.isNullOrBlank() &&
                        msg.effectiveRunId in runIdsWithPromotedServerId) ||
                        (msg.role == "user" &&
                            msg.effectiveServerMessageId.isNullOrBlank() &&
                            !msg.clientMessageId.isNullOrBlank() &&
                            msg.clientMessageId in clientIdsWithPromotedServerId)
                }
                .distinctBy { msg ->
                    msg.effectiveServerMessageId
                        ?: (if (msg.role == "assistant" && !msg.effectiveRunId.isNullOrBlank()) "run:${msg.effectiveRunId}" else null)
                        ?: (if (msg.role == "user" && !msg.clientMessageId.isNullOrBlank()) "cli:${msg.clientMessageId}" else null)
                        ?: msg.id
                }

            return orderThreadMessagesByTurn(deduplicated)
        }

        /**
         * Orders a conversation by TURN so a reply can never drift away from the question it answers.
         *
         * Every message is anchored to its run: the anchor is the smallest server-confirmed `seq` of any
         * message in that run (normally the user's question). A reply therefore always sorts directly after
         * its own question, even while it is still a local placeholder or has no server ID yet, and an
         * optimistic new question (whose `seq` is only a local guess that can collide with a real one) can
         * never jump above the previous answer. Messages without a run fall back to their own `seq`.
         */
        fun orderThreadMessagesByTurn(messages: List<AgentMessage>): List<AgentMessage> {
            fun confirmedSeq(msg: AgentMessage): Long? =
                if (msg.effectiveServerMessageId.isNullOrBlank()) null else msg.seq?.takeIf { it > 0L }
            val anchorByRun = HashMap<String, Long>()
            for (msg in messages) {
                val run = msg.effectiveRunId ?: continue
                val seq = confirmedSeq(msg) ?: continue
                anchorByRun.merge(run, seq) { a, b -> minOf(a, b) }
            }
            fun anchor(msg: AgentMessage): Long =
                msg.effectiveRunId?.let { anchorByRun[it] }
                    ?: confirmedSeq(msg)
                    ?: msg.seq?.takeIf { it > 0L }
                    ?: Long.MAX_VALUE
            return messages.sortedWith(
                compareBy<AgentMessage>(
                    { anchor(it) },
                    { if (it.role == "user") 0 else 1 },
                    { it.seq?.takeIf { s -> s > 0L } ?: Long.MAX_VALUE },
                    { it.createdAt },
                    { it.serverMessageId ?: it.id }
                )
            )
        }

        /**
         * Extracts all stable `artifactId` records from structured response blocks in [messages]
         * so website/file/bundle artifacts survive restarts and always resolve fresh URLs on demand.
         */
        fun extractArtifactsFromMessages(
            threadId: String,
            messages: List<AgentMessage>,
            accountUserId: String = DEFAULT_AGENT_ACCOUNT_ID
        ): List<AgentArtifactEntity> {
            val out = LinkedHashMap<String, AgentArtifactEntity>()
            messages.forEach { msg ->
                val blocks = msg.effectiveStructuredResponse?.blocks.orEmpty()
                blocks.forEach { block ->
                    block.effectiveWebsite?.let { site ->
                        val artId = site.artifactId?.trim()?.takeIf { it.isNotBlank() }
                        if (artId != null) {
                            out[artId] = AgentArtifactEntity(
                                accountUserId = accountUserId,
                                artifactId = artId,
                                threadId = threadId,
                                messageId = msg.serverMessageId ?: msg.id,
                                artifactType = "website",
                                title = site.title.ifBlank { site.effectiveEntryFileName },
                                entryFile = site.effectiveEntryFileName,
                                fileCount = site.effectiveFileCount,
                                byteSize = site.effectiveByteSize,
                                createdAt = msg.createdAt
                            )
                        }
                    }
                    block.effectiveDownload?.let { dl ->
                        val artId = dl.artifactId?.trim()?.takeIf { it.isNotBlank() }
                        if (artId != null && !out.containsKey(artId)) {
                            out[artId] = AgentArtifactEntity(
                                accountUserId = accountUserId,
                                artifactId = artId,
                                threadId = threadId,
                                messageId = msg.serverMessageId ?: msg.id,
                                artifactType = if (dl.isPdf) "pdf" else "download",
                                title = dl.effectiveTitle ?: dl.effectiveDownloadFileName,
                                entryFile = dl.effectiveDownloadFileName,
                                fileCount = 1,
                                byteSize = dl.effectiveByteSize,
                                createdAt = msg.createdAt
                            )
                        }
                    }
                    block.effectiveBundle?.let { bundle ->
                        val artId = bundle.artifactId?.trim()?.takeIf { it.isNotBlank() }
                        if (artId != null && !out.containsKey(artId)) {
                            out[artId] = AgentArtifactEntity(
                                accountUserId = accountUserId,
                                artifactId = artId,
                                threadId = threadId,
                                messageId = msg.serverMessageId ?: msg.id,
                                artifactType = "bundle",
                                title = bundle.effectiveTitle,
                                entryFile = bundle.effectiveEntryFile,
                                fileCount = bundle.effectiveFileCount,
                                byteSize = bundle.effectiveByteSize,
                                createdAt = msg.createdAt
                            )
                        }
                    }
                }
            }
            return out.values.toList()
        }
    }

    private data class PreparedAttachmentPayload(
        val fileName: String,
        val contentType: String,
        val bytes: ByteArray
    )

    /**
     * In-memory stage tracking for resumable attachment uploads keyed by local `attachment.id`.
     * Never serialized to Room, SharedPreferences, logs, or `clientContext`.
     */
    private data class AttachmentUploadSession(
        val localAttachmentId: String,
        val fileName: String,
        val contentType: String,
        val byteSize: Long,
        val sha256: String,
        val resolvedThreadId: String? = null,
        val remoteAttachmentId: String? = null,
        val uploadUrl: String? = null,
        val uploadMethod: String = "PUT",
        val uploadHeaders: Map<String, String> = emptyMap(),
        val uploadUrlExpiresAtMillis: Long = 0L,
        val putCompleted: Boolean = false,
        val isLibraryMode: Boolean = false,
        val thumbnailUploadUrl: String? = null,
        val thumbnailMethod: String = "PUT",
        val thumbnailHeaders: Map<String, String> = emptyMap(),
        val thumbnailPutCompleted: Boolean = false
    )

    private data class CachedResolvedUpload(
        val item: AgentLibraryUploadItem,
        val expiresAtMillis: Long
    )

    private val uploadSessions = ConcurrentHashMap<String, AttachmentUploadSession>()
    private val lastUploadDiagnosticsById = ConcurrentHashMap<String, AttachmentUploadDiagnostics>()
    private val resolvedLibraryUploadsCache = ConcurrentHashMap<String, CachedResolvedUpload>()
    private val ioPersistenceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    // Repository-level deduplicating sync locks preventing duplicate concurrent requests
    private val accountThreadsSyncMutex = Mutex()
    private val threadSyncMutexes = ConcurrentHashMap<String, Mutex>()

    // Strictly account-scoped in-memory caches (never leaked across accounts)
    private val cachedThreadsByAccount = ConcurrentHashMap<String, List<AgentConversationThread>>()
    private val cachedArchivedThreadsByAccount = ConcurrentHashMap<String, List<AgentConversationThread>>()
    private val cachedProjectsByAccount = ConcurrentHashMap<String, List<AgentProject>>()
    private val cachedServerArchivedCountByAccount = ConcurrentHashMap<String, Int>()
    private val hasLoadedArchivedThreadsByAccount = ConcurrentHashMap<String, Boolean>()
    private val lastPersistedRunJsonByAccount = ConcurrentHashMap<String, String>()
    private val lastPersistedHistoryJsonByAccount = ConcurrentHashMap<String, String>()
    private val pendingSubmissionJsonByAccount = ConcurrentHashMap<String, String>()

    private val snapshotPrefs: SharedPreferences? = appContext?.applicationContext?.getSharedPreferences(
        SNAPSHOT_PREFS_NAME,
        Context.MODE_PRIVATE
    )

    fun currentAccountUserId(): String = apiClient.currentAccountUserId()

    fun isAuthenticatedCrossDeviceAccount(): Boolean = apiClient.isAuthenticatedCrossDeviceAccount()

    fun extractRunAndThreadFromErrorBody(errorBody: String?): Pair<String?, String?> =
        apiClient.extractRunAndThreadFromErrorBody(errorBody)

    private fun accountPrefKey(baseKey: String, accountUserId: String = currentAccountUserId()): String =
        "${baseKey}__acct_${accountUserId}"

    // ---- Composer drafts: text + attachments survive the app being closed or the phone powering off ----

    /** What the person had typed and attached in one chat's message box. */
    data class ComposerDraft(val text: String, val attachments: List<AgentAttachment>)

    private fun composerDraftKey(threadId: String?): String =
        accountPrefKey("composer_draft_" + (threadId?.trim()?.takeIf { it.isNotEmpty() } ?: "new"))

    /** Saves (or clears, when both are empty) the draft for a chat. `threadId = null` is the unsent new chat. */
    fun saveComposerDraft(threadId: String?, text: String, attachments: List<AgentAttachment>) {
        val prefs = snapshotPrefs ?: return
        val key = composerDraftKey(threadId)
        if (text.isBlank() && attachments.isEmpty()) {
            prefs.edit().remove(key).apply()
            return
        }
        val attachmentsJson = if (attachments.isEmpty()) "[]" else runCatching { apiClient.toAttachmentsJson(attachments) }.getOrDefault("[]")
        val payload = org.json.JSONObject()
            .put("text", text)
            .put("attachments", attachmentsJson)
            .put("savedAt", clockMillis())
        prefs.edit().putString(key, payload.toString()).apply()
    }

    /**
     * Restores a chat's draft. An upload that was still running when the app died cannot continue, so it comes back
     * as a failed upload the person can retry or remove; finished uploads come back ready to send.
     */
    fun loadComposerDraft(threadId: String?): ComposerDraft? {
        val raw = snapshotPrefs?.getString(composerDraftKey(threadId), null) ?: return null
        return runCatching {
            val obj = org.json.JSONObject(raw)
            val text = obj.optString("text", "")
            val attachments = apiClient.parseAttachmentsJson(obj.optString("attachments", "[]")).map { attachment ->
                if (attachment.parsedUploadStatus.isInProgress) {
                    attachment.copy(uploadStatus = AgentAttachmentUploadStatus.FAILED.wireValue, uploadProgress = 0f)
                } else attachment
            }
            if (text.isBlank() && attachments.isEmpty()) null else ComposerDraft(text, attachments)
        }.getOrNull()
    }

    fun clearComposerDraft(threadId: String?) {
        snapshotPrefs?.edit()?.remove(composerDraftKey(threadId))?.apply()
    }

    /**
     * Executes [block] serialized per `(accountUserId, threadId)` so overlapping foreground,
     * connectivity, and UI open events never issue duplicate simultaneous refreshes of the same thread.
     */
    suspend fun <T> withThreadSyncLock(
        threadId: String,
        accountUserId: String = currentAccountUserId(),
        block: suspend () -> T
    ): T {
        val lockKey = "$accountUserId::$threadId"
        val mutex = threadSyncMutexes.computeIfAbsent(lockKey) { Mutex() }
        return mutex.withLock { block() }
    }

    /**
     * Clears transient upload sessions when the authenticated account changes while preserving
     * each account's strictly isolated Room tables on disk.
     */
    fun onAccountSwitched() {
        uploadSessions.clear()
        resolvedLibraryUploadsCache.clear()
    }

    fun getLastUploadDiagnostics(localAttachmentId: String): AttachmentUploadDiagnostics? =
        lastUploadDiagnosticsById[localAttachmentId]

    fun clearAttachmentUploadSession(attachment: AgentAttachment) {
        uploadSessions.remove(attachment.id)
        attachment.localTempFilePath?.let { path ->
            runCatching { File(path).delete() }
        }
    }

    fun clearAttachmentUploadSessionById(attachmentId: String) {
        uploadSessions.remove(attachmentId)
    }

    private fun logUploadStage(message: String) {
        runCatching { Log.d("DexCalcUpload", message) }
    }

    suspend fun checkHealth(): AgentApiResult<AgentHealthResponse> {
        return apiClient.getHealth()
    }

    suspend fun fetchSkills(): AgentApiResult<AgentSkillsResponse> {
        return apiClient.getSkills()
    }

    suspend fun startAgentRun(
        prompt: String,
        conversationId: String? = null,
        previousInteractionId: String? = null,
        defaultCurrency: String = "USD",
        selectedTaxCountry: String = "United States",
        currentRoute: String? = null,
        attachments: List<AgentAttachment> = emptyList(),
        clientMessageId: String = UUID.randomUUID().toString(),
        attachmentIds: List<String> = emptyList(),
        incognito: Boolean? = null
    ): AgentApiResult<AgentRun> {
        val canonicalConversationId = sanitizeServerConversationId(conversationId)

        // Preferred Part B Library attachment references: `attachments: [{ "uploadId": "<library-upload-uuid>" }]`.
        // Kept strictly distinct from legacy conversation-scoped `attachmentIds`.
        val libraryUploadIds = attachments.mapNotNull { att ->
            att.libraryUploadId?.takeIf { att.parsedUploadStatus == AgentAttachmentUploadStatus.READY }
        }.distinct().take(MAX_ATTACHMENTS_PER_SEND)

        val libraryUploadIdSet = libraryUploadIds.toSet()
        val wireAttachmentRefs = libraryUploadIds
            .takeIf { it.isNotEmpty() }
            ?.map { AgentStartAttachmentRef(uploadId = it) }

        // Only populate legacy `attachmentIds` for thread-scoped attachment IDs that are NOT Library uploadIds.
        // Never send both `attachments` and a conflicting/duplicate `attachmentIds` array for the same Library selection.
        val legacyThreadAttachmentIds = (
            attachmentIds.mapNotNull { raw ->
                raw.trim().takeIf { AgentAttachment.isValidServerIdentifier(it) && it !in libraryUploadIdSet }
            } + attachments.mapNotNull { att ->
                if (att.libraryUploadId == null && att.parsedUploadStatus == AgentAttachmentUploadStatus.READY) {
                    att.threadScopedAttachmentId?.takeIf { it !in libraryUploadIdSet }
                } else {
                    null
                }
            }
            )
            .distinct()
            .take(MAX_ATTACHMENTS_PER_SEND)

        val clientContext = AgentClientContext(
            defaultCurrency = defaultCurrency,
            selectedTaxCountry = selectedTaxCountry,
            currentRoute = currentRoute,
            availableToolIds = AgentLocalToolRegistry.allTools.map { it.toolId },
            availableCalculatorIds = AgentLocalToolRegistry.SUPPORTED_CALCULATOR_IDS,
            appVersion = BuildConfig.VERSION_NAME,
            previousInteractionId = previousInteractionId,
            attachments = attachments.map { it.sanitizedForWireContext() }
        )
        val result = apiClient.startRun(
            AgentStartRequest(
                prompt = prompt,
                clientMessageId = clientMessageId,
                conversationId = canonicalConversationId,
                attachmentIds = legacyThreadAttachmentIds,
                attachments = wireAttachmentRefs,
                incognito = incognito,
                clientContext = clientContext
            )
        )
        if (result is AgentApiResult.Success) {
            persistRunSnapshot(result.data)
        }
        return result
    }

    // ========================================================================
    // Part B: Library Listing, Single-Item Resolution, Deletion & Message Actions
    // ========================================================================

    suspend fun listLibraryUploads(
        kind: String? = "all",
        query: String? = null,
        cursor: String? = null,
        limit: Int = 50
    ): AgentApiResult<AgentLibraryListResponse> {
        val result = apiClient.listLibraryUploads(
            kind = kind,
            query = query,
            cursor = cursor,
            limit = limit
        )
        if (result is AgentApiResult.Success) {
            val accountId = currentAccountUserId()
            val now = clockMillis()
            result.data.effectiveItems.forEach { item ->
                val id = item.effectiveUploadId
                if (id.isNotBlank()) {
                    val ttlMs = ((item.expiresInSeconds ?: 900).coerceAtLeast(60) * 1000L) - 15_000L
                    resolvedLibraryUploadsCache["$accountId::$id"] = CachedResolvedUpload(
                        item = item,
                        expiresAtMillis = now + ttlMs.coerceAtLeast(30_000L)
                    )
                }
            }
        }
        return result
    }

    suspend fun resolveLibraryUpload(
        uploadId: String,
        forceRefresh: Boolean = false
    ): AgentApiResult<AgentLibraryUploadItem> {
        val cleanId = uploadId.trim()
        if (cleanId.isBlank()) {
            return AgentApiResult.HttpError(
                httpCode = 400,
                errorCode = "MISSING_UPLOAD_ID",
                errorBody = null,
                message = "Upload identifier is missing."
            )
        }
        val cacheKey = "${currentAccountUserId()}::$cleanId"
        val now = clockMillis()
        if (!forceRefresh) {
            val cached = resolvedLibraryUploadsCache[cacheKey]
            if (cached != null && now < cached.expiresAtMillis && cached.item.effectivePreviewUrl != null) {
                return AgentApiResult.Success(cached.item)
            }
        }
        return when (val res = apiClient.resolveLibraryUpload(cleanId)) {
            is AgentApiResult.Success -> {
                val item = res.data.toEffectiveItem()
                val ttlMs = ((item.expiresInSeconds ?: 900).coerceAtLeast(60) * 1000L) - 15_000L
                resolvedLibraryUploadsCache[cacheKey] = CachedResolvedUpload(
                    item = item,
                    expiresAtMillis = clockMillis() + ttlMs.coerceAtLeast(30_000L)
                )
                AgentApiResult.Success(item, res.wireDiagnostics)
            }
            is AgentApiResult.HttpError -> res
            is AgentApiResult.UnauthorizedSessionExpired -> res
            is AgentApiResult.NetworkError -> res
        }
    }

    suspend fun deleteLibraryUpload(uploadId: String): AgentApiResult<AgentLibraryDeleteResponse> {
        val cleanId = uploadId.trim()
        val res = apiClient.deleteLibraryUpload(cleanId)
        if (res is AgentApiResult.Success) {
            resolvedLibraryUploadsCache.remove("${currentAccountUserId()}::$cleanId")
        }
        return res
    }

    /**
     * Loads raw bytes for opening a document attachment in Android's system viewer:
     * 1. Uses local cached bytes when present (freshly picked draft attachment).
     * 2. Otherwise resolves a short-lived signed URL via `GET /api/v1/agent/status?resource=upload&uploadId=...`
     *    and downloads bytes, retrying once with a forced refresh if the signed URL has expired.
     */
    suspend fun downloadAttachmentForPreview(
        attachment: AgentAttachment
    ): AgentApiResult<ResolvedArtifactDownload> {
        val localBytes = readAttachmentBytes(attachment)
        if (localBytes != null && localBytes.isNotEmpty()) {
            return AgentApiResult.Success(
                ResolvedArtifactDownload(
                    bytes = localBytes,
                    fileName = attachment.name,
                    mimeType = attachment.mimeType,
                    resolvedUrl = null
                )
            )
        }

        val uploadId = attachment.effectiveUploadId
            ?: return AgentApiResult.HttpError(
                httpCode = 404,
                errorCode = "ATTACHMENT_UNAVAILABLE",
                errorBody = null,
                message = "This file is no longer available to preview."
            )

        suspend fun resolveAndFetch(forceRefresh: Boolean): Pair<AgentApiResult<ResolvedArtifactDownload>, Boolean> {
            val resolved = resolveLibraryUpload(uploadId, forceRefresh = forceRefresh)
            return when (resolved) {
                is AgentApiResult.Success -> {
                    val item = resolved.data
                    val targetUrl = item.effectiveDownloadUrl
                        ?: item.effectivePreviewUrl
                        ?: return AgentApiResult.HttpError(
                            httpCode = 404,
                            errorCode = "DOWNLOAD_URL_UNAVAILABLE",
                            errorBody = null,
                            message = "This file preview link is unavailable."
                        ) to false
                    val fetched = apiClient.fetchArtifactUrlBytes(targetUrl)
                    when (fetched) {
                        is AgentApiResult.Success -> {
                            if (fetched.data.isEmpty()) {
                                AgentApiResult.HttpError(
                                    httpCode = 204,
                                    errorCode = "EMPTY_ATTACHMENT",
                                    errorBody = null,
                                    message = "This file appears to be empty."
                                ) to false
                            } else {
                                AgentApiResult.Success(
                                    ResolvedArtifactDownload(
                                        bytes = fetched.data,
                                        fileName = item.effectiveFileName.ifBlank { attachment.name },
                                        mimeType = item.effectiveMimeType.ifBlank { attachment.mimeType },
                                        resolvedUrl = targetUrl
                                    ),
                                    fetched.wireDiagnostics
                                ) to false
                            }
                        }
                        is AgentApiResult.HttpError -> {
                            val expired = fetched.httpCode in listOf(401, 403, 404, 410)
                            fetched to expired
                        }
                        is AgentApiResult.UnauthorizedSessionExpired -> fetched to true
                        is AgentApiResult.NetworkError -> fetched to false
                    }
                }
                is AgentApiResult.HttpError -> resolved to false
                is AgentApiResult.UnauthorizedSessionExpired -> resolved to false
                is AgentApiResult.NetworkError -> resolved to false
            }
        }

        val (firstAttempt, shouldRetryExpired) = resolveAndFetch(forceRefresh = false)
        if (!shouldRetryExpired) return firstAttempt
        resolvedLibraryUploadsCache.remove("${currentAccountUserId()}::$uploadId")
        val (secondAttempt, _) = resolveAndFetch(forceRefresh = true)
        return secondAttempt
    }

    /**
     * Part C: Resolves a fresh signed URL for a `document_reference` block strictly on tap
     * (never persisted in Room or message history), downloads raw bytes, and automatically
     * refreshes once if the signed URL has expired (HTTP 401/403).
     *
     * - Uploaded file: `GET /api/v1/agent/status?resource=upload&uploadId=<resourceId>` (`upload.url` / `upload.thumbUrl`)
     * - Generated artifact: `POST /api/v1/agent/artifacts/resolve` with `{ "artifactId": "<resourceId>" }`
     */
    suspend fun resolveAndFetchDocumentReference(
        reference: AgentDocumentReferenceData,
        threadId: String? = null,
        forceRefresh: Boolean = true
    ): AgentDocumentReferenceFetchResult {
        val resourceId = reference.effectiveResourceId.trim()
        if (resourceId.isBlank()) {
            return AgentDocumentReferenceFetchResult.NotFound(
                "This document reference does not have a valid resource identifier."
            )
        }

        if (reference.isGeneratedArtifact) {
            suspend fun resolveAndFetchArtifact(): Pair<AgentDocumentReferenceFetchResult, Boolean> {
                return when (val resolved = resolveArtifact(artifactId = resourceId, threadId = threadId)) {
                    is AgentApiResult.Success -> {
                        val url = resolved.data.effectiveDownloadUrl
                            ?: resolved.data.effectivePreviewUrl
                        if (url.isNullOrBlank()) {
                            val inlineHtml = resolved.data.effectiveHtml
                            if (!inlineHtml.isNullOrBlank()) {
                                AgentDocumentReferenceFetchResult.Ready(
                                    bytes = inlineHtml.toByteArray(Charsets.UTF_8),
                                    fileName = reference.effectiveFileName,
                                    mimeType = reference.effectiveMimeType
                                ) to false
                            } else {
                                AgentDocumentReferenceFetchResult.NotFound(
                                    "This generated document is no longer available."
                                ) to false
                            }
                        } else {
                            when (val fetched = apiClient.fetchArtifactUrlBytes(url)) {
                                is AgentApiResult.Success -> {
                                    if (fetched.data.isEmpty()) {
                                        AgentDocumentReferenceFetchResult.Error("This document appears to be empty.") to false
                                    } else {
                                        AgentDocumentReferenceFetchResult.Ready(
                                            bytes = fetched.data,
                                            fileName = reference.effectiveFileName,
                                            mimeType = reference.effectiveMimeType
                                        ) to false
                                    }
                                }
                                is AgentApiResult.HttpError -> when (fetched.httpCode) {
                                    404, 410 -> AgentDocumentReferenceFetchResult.NotFound() to false
                                    401, 403 -> AgentDocumentReferenceFetchResult.Unauthorized(
                                        "The temporary document link expired or access was denied."
                                    ) to true
                                    else -> AgentDocumentReferenceFetchResult.Error(
                                        fetched.message.ifBlank { "Couldn't download document (HTTP ${fetched.httpCode})." }
                                    ) to false
                                }
                                is AgentApiResult.UnauthorizedSessionExpired ->
                                    AgentDocumentReferenceFetchResult.Unauthorized() to true
                                is AgentApiResult.NetworkError ->
                                    AgentDocumentReferenceFetchResult.Error(
                                        fetched.message.ifBlank { "Network error while loading document." }
                                    ) to false
                            }
                        }
                    }
                    is AgentApiResult.HttpError -> when (resolved.httpCode) {
                        404, 410 -> AgentDocumentReferenceFetchResult.NotFound(
                            "This generated document has been deleted or is no longer available."
                        ) to false
                        401, 403 -> AgentDocumentReferenceFetchResult.Unauthorized(
                            "You don't have permission to view this document."
                        ) to false
                        else -> AgentDocumentReferenceFetchResult.Error(
                            resolved.message.ifBlank { "Couldn't resolve document (HTTP ${resolved.httpCode})." }
                        ) to false
                    }
                    is AgentApiResult.UnauthorizedSessionExpired ->
                        AgentDocumentReferenceFetchResult.Unauthorized(
                            "Sign in to your DexCalc account to preview this document."
                        ) to false
                    is AgentApiResult.NetworkError ->
                        AgentDocumentReferenceFetchResult.Error(
                            resolved.message.ifBlank { "Network error while resolving document." }
                        ) to false
                }
            }

            val (first, shouldRefreshExpired) = resolveAndFetchArtifact()
            if (!shouldRefreshExpired) return first
            val (second, _) = resolveAndFetchArtifact()
            return second
        }

        // Uploaded Library file -> GET /api/v1/agent/status?resource=upload&uploadId=<resourceId>
        suspend fun resolveAndFetchUpload(refresh: Boolean): Pair<AgentDocumentReferenceFetchResult, Boolean> {
            return when (val resolved = resolveLibraryUpload(uploadId = resourceId, forceRefresh = refresh)) {
                is AgentApiResult.Success -> {
                    val item = resolved.data
                    val targetUrl = item.effectiveDownloadUrl ?: item.effectivePreviewUrl
                    if (targetUrl.isNullOrBlank()) {
                        AgentDocumentReferenceFetchResult.NotFound(
                            "This uploaded file is no longer available."
                        ) to false
                    } else {
                        when (val fetched = apiClient.fetchArtifactUrlBytes(targetUrl)) {
                            is AgentApiResult.Success -> {
                                if (fetched.data.isEmpty()) {
                                    AgentDocumentReferenceFetchResult.Error("This document appears to be empty.") to false
                                } else {
                                    AgentDocumentReferenceFetchResult.Ready(
                                        bytes = fetched.data,
                                        fileName = item.effectiveFileName.ifBlank { reference.effectiveFileName },
                                        mimeType = item.effectiveMimeType.ifBlank { reference.effectiveMimeType },
                                        thumbUrl = item.thumbUrl
                                    ) to false
                                }
                            }
                            is AgentApiResult.HttpError -> when (fetched.httpCode) {
                                404, 410 -> AgentDocumentReferenceFetchResult.NotFound(
                                    "This file has been deleted or is no longer available."
                                ) to false
                                401, 403 -> AgentDocumentReferenceFetchResult.Unauthorized(
                                    "The signed preview link expired or access was denied."
                                ) to true
                                else -> AgentDocumentReferenceFetchResult.Error(
                                    fetched.message.ifBlank { "Couldn't download file (HTTP ${fetched.httpCode})." }
                                ) to false
                            }
                            is AgentApiResult.UnauthorizedSessionExpired ->
                                AgentDocumentReferenceFetchResult.Unauthorized() to true
                            is AgentApiResult.NetworkError ->
                                AgentDocumentReferenceFetchResult.Error(
                                    fetched.message.ifBlank { "Network error while loading file." }
                                ) to false
                        }
                    }
                }
                is AgentApiResult.HttpError -> when (resolved.httpCode) {
                    404, 410 -> AgentDocumentReferenceFetchResult.NotFound(
                        "This file has been deleted from your Library."
                    ) to false
                    401, 403 -> AgentDocumentReferenceFetchResult.Unauthorized(
                        "You don't have permission to access this file."
                    ) to false
                    else -> AgentDocumentReferenceFetchResult.Error(
                        resolved.message.ifBlank { "Couldn't resolve file (HTTP ${resolved.httpCode})." }
                    ) to false
                }
                is AgentApiResult.UnauthorizedSessionExpired ->
                    AgentDocumentReferenceFetchResult.Unauthorized(
                        "Sign in to your DexCalc account to preview this file."
                    ) to false
                is AgentApiResult.NetworkError ->
                    AgentDocumentReferenceFetchResult.Error(
                        resolved.message.ifBlank { "Network error while resolving file." }
                    ) to false
            }
        }

        val (firstAttempt, shouldRetryExpired) = resolveAndFetchUpload(refresh = forceRefresh)
        if (!shouldRetryExpired) return firstAttempt
        resolvedLibraryUploadsCache.remove("${currentAccountUserId()}::$resourceId")
        val (secondAttempt, _) = resolveAndFetchUpload(refresh = true)
        return secondAttempt
    }

    suspend fun submitMessageFeedback(
        messageId: String,
        rating: String?,
        reason: String? = null
    ): AgentApiResult<AgentFeedbackResponse> {
        return apiClient.submitMessageFeedback(
            messageId = messageId,
            rating = rating,
            reason = reason
        )
    }

    suspend fun regenerateAssistantMessage(
        messageId: String,
        conversationId: String? = null,
        defaultCurrency: String = "USD",
        selectedTaxCountry: String = "United States",
        currentRoute: String? = null
    ): AgentApiResult<AgentRun> {
        val canonicalConversationId = sanitizeServerConversationId(conversationId)
        val clientContext = AgentClientContext(
            defaultCurrency = defaultCurrency,
            selectedTaxCountry = selectedTaxCountry,
            currentRoute = currentRoute,
            availableToolIds = AgentLocalToolRegistry.allTools.map { it.toolId },
            availableCalculatorIds = AgentLocalToolRegistry.SUPPORTED_CALCULATOR_IDS,
            appVersion = BuildConfig.VERSION_NAME
        )
        val result = apiClient.regenerateMessage(
            AgentRegenerateRequest(
                action = "regenerate",
                messageId = messageId,
                conversationId = canonicalConversationId,
                threadId = canonicalConversationId,
                clientContext = clientContext
            )
        )
        if (result is AgentApiResult.Success) {
            persistRunSnapshot(result.data)
        }
        return result
    }

    suspend fun continueAgentRun(
        runId: String,
        interactionId: String?,
        toolResults: List<AgentToolResult>
    ): AgentApiResult<AgentRun> {
        val result = apiClient.continueRun(
            AgentContinueRequest(
                runId = runId,
                interactionId = interactionId,
                toolResults = toolResults
            )
        )
        if (result is AgentApiResult.Success) {
            persistRunSnapshot(result.data)
        }
        return result
    }

    suspend fun submitApproval(
        runId: String,
        approvalId: String,
        approved: Boolean,
        toolResult: AgentToolResult? = null,
        userNote: String? = null
    ): AgentApiResult<AgentRun> {
        val result = apiClient.approveAction(
            AgentApproveRequest(
                runId = runId,
                approvalId = approvalId,
                approved = approved,
                toolResult = toolResult,
                userNote = userNote
            )
        )
        if (result is AgentApiResult.Success) {
            persistRunSnapshot(result.data)
        }
        return result
    }

    suspend fun cancelAgentRun(
        runId: String,
        reason: String? = "User cancelled run"
    ): AgentApiResult<AgentRun> {
        val result = apiClient.cancelRun(
            AgentCancelRequest(
                runId = runId,
                reason = reason
            )
        )
        if (result is AgentApiResult.Success) {
            persistRunSnapshot(result.data)
        }
        return result
    }

    suspend fun pollRunStatus(runId: String): AgentApiResult<AgentRun> {
        val result = apiClient.getRunStatus(runId)
        if (result is AgentApiResult.Success) {
            persistRunSnapshot(result.data)
        }
        return result
    }

    /**
     * Fetches persisted server conversation messages, pagination cursor, and active runs
     * via `GET /api/v1/agent/status?mode=messages&threadId=<id>&afterSeq=<seq>&limit=100`.
     */
    suspend fun fetchThreadHistoryStatus(
        threadId: String,
        limit: Int = 100,
        beforeCreatedAt: String? = null,
        beforeId: String? = null,
        afterSeq: Long? = null
    ): AgentApiResult<AgentThreadStatusResponse> {
        return apiClient.getThreadHistoryStatus(
            threadId = threadId,
            limit = limit,
            beforeCreatedAt = beforeCreatedAt,
            beforeId = beforeId,
            afterSeq = afterSeq
        )
    }

    /**
     * Fetches account-wide conversations for the currently authenticated user via
     * `GET /api/v1/agent/status?mode=threads&limit=50&beforeUpdatedAt=...&beforeId=...`.
     */
    suspend fun fetchAccountThreads(
        limit: Int = 30,
        beforeUpdatedAt: String? = null,
        beforeId: String? = null
    ): AgentApiResult<AgentThreadsListResponse> {
        return apiClient.getAccountThreads(
            limit = limit,
            beforeUpdatedAt = beforeUpdatedAt,
            beforeId = beforeId
        )
    }

    /**
     * Fetches archived conversations for the currently authenticated user via
     * `GET /api/v1/agent/status?mode=archived&limit=50&beforeUpdatedAt=...&beforeId=...`.
     */
    suspend fun fetchArchivedThreads(
        limit: Int = 50,
        beforeUpdatedAt: String? = null,
        beforeId: String? = null
    ): AgentApiResult<AgentThreadsListResponse> {
        return apiClient.getArchivedThreads(
            limit = limit,
            beforeUpdatedAt = beforeUpdatedAt,
            beforeId = beforeId
        )
    }

    /**
     * Fetches projects for the currently authenticated user via
     * `GET /api/v1/agent/status?mode=projects`.
     */
    suspend fun fetchProjects(): AgentApiResult<AgentProjectsListResponse> {
        return apiClient.getProjects()
    }

    /**
     * Fetches active conversations belonging to [projectId] via
     * `GET /api/v1/agent/status?mode=project&projectId=<id>&limit=50`.
     */
    suspend fun fetchProjectThreads(
        projectId: String,
        limit: Int = 50,
        beforeUpdatedAt: String? = null,
        beforeId: String? = null
    ): AgentApiResult<AgentThreadsListResponse> {
        return apiClient.getProjectThreads(
            projectId = projectId,
            limit = limit,
            beforeUpdatedAt = beforeUpdatedAt,
            beforeId = beforeId
        )
    }

    /**
     * Synchronizes account-wide active conversations (including `pinnedThreads`) from the backend
     * into the current account's strictly isolated Room cache (`agent_threads`).
     *
     * Deduplicates `pinnedThreads` vs `threads` so pinned chats appear once in `pinnedThreads`
     * (ordered by `pinnedAt` descending, max 5) and never duplicate in the regular date-grouped list.
     */
    suspend fun syncAccountThreadsToRoom(
        limit: Int = 30,
        beforeUpdatedAt: String? = null,
        beforeId: String? = null
    ): AgentApiResult<AccountThreadsSyncResult> {
        val accountId = currentAccountUserId()
        return accountThreadsSyncMutex.withLock {
            val remote = fetchAccountThreads(
                limit = limit,
                beforeUpdatedAt = beforeUpdatedAt,
                beforeId = beforeId
            )
            when (remote) {
                is AgentApiResult.Success -> {
                    val data = remote.data
                    val now = clockMillis()
                    data.archivedCount?.let { count ->
                        cachedServerArchivedCountByAccount[accountId] = count.coerceAtLeast(0)
                    }

                    // Combine pinnedThreads and threads by ID, preferring pinned metadata when present in both
                    val combinedById = LinkedHashMap<String, AgentThreadMetadata>()
                    data.pinnedThreads
                        .filter { !it.effectiveIsIncognito }
                        .forEachIndexed { idx, meta ->
                            val id = meta.effectiveId?.trim()?.takeIf { it.isNotBlank() } ?: return@forEachIndexed
                            val ensuredPinnedAt = parseNullableTimestampMillis(meta.pinnedAt, meta.pinnedAtIso)
                                ?: (now - idx)
                            combinedById[id] = meta.copy(
                                pinnedAt = ensuredPinnedAt,
                                archivedAt = null,
                                archivedAtIso = null
                            )
                        }
                    data.threads
                        .filter { !it.effectiveIsIncognito }
                        .forEach { meta ->
                            val id = meta.effectiveId?.trim()?.takeIf { it.isNotBlank() } ?: return@forEach
                            val existingPinned = combinedById[id]
                            if (existingPinned != null) {
                                combinedById[id] = meta.copy(
                                    pinnedAt = existingPinned.pinnedAt ?: meta.pinnedAt,
                                    pinnedAtIso = existingPinned.pinnedAtIso ?: meta.pinnedAtIso,
                                    archivedAt = null,
                                    archivedAtIso = null
                                )
                            } else {
                                combinedById[id] = meta
                            }
                        }

                    val mergedThreads = mergeServerThreadMetadataIntoRoom(
                        accountUserId = accountId,
                        serverThreads = combinedById.values.toList(),
                        syncedAt = now
                    )
                    val activeThreads = mergedThreads.filter { !it.isArchived }
                    val pinnedThreads = activeThreads
                        .filter { it.isPinned }
                        .sortedWith(
                            compareByDescending<AgentConversationThread> { it.pinnedAt ?: 0L }
                                .thenByDescending { it.updatedAt }
                        )
                        .take(5)
                    val verifiedArchivedCount = resolveVerifiedArchivedCount(accountId, data.archivedCount)

                    AgentApiResult.Success(
                        AccountThreadsSyncResult(
                            accountUserId = accountId,
                            threads = activeThreads,
                            pinnedThreads = pinnedThreads,
                            archivedCount = verifiedArchivedCount,
                            pinCount = pinnedThreads.size,
                            pinLimit = 5,
                            hasMore = data.hasMore,
                            nextCursor = data.nextCursor,
                            serverTime = data.serverTime
                        ),
                        remote.wireDiagnostics
                    )
                }
                is AgentApiResult.HttpError -> remote
                is AgentApiResult.UnauthorizedSessionExpired -> remote
                is AgentApiResult.NetworkError -> remote
            }
        }
    }

    /**
     * Returns a verified archived thread count when either the server reported `archivedCount`
     * or archived threads have been synced/loaded locally; otherwise returns `null` so the UI
     * omits an unverified count badge rather than fabricating one.
     */
    suspend fun resolveVerifiedArchivedCount(
        accountUserId: String = currentAccountUserId(),
        serverArchivedCount: Int? = null
    ): Int? {
        if (serverArchivedCount != null) {
            val clean = serverArchivedCount.coerceAtLeast(0)
            cachedServerArchivedCountByAccount[accountUserId] = clean
            return clean
        }
        cachedServerArchivedCountByAccount[accountUserId]?.let { return it }
        if (hasLoadedArchivedThreadsByAccount[accountUserId] == true) {
            return loadArchivedThreadsFromRoom(accountUserId).size
        }
        val dao = agentChatDao
        if (dao != null) {
            val roomArchived = withContext(Dispatchers.IO) {
                dao.getArchivedThreadsForAccount(accountUserId)
            }
            if (roomArchived.isNotEmpty()) {
                return roomArchived.size
            }
        }
        val memArchived = cachedArchivedThreadsByAccount[accountUserId].orEmpty()
        if (memArchived.isNotEmpty()) {
            return memArchived.size
        }
        return null
    }

    /**
     * Synchronizes archived conversations (`GET /api/v1/agent/status?mode=archived`) into Room
     * and returns the account's archived conversation list ordered by `archivedAt` descending.
     */
    suspend fun syncArchivedThreadsToRoom(
        limit: Int = 50,
        beforeUpdatedAt: String? = null,
        beforeId: String? = null
    ): AgentApiResult<ArchivedThreadsSyncResult> {
        val accountId = currentAccountUserId()
        return accountThreadsSyncMutex.withLock {
            val remote = fetchArchivedThreads(
                limit = limit,
                beforeUpdatedAt = beforeUpdatedAt,
                beforeId = beforeId
            )
            when (remote) {
                is AgentApiResult.Success -> {
                    val data = remote.data
                    val now = clockMillis()
                    val serverArchived = data.threads
                        .filter { !it.effectiveIsIncognito }
                        .map { meta ->
                            val ensuredArchivedAt = parseNullableTimestampMillis(meta.archivedAt, meta.archivedAtIso)
                                ?: parseTimestampMillis(meta.effectiveActivityTimestamp, meta.effectiveActivityTimestampIso)
                                    .takeIf { it > 0L }
                                ?: now
                            meta.copy(
                                archivedAt = ensuredArchivedAt,
                                pinnedAt = null,
                                pinnedAtIso = null
                            )
                        }
                    mergeServerThreadMetadataIntoRoom(
                        accountUserId = accountId,
                        serverThreads = serverArchived,
                        syncedAt = now
                    )
                    hasLoadedArchivedThreadsByAccount[accountId] = true
                    val archivedList = loadArchivedThreadsFromRoom(accountId)
                    if (!data.hasMore && beforeUpdatedAt == null && beforeId == null) {
                        cachedServerArchivedCountByAccount[accountId] = archivedList.size
                    } else {
                        val existingCount = cachedServerArchivedCountByAccount[accountId] ?: 0
                        cachedServerArchivedCountByAccount[accountId] = maxOf(existingCount, archivedList.size)
                    }
                    AgentApiResult.Success(
                        ArchivedThreadsSyncResult(
                            accountUserId = accountId,
                            threads = archivedList,
                            hasMore = data.hasMore,
                            nextCursor = data.nextCursor,
                            serverTime = data.serverTime
                        ),
                        remote.wireDiagnostics
                    )
                }
                is AgentApiResult.HttpError -> remote
                is AgentApiResult.UnauthorizedSessionExpired -> remote
                is AgentApiResult.NetworkError -> remote
            }
        }
    }

    /**
     * Synchronizes projects (`GET /api/v1/agent/status?mode=projects`) into Room (`agent_projects`).
     */
    suspend fun syncProjectsToRoom(): AgentApiResult<List<AgentProject>> {
        val accountId = currentAccountUserId()
        return when (val remote = fetchProjects()) {
            is AgentApiResult.Success -> {
                val now = clockMillis()
                val projects = remote.data.projects.map { raw ->
                    val createdMillis = parseTimestampMillis(0L, raw.createdAt).takeIf { it > 0L } ?: now
                    val updatedMillis = parseTimestampMillis(0L, raw.updatedAt).takeIf { it > 0L } ?: createdMillis
                    raw to AgentProjectEntity(
                        accountUserId = accountId,
                        projectId = raw.id,
                        name = raw.name,
                        createdAt = createdMillis,
                        updatedAt = updatedMillis,
                        threadCount = raw.threadCount.coerceAtLeast(0)
                    )
                }
                val dao = agentChatDao
                if (dao != null) {
                    withContext(Dispatchers.IO) {
                        dao.deleteAllProjectsForAccount(accountId)
                        if (projects.isNotEmpty()) {
                            dao.upsertProjects(projects.map { it.second })
                        }
                    }
                }
                val domainList = projects.map { it.first }
                cachedProjectsByAccount[accountId] = domainList
                AgentApiResult.Success(domainList, remote.wireDiagnostics)
            }
            is AgentApiResult.HttpError -> remote
            is AgentApiResult.UnauthorizedSessionExpired -> remote
            is AgentApiResult.NetworkError -> remote
        }
    }

    /**
     * Synchronizes active conversations for [projectId] (`GET /api/v1/agent/status?mode=project&projectId=<id>`)
     * into Room and returns the project's active conversations.
     */
    suspend fun syncProjectThreadsToRoom(
        projectId: String,
        limit: Int = 50,
        beforeUpdatedAt: String? = null,
        beforeId: String? = null
    ): AgentApiResult<ProjectThreadsSyncResult> {
        val cleanProjectId = projectId.trim()
        val accountId = currentAccountUserId()
        return accountThreadsSyncMutex.withLock {
            val remote = fetchProjectThreads(
                projectId = cleanProjectId,
                limit = limit,
                beforeUpdatedAt = beforeUpdatedAt,
                beforeId = beforeId
            )
            when (remote) {
                is AgentApiResult.Success -> {
                    val data = remote.data
                    val now = clockMillis()
                    val tagged = data.threads
                        .filter { !it.effectiveIsIncognito }
                        .map { meta ->
                            meta.copy(
                                projectId = meta.effectiveProjectId ?: cleanProjectId,
                                archivedAt = null,
                                archivedAtIso = null
                            )
                        }
                    mergeServerThreadMetadataIntoRoom(
                        accountUserId = accountId,
                        serverThreads = tagged,
                        syncedAt = now
                    )
                    val projectThreads = loadProjectThreadsFromRoom(cleanProjectId, accountId)
                    AgentApiResult.Success(
                        ProjectThreadsSyncResult(
                            accountUserId = accountId,
                            projectId = cleanProjectId,
                            threads = projectThreads,
                            hasMore = data.hasMore,
                            nextCursor = data.nextCursor,
                            serverTime = data.serverTime
                        ),
                        remote.wireDiagnostics
                    )
                }
                is AgentApiResult.HttpError -> remote
                is AgentApiResult.UnauthorizedSessionExpired -> remote
                is AgentApiResult.NetworkError -> remote
            }
        }
    }

    /**
     * Searches active conversation threads via backend `mode=search&q=<text>&limit=50` (when query >= 2 chars)
     * with instant fallback to local Room active-thread search.
     */
    suspend fun searchThreads(
        query: String,
        limit: Int = 50,
        accountUserId: String = currentAccountUserId()
    ): List<AgentConversationThread> {
        val trimmed = query.trim()
        if (trimmed.isBlank()) return loadAllThreadsFromRoom(accountUserId)

        val localMatches = withContext(Dispatchers.IO) {
            val dao = agentChatDao
            if (dao != null) {
                dao.searchThreadsLocalForAccount(accountUserId, trimmed, limit).map { entity ->
                    entity.toDomain(emptyList())
                }
            } else {
                getConversationHistory(accountUserId).filter { t ->
                    !t.isArchived && (
                        t.title.contains(trimmed, ignoreCase = true) ||
                            t.subtitle.contains(trimmed, ignoreCase = true) ||
                            t.messages.any { it.content.contains(trimmed, ignoreCase = true) }
                        )
                }
            }
        }

        if (trimmed.length < 2) {
            return localMatches
        }

        return when (val remote = apiClient.searchThreads(query = trimmed, limit = limit.coerceIn(1, 50))) {
            is AgentApiResult.Success -> {
                val now = clockMillis()
                val localById = (loadAllThreadsFromRoom(accountUserId) + localMatches).associateBy { it.conversationId }
                val remoteThreads = remote.data.threads
                    .filter { !it.effectiveIsIncognito }
                    .mapNotNull { meta ->
                        val id = meta.effectiveId?.trim()?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                        val localExisting = localById[id]
                        val archivedAt = parseNullableTimestampMillis(meta.archivedAt, meta.archivedAtIso)
                            ?: localExisting?.archivedAt
                        if (archivedAt != null) return@mapNotNull null
                        val pinnedAt = parseNullableTimestampMillis(meta.pinnedAt, meta.pinnedAtIso)
                            ?: localExisting?.pinnedAt
                        val projectId = meta.effectiveProjectId ?: localExisting?.projectId
                        val updatedAt = parseTimestampMillis(
                            meta.effectiveActivityTimestamp,
                            meta.effectiveActivityTimestampIso
                        ).takeIf { it > 0L } ?: localExisting?.updatedAt ?: now
                        val createdAt = parseTimestampMillis(meta.createdAt, meta.createdAtIso)
                            .takeIf { it > 0L } ?: localExisting?.createdAt ?: updatedAt
                        AgentConversationThread(
                            conversationId = id,
                            interactionId = meta.lastInteractionId ?: localExisting?.interactionId,
                            runId = meta.activeRunId ?: localExisting?.runId,
                            title = meta.effectiveTitle ?: localExisting?.title ?: "Conversation",
                            subtitle = meta.subtitle?.takeIf { it.isNotBlank() } ?: localExisting?.subtitle.orEmpty(),
                            updatedAt = updatedAt,
                            createdAt = createdAt,
                            hasServerTitle = !meta.effectiveTitle.isNullOrBlank() || (localExisting?.hasServerTitle == true),
                            isIncognito = false,
                            archivedAt = null,
                            pinnedAt = pinnedAt,
                            projectId = projectId
                        )
                    }
                val byId = LinkedHashMap<String, AgentConversationThread>()
                remoteThreads.forEach { byId[it.conversationId] = it }
                localMatches.forEach { local ->
                    if (!local.isArchived && !byId.containsKey(local.conversationId)) {
                        byId[local.conversationId] = local
                    }
                }
                byId.values.sortedByDescending { it.updatedAt }
            }
            else -> localMatches
        }
    }

    /**
     * Performs local-only search over cached/loaded archived conversations for [accountUserId].
     * Per backend contract, `mode=search` searches active chats only and does not accept `scope=archived`.
     */
    suspend fun searchArchivedThreadsLocal(
        query: String,
        limit: Int = 50,
        accountUserId: String = currentAccountUserId()
    ): List<AgentConversationThread> {
        val trimmed = query.trim()
        val allArchived = loadArchivedThreadsFromRoom(accountUserId)
        if (trimmed.isBlank()) return allArchived
        val dao = agentChatDao
        if (dao != null) {
            return withContext(Dispatchers.IO) {
                dao.searchArchivedThreadsLocalForAccount(accountUserId, trimmed, limit).map { entity ->
                    val msgs = dao.getMessagesForThreadForAccount(accountUserId, entity.threadId).map { it.toDomain() }
                    entity.toDomain(msgs)
                }
            }
        }
        return allArchived.filter { t ->
            t.title.contains(trimmed, ignoreCase = true) ||
                t.subtitle.contains(trimmed, ignoreCase = true) ||
                t.messages.any { it.content.contains(trimmed, ignoreCase = true) }
        }.take(limit)
    }

    /**
     * Renames a thread on the backend (`action: "rename_thread"`) and updates Room + cache.
     * Enforces 1–60 characters after trim to match the History spec and HTML reference.
     */
    suspend fun renameThread(
        threadId: String,
        newTitle: String,
        accountUserId: String = currentAccountUserId()
    ): AgentApiResult<AgentThreadActionResponse> {
        val cleanTitle = newTitle.trim().take(60)
        if (threadId.isBlank() || cleanTitle.isBlank()) {
            return AgentApiResult.HttpError(
                httpCode = 400,
                errorCode = "INVALID_TITLE",
                errorBody = null,
                message = "Title cannot be empty."
            )
        }
        val result = if (isServerUuid(threadId)) {
            apiClient.renameThread(threadId = threadId, title = cleanTitle)
        } else {
            AgentApiResult.Success(AgentThreadActionResponse(ok = true, threadId = threadId, title = cleanTitle))
        }
        if (result is AgentApiResult.Success || !isServerUuid(threadId)) {
            val now = clockMillis()
            val finalTitle = (result as? AgentApiResult.Success)?.data?.let { resp ->
                resp.thread?.effectiveTitle ?: resp.title?.takeIf { it.isNotBlank() }
            } ?: cleanTitle
            withContext(Dispatchers.IO) {
                agentChatDao?.let { dao ->
                    ensureThreadsExistInRoom(dao, accountUserId, listOf(threadId))
                    dao.updateThreadTitleForAccount(accountUserId, threadId, finalTitle, now)
                }
            }
            val updatedCache = getConversationHistory(accountUserId).map { t ->
                if (t.conversationId == threadId) {
                    t.copy(title = finalTitle, hasServerTitle = true)
                } else {
                    t
                }
            }
            cachedThreadsByAccount[accountUserId] = updatedCache
            persistHistoryCacheForAccount(accountUserId, updatedCache)
            cachedArchivedThreadsByAccount[accountUserId]?.let { archived ->
                cachedArchivedThreadsByAccount[accountUserId] = archived.map { t ->
                    if (t.conversationId == threadId) t.copy(title = finalTitle, hasServerTitle = true) else t
                }
            }
            if (result !is AgentApiResult.Success) {
                return AgentApiResult.Success(
                    AgentThreadActionResponse(ok = true, threadId = threadId, title = finalTitle)
                )
            }
        }
        return result
    }

    /**
     * Pins an active conversation (`action: "pin_thread"`).
     * Never sends a client `pinLimit` or Pro override. If the backend returns HTTP 409 `PIN_LIMIT_REACHED`
     * (or local pin count is already 5 for offline/non-UUID threads), keeps the thread unpinned.
     */
    suspend fun pinThread(
        threadId: String,
        accountUserId: String = currentAccountUserId()
    ): AgentApiResult<AgentThreadActionResponse> {
        val cleanId = threadId.trim()
        if (cleanId.isBlank()) {
            return AgentApiResult.HttpError(400, "INVALID_THREAD_ID", null, "Invalid chat ID.")
        }
        val result = if (isServerUuid(cleanId)) {
            apiClient.pinThread(cleanId)
        } else {
            val currentPinned = loadPinnedThreadsFromRoom(accountUserId)
            if (currentPinned.none { it.conversationId == cleanId } && currentPinned.size >= 5) {
                return AgentApiResult.HttpError(
                    httpCode = 409,
                    errorCode = "PIN_LIMIT_REACHED",
                    errorBody = null,
                    message = "You can pin up to 5 chats."
                )
            }
            val nowIso = Instant.ofEpochMilli(clockMillis()).toString()
            AgentApiResult.Success(
                AgentThreadActionResponse(
                    ok = true,
                    action = "pin_thread",
                    threadId = cleanId,
                    result = AgentThreadMutationResult(
                        threadId = cleanId,
                        pinnedAt = nowIso,
                        pinCount = (currentPinned.map { it.conversationId }.toSet() + cleanId).size,
                        pinLimit = 5
                    )
                )
            )
        }

        if (result is AgentApiResult.Success) {
            val now = clockMillis()
            val serverPinnedAt = parseNullableTimestampMillis(
                result.data.thread?.pinnedAt,
                result.data.result?.pinnedAt ?: result.data.pinnedAt ?: result.data.thread?.pinnedAtIso
            ) ?: now
            withContext(Dispatchers.IO) {
                agentChatDao?.let { dao ->
                    ensureThreadsExistInRoom(dao, accountUserId, listOf(cleanId))
                    dao.updateThreadPinnedAtForAccount(accountUserId, cleanId, serverPinnedAt, now)
                }
            }
            val updatedCache = getConversationHistory(accountUserId).map { t ->
                if (t.conversationId == cleanId) t.copy(pinnedAt = serverPinnedAt, archivedAt = null) else t
            }
            cachedThreadsByAccount[accountUserId] = updatedCache
            persistHistoryCacheForAccount(accountUserId, updatedCache)
        }
        return result
    }

    /**
     * Unpins an active conversation (`action: "unpin_thread"`).
     */
    suspend fun unpinThread(
        threadId: String,
        accountUserId: String = currentAccountUserId()
    ): AgentApiResult<AgentThreadActionResponse> {
        val cleanId = threadId.trim()
        if (cleanId.isBlank()) {
            return AgentApiResult.HttpError(400, "INVALID_THREAD_ID", null, "Invalid chat ID.")
        }
        val result = if (isServerUuid(cleanId)) {
            apiClient.unpinThread(cleanId)
        } else {
            val remainingPinned = loadPinnedThreadsFromRoom(accountUserId).count { it.conversationId != cleanId }
            AgentApiResult.Success(
                AgentThreadActionResponse(
                    ok = true,
                    action = "unpin_thread",
                    threadId = cleanId,
                    result = AgentThreadMutationResult(
                        threadId = cleanId,
                        pinnedAt = null,
                        pinCount = remainingPinned,
                        pinLimit = 5
                    )
                )
            )
        }
        if (result is AgentApiResult.Success) {
            val now = clockMillis()
            withContext(Dispatchers.IO) {
                agentChatDao?.let { dao ->
                    ensureThreadsExistInRoom(dao, accountUserId, listOf(cleanId))
                    dao.updateThreadPinnedAtForAccount(accountUserId, cleanId, null, now)
                }
            }
            val updatedCache = getConversationHistory(accountUserId).map { t ->
                if (t.conversationId == cleanId) t.copy(pinnedAt = null) else t
            }
            cachedThreadsByAccount[accountUserId] = updatedCache
            persistHistoryCacheForAccount(accountUserId, updatedCache)
        }
        return result
    }

    /**
     * Archives one or more conversations (`archive_thread` / `archive_threads`).
     * Automatically clears `pinnedAt = null` and moves them to the account's archived store.
     */
    suspend fun archiveThreads(
        threadIds: List<String>,
        accountUserId: String = currentAccountUserId()
    ): AgentApiResult<AgentThreadActionResponse> {
        val cleanIds = threadIds.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        if (cleanIds.isEmpty()) {
            return AgentApiResult.HttpError(400, "INVALID_THREAD_ID", null, "No chats selected to archive.")
        }
        val serverIds = cleanIds.filter { isServerUuid(it) }
        val result = if (serverIds.isNotEmpty()) {
            if (serverIds.size == 1) {
                apiClient.archiveThread(serverIds.first())
            } else {
                apiClient.archiveThreads(serverIds)
            }
        } else {
            AgentApiResult.Success(
                AgentThreadActionResponse(
                    ok = true,
                    action = if (cleanIds.size == 1) "archive_thread" else "archive_threads",
                    result = AgentThreadMutationResult(
                        action = "archive",
                        affectedCount = cleanIds.size
                    )
                )
            )
        }

        if (result is AgentApiResult.Success) {
            val now = clockMillis()
            withContext(Dispatchers.IO) {
                agentChatDao?.let { dao ->
                    ensureThreadsExistInRoom(dao, accountUserId, cleanIds)
                    dao.updateThreadsArchivedAtForAccount(
                        accountUserId = accountUserId,
                        threadIds = cleanIds,
                        archivedAt = now,
                        updatedAt = now
                    )
                }
            }
            val existingActive = getConversationHistory(accountUserId)
            val newlyArchived = existingActive
                .filter { it.conversationId in cleanIds }
                .map { it.copy(archivedAt = now, pinnedAt = null, updatedAt = maxOf(it.updatedAt, now)) }
            val remainingActive = existingActive.filterNot { it.conversationId in cleanIds }
            cachedThreadsByAccount[accountUserId] = remainingActive
            persistHistoryCacheForAccount(accountUserId, remainingActive)

            val prevArchived = cachedArchivedThreadsByAccount[accountUserId].orEmpty()
            val mergedArchived = (newlyArchived + prevArchived.filterNot { it.conversationId in cleanIds })
                .sortedByDescending { it.archivedAt ?: it.updatedAt }
            cachedArchivedThreadsByAccount[accountUserId] = mergedArchived
            cachedServerArchivedCountByAccount[accountUserId]?.let { prevCount ->
                cachedServerArchivedCountByAccount[accountUserId] = (prevCount + cleanIds.size).coerceAtLeast(mergedArchived.size)
            }
            refreshCachedProjectThreadCounts(accountUserId)
        }
        return result
    }

    /**
     * Unarchives one or more conversations (`unarchive_thread` / `unarchive_threads`),
     * returning them to the active conversation list with `archivedAt = null`.
     */
    suspend fun unarchiveThreads(
        threadIds: List<String>,
        accountUserId: String = currentAccountUserId()
    ): AgentApiResult<AgentThreadActionResponse> {
        val cleanIds = threadIds.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        if (cleanIds.isEmpty()) {
            return AgentApiResult.HttpError(400, "INVALID_THREAD_ID", null, "No chats selected to unarchive.")
        }
        val serverIds = cleanIds.filter { isServerUuid(it) }
        val result = if (serverIds.isNotEmpty()) {
            if (serverIds.size == 1) {
                apiClient.unarchiveThread(serverIds.first())
            } else {
                apiClient.unarchiveThreads(serverIds)
            }
        } else {
            AgentApiResult.Success(
                AgentThreadActionResponse(
                    ok = true,
                    action = if (cleanIds.size == 1) "unarchive_thread" else "unarchive_threads",
                    result = AgentThreadMutationResult(
                        action = "unarchive",
                        affectedCount = cleanIds.size
                    )
                )
            )
        }

        if (result is AgentApiResult.Success) {
            val now = clockMillis()
            withContext(Dispatchers.IO) {
                agentChatDao?.let { dao ->
                    ensureThreadsExistInRoom(dao, accountUserId, cleanIds)
                    dao.updateThreadsArchivedAtForAccount(
                        accountUserId = accountUserId,
                        threadIds = cleanIds,
                        archivedAt = null,
                        updatedAt = now
                    )
                }
            }
            val prevArchived = cachedArchivedThreadsByAccount[accountUserId].orEmpty()
            val restored = prevArchived
                .filter { it.conversationId in cleanIds }
                .map { it.copy(archivedAt = null, updatedAt = maxOf(it.updatedAt, now)) }
            cachedArchivedThreadsByAccount[accountUserId] = prevArchived.filterNot { it.conversationId in cleanIds }

            val existingActive = getConversationHistory(accountUserId)
            val updatedActive = (restored + existingActive.filterNot { it.conversationId in cleanIds })
                .sortedByDescending { it.updatedAt }
            cachedThreadsByAccount[accountUserId] = updatedActive
            persistHistoryCacheForAccount(accountUserId, updatedActive)
            cachedServerArchivedCountByAccount[accountUserId]?.let { prevCount ->
                cachedServerArchivedCountByAccount[accountUserId] = (prevCount - cleanIds.size).coerceAtLeast(0)
            }
            refreshCachedProjectThreadCounts(accountUserId)
        }
        return result
    }

    /**
     * Moves one or more conversations to [projectId], or removes them from their project when `projectId == null`.
     */
    suspend fun moveThreadsToProject(
        threadIds: List<String>,
        projectId: String?,
        accountUserId: String = currentAccountUserId()
    ): AgentApiResult<AgentThreadActionResponse> {
        val cleanIds = threadIds.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        if (cleanIds.isEmpty()) {
            return AgentApiResult.HttpError(400, "INVALID_THREAD_ID", null, "No chats selected to move.")
        }
        val cleanProjectId = projectId?.trim()?.takeIf { it.isNotEmpty() }
        val serverIds = cleanIds.filter { isServerUuid(it) }
        val result = if (serverIds.isNotEmpty()) {
            apiClient.moveThreads(threadIds = serverIds, projectId = cleanProjectId)
        } else {
            AgentApiResult.Success(
                AgentThreadActionResponse(
                    ok = true,
                    action = if (cleanIds.size == 1) "move_thread" else "move_threads",
                    projectId = cleanProjectId,
                    movedThreadIds = cleanIds
                )
            )
        }

        if (result is AgentApiResult.Success) {
            val now = clockMillis()
            withContext(Dispatchers.IO) {
                agentChatDao?.let { dao ->
                    ensureThreadsExistInRoom(dao, accountUserId, cleanIds)
                    dao.updateThreadsProjectIdForAccount(
                        accountUserId = accountUserId,
                        threadIds = cleanIds,
                        projectId = cleanProjectId,
                        updatedAt = now
                    )
                }
            }
            val updatedActive = getConversationHistory(accountUserId).map { t ->
                if (t.conversationId in cleanIds) {
                    t.copy(projectId = cleanProjectId, updatedAt = maxOf(t.updatedAt, now))
                } else {
                    t
                }
            }
            cachedThreadsByAccount[accountUserId] = updatedActive
            persistHistoryCacheForAccount(accountUserId, updatedActive)
            refreshCachedProjectThreadCounts(accountUserId)
        }
        return result
    }

    /**
     * Creates a new project (`action: "create_project"`, name 1–40 chars after trim) and optionally
     * assigns [threadIds] into the newly created project.
     */
    suspend fun createProject(
        name: String,
        threadIds: List<String> = emptyList(),
        accountUserId: String = currentAccountUserId()
    ): AgentApiResult<AgentThreadActionResponse> {
        val cleanName = name.trim().take(40)
        if (cleanName.isBlank()) {
            return AgentApiResult.HttpError(400, "INVALID_PROJECT_NAME", null, "Project name cannot be empty.")
        }
        val cleanIds = threadIds.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        val serverIds = cleanIds.filter { isServerUuid(it) }
        val result = apiClient.createProject(name = cleanName, threadIds = serverIds)
        if (result is AgentApiResult.Success) {
            val now = clockMillis()
            val nowIso = Instant.ofEpochMilli(now).toString()
            val createdProject = result.data.project ?: AgentProject(
                id = UUID.randomUUID().toString(),
                name = cleanName,
                createdAt = nowIso,
                updatedAt = nowIso,
                threadCount = cleanIds.size
            )
            val movedIds = result.data.movedThreadIds.ifEmpty { cleanIds }
            val dao = agentChatDao
            if (dao != null) {
                withContext(Dispatchers.IO) {
                    dao.upsertProject(
                        AgentProjectEntity(
                            accountUserId = accountIdOrDefault(accountUserId),
                            projectId = createdProject.id,
                            name = createdProject.name,
                            createdAt = parseTimestampMillis(0L, createdProject.createdAt).takeIf { it > 0L } ?: now,
                            updatedAt = parseTimestampMillis(0L, createdProject.updatedAt).takeIf { it > 0L } ?: now,
                            threadCount = maxOf(createdProject.threadCount, movedIds.size)
                        )
                    )
                    if (movedIds.isNotEmpty()) {
                        ensureThreadsExistInRoom(dao, accountUserId, movedIds)
                        dao.updateThreadsProjectIdForAccount(
                            accountUserId = accountUserId,
                            threadIds = movedIds,
                            projectId = createdProject.id,
                            updatedAt = now
                        )
                    }
                }
            }
            if (movedIds.isNotEmpty()) {
                val updatedActive = getConversationHistory(accountUserId).map { t ->
                    if (t.conversationId in movedIds) {
                        t.copy(projectId = createdProject.id, updatedAt = maxOf(t.updatedAt, now))
                    } else {
                        t
                    }
                }
                cachedThreadsByAccount[accountUserId] = updatedActive
                persistHistoryCacheForAccount(accountUserId, updatedActive)
            }
            val currentProjects = cachedProjectsByAccount[accountUserId].orEmpty()
                .filterNot { it.id == createdProject.id }
            cachedProjectsByAccount[accountUserId] = listOf(
                createdProject.copy(threadCount = maxOf(createdProject.threadCount, movedIds.size))
            ) + currentProjects
            refreshCachedProjectThreadCounts(accountUserId)
        }
        return result
    }

    private fun accountIdOrDefault(accountUserId: String): String =
        accountUserId.takeIf { it.isNotBlank() } ?: currentAccountUserId()

    private suspend fun ensureThreadsExistInRoom(
        dao: com.example.data.db.AgentChatDao,
        accountUserId: String,
        threadIds: Collection<String>
    ) {
        if (threadIds.isEmpty()) return
        val cachedById = (getConversationHistory(accountUserId) + cachedArchivedThreadsByAccount[accountUserId].orEmpty())
            .associateBy { it.conversationId }
        val now = clockMillis()
        threadIds.forEach { tid ->
            if (dao.getThreadByIdForAccount(accountUserId, tid) == null) {
                val cached = cachedById[tid] ?: return@forEach
                dao.upsertThread(
                    AgentThreadEntity(
                        accountUserId = accountUserId,
                        threadId = tid,
                        title = cached.title.ifBlank { "Conversation" },
                        hasServerTitle = cached.hasServerTitle,
                        subtitle = cached.subtitle,
                        isIncognito = cached.isIncognito,
                        interactionId = cached.interactionId,
                        lastRunId = cached.runId,
                        createdAt = cached.createdAt.takeIf { it > 0L } ?: cached.updatedAt.takeIf { it > 0L } ?: now,
                        updatedAt = cached.updatedAt.takeIf { it > 0L } ?: now,
                        lastSyncedAt = 0L,
                        hasMoreHistory = false,
                        nextCursorBeforeCreatedAt = null,
                        nextCursorBeforeId = null,
                        elapsedSeconds = cached.elapsedSeconds,
                        lastStructuredResponseJson = null,
                        archivedAt = cached.archivedAt,
                        pinnedAt = cached.pinnedAt,
                        projectId = cached.projectId
                    )
                )
            }
        }
    }

    private suspend fun refreshCachedProjectThreadCounts(accountUserId: String = currentAccountUserId()) {
        val activeThreads = loadAllThreadsFromRoom(accountUserId)
        val countByProject = activeThreads
            .filter { !it.isArchived && !it.projectId.isNullOrBlank() }
            .groupingBy { it.projectId!! }
            .eachCount()
        val dao = agentChatDao
        if (dao != null) {
            withContext(Dispatchers.IO) {
                val existing = dao.getProjectsForAccount(accountUserId)
                if (existing.isNotEmpty()) {
                    val updated = existing.map { entity ->
                        val localCount = countByProject[entity.projectId] ?: 0
                        entity.copy(threadCount = localCount)
                    }
                    dao.upsertProjects(updated)
                }
            }
        }
        cachedProjectsByAccount[accountUserId]?.let { projects ->
            cachedProjectsByAccount[accountUserId] = projects.map { proj ->
                val localCount = countByProject[proj.id] ?: 0
                proj.copy(threadCount = localCount)
            }
        }
    }

    /**
     * Soft-deletes a thread on the backend (`action: "delete_thread", confirm: true`)
     * and deletes it from Room + local cache.
     */
    suspend fun deleteThread(
        threadId: String,
        accountUserId: String = currentAccountUserId()
    ): AgentApiResult<AgentThreadActionResponse> {
        if (threadId.isBlank()) {
            return AgentApiResult.HttpError(400, "INVALID_THREAD_ID", null, "Invalid chat ID.")
        }
        val result = if (isServerUuid(threadId)) {
            apiClient.deleteThread(threadId = threadId, confirm = true)
        } else {
            AgentApiResult.Success(AgentThreadActionResponse(ok = true, threadId = threadId, deleted = true))
        }
        if (result is AgentApiResult.Success ||
            (result is AgentApiResult.HttpError && result.httpCode == 404)
        ) {
            val wasArchived = cachedArchivedThreadsByAccount[accountUserId].orEmpty().any { it.conversationId == threadId }
            withContext(Dispatchers.IO) {
                agentChatDao?.let { dao ->
                    dao.deleteMessagesForThreadForAccount(accountUserId, threadId)
                    dao.deleteActiveRunsForThread(accountUserId, threadId)
                    dao.deleteThreadForAccount(accountUserId, threadId)
                }
            }
            val updatedCache = getConversationHistory(accountUserId).filterNot { it.conversationId == threadId }
            cachedThreadsByAccount[accountUserId] = updatedCache
            persistHistoryCacheForAccount(accountUserId, updatedCache)
            cachedArchivedThreadsByAccount[accountUserId]?.let { archived ->
                cachedArchivedThreadsByAccount[accountUserId] = archived.filterNot { it.conversationId == threadId }
            }
            if (wasArchived) {
                cachedServerArchivedCountByAccount[accountUserId]?.let { prevCount ->
                    cachedServerArchivedCountByAccount[accountUserId] = (prevCount - 1).coerceAtLeast(0)
                }
            }
            refreshCachedProjectThreadCounts(accountUserId)
            if (result !is AgentApiResult.Success) {
                return AgentApiResult.Success(
                    AgentThreadActionResponse(ok = true, threadId = threadId, deleted = true)
                )
            }
        }
        return result
    }

    /**
     * Bulk soft-deletes multiple threads (`action: "delete_threads", confirm: true`)
     * and removes only the confirmed deleted IDs from Room + local cache.
     */
    suspend fun deleteThreads(
        threadIds: List<String>,
        accountUserId: String = currentAccountUserId()
    ): AgentApiResult<AgentThreadActionResponse> {
        val cleanIds = threadIds.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        if (cleanIds.isEmpty()) {
            return AgentApiResult.HttpError(400, "INVALID_THREAD_ID", null, "No chats selected to delete.")
        }
        if (cleanIds.size == 1) {
            return deleteThread(cleanIds.first(), accountUserId)
        }
        val serverIds = cleanIds.filter { isServerUuid(it) }
        val localOnlyIds = cleanIds.filterNot { isServerUuid(it) }
        val result = if (serverIds.isNotEmpty()) {
            apiClient.deleteThreads(threadIds = serverIds, confirm = true)
        } else {
            AgentApiResult.Success(
                AgentThreadActionResponse(
                    ok = true,
                    action = "delete_threads",
                    deleted = true,
                    deletedIds = localOnlyIds
                )
            )
        }
        if (result is AgentApiResult.Success) {
            val confirmedDeletedIds = (result.data.deletedIds.ifEmpty { serverIds } + localOnlyIds).distinct()
            val archivedBefore = cachedArchivedThreadsByAccount[accountUserId].orEmpty()
            val deletedArchivedCount = archivedBefore.count { it.conversationId in confirmedDeletedIds }
            withContext(Dispatchers.IO) {
                agentChatDao?.let { dao ->
                    confirmedDeletedIds.forEach { id ->
                        dao.deleteMessagesForThreadForAccount(accountUserId, id)
                        dao.deleteActiveRunsForThread(accountUserId, id)
                    }
                    dao.deleteThreadsForAccount(accountUserId, confirmedDeletedIds)
                }
            }
            val updatedCache = getConversationHistory(accountUserId)
                .filterNot { it.conversationId in confirmedDeletedIds }
            cachedThreadsByAccount[accountUserId] = updatedCache
            persistHistoryCacheForAccount(accountUserId, updatedCache)
            cachedArchivedThreadsByAccount[accountUserId] = archivedBefore
                .filterNot { it.conversationId in confirmedDeletedIds }
            if (deletedArchivedCount > 0) {
                cachedServerArchivedCountByAccount[accountUserId]?.let { prevCount ->
                    cachedServerArchivedCountByAccount[accountUserId] = (prevCount - deletedArchivedCount).coerceAtLeast(0)
                }
            }
            refreshCachedProjectThreadCounts(accountUserId)
        }
        return result
    }

    /**
     * Builds a safe plain-text export of a conversation for Android's native `Intent.ACTION_SEND` Sharesheet.
     * Excludes hidden/failed/cancelled messages, private attachment storage paths, tokens, and internal IDs.
     */
    suspend fun buildShareableConversationText(
        threadId: String,
        accountUserId: String = currentAccountUserId()
    ): String? {
        val cleanId = threadId.trim()
        if (cleanId.isBlank()) return null
        val snapshot = loadThreadFromRoom(cleanId, accountUserId)
        val thread = snapshot?.thread
            ?: getConversationThread(cleanId, accountUserId)
            ?: cachedArchivedThreadsByAccount[accountUserId]?.firstOrNull { it.conversationId == cleanId }
            ?: return null

        val visibleMessages = thread.messages.filter { msg ->
            val st = msg.effectiveStatus
            st != "failed" && st != "cancelled" && (
                msg.content.isNotBlank() ||
                    !msg.effectiveStructuredResponse?.summaryText.isNullOrBlank() ||
                    msg.effectiveStructuredResponse?.blocks.orEmpty().isNotEmpty()
                )
        }

        val sb = StringBuilder()
        val safeTitle = thread.title.trim().ifBlank { "Conversation" }
        sb.append(safeTitle).append("\n")

        if (visibleMessages.isEmpty()) {
            val preview = thread.subtitle.trim()
            if (preview.isNotEmpty()) {
                sb.append("\n").append(preview)
            }
            return sb.toString().trim()
        }

        visibleMessages.forEach { msg ->
            val speaker = if (msg.role.equals("user", ignoreCase = true)) "You" else "DexCalc AI"
            val body = msg.content.trim().ifBlank {
                val structured = msg.effectiveStructuredResponse
                structured?.summaryText?.trim()?.takeIf { it.isNotEmpty() }
                    ?: structured?.blocks.orEmpty().mapNotNull { b ->
                        b.text?.trim()?.takeIf { it.isNotEmpty() }
                            ?: b.markdown?.trim()?.takeIf { it.isNotEmpty() }
                            ?: b.body?.trim()?.takeIf { it.isNotEmpty() }
                    }.joinToString("\n\n")
            }
            if (body.isNotBlank()) {
                sb.append("\n").append(speaker).append(":\n").append(body).append("\n")
            }
        }
        return sb.toString().trim()
    }

    /**
     * Lists persisted artifacts from `GET /api/v1/agent/artifacts/list`.
     */
    suspend fun listArtifacts(
        limit: Int = 30,
        beforeCreatedAt: String? = null,
        beforeId: String? = null
    ): AgentApiResult<AgentArtifactListResponse> =
        apiClient.listArtifacts(limit = limit, beforeCreatedAt = beforeCreatedAt, beforeId = beforeId)

    /**
     * Requests a backend typed preview (`POST /api/v1/agent/artifacts/typed-preview`)
     * for the full-screen artifact viewer.
     */
    suspend fun fetchArtifactTypedPreview(
        artifactId: String,
        threadId: String? = null,
        sheetName: String? = null,
        offset: Int? = null,
        limit: Int? = null
    ): AgentApiResult<AgentArtifactTypedPreviewResponse> =
        apiClient.getArtifactTypedPreview(
            AgentArtifactTypedPreviewRequest(
                artifactId = artifactId,
                threadId = sanitizeServerConversationId(threadId),
                sheetName = sheetName,
                offset = offset,
                limit = limit
            )
        )

    /**
     * Renames a persisted artifact on the backend and in Room (`agent_artifacts`).
     */
    suspend fun renameArtifact(
        artifactId: String,
        title: String,
        accountUserId: String = currentAccountUserId()
    ): AgentApiResult<AgentArtifactRenameResponse> {
        val cleanTitle = title.trim().take(120)
        if (artifactId.isBlank() || cleanTitle.isBlank()) {
            return AgentApiResult.HttpError(400, "INVALID_TITLE", null, "Artifact title cannot be empty.")
        }
        val result = apiClient.renameArtifact(artifactId = artifactId, title = cleanTitle)
        if (result is AgentApiResult.Success) {
            val resolved = result.data.title?.takeIf { it.isNotBlank() } ?: cleanTitle
            withContext(Dispatchers.IO) {
                agentChatDao?.updateArtifactTitleForAccount(accountUserId, artifactId, resolved)
            }
        }
        return result
    }

    /**
     * Soft-deletes an artifact on the backend (`confirm: true`) and removes it from Room.
     */
    suspend fun deleteArtifact(
        artifactId: String,
        accountUserId: String = currentAccountUserId()
    ): AgentApiResult<AgentArtifactDeleteResponse> {
        if (artifactId.isBlank()) {
            return AgentApiResult.HttpError(400, "INVALID_ARTIFACT_ID", null, "Invalid artifact ID.")
        }
        val result = apiClient.deleteArtifact(artifactId = artifactId, confirm = true)
        if (result is AgentApiResult.Success ||
            (result is AgentApiResult.HttpError && result.httpCode == 404)
        ) {
            withContext(Dispatchers.IO) {
                agentChatDao?.deleteArtifactForAccount(accountUserId, artifactId)
            }
            if (result !is AgentApiResult.Success) {
                return AgentApiResult.Success(
                    AgentArtifactDeleteResponse(ok = true, artifactId = artifactId, deleted = true)
                )
            }
        }
        return result
    }

    private fun isServerUuid(value: String?): Boolean {
        val clean = value?.trim()?.takeIf { it.isNotEmpty() } ?: return false
        return runCatching { UUID.fromString(clean) }.isSuccess
    }

    private suspend fun mergeServerThreadMetadataIntoRoom(
        accountUserId: String,
        serverThreads: List<AgentThreadMetadata>,
        syncedAt: Long
    ): List<AgentConversationThread> {
        val dao = agentChatDao
        if (dao != null) {
            return withContext(Dispatchers.IO) {
                val upserts = serverThreads.mapNotNull { meta ->
                    val threadId = meta.effectiveId?.trim()?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                    if (meta.effectiveIsIncognito) return@mapNotNull null
                    val prev = dao.getThreadByIdForAccount(accountUserId, threadId)
                    val serverTitle = meta.effectiveTitle
                    val resolvedTitle = when {
                        !serverTitle.isNullOrBlank() -> serverTitle
                        prev != null && prev.hasServerTitle && prev.title.isNotBlank() -> prev.title
                        prev != null && prev.title.isNotBlank() -> prev.title
                        else -> "Conversation"
                    }
                    val resolvedHasServerTitle = !serverTitle.isNullOrBlank() || (prev?.hasServerTitle == true)
                    val parsedUpdatedAt = parseTimestampMillis(
                        meta.effectiveActivityTimestamp,
                        meta.effectiveActivityTimestampIso
                    ).takeIf { it > 0L }
                        ?: prev?.updatedAt
                        ?: syncedAt
                    val parsedCreatedAt = parseTimestampMillis(meta.createdAt, meta.createdAtIso)
                        .takeIf { it > 0L }
                        ?: prev?.createdAt
                        ?: parsedUpdatedAt
                    val parsedArchivedAt = parseNullableTimestampMillis(meta.archivedAt, meta.archivedAtIso)
                    val parsedPinnedAt = if (parsedArchivedAt != null) {
                        null
                    } else {
                        parseNullableTimestampMillis(meta.pinnedAt, meta.pinnedAtIso)
                    }
                    val resolvedProjectId = meta.effectiveProjectId
                    AgentThreadEntity(
                        accountUserId = accountUserId,
                        threadId = threadId,
                        title = resolvedTitle,
                        hasServerTitle = resolvedHasServerTitle,
                        subtitle = meta.subtitle?.takeIf { it.isNotBlank() } ?: prev?.subtitle ?: "",
                        isIncognito = false,
                        interactionId = meta.lastInteractionId ?: prev?.interactionId,
                        lastRunId = meta.activeRunId ?: prev?.lastRunId,
                        createdAt = parsedCreatedAt,
                        updatedAt = maxOf(parsedUpdatedAt, prev?.updatedAt ?: 0L),
                        lastSyncedAt = prev?.lastSyncedAt ?: 0L,
                        hasMoreHistory = prev?.hasMoreHistory ?: false,
                        nextCursorBeforeCreatedAt = prev?.nextCursorBeforeCreatedAt,
                        nextCursorBeforeId = prev?.nextCursorBeforeId,
                        elapsedSeconds = prev?.elapsedSeconds,
                        lastStructuredResponseJson = prev?.lastStructuredResponseJson,
                        archivedAt = parsedArchivedAt,
                        pinnedAt = parsedPinnedAt,
                        projectId = resolvedProjectId
                    )
                }
                if (upserts.isNotEmpty()) {
                    dao.upsertThreads(upserts)
                }
                val hydrated = dao.getAllThreadsForAccount(accountUserId).map { entity ->
                    val messages = dao.getMessagesForThreadForAccount(accountUserId, entity.threadId)
                        .map { it.toDomain() }
                    entity.toDomain(messages)
                }.sortedByDescending { it.updatedAt }
                cachedThreadsByAccount[accountUserId] = hydrated
                persistHistoryCacheForAccount(accountUserId, hydrated)
                hydrated
            }
        }

        // Non-Room fallback (in-memory + account-scoped SharedPreferences)
        val existingActiveById = getConversationHistory(accountUserId).associateBy { it.conversationId }.toMutableMap()
        val existingArchivedById = cachedArchivedThreadsByAccount[accountUserId].orEmpty()
            .associateBy { it.conversationId }
            .toMutableMap()
        serverThreads.forEach { meta ->
            val threadId = meta.effectiveId?.trim()?.takeIf { it.isNotBlank() } ?: return@forEach
            if (meta.effectiveIsIncognito) return@forEach
            val prev = existingActiveById[threadId] ?: existingArchivedById[threadId]
            val serverTitle = meta.effectiveTitle
            val resolvedTitle = serverTitle
                ?: prev?.title?.takeIf { it.isNotBlank() }
                ?: "Conversation"
            val updatedAt = parseTimestampMillis(
                meta.effectiveActivityTimestamp,
                meta.effectiveActivityTimestampIso
            ).takeIf { it > 0L }
                ?: prev?.updatedAt
                ?: syncedAt
            val createdAt = parseTimestampMillis(meta.createdAt, meta.createdAtIso)
                .takeIf { it > 0L }
                ?: prev?.createdAt
                ?: updatedAt
            val parsedArchivedAt = parseNullableTimestampMillis(meta.archivedAt, meta.archivedAtIso)
            val parsedPinnedAt = if (parsedArchivedAt != null) {
                null
            } else {
                parseNullableTimestampMillis(meta.pinnedAt, meta.pinnedAtIso)
            }
            val resolvedProjectId = meta.effectiveProjectId
            val updatedThread = (prev ?: AgentConversationThread(
                conversationId = threadId,
                title = resolvedTitle,
                subtitle = meta.subtitle.orEmpty(),
                updatedAt = updatedAt,
                createdAt = createdAt
            )).copy(
                title = resolvedTitle,
                hasServerTitle = !serverTitle.isNullOrBlank() || (prev?.hasServerTitle == true),
                subtitle = meta.subtitle?.takeIf { it.isNotBlank() } ?: prev?.subtitle.orEmpty(),
                interactionId = meta.lastInteractionId ?: prev?.interactionId,
                runId = meta.activeRunId ?: prev?.runId,
                updatedAt = maxOf(updatedAt, prev?.updatedAt ?: 0L),
                createdAt = createdAt,
                isIncognito = false,
                archivedAt = parsedArchivedAt,
                pinnedAt = parsedPinnedAt,
                projectId = resolvedProjectId
            )
            if (parsedArchivedAt != null) {
                existingActiveById.remove(threadId)
                existingArchivedById[threadId] = updatedThread
            } else {
                existingArchivedById.remove(threadId)
                existingActiveById[threadId] = updatedThread
            }
        }
        val mergedActive = existingActiveById.values.filter { !it.isIncognito && !it.isArchived }.sortedByDescending { it.updatedAt }
        cachedThreadsByAccount[accountUserId] = mergedActive
        cachedArchivedThreadsByAccount[accountUserId] = existingArchivedById.values
            .filter { !it.isIncognito && it.isArchived }
            .sortedByDescending { it.archivedAt ?: it.updatedAt }
        persistHistoryCacheForAccount(accountUserId, mergedActive)
        return mergedActive
    }

    /**
     * Step 1: Reserve a signed upload URL (`POST /api/v1/agent/attachments/upload-url`).
     */
    suspend fun reserveAttachmentUploadUrl(
        threadId: String?,
        fileName: String,
        contentType: String,
        byteSize: Long
    ): AgentApiResult<AgentAttachmentUploadUrlResponse> {
        return apiClient.reserveAttachmentUploadUrl(
            AgentAttachmentUploadUrlRequest(
                threadId = threadId,
                fileName = fileName,
                contentType = contentType,
                byteSize = byteSize
            )
        )
    }

    /**
     * Step 2: Upload raw attachment bytes to the signed storage URL (`PUT <uploadUrl>`).
     */
    suspend fun uploadAttachmentBytesToSignedUrl(
        uploadUrl: String,
        bytes: ByteArray,
        contentType: String,
        headers: Map<String, String> = emptyMap(),
        method: String = "PUT"
    ): AgentApiResult<Unit> {
        return apiClient.uploadAttachmentBytesToSignedUrl(
            uploadUrl = uploadUrl,
            bytes = bytes,
            contentType = contentType,
            headers = headers,
            method = method
        )
    }

    /**
     * Step 3: Complete attachment upload (`POST /api/v1/agent/attachments/complete`).
     */
    suspend fun completeAttachmentUpload(
        attachmentId: String,
        byteSize: Long,
        sha256: String?
    ): AgentApiResult<AgentAttachmentCompleteResponse> {
        return apiClient.completeAttachmentUpload(
            AgentAttachmentCompleteRequest(
                attachmentId = attachmentId,
                byteSize = byteSize,
                sha256 = sha256
            )
        )
    }

    /**
     * Step 4 / Preview resolution: Resolve short-lived signed read URLs (`POST /api/v1/agent/attachments/resolve`).
     */
    suspend fun resolveAttachments(
        threadId: String?,
        attachmentIds: List<String>
    ): AgentApiResult<AgentAttachmentResolveResponse> {
        return apiClient.resolveAttachments(
            AgentAttachmentResolveRequest(
                threadId = threadId,
                attachmentIds = attachmentIds
            )
        )
    }

    // ========================================================================
    // V2 Artifact Resolution, Preview HTML & Single-File Source Retrieval
    // ========================================================================

    /**
     * Resolves or refreshes preview and download URLs for an artifact (`POST /api/v1/agent/artifacts/resolve`).
     * Does not start a new agent run.
     */
    suspend fun resolveArtifact(
        artifactId: String,
        threadId: String? = null
    ): AgentApiResult<AgentArtifactResolveResponse> {
        return apiClient.resolveArtifact(
            AgentArtifactResolveRequest(
                artifactId = artifactId,
                threadId = threadId
            )
        )
    }

    /**
     * Resolves an individual file's source or signed URL from an artifact (`POST /api/v1/agent/artifacts/resolve-file`).
     * Used by Website Preview's `Code` and `Copy` actions when `html` was cleared in the persisted response,
     * and by `BundleBlock` per-file actions.
     */
    suspend fun resolveArtifactFile(
        artifactId: String,
        filePath: String,
        threadId: String? = null
    ): AgentApiResult<AgentArtifactResolveFileResponse> {
        return apiClient.resolveArtifactFile(
            AgentArtifactResolveFileRequest(
                artifactId = artifactId,
                filePath = filePath,
                threadId = threadId
            )
        )
    }

    /**
     * Loads the HTML for a [AgentWebsiteBlockData] preview.
     *
     * Resolution & Expiration Refresh Flow:
     * 1. If `forceRefresh` is false and `website.previewUrl` is present, attempts to fetch HTML via `previewUrl`.
     * 2. If `previewUrl` returns an expired/unauthorized HTTP status (401, 403, 404, 410) or `forceRefresh` is true
     *    or `previewUrl` is missing while `artifactId` is present, calls `POST /api/v1/agent/artifacts/resolve`
     *    to refresh the preview URL/token without starting a new agent run, and fetches the fresh preview HTML.
     * 3. If `html` was cleared in the persisted response and preview URL is unavailable, falls back to
     *    `POST /api/v1/agent/artifacts/resolve-file` for `entryFile`.
     * 4. If `website.html` is already populated locally and no remote artifact is reachable, returns `website.html`.
     */
    suspend fun loadWebsitePreviewHtml(
        website: AgentWebsiteBlockData,
        threadId: String? = null,
        forceRefresh: Boolean = false
    ): AgentApiResult<String> {
        val artId = website.artifactId?.trim()?.takeIf { it.isNotBlank() }
        val initialPreviewUrl = website.previewUrl?.trim()?.takeIf { it.isNotBlank() }

        if (!forceRefresh && initialPreviewUrl != null) {
            val firstTry = apiClient.fetchArtifactUrlBytes(initialPreviewUrl)
            if (firstTry is AgentApiResult.Success) {
                val htmlText = firstTry.data.toString(Charsets.UTF_8)
                if (htmlText.isNotBlank()) {
                    return AgentApiResult.Success(htmlText, firstTry.wireDiagnostics)
                }
            }
            // If expired or failed and we have an artifactId, fall through to resolveArtifact refresh
            if (artId == null) {
                website.html?.takeIf { it.isNotBlank() }?.let { localHtml ->
                    return AgentApiResult.Success(localHtml)
                }
                return when (firstTry) {
                    is AgentApiResult.HttpError -> firstTry
                    is AgentApiResult.UnauthorizedSessionExpired -> firstTry
                    is AgentApiResult.NetworkError -> firstTry
                    is AgentApiResult.Success -> AgentApiResult.HttpError(
                        httpCode = 204,
                        errorCode = "EMPTY_PREVIEW_HTML",
                        errorBody = null,
                        message = "Preview HTML was empty."
                    )
                }
            }
        }

        if (artId != null) {
            val resolvedRes = resolveArtifact(artId, threadId)
            if (resolvedRes is AgentApiResult.Success) {
                val resolved = resolvedRes.data
                resolved.effectiveHtml?.let { inlineHtml ->
                    return AgentApiResult.Success(inlineHtml, resolvedRes.wireDiagnostics)
                }
                val freshPreviewUrl = resolved.effectivePreviewUrl
                val freshToken = resolved.effectivePreviewToken
                if (freshPreviewUrl != null) {
                    val secondTry = apiClient.fetchArtifactUrlBytes(freshPreviewUrl)
                    if (secondTry is AgentApiResult.Success) {
                        val htmlText = secondTry.data.toString(Charsets.UTF_8)
                        if (htmlText.isNotBlank()) {
                            return AgentApiResult.Success(htmlText, secondTry.wireDiagnostics)
                        }
                    }
                } else if (freshToken != null) {
                    val tokenTry = apiClient.getArtifactPreviewHtml(artId, freshToken)
                    if (tokenTry is AgentApiResult.Success && tokenTry.data.isNotBlank()) {
                        return tokenTry
                    }
                }
            }

            // Try resolve-file for the entry HTML file
            val fileRes = resolveArtifactFile(artId, website.effectiveEntryFileName, threadId)
            if (fileRes is AgentApiResult.Success) {
                fileRes.data.effectiveContent?.let { content ->
                    return AgentApiResult.Success(content, fileRes.wireDiagnostics)
                }
                fileRes.data.effectiveDownloadUrl?.let { dlUrl ->
                    val dlBytes = apiClient.fetchArtifactUrlBytes(dlUrl)
                    if (dlBytes is AgentApiResult.Success) {
                        return AgentApiResult.Success(
                            dlBytes.data.toString(Charsets.UTF_8),
                            dlBytes.wireDiagnostics
                        )
                    }
                }
            }

            website.html?.takeIf { it.isNotBlank() }?.let { localHtml ->
                return AgentApiResult.Success(localHtml)
            }

            return when (resolvedRes) {
                is AgentApiResult.HttpError -> resolvedRes
                is AgentApiResult.UnauthorizedSessionExpired -> resolvedRes
                is AgentApiResult.NetworkError -> resolvedRes
                is AgentApiResult.Success -> AgentApiResult.HttpError(
                    httpCode = 404,
                    errorCode = "PREVIEW_UNAVAILABLE",
                    errorBody = null,
                    message = "Unable to load website preview HTML."
                )
            }
        }

        website.html?.takeIf { it.isNotBlank() }?.let { localHtml ->
            return AgentApiResult.Success(localHtml)
        }

        return AgentApiResult.HttpError(
            httpCode = 404,
            errorCode = "MISSING_WEBSITE_SOURCE",
            errorBody = null,
            message = "No website preview URL, artifactId, or inline HTML available."
        )
    }

    /**
     * Retrieves the entry source code for Website Preview's `Code` and `Copy` actions.
     * Uses `POST /api/v1/agent/artifacts/resolve-file` with `artifactId` and `entryFile` whenever
     * `artifactId` is present (so persisted responses where `html` was cleared still retrieve the actual source),
     * falling back to `website.html` if no `artifactId` is present.
     */
    suspend fun loadWebsiteEntrySource(
        website: AgentWebsiteBlockData,
        threadId: String? = null
    ): AgentApiResult<String> {
        val artId = website.artifactId?.trim()?.takeIf { it.isNotBlank() }
        val entryPath = website.effectiveEntryFileName

        if (artId != null) {
            val fileRes = resolveArtifactFile(artId, entryPath, threadId)
            if (fileRes is AgentApiResult.Success) {
                fileRes.data.effectiveContent?.let { source ->
                    return AgentApiResult.Success(source, fileRes.wireDiagnostics)
                }
                fileRes.data.effectiveDownloadUrl?.let { signedUrl ->
                    val dlRes = apiClient.fetchArtifactUrlBytes(signedUrl)
                    if (dlRes is AgentApiResult.Success) {
                        return AgentApiResult.Success(
                            dlRes.data.toString(Charsets.UTF_8),
                            dlRes.wireDiagnostics
                        )
                    }
                }
            }
            // If html was present locally, return it as fallback; otherwise return the error/preview HTML
            website.html?.takeIf { it.isNotBlank() }?.let { localHtml ->
                return AgentApiResult.Success(localHtml)
            }
            val previewFallback = loadWebsitePreviewHtml(website, threadId = threadId, forceRefresh = false)
            if (previewFallback is AgentApiResult.Success) {
                return previewFallback
            }
            return when (fileRes) {
                is AgentApiResult.HttpError -> fileRes
                is AgentApiResult.UnauthorizedSessionExpired -> fileRes
                is AgentApiResult.NetworkError -> fileRes
                is AgentApiResult.Success -> AgentApiResult.HttpError(
                    httpCode = 404,
                    errorCode = "EMPTY_FILE_SOURCE",
                    errorBody = null,
                    message = "File source content was empty."
                )
            }
        }

        website.html?.takeIf { it.isNotBlank() }?.let { localHtml ->
            return AgentApiResult.Success(localHtml)
        }
        return loadWebsitePreviewHtml(website, threadId = threadId, forceRefresh = false)
    }

    /**
     * Downloads raw artifact bytes (for `DownloadBlock`, `BundleBlock` ZIP download, or `WebsiteBlock` download).
     * Automatically refreshes expired `downloadUrl` links via `POST /api/v1/agent/artifacts/resolve`.
     */
    suspend fun downloadArtifactBytes(
        artifactId: String?,
        downloadUrl: String?,
        threadId: String? = null,
        fallbackHtml: String? = null
    ): AgentApiResult<ByteArray> {
        val cleanArtId = artifactId?.trim()?.takeIf { it.isNotBlank() }
        val cleanUrl = downloadUrl?.trim()?.takeIf { it.isNotBlank() }

        if (cleanUrl != null) {
            val firstTry = apiClient.fetchArtifactUrlBytes(cleanUrl)
            if (firstTry is AgentApiResult.Success && firstTry.data.isNotEmpty()) {
                return firstTry
            }
            if (cleanArtId == null) {
                fallbackHtml?.takeIf { it.isNotBlank() }?.let { html ->
                    return AgentApiResult.Success(html.toByteArray(Charsets.UTF_8))
                }
                return firstTry
            }
        }

        if (cleanArtId != null) {
            val resolvedRes = resolveArtifact(cleanArtId, threadId)
            if (resolvedRes is AgentApiResult.Success) {
                val freshUrl = resolvedRes.data.effectiveDownloadUrl
                if (freshUrl != null) {
                    val secondTry = apiClient.fetchArtifactUrlBytes(freshUrl)
                    if (secondTry is AgentApiResult.Success && secondTry.data.isNotEmpty()) {
                        return secondTry
                    }
                }
                resolvedRes.data.effectiveHtml?.let { inlineHtml ->
                    return AgentApiResult.Success(
                        inlineHtml.toByteArray(Charsets.UTF_8),
                        resolvedRes.wireDiagnostics
                    )
                }
            }
            fallbackHtml?.takeIf { it.isNotBlank() }?.let { html ->
                return AgentApiResult.Success(html.toByteArray(Charsets.UTF_8))
            }
            return when (resolvedRes) {
                is AgentApiResult.HttpError -> resolvedRes
                is AgentApiResult.UnauthorizedSessionExpired -> resolvedRes
                is AgentApiResult.NetworkError -> resolvedRes
                is AgentApiResult.Success -> AgentApiResult.HttpError(
                    httpCode = 404,
                    errorCode = "DOWNLOAD_URL_UNAVAILABLE",
                    errorBody = null,
                    message = "Artifact download link could not be resolved."
                )
            }
        }

        fallbackHtml?.takeIf { it.isNotBlank() }?.let { html ->
            return AgentApiResult.Success(html.toByteArray(Charsets.UTF_8))
        }

        return AgentApiResult.HttpError(
            httpCode = 404,
            errorCode = "MISSING_ARTIFACT_DOWNLOAD",
            errorBody = null,
            message = "No download URL or artifactId available."
        )
    }

    /**
     * Downloads or resolves an individual file from a `BundleBlock` via `POST /api/v1/agent/artifacts/resolve-file`.
     */
    suspend fun downloadSingleBundleFileBytes(
        artifactId: String?,
        filePath: String,
        inlineContentFallback: String? = null,
        threadId: String? = null
    ): AgentApiResult<ByteArray> {
        val cleanArtId = artifactId?.trim()?.takeIf { it.isNotBlank() }
        if (cleanArtId != null) {
            val res = resolveArtifactFile(cleanArtId, filePath, threadId)
            if (res is AgentApiResult.Success) {
                res.data.effectiveContent?.let { text ->
                    return AgentApiResult.Success(text.toByteArray(Charsets.UTF_8), res.wireDiagnostics)
                }
                res.data.effectiveDownloadUrl?.let { dlUrl ->
                    val dlBytes = apiClient.fetchArtifactUrlBytes(dlUrl)
                    if (dlBytes is AgentApiResult.Success) {
                        return dlBytes
                    }
                }
            }
            inlineContentFallback?.takeIf { it.isNotEmpty() }?.let { text ->
                return AgentApiResult.Success(text.toByteArray(Charsets.UTF_8))
            }
            return when (res) {
                is AgentApiResult.HttpError -> res
                is AgentApiResult.UnauthorizedSessionExpired -> res
                is AgentApiResult.NetworkError -> res
                is AgentApiResult.Success -> AgentApiResult.HttpError(
                    httpCode = 404,
                    errorCode = "FILE_CONTENT_UNAVAILABLE",
                    errorBody = null,
                    message = "Unable to retrieve file '$filePath'."
                )
            }
        }

        inlineContentFallback?.takeIf { it.isNotEmpty() }?.let { text ->
            return AgentApiResult.Success(text.toByteArray(Charsets.UTF_8))
        }

        return AgentApiResult.HttpError(
            httpCode = 404,
            errorCode = "MISSING_ARTIFACT_ID",
            errorBody = null,
            message = "Artifact ID is required to resolve file '$filePath'."
        )
    }

    /**
     * Resolves a fresh, short-lived HTTPS website preview URL on demand via `POST /api/v1/agent/artifacts/resolve`.
     * Never relies on previously cached/expiring preview URLs when `artifactId` is present, and never
     * reconstructs preview HTML from `files[].content` or base64 data URIs.
     */
    suspend fun resolveWebsitePreview(
        website: AgentWebsiteBlockData,
        threadId: String? = null
    ): AgentApiResult<ResolvedWebsitePreview> {
        val artId = website.artifactId?.trim()?.takeIf { it.isNotBlank() }
        if (artId != null) {
            val resolvedRes = try {
                resolveArtifact(artId, threadId)
            } catch (_: UnsupportedOperationException) {
                // Backward compatibility for legacy unit tests that mock getArtifactPreview without resolveArtifact
                return when (val legacy = loadWebsitePreviewHtml(website, threadId = threadId, forceRefresh = false)) {
                    is AgentApiResult.Success -> AgentApiResult.Success(
                        ResolvedWebsitePreview(
                            previewUrl = null,
                            inlineHtmlFallback = legacy.data,
                            artifactId = artId
                        ),
                        legacy.wireDiagnostics
                    )
                    is AgentApiResult.HttpError -> legacy
                    is AgentApiResult.UnauthorizedSessionExpired -> legacy
                    is AgentApiResult.NetworkError -> legacy
                }
            }

            return when (resolvedRes) {
                is AgentApiResult.Success -> {
                    val data = resolvedRes.data
                    val rawPreviewUrl = data.effectivePreviewUrl
                        ?: data.effectivePreviewToken?.let { tok ->
                            "api/v1/agent/artifacts/preview?artifactId=$artId&token=$tok"
                        }
                    val absolutePreviewUrl = rawPreviewUrl?.let { apiClient.resolveAbsoluteUrl(it) }
                        ?.takeIf { it.isNotBlank() }
                    val inlineHtml = data.effectiveHtml
                    if (absolutePreviewUrl != null || inlineHtml != null) {
                        AgentApiResult.Success(
                            ResolvedWebsitePreview(
                                previewUrl = absolutePreviewUrl,
                                inlineHtmlFallback = inlineHtml,
                                artifactId = artId,
                                expiresInSeconds = data.expiresInSeconds ?: data.artifact?.expiresInSeconds
                            ),
                            resolvedRes.wireDiagnostics
                        )
                    } else {
                        AgentApiResult.HttpError(
                            httpCode = 404,
                            errorCode = "PREVIEW_URL_MISSING",
                            errorBody = null,
                            message = "Backend did not return a preview URL for artifact $artId.",
                            wireDiagnostics = resolvedRes.wireDiagnostics
                        )
                    }
                }
                is AgentApiResult.HttpError -> resolvedRes
                is AgentApiResult.UnauthorizedSessionExpired -> resolvedRes
                is AgentApiResult.NetworkError -> resolvedRes
            }
        }

        val directPreviewUrl = website.previewUrl?.trim()?.takeIf { it.isNotBlank() }
            ?.let { apiClient.resolveAbsoluteUrl(it) }
        if (!directPreviewUrl.isNullOrBlank()) {
            return AgentApiResult.Success(
                ResolvedWebsitePreview(
                    previewUrl = directPreviewUrl,
                    inlineHtmlFallback = website.html?.takeIf { it.isNotBlank() },
                    artifactId = null
                )
            )
        }

        website.html?.takeIf { it.isNotBlank() }?.let { localHtml ->
            return AgentApiResult.Success(
                ResolvedWebsitePreview(
                    previewUrl = null,
                    inlineHtmlFallback = localHtml,
                    artifactId = null
                )
            )
        }

        return AgentApiResult.HttpError(
            httpCode = 404,
            errorCode = "MISSING_WEBSITE_SOURCE",
            errorBody = null,
            message = "No artifactId or preview URL available for this website."
        )
    }

    /**
     * Downloads the complete website source ZIP archive for a [AgentWebsiteBlockData].
     * Always resolves a fresh `downloadUrl` via `POST /api/v1/agent/artifacts/resolve` first when
     * `artifactId` is present, saves with MIME `application/zip` and `<sanitized-title>-source.zip`,
     * and never substitutes `entryFile` (`index.html`) as the default website download.
     */
    suspend fun downloadWebsiteSourceZip(
        website: AgentWebsiteBlockData,
        threadId: String? = null
    ): AgentApiResult<ResolvedArtifactDownload> {
        val targetFileName = buildWebsiteSourceZipFileName(website.title)
        val artId = website.artifactId?.trim()?.takeIf { it.isNotBlank() }

        if (artId != null) {
            val resolvedRes = resolveArtifact(artId, threadId)
            when (resolvedRes) {
                is AgentApiResult.Success -> {
                    val freshDownloadUrl = resolvedRes.data.effectiveDownloadUrl
                        ?.let { apiClient.resolveAbsoluteUrl(it) }
                        ?.takeIf { it.isNotBlank() }
                        ?: return AgentApiResult.HttpError(
                            httpCode = 404,
                            errorCode = "DOWNLOAD_URL_UNAVAILABLE",
                            errorBody = null,
                            message = "Website source archive download URL was not provided by backend.",
                            wireDiagnostics = resolvedRes.wireDiagnostics
                        )
                    return when (val bytesRes = apiClient.fetchArtifactUrlBytes(freshDownloadUrl)) {
                        is AgentApiResult.Success -> {
                            if (bytesRes.data.isEmpty()) {
                                AgentApiResult.HttpError(
                                    httpCode = 204,
                                    errorCode = "EMPTY_ARCHIVE",
                                    errorBody = null,
                                    message = "Downloaded website source archive was empty.",
                                    wireDiagnostics = bytesRes.wireDiagnostics
                                )
                            } else {
                                AgentApiResult.Success(
                                    ResolvedArtifactDownload(
                                        bytes = bytesRes.data,
                                        fileName = targetFileName,
                                        mimeType = "application/zip",
                                        resolvedUrl = freshDownloadUrl
                                    ),
                                    bytesRes.wireDiagnostics
                                )
                            }
                        }
                        is AgentApiResult.HttpError -> bytesRes
                        is AgentApiResult.UnauthorizedSessionExpired -> bytesRes
                        is AgentApiResult.NetworkError -> bytesRes
                    }
                }
                is AgentApiResult.HttpError -> return resolvedRes
                is AgentApiResult.UnauthorizedSessionExpired -> return resolvedRes
                is AgentApiResult.NetworkError -> return resolvedRes
            }
        }

        val fallbackUrl = website.downloadUrl?.trim()?.takeIf { it.isNotBlank() }
            ?.let { apiClient.resolveAbsoluteUrl(it) }
        if (!fallbackUrl.isNullOrBlank()) {
            return when (val bytesRes = apiClient.fetchArtifactUrlBytes(fallbackUrl)) {
                is AgentApiResult.Success -> AgentApiResult.Success(
                    ResolvedArtifactDownload(
                        bytes = bytesRes.data,
                        fileName = targetFileName,
                        mimeType = "application/zip",
                        resolvedUrl = fallbackUrl
                    ),
                    bytesRes.wireDiagnostics
                )
                is AgentApiResult.HttpError -> bytesRes
                is AgentApiResult.UnauthorizedSessionExpired -> bytesRes
                is AgentApiResult.NetworkError -> bytesRes
            }
        }

        return AgentApiResult.HttpError(
            httpCode = 404,
            errorCode = "MISSING_ARTIFACT_DOWNLOAD",
            errorBody = null,
            message = "No artifactId or archive downloadUrl available for this website."
        )
    }

    /**
     * Resolves and downloads a `type = "download"` / `file_artifact` payload (including binary PDFs).
     *
     * Supports BOTH backend delivery shapes:
     * 1. **Materialized artifact (`artifactId`)**: Always resolves a fresh signed `downloadUrl` via
     *    `POST /api/v1/agent/artifacts/resolve`, then fetches the real binary bytes.
     * 2. **Inline Base64 payload (`encoding = "base64"`)**: Decodes Base64 to genuine binary bytes
     *    (e.g. `%PDF-...`), NEVER writing raw Base64 text into a `.pdf` file.
     * 3. **Direct signed `downloadUrl`**: Fetches binary bytes directly when no `artifactId` is set.
     *
     * For PDF downloads (`application/pdf` or `.pdf` filename), validates the `%PDF-` binary header
     * so plain text or corrupted payloads are never saved as fake `.pdf` files.
     */
    suspend fun downloadDownloadBlockArtifact(
        download: AgentDownloadBlockData,
        threadId: String? = null
    ): AgentApiResult<ResolvedArtifactDownload> {
        val artId = download.artifactId?.trim()?.takeIf { it.isNotBlank() }
        val defaultFileName = download.effectiveDownloadFileName
        val defaultMimeType = if (download.isPdf) "application/pdf" else download.effectiveMimeType

        fun validateAndWrap(
            bytes: ByteArray,
            fileName: String,
            mimeType: String,
            resolvedUrl: String? = null,
            diagnostics: com.example.agent.network.AgentWireDiagnostics = com.example.agent.network.AgentWireDiagnostics(httpCode = 200)
        ): AgentApiResult<ResolvedArtifactDownload> {
            val expectsPdf = download.isPdf ||
                mimeType.equals("application/pdf", ignoreCase = true) ||
                fileName.endsWith(".pdf", ignoreCase = true)
            val finalFileName = if (expectsPdf && !fileName.endsWith(".pdf", ignoreCase = true)) {
                "$fileName.pdf"
            } else {
                fileName
            }
            val finalMime = if (expectsPdf) "application/pdf" else mimeType
            if (bytes.isEmpty()) {
                return AgentApiResult.HttpError(
                    httpCode = 204,
                    errorCode = "EMPTY_DOWNLOAD_PAYLOAD",
                    errorBody = null,
                    message = "Downloaded file payload was empty.",
                    wireDiagnostics = diagnostics
                )
            }
            if (expectsPdf && !isValidPdfBytes(bytes)) {
                return AgentApiResult.HttpError(
                    httpCode = 422,
                    errorCode = "INVALID_PDF_PAYLOAD",
                    errorBody = null,
                    message = "Downloaded PDF file did not contain valid binary PDF data.",
                    wireDiagnostics = diagnostics
                )
            }
            return AgentApiResult.Success(
                ResolvedArtifactDownload(
                    bytes = bytes,
                    fileName = finalFileName,
                    mimeType = finalMime,
                    resolvedUrl = resolvedUrl
                ),
                diagnostics
            )
        }

        fun decodeInlineContent(
            rawContent: String,
            encoding: String?,
            fileName: String,
            mimeType: String,
            diagnostics: com.example.agent.network.AgentWireDiagnostics = com.example.agent.network.AgentWireDiagnostics(httpCode = 200)
        ): AgentApiResult<ResolvedArtifactDownload> {
            val isB64 = encoding?.trim()?.equals("base64", ignoreCase = true) == true ||
                download.isBase64Encoded
            val expectsPdf = download.isPdf ||
                mimeType.equals("application/pdf", ignoreCase = true) ||
                fileName.endsWith(".pdf", ignoreCase = true)

            val bytes = when {
                isB64 -> decodeBase64Payload(rawContent)
                    ?: return AgentApiResult.HttpError(
                        httpCode = 422,
                        errorCode = "INVALID_BASE64_PAYLOAD",
                        errorBody = null,
                        message = "Unable to decode Base64 file payload.",
                        wireDiagnostics = diagnostics
                    )
                expectsPdf -> {
                    val utf8 = rawContent.toByteArray(Charsets.UTF_8)
                    if (isValidPdfBytes(utf8)) {
                        utf8
                    } else {
                        // Some backend payloads omit explicit `encoding: "base64"` while still sending base64 PDF
                        val maybeDecoded = decodeBase64Payload(rawContent)
                        if (maybeDecoded != null && isValidPdfBytes(maybeDecoded)) {
                            maybeDecoded
                        } else {
                            return AgentApiResult.HttpError(
                                httpCode = 422,
                                errorCode = "INVALID_PDF_PAYLOAD",
                                errorBody = null,
                                message = "PDF download content is plain text rather than a valid PDF binary.",
                                wireDiagnostics = diagnostics
                            )
                        }
                    }
                }
                else -> rawContent.toByteArray(Charsets.UTF_8)
            }
            return validateAndWrap(bytes, fileName, mimeType, resolvedUrl = null, diagnostics = diagnostics)
        }

        // 1. Materialized artifact: always resolve a fresh signed downloadUrl via /artifacts/resolve
        if (artId != null) {
            val resolvedRes = resolveArtifact(artId, threadId)
            when (resolvedRes) {
                is AgentApiResult.Success -> {
                    val data = resolvedRes.data
                    val resolvedMime = data.effectiveMimeType ?: defaultMimeType
                    val resolvedName = data.effectiveFileName ?: defaultFileName
                    val freshUrl = data.effectiveDownloadUrl
                        ?.let { apiClient.resolveAbsoluteUrl(it) }
                        ?.takeIf { it.isNotBlank() }
                    if (freshUrl != null) {
                        return when (val bytesRes = apiClient.fetchArtifactUrlBytes(freshUrl)) {
                            is AgentApiResult.Success -> validateAndWrap(
                                bytes = bytesRes.data,
                                fileName = resolvedName,
                                mimeType = resolvedMime,
                                resolvedUrl = freshUrl,
                                diagnostics = bytesRes.wireDiagnostics
                            )
                            is AgentApiResult.HttpError -> bytesRes
                            is AgentApiResult.UnauthorizedSessionExpired -> bytesRes
                            is AgentApiResult.NetworkError -> bytesRes
                        }
                    }
                    data.effectiveContent?.let { inline ->
                        return decodeInlineContent(
                            rawContent = inline,
                            encoding = data.effectiveEncoding,
                            fileName = resolvedName,
                            mimeType = resolvedMime,
                            diagnostics = resolvedRes.wireDiagnostics
                        )
                    }
                }
                is AgentApiResult.HttpError -> {
                    // Fall through to inline content if available; otherwise surface error
                    if (download.content.isNullOrBlank()) return resolvedRes
                }
                is AgentApiResult.UnauthorizedSessionExpired -> return resolvedRes
                is AgentApiResult.NetworkError -> {
                    if (download.content.isNullOrBlank()) return resolvedRes
                }
            }
        }

        // 2. Direct signed downloadUrl (when no artifactId or resolve returned no URL)
        val directUrl = download.effectiveDownloadUrl?.trim()?.takeIf { it.isNotBlank() }
            ?.let { apiClient.resolveAbsoluteUrl(it) }
        if (!directUrl.isNullOrBlank()) {
            val fetched = apiClient.fetchArtifactUrlBytes(directUrl)
            when (fetched) {
                is AgentApiResult.Success -> return validateAndWrap(
                    bytes = fetched.data,
                    fileName = defaultFileName,
                    mimeType = defaultMimeType,
                    resolvedUrl = directUrl,
                    diagnostics = fetched.wireDiagnostics
                )
                is AgentApiResult.HttpError -> if (download.content.isNullOrBlank()) return fetched
                is AgentApiResult.UnauthorizedSessionExpired -> return fetched
                is AgentApiResult.NetworkError -> if (download.content.isNullOrBlank()) return fetched
            }
        }

        // 3. Inline payload (base64 PDF or UTF-8 text/CSV/etc.)
        val inlineContent = download.content?.takeIf { it.isNotEmpty() }
        if (inlineContent != null) {
            return decodeInlineContent(
                rawContent = inlineContent,
                encoding = download.encoding,
                fileName = defaultFileName,
                mimeType = defaultMimeType
            )
        }

        return AgentApiResult.HttpError(
            httpCode = 404,
            errorCode = "MISSING_ARTIFACT_DOWNLOAD",
            errorBody = null,
            message = "No artifactId, downloadUrl, or inline payload available for '$defaultFileName'."
        )
    }

    /**
     * Resolves and downloads an individual artifact file via `POST /api/v1/agent/artifacts/resolve-file`,
     * preserving the actual content type and filename returned by the backend.
     */
    suspend fun downloadIndividualArtifactFile(
        artifactId: String?,
        filePath: String,
        fallbackFileName: String? = null,
        fallbackMimeType: String? = null,
        inlineContentFallback: String? = null,
        threadId: String? = null
    ): AgentApiResult<ResolvedArtifactDownload> {
        val cleanArtId = artifactId?.trim()?.takeIf { it.isNotBlank() }
        val defaultName = fallbackFileName?.takeIf { it.isNotBlank() }
            ?: filePath.substringAfterLast('/').ifBlank { "file.txt" }
        val defaultMime = fallbackMimeType?.takeIf { it.isNotBlank() }
            ?: com.example.agent.model.AgentArtifactFileEntry.inferMimeTypeFromPath(filePath)

        if (cleanArtId != null) {
            val res = resolveArtifactFile(cleanArtId, filePath, threadId)
            if (res is AgentApiResult.Success) {
                val resolvedMime = res.data.effectiveMimeType.takeIf { it.isNotBlank() } ?: defaultMime
                val resolvedName = res.data.fileName?.takeIf { it.isNotBlank() }
                    ?: res.data.file?.fileName?.takeIf { it.isNotBlank() }
                    ?: defaultName
                res.data.effectiveDownloadUrl?.let { rawDlUrl ->
                    val absUrl = apiClient.resolveAbsoluteUrl(rawDlUrl)
                    val dlBytes = apiClient.fetchArtifactUrlBytes(absUrl)
                    if (dlBytes is AgentApiResult.Success) {
                        return AgentApiResult.Success(
                            ResolvedArtifactDownload(
                                bytes = dlBytes.data,
                                fileName = resolvedName,
                                mimeType = resolvedMime,
                                resolvedUrl = absUrl
                            ),
                            dlBytes.wireDiagnostics
                        )
                    }
                }
                res.data.effectiveContent?.let { text ->
                    return AgentApiResult.Success(
                        ResolvedArtifactDownload(
                            bytes = text.toByteArray(Charsets.UTF_8),
                            fileName = resolvedName,
                            mimeType = resolvedMime
                        ),
                        res.wireDiagnostics
                    )
                }
            }
            inlineContentFallback?.takeIf { it.isNotEmpty() }?.let { text ->
                return AgentApiResult.Success(
                    ResolvedArtifactDownload(
                        bytes = text.toByteArray(Charsets.UTF_8),
                        fileName = defaultName,
                        mimeType = defaultMime
                    )
                )
            }
            return when (res) {
                is AgentApiResult.HttpError -> res
                is AgentApiResult.UnauthorizedSessionExpired -> res
                is AgentApiResult.NetworkError -> res
                is AgentApiResult.Success -> AgentApiResult.HttpError(
                    httpCode = 404,
                    errorCode = "FILE_CONTENT_UNAVAILABLE",
                    errorBody = null,
                    message = "Unable to retrieve file '$filePath'."
                )
            }
        }

        inlineContentFallback?.takeIf { it.isNotEmpty() }?.let { text ->
            return AgentApiResult.Success(
                ResolvedArtifactDownload(
                    bytes = text.toByteArray(Charsets.UTF_8),
                    fileName = defaultName,
                    mimeType = defaultMime
                )
            )
        }

        return AgentApiResult.HttpError(
            httpCode = 404,
            errorCode = "MISSING_ARTIFACT_ID",
            errorBody = null,
            message = "Artifact ID is required to resolve file '$filePath'."
        )
    }

    /**
     * Reads actual file bytes from an app-local bounded temp file (preferred for retry & recreation safety)
     * or an Android `content://` / `file://` URI via `ContentResolver`.
     * Never returns the filename as file bytes.
     */
    suspend fun readAttachmentBytes(
        attachment: AgentAttachment,
        contextOverride: Context? = appContext,
        rawBytesOverride: ByteArray? = null
    ): ByteArray? = withContext(Dispatchers.IO) {
        if (rawBytesOverride != null) return@withContext rawBytesOverride

        val tempPath = attachment.localTempFilePath?.trim()?.takeIf { it.isNotBlank() }
        if (tempPath != null) {
            val cached = runCatching {
                val f = File(tempPath)
                if (f.exists() && f.length() > 0L) f.readBytes() else null
            }.getOrNull()
            if (cached != null) return@withContext cached
        }

        val uriStr = attachment.uriString?.trim()?.takeIf { it.isNotBlank() } ?: return@withContext null
        runCatching {
            val uri = Uri.parse(uriStr)
            when (uri.scheme?.lowercase(Locale.US)) {
                "file" -> uri.path?.let { File(it).takeIf(File::exists)?.readBytes() }
                "content" -> contextOverride?.contentResolver?.openInputStream(uri)?.use { it.readBytes() }
                else -> {
                    val file = File(uriStr)
                    if (file.exists()) file.readBytes()
                    else contextOverride?.contentResolver?.openInputStream(uri)?.use { it.readBytes() }
                }
            }
        }.getOrNull()
    }

    /**
     * Executes the explicit, stage-resumable attachment upload pipeline:
     * `selected -> preparing -> upload_url_ready -> uploading -> completing -> ready` (or `failed`).
     *
     * Stage-specific retry guarantees:
     * - Preparation failure re-prepares the local file/bytes.
     * - Storage `PUT` failure reuses the existing signed URL while unexpired (and refreshes on expiry).
     * - Completion failure retries `POST /api/v1/agent/attachments/complete` WITHOUT re-uploading bytes.
     * - Signed URL expiry requests a fresh upload URL while keeping the same local attachment identity.
     * - All 5 stages emit redacted diagnostics (never logging secrets, signed URLs, or file contents).
     */
    suspend fun uploadAndFinalizeAttachment(
        attachment: AgentAttachment,
        threadId: String?,
        rawBytesOverride: ByteArray? = null,
        onProgress: (AgentAttachment) -> Unit = {}
    ): AttachmentUploadOutcome {
        val sanitizedThreadId = sanitizeServerConversationId(threadId)
        val stageEvents = mutableListOf<String>()
        var uploadUrlHttpStatus: Int? = null
        var storagePutHttpStatus: Int? = null
        var completeHttpStatus: Int? = null

        fun recordDiag(
            remoteId: String?,
            fileName: String,
            contentType: String,
            byteSize: Long,
            failedStage: String?,
            errorCode: String?,
            finalStatus: String
        ): AttachmentUploadDiagnostics {
            val diag = AttachmentUploadDiagnostics(
                localAttachmentId = attachment.id,
                remoteAttachmentId = remoteId,
                fileName = fileName,
                contentType = contentType,
                byteSize = byteSize,
                uploadUrlHttpStatus = uploadUrlHttpStatus,
                storagePutHttpStatus = storagePutHttpStatus,
                completeHttpStatus = completeHttpStatus,
                failedStage = failedStage,
                errorCode = errorCode,
                finalStatus = finalStatus,
                stageEvents = stageEvents.toList()
            )
            lastUploadDiagnosticsById[attachment.id] = diag
            logUploadStage(
                "final id=${attachment.id} remote=${remoteId ?: "none"} type=$contentType " +
                    "bytes=$byteSize status=$finalStatus stage=${failedStage ?: "complete"} " +
                    "urlHttp=${uploadUrlHttpStatus ?: "-"} putHttp=${storagePutHttpStatus ?: "-"} " +
                    "completeHttp=${completeHttpStatus ?: "-"} err=${errorCode ?: "none"}"
            )
            return diag
        }

        fun failOutcome(
            base: AgentAttachment,
            stage: String,
            errorCode: String,
            errorMessage: String,
            httpCode: Int? = null,
            resolvedThreadId: String? = sanitizedThreadId,
            remoteAttachmentId: String? = base.remoteAttachmentId,
            fileName: String = base.name,
            contentType: String = base.mimeType,
            byteSize: Long = base.sizeBytes ?: 0L,
            extractionStatus: String? = base.extractionStatus
        ): AttachmentUploadOutcome {
            stageEvents.add("failed:$stage:$errorCode:${httpCode ?: "-"}")
            val failedAtt = base.copy(
                name = fileName,
                mimeType = contentType,
                sizeBytes = byteSize.takeIf { it > 0L } ?: base.sizeBytes,
                remoteAttachmentId = remoteAttachmentId,
                uploadStatus = AgentAttachmentUploadStatus.FAILED.wireValue,
                extractionStatus = extractionStatus,
                uploadProgress = 0f,
                failedStage = stage,
                errorCode = errorCode,
                httpStatusCode = httpCode,
                errorMessage = errorMessage
            )
            onProgress(failedAtt)
            val diag = recordDiag(
                remoteId = remoteAttachmentId,
                fileName = fileName,
                contentType = contentType,
                byteSize = byteSize,
                failedStage = stage,
                errorCode = errorCode,
                finalStatus = AgentAttachmentUploadStatus.FAILED.wireValue
            )
            return AttachmentUploadOutcome(
                attachment = failedAtt,
                resolvedThreadId = resolvedThreadId,
                isSuccess = false,
                errorCode = errorCode,
                errorMessage = errorMessage,
                httpStatusCode = httpCode,
                failedStage = stage,
                diagnostics = diag
            )
        }

        val existingLibraryId = attachment.libraryUploadId
        if (existingLibraryId != null &&
            attachment.parsedUploadStatus == AgentAttachmentUploadStatus.READY &&
            rawBytesOverride == null
        ) {
            val readyLibraryAtt = attachment.copy(
                uploadId = existingLibraryId,
                attachmentId = null,
                remoteAttachmentId = null,
                uploadStatus = AgentAttachmentUploadStatus.READY.wireValue,
                uploadProgress = 1f,
                isFromLibrary = true,
                failedStage = null,
                errorCode = null,
                errorMessage = null
            )
            onProgress(readyLibraryAtt)
            return AttachmentUploadOutcome(
                attachment = readyLibraryAtt,
                resolvedThreadId = sanitizedThreadId,
                isSuccess = true
            )
        }

        val existingSession = uploadSessions[attachment.id]

        // FAST RESUME PATH A: Storage PUT already succeeded earlier; only /complete failed.
        // Retry /complete directly WITHOUT re-requesting /upload-url or re-uploading bytes!
        if (existingSession != null &&
            existingSession.putCompleted &&
            !existingSession.remoteAttachmentId.isNullOrBlank()
        ) {
            stageEvents.add("resume_completing:bytes=${existingSession.byteSize}:type=${existingSession.contentType}")
            logUploadStage(
                "stage=resume_completing id=${attachment.id} remote=${existingSession.remoteAttachmentId} " +
                    "type=${existingSession.contentType} bytes=${existingSession.byteSize}"
            )
            onProgress(
                attachment.copy(
                    name = existingSession.fileName,
                    remoteAttachmentId = if (existingSession.isLibraryMode) null else existingSession.remoteAttachmentId,
                    attachmentId = if (existingSession.isLibraryMode) null else existingSession.remoteAttachmentId,
                    uploadId = if (existingSession.isLibraryMode) existingSession.remoteAttachmentId else null,
                    sizeBytes = existingSession.byteSize,
                    mimeType = existingSession.contentType,
                    sha256 = existingSession.sha256,
                    uploadStatus = AgentAttachmentUploadStatus.COMPLETING.wireValue,
                    uploadProgress = 0.85f,
                    failedStage = null,
                    errorCode = null,
                    httpStatusCode = null,
                    errorMessage = null
                )
            )
            return executeCompleteStage(
                attachment = attachment,
                session = existingSession,
                stageEvents = stageEvents,
                onCompleteHttp = { completeHttpStatus = it },
                onProgress = onProgress,
                recordDiag = ::recordDiag,
                failOutcome = ::failOutcome
            )
        }

        // STAGE 1: PREPARING — read bytes & validate / normalize MIME (converting unsupported images to JPEG when possible)
        onProgress(
            attachment.copy(
                uploadStatus = AgentAttachmentUploadStatus.PREPARING.wireValue,
                uploadProgress = 0.1f,
                failedStage = null,
                errorCode = null,
                httpStatusCode = null,
                errorMessage = null
            )
        )

        val rawBytes = readAttachmentBytes(attachment, appContext, rawBytesOverride)
            ?: return failOutcome(
                base = attachment,
                stage = "preparing",
                errorCode = "ATTACHMENT_READ_ERROR",
                errorMessage = "Unable to read local attachment file bytes."
            )

        if (rawBytes.isEmpty()) {
            return failOutcome(
                base = attachment,
                stage = "preparing",
                errorCode = "ATTACHMENT_EMPTY",
                errorMessage = "Attachment file is empty.",
                byteSize = 0L
            )
        }

        val preparedResult = prepareAttachmentPayload(attachment, rawBytes)
        val prepared = preparedResult.getOrElse { err ->
            val code = if (isUnsupportedImageCandidate(attachment.name, attachment.mimeType)) {
                "UNSUPPORTED_IMAGE_FORMAT"
            } else {
                "UNSUPPORTED_ATTACHMENT_TYPE"
            }
            return failOutcome(
                base = attachment,
                stage = "preparing",
                errorCode = code,
                errorMessage = err.message ?: "Unsupported attachment format.",
                byteSize = rawBytes.size.toLong()
            )
        }

        val bytes = prepared.bytes
        if (bytes.isEmpty() || bytes.size.toLong() > MAX_ATTACHMENT_BYTES) {
            val isTooLarge = bytes.size.toLong() > MAX_ATTACHMENT_BYTES
            return failOutcome(
                base = attachment,
                stage = "preparing",
                errorCode = if (isTooLarge) "ATTACHMENT_TOO_LARGE" else "ATTACHMENT_EMPTY",
                errorMessage = if (isTooLarge) "Attachment exceeds 15 MB limit." else "Attachment file is empty.",
                fileName = prepared.fileName,
                contentType = prepared.contentType,
                byteSize = bytes.size.toLong()
            )
        }

        val byteSize = bytes.size.toLong()
        val sha256 = AgentApiClient.computeSha256Hex(bytes)
        val normalizedFileName = prepared.fileName
        val normalizedContentType = prepared.contentType
        stageEvents.add("metadata_ready:type=$normalizedContentType:bytes=$byteSize")
        logUploadStage("stage=metadata_ready id=${attachment.id} type=$normalizedContentType bytes=$byteSize")

        // STAGE 2: UPLOAD_URL_READY — reuse unexpired signed URL for same attachment & payload, else reserve new URL
        val nowMs = clockMillis()
        val reusableSignedUrlSession = existingSession?.takeIf {
            !it.putCompleted &&
                !it.remoteAttachmentId.isNullOrBlank() &&
                !it.uploadUrl.isNullOrBlank() &&
                it.sha256 == sha256 &&
                it.byteSize == byteSize &&
                nowMs < it.uploadUrlExpiresAtMillis
        }

        val attachmentKindForWire = if (normalizedContentType.startsWith("image/", ignoreCase = true)) {
            "photo"
        } else {
            "file"
        }

        // Returns Triple(session, immediateOutcomeOnSuccessOrFailure, deduplicated)
        suspend fun reserveFreshSession(
            targetThreadId: String?
        ): Pair<AttachmentUploadSession?, AttachmentUploadOutcome?> {
            // Primary Part B multiplexed route: POST /api/v1/agent/status?resource=uploads
            val libReserve = apiClient.reserveLibraryUpload(
                AgentLibraryUploadReserveRequest(
                    name = normalizedFileName,
                    mime = normalizedContentType,
                    sizeBytes = byteSize,
                    sha256 = sha256,
                    fileName = normalizedFileName,
                    mimeType = normalizedContentType,
                    contentType = normalizedContentType,
                    byteSize = byteSize,
                    kind = attachmentKindForWire,
                    threadId = targetThreadId
                )
            )
            val useLegacyFallback = libReserve is AgentApiResult.NetworkError &&
                libReserve.exception is UnsupportedOperationException

            if (!useLegacyFallback) {
                uploadUrlHttpStatus = libReserve.wireDiagnostics.httpCode
                stageEvents.add("library_upload_reserve:http=${uploadUrlHttpStatus ?: "-"}")
                logUploadStage(
                    "stage=library_upload_reserve id=${attachment.id} http=${uploadUrlHttpStatus ?: "-"} " +
                        "type=$normalizedContentType bytes=$byteSize"
                )
                return when (libReserve) {
                    is AgentApiResult.Success -> {
                        val data = libReserve.data
                        val resolvedUploadId = data.effectiveUploadId
                        val effectiveThread = data.threadId?.takeIf { it.isNotBlank() } ?: targetThreadId
                        // Deduplicated upload: reuse backend uploadId immediately without re-uploading bytes!
                        if (data.ok && data.deduplicated && resolvedUploadId.isNotBlank()) {
                            uploadSessions.remove(attachment.id)
                            val readyAtt = attachment.copy(
                                name = data.upload?.effectiveFileName?.takeIf { it.isNotBlank() } ?: normalizedFileName,
                                remoteAttachmentId = null,
                                attachmentId = null,
                                uploadId = resolvedUploadId,
                                isFromLibrary = true,
                                sizeBytes = data.upload?.effectiveByteSize ?: byteSize,
                                mimeType = data.upload?.effectiveMimeType?.takeIf { it.isNotBlank() } ?: normalizedContentType,
                                sha256 = sha256,
                                uploadStatus = AgentAttachmentUploadStatus.READY.wireValue,
                                extractionStatus = data.upload?.extractionStatus,
                                uploadProgress = 1f,
                                thumbUrl = data.upload?.effectiveThumbUrl,
                                previewUrl = data.upload?.effectivePreviewUrl,
                                downloadUrl = data.upload?.effectiveDownloadUrl,
                                signedUrl = data.upload?.signedUrl,
                                failedStage = null,
                                errorCode = null,
                                httpStatusCode = libReserve.wireDiagnostics.httpCode,
                                errorMessage = null
                            )
                            stageEvents.add("deduplicated_ready")
                            onProgress(readyAtt)
                            val diag = recordDiag(
                                resolvedUploadId,
                                readyAtt.name,
                                readyAtt.mimeType,
                                byteSize,
                                null,
                                null,
                                AgentAttachmentUploadStatus.READY.wireValue
                            )
                            return null to AttachmentUploadOutcome(
                                attachment = readyAtt,
                                resolvedThreadId = effectiveThread,
                                isSuccess = true,
                                httpStatusCode = libReserve.wireDiagnostics.httpCode,
                                diagnostics = diag
                            )
                        }
                        val targetUploadUrl = data.effectiveUploadUrl.orEmpty()
                        if (!data.ok || resolvedUploadId.isBlank() || targetUploadUrl.isBlank()) {
                            null to failOutcome(
                                base = attachment,
                                stage = "upload_url",
                                errorCode = "INVALID_UPLOAD_URL_RESPONSE",
                                errorMessage = "Could not start upload. Please try again.",
                                httpCode = libReserve.wireDiagnostics.httpCode,
                                resolvedThreadId = effectiveThread,
                                fileName = normalizedFileName,
                                contentType = normalizedContentType,
                                byteSize = byteSize
                            )
                        } else {
                            val ttlSeconds = (data.expiresInSeconds ?: 3600).coerceAtLeast(30)
                            val expiryBufferMs = if (ttlSeconds > 30) 15_000L else 0L
                            val newSession = AttachmentUploadSession(
                                localAttachmentId = attachment.id,
                                fileName = normalizedFileName,
                                contentType = normalizedContentType,
                                byteSize = byteSize,
                                sha256 = sha256,
                                resolvedThreadId = effectiveThread,
                                remoteAttachmentId = resolvedUploadId,
                                uploadUrl = targetUploadUrl,
                                uploadMethod = data.effectiveMethod,
                                uploadHeaders = data.effectiveHeaders,
                                uploadUrlExpiresAtMillis = clockMillis() + (ttlSeconds * 1000L) - expiryBufferMs,
                                putCompleted = false,
                                isLibraryMode = true,
                                thumbnailUploadUrl = data.effectiveThumbnailUploadUrl,
                                thumbnailMethod = data.effectiveThumbnailMethod,
                                thumbnailHeaders = data.effectiveThumbnailHeaders,
                                thumbnailPutCompleted = false
                            )
                            uploadSessions[attachment.id] = newSession
                            newSession to null
                        }
                    }
                    is AgentApiResult.HttpError -> null to failOutcome(
                        base = attachment,
                        stage = "upload_url",
                        errorCode = libReserve.errorCode ?: "UPLOAD_URL_HTTP_${libReserve.httpCode}",
                        errorMessage = AgentApiClient.sanitizeUserFacingErrorMessage(
                            libReserve.message,
                            "Could not prepare upload. Please try again."
                        ),
                        httpCode = libReserve.httpCode,
                        resolvedThreadId = targetThreadId,
                        fileName = normalizedFileName,
                        contentType = normalizedContentType,
                        byteSize = byteSize
                    )
                    is AgentApiResult.UnauthorizedSessionExpired -> null to failOutcome(
                        base = attachment,
                        stage = "upload_url",
                        errorCode = libReserve.errorCode,
                        errorMessage = "Sign in to upload photos and files.",
                        httpCode = libReserve.httpCode,
                        resolvedThreadId = targetThreadId,
                        fileName = normalizedFileName,
                        contentType = normalizedContentType,
                        byteSize = byteSize
                    )
                    is AgentApiResult.NetworkError -> null to failOutcome(
                        base = attachment,
                        stage = "upload_url",
                        errorCode = if (libReserve.isTimeout) "NETWORK_TIMEOUT" else "NETWORK_ERROR",
                        errorMessage = AgentApiClient.sanitizeUserFacingErrorMessage(
                            libReserve.message,
                            "Connection issue while starting upload. Tap Retry."
                        ),
                        resolvedThreadId = targetThreadId,
                        fileName = normalizedFileName,
                        contentType = normalizedContentType,
                        byteSize = byteSize
                    )
                }
            }

            // Legacy fallback for backward compatibility with older mocked API services
            val reserveResult = reserveAttachmentUploadUrl(
                threadId = targetThreadId,
                fileName = normalizedFileName,
                contentType = normalizedContentType,
                byteSize = byteSize
            )
            uploadUrlHttpStatus = reserveResult.wireDiagnostics.httpCode
            stageEvents.add("upload_url:http=${uploadUrlHttpStatus ?: "-"}")
            logUploadStage(
                "stage=upload_url id=${attachment.id} http=${uploadUrlHttpStatus ?: "-"} " +
                    "type=$normalizedContentType bytes=$byteSize"
            )
            return when (reserveResult) {
                is AgentApiResult.Success -> {
                    val data = reserveResult.data
                    if (!data.ok || data.attachmentId.isBlank() || data.uploadUrl.isBlank()) {
                        null to failOutcome(
                            base = attachment,
                            stage = "upload_url",
                            errorCode = "INVALID_UPLOAD_URL_RESPONSE",
                            errorMessage = "Backend did not return a valid attachment upload URL.",
                            httpCode = reserveResult.wireDiagnostics.httpCode,
                            resolvedThreadId = data.threadId?.takeIf { it.isNotBlank() } ?: targetThreadId,
                            fileName = normalizedFileName,
                            contentType = normalizedContentType,
                            byteSize = byteSize
                        )
                    } else {
                        val effectiveThread = data.threadId?.takeIf { it.isNotBlank() } ?: targetThreadId
                        val ttlSeconds = (data.expiresInSeconds ?: 3600).coerceAtLeast(30)
                        val expiryBufferMs = if (ttlSeconds > 30) 15_000L else 0L
                        val newSession = AttachmentUploadSession(
                            localAttachmentId = attachment.id,
                            fileName = normalizedFileName,
                            contentType = normalizedContentType,
                            byteSize = byteSize,
                            sha256 = sha256,
                            resolvedThreadId = effectiveThread,
                            remoteAttachmentId = data.attachmentId,
                            uploadUrl = data.uploadUrl,
                            uploadMethod = data.method?.takeIf { it.isNotBlank() } ?: "PUT",
                            uploadHeaders = data.headers,
                            uploadUrlExpiresAtMillis = clockMillis() + (ttlSeconds * 1000L) - expiryBufferMs,
                            putCompleted = false,
                            isLibraryMode = false
                        )
                        uploadSessions[attachment.id] = newSession
                        newSession to null
                    }
                }
                is AgentApiResult.HttpError -> null to failOutcome(
                    base = attachment,
                    stage = "upload_url",
                    errorCode = reserveResult.errorCode ?: "UPLOAD_URL_HTTP_${reserveResult.httpCode}",
                    errorMessage = reserveResult.message,
                    httpCode = reserveResult.httpCode,
                    resolvedThreadId = targetThreadId,
                    fileName = normalizedFileName,
                    contentType = normalizedContentType,
                    byteSize = byteSize
                )
                is AgentApiResult.UnauthorizedSessionExpired -> null to failOutcome(
                    base = attachment,
                    stage = "upload_url",
                    errorCode = reserveResult.errorCode,
                    errorMessage = reserveResult.message,
                    httpCode = reserveResult.httpCode,
                    resolvedThreadId = targetThreadId,
                    fileName = normalizedFileName,
                    contentType = normalizedContentType,
                    byteSize = byteSize
                )
                is AgentApiResult.NetworkError -> null to failOutcome(
                    base = attachment,
                    stage = "upload_url",
                    errorCode = if (reserveResult.isTimeout) "NETWORK_TIMEOUT" else "NETWORK_ERROR",
                    errorMessage = reserveResult.message,
                    resolvedThreadId = targetThreadId,
                    fileName = normalizedFileName,
                    contentType = normalizedContentType,
                    byteSize = byteSize
                )
            }
        }

        var activeSession: AttachmentUploadSession = if (reusableSignedUrlSession != null) {
            stageEvents.add("upload_url_reused")
            logUploadStage(
                "stage=upload_url_reused id=${attachment.id} remote=${reusableSignedUrlSession.remoteAttachmentId}"
            )
            reusableSignedUrlSession
        } else {
            val (createdSession, immediateOutcome) = reserveFreshSession(
                existingSession?.resolvedThreadId ?: sanitizedThreadId
            )
            if (immediateOutcome != null || createdSession == null) {
                return immediateOutcome!!
            }
            createdSession
        }

        onProgress(
            attachment.copy(
                name = normalizedFileName,
                remoteAttachmentId = if (activeSession.isLibraryMode) null else activeSession.remoteAttachmentId,
                attachmentId = if (activeSession.isLibraryMode) null else activeSession.remoteAttachmentId,
                uploadId = if (activeSession.isLibraryMode) activeSession.remoteAttachmentId else null,
                sizeBytes = byteSize,
                mimeType = normalizedContentType,
                sha256 = sha256,
                uploadStatus = AgentAttachmentUploadStatus.UPLOAD_URL_READY.wireValue,
                uploadProgress = 0.25f,
                failedStage = null,
                errorCode = null,
                httpStatusCode = null,
                errorMessage = null
            )
        )

        // STAGE 3: UPLOADING — raw bytes PUT to signed URL (with incremental progress & single refresh on expiry)
        var putAttempt = 0
        while (true) {
            putAttempt++
            onProgress(
                attachment.copy(
                    name = normalizedFileName,
                    remoteAttachmentId = if (activeSession.isLibraryMode) null else activeSession.remoteAttachmentId,
                    attachmentId = if (activeSession.isLibraryMode) null else activeSession.remoteAttachmentId,
                    uploadId = if (activeSession.isLibraryMode) activeSession.remoteAttachmentId else null,
                    sizeBytes = byteSize,
                    mimeType = normalizedContentType,
                    sha256 = sha256,
                    uploadStatus = AgentAttachmentUploadStatus.UPLOADING.wireValue,
                    uploadProgress = 0.30f,
                    failedStage = null,
                    errorCode = null,
                    httpStatusCode = null,
                    errorMessage = null
                )
            )

            val putResult = apiClient.uploadAttachmentBytesToSignedUrl(
                uploadUrl = activeSession.uploadUrl.orEmpty(),
                bytes = bytes,
                contentType = normalizedContentType,
                headers = activeSession.uploadHeaders,
                method = activeSession.uploadMethod,
                onUploadProgress = { fraction ->
                    val scaled = 0.30f + (fraction.coerceIn(0f, 1f) * 0.48f)
                    onProgress(
                        attachment.copy(
                            name = normalizedFileName,
                            remoteAttachmentId = if (activeSession.isLibraryMode) null else activeSession.remoteAttachmentId,
                            attachmentId = if (activeSession.isLibraryMode) null else activeSession.remoteAttachmentId,
                            uploadId = if (activeSession.isLibraryMode) activeSession.remoteAttachmentId else null,
                            sizeBytes = byteSize,
                            mimeType = normalizedContentType,
                            sha256 = sha256,
                            uploadStatus = AgentAttachmentUploadStatus.UPLOADING.wireValue,
                            uploadProgress = scaled,
                            failedStage = null,
                            errorCode = null,
                            httpStatusCode = null,
                            errorMessage = null
                        )
                    )
                }
            )
            storagePutHttpStatus = putResult.wireDiagnostics.httpCode
            stageEvents.add("storage_put:attempt=$putAttempt:http=${storagePutHttpStatus ?: "-"}")
            logUploadStage(
                "stage=storage_put id=${attachment.id} remote=${activeSession.remoteAttachmentId} " +
                    "attempt=$putAttempt http=${storagePutHttpStatus ?: "-"} bytes=$byteSize"
            )

            when (putResult) {
                is AgentApiResult.Success -> {
                    activeSession = activeSession.copy(putCompleted = true)
                    uploadSessions[attachment.id] = activeSession
                    break
                }
                is AgentApiResult.HttpError -> {
                    val urlExpired = putResult.errorCode == "UPLOAD_URL_EXPIRED" ||
                        putResult.httpCode in listOf(401, 403)
                    if (urlExpired && putAttempt == 1) {
                        stageEvents.add("upload_url_expired_refreshing")
                        logUploadStage("stage=upload_url_refresh id=${attachment.id} prevHttp=${putResult.httpCode}")
                        val (refreshed, refreshOutcome) = reserveFreshSession(
                            activeSession.resolvedThreadId ?: sanitizedThreadId
                        )
                        if (refreshOutcome != null || refreshed == null) {
                            return refreshOutcome!!
                        }
                        activeSession = refreshed
                        continue
                    }
                    if (urlExpired) {
                        uploadSessions[attachment.id] = activeSession.copy(uploadUrl = null, uploadUrlExpiresAtMillis = 0L)
                    }
                    return failOutcome(
                        base = attachment,
                        stage = "uploading",
                        errorCode = putResult.errorCode ?: "STORAGE_PUT_HTTP_${putResult.httpCode}",
                        errorMessage = AgentApiClient.sanitizeUserFacingErrorMessage(
                            putResult.message,
                            "Upload failed. Tap Retry to try again."
                        ),
                        httpCode = putResult.httpCode,
                        resolvedThreadId = activeSession.resolvedThreadId ?: sanitizedThreadId,
                        remoteAttachmentId = activeSession.remoteAttachmentId,
                        fileName = normalizedFileName,
                        contentType = normalizedContentType,
                        byteSize = byteSize
                    )
                }
                is AgentApiResult.UnauthorizedSessionExpired -> {
                    uploadSessions[attachment.id] = activeSession.copy(uploadUrl = null, uploadUrlExpiresAtMillis = 0L)
                    return failOutcome(
                        base = attachment,
                        stage = "uploading",
                        errorCode = putResult.errorCode,
                        errorMessage = "Sign in to upload photos and files.",
                        httpCode = putResult.httpCode,
                        resolvedThreadId = activeSession.resolvedThreadId ?: sanitizedThreadId,
                        remoteAttachmentId = activeSession.remoteAttachmentId,
                        fileName = normalizedFileName,
                        contentType = normalizedContentType,
                        byteSize = byteSize
                    )
                }
                is AgentApiResult.NetworkError -> {
                    return failOutcome(
                        base = attachment,
                        stage = "uploading",
                        errorCode = if (putResult.isTimeout) "NETWORK_TIMEOUT" else "NETWORK_ERROR",
                        errorMessage = AgentApiClient.sanitizeUserFacingErrorMessage(
                            putResult.message,
                            "Connection interrupted during upload. Tap Retry."
                        ),
                        resolvedThreadId = activeSession.resolvedThreadId ?: sanitizedThreadId,
                        remoteAttachmentId = activeSession.remoteAttachmentId,
                        fileName = normalizedFileName,
                        contentType = normalizedContentType,
                        byteSize = byteSize
                    )
                }
            }
        }

        // OPTIONAL THUMBNAIL UPLOAD: If backend supplied a thumbnailUploadUrl, generate <= 512 KiB JPEG and PUT it.
        // Missing/unrenderable thumbnails or thumbnail PUT failures never fail the main upload.
        val thumbUrl = activeSession.thumbnailUploadUrl?.takeIf { it.isNotBlank() }
        if (activeSession.isLibraryMode && thumbUrl != null && !activeSession.thumbnailPutCompleted) {
            val thumbBytes = withContext(Dispatchers.IO) {
                AgentAttachmentMediaHelper.generateUploadThumbnailJpeg(
                    bytes = bytes,
                    mimeType = normalizedContentType,
                    localFilePath = attachment.localTempFilePath,
                    cacheDir = appContext?.cacheDir
                )
            }
            if (thumbBytes != null && thumbBytes.isNotEmpty() && thumbBytes.size <= AgentAttachmentMediaHelper.MAX_THUMBNAIL_BYTES) {
                val thumbPutRes = apiClient.uploadAttachmentBytesToSignedUrl(
                    uploadUrl = thumbUrl,
                    bytes = thumbBytes,
                    contentType = "image/jpeg",
                    headers = activeSession.thumbnailHeaders,
                    method = activeSession.thumbnailMethod
                )
                stageEvents.add("thumbnail_put:http=${thumbPutRes.wireDiagnostics.httpCode ?: "-"}")
                if (thumbPutRes is AgentApiResult.Success) {
                    activeSession = activeSession.copy(thumbnailPutCompleted = true)
                    uploadSessions[attachment.id] = activeSession
                }
            }
        }

        // STAGE 4: COMPLETING — finalize upload ONLY after storage PUT succeeds
        onProgress(
            attachment.copy(
                name = normalizedFileName,
                remoteAttachmentId = if (activeSession.isLibraryMode) null else activeSession.remoteAttachmentId,
                attachmentId = if (activeSession.isLibraryMode) null else activeSession.remoteAttachmentId,
                uploadId = if (activeSession.isLibraryMode) activeSession.remoteAttachmentId else null,
                sizeBytes = byteSize,
                mimeType = normalizedContentType,
                sha256 = sha256,
                uploadStatus = AgentAttachmentUploadStatus.COMPLETING.wireValue,
                uploadProgress = 0.85f,
                failedStage = null,
                errorCode = null,
                httpStatusCode = null,
                errorMessage = null
            )
        )

        return executeCompleteStage(
            attachment = attachment,
            session = activeSession,
            stageEvents = stageEvents,
            onCompleteHttp = { completeHttpStatus = it },
            onProgress = onProgress,
            recordDiag = ::recordDiag,
            failOutcome = ::failOutcome
        )
    }

    private suspend fun executeCompleteStage(
        attachment: AgentAttachment,
        session: AttachmentUploadSession,
        stageEvents: MutableList<String>,
        onCompleteHttp: (Int?) -> Unit,
        onProgress: (AgentAttachment) -> Unit,
        recordDiag: (
            remoteId: String?,
            fileName: String,
            contentType: String,
            byteSize: Long,
            failedStage: String?,
            errorCode: String?,
            finalStatus: String
        ) -> AttachmentUploadDiagnostics,
        failOutcome: (
            base: AgentAttachment,
            stage: String,
            errorCode: String,
            errorMessage: String,
            httpCode: Int?,
            resolvedThreadId: String?,
            remoteAttachmentId: String?,
            fileName: String,
            contentType: String,
            byteSize: Long,
            extractionStatus: String?
        ) -> AttachmentUploadOutcome
    ): AttachmentUploadOutcome {
        val remoteId = session.remoteAttachmentId.orEmpty()

        if (session.isLibraryMode) {
            val completeRes = apiClient.completeLibraryUpload(
                AgentLibraryUploadCompleteRequest(
                    uploadId = remoteId,
                    sha256 = session.sha256,
                    byteSize = session.byteSize
                )
            )
            onCompleteHttp(completeRes.wireDiagnostics.httpCode)
            stageEvents.add("library_complete:http=${completeRes.wireDiagnostics.httpCode ?: "-"}")
            logUploadStage(
                "stage=library_complete id=${attachment.id} remote=$remoteId http=${completeRes.wireDiagnostics.httpCode ?: "-"}"
            )
            return when (completeRes) {
                is AgentApiResult.Success -> {
                    val data = completeRes.data
                    val uploaded = data.upload
                    val remoteStatus = data.effectiveStatus.lowercase(Locale.US)
                    if (!data.ok || remoteStatus != "ready") {
                        failOutcome(
                            attachment,
                            "completing",
                            "ATTACHMENT_NOT_READY",
                            "Upload could not be verified yet. Tap Retry.",
                            completeRes.wireDiagnostics.httpCode,
                            session.resolvedThreadId,
                            remoteId,
                            session.fileName,
                            session.contentType,
                            session.byteSize,
                            uploaded?.extractionStatus ?: data.extractionStatus
                        )
                    } else {
                        uploadSessions.remove(attachment.id)
                        val finalId = uploaded?.effectiveUploadId?.takeIf { it.isNotBlank() } ?: remoteId
                        val readyAtt = attachment.copy(
                            name = uploaded?.effectiveFileName?.takeIf { it.isNotBlank() } ?: session.fileName,
                            remoteAttachmentId = null,
                            attachmentId = null,
                            uploadId = finalId,
                            isFromLibrary = true,
                            sizeBytes = uploaded?.effectiveByteSize ?: session.byteSize,
                            mimeType = uploaded?.effectiveMimeType?.takeIf { it.isNotBlank() && it != "application/octet-stream" }
                                ?: session.contentType,
                            sha256 = session.sha256,
                            uploadStatus = AgentAttachmentUploadStatus.READY.wireValue,
                            extractionStatus = uploaded?.extractionStatus ?: data.extractionStatus,
                            uploadProgress = 1f,
                            thumbUrl = uploaded?.effectiveThumbUrl,
                            previewUrl = uploaded?.effectivePreviewUrl,
                            downloadUrl = uploaded?.effectiveDownloadUrl,
                            signedUrl = uploaded?.signedUrl,
                            failedStage = null,
                            errorCode = null,
                            httpStatusCode = completeRes.wireDiagnostics.httpCode,
                            errorMessage = null
                        )
                        stageEvents.add("ready")
                        onProgress(readyAtt)
                        val diag = recordDiag(
                            finalId,
                            readyAtt.name,
                            readyAtt.mimeType,
                            session.byteSize,
                            null,
                            null,
                            AgentAttachmentUploadStatus.READY.wireValue
                        )
                        AttachmentUploadOutcome(
                            attachment = readyAtt,
                            resolvedThreadId = session.resolvedThreadId,
                            isSuccess = true,
                            httpStatusCode = completeRes.wireDiagnostics.httpCode,
                            diagnostics = diag
                        )
                    }
                }
                is AgentApiResult.HttpError -> failOutcome(
                    attachment,
                    "completing",
                    completeRes.errorCode ?: "COMPLETE_UPLOAD_HTTP_${completeRes.httpCode}",
                    AgentApiClient.sanitizeUserFacingErrorMessage(
                        completeRes.message,
                        "Could not finish upload verification. Tap Retry."
                    ),
                    completeRes.httpCode,
                    session.resolvedThreadId,
                    remoteId,
                    session.fileName,
                    session.contentType,
                    session.byteSize,
                    null
                )
                is AgentApiResult.UnauthorizedSessionExpired -> failOutcome(
                    attachment,
                    "completing",
                    completeRes.errorCode,
                    "Sign in to finish uploading.",
                    completeRes.httpCode,
                    session.resolvedThreadId,
                    remoteId,
                    session.fileName,
                    session.contentType,
                    session.byteSize,
                    null
                )
                is AgentApiResult.NetworkError -> failOutcome(
                    attachment,
                    "completing",
                    if (completeRes.isTimeout) "NETWORK_TIMEOUT" else "NETWORK_ERROR",
                    AgentApiClient.sanitizeUserFacingErrorMessage(
                        completeRes.message,
                        "Connection error while verifying upload. Tap Retry."
                    ),
                    null,
                    session.resolvedThreadId,
                    remoteId,
                    session.fileName,
                    session.contentType,
                    session.byteSize,
                    null
                )
            }
        }

        // Legacy completion path (preserved for older mocked tests)
        val completeResult = completeAttachmentUpload(
            attachmentId = remoteId,
            byteSize = session.byteSize,
            sha256 = session.sha256
        )
        onCompleteHttp(completeResult.wireDiagnostics.httpCode)
        stageEvents.add("complete:http=${completeResult.wireDiagnostics.httpCode ?: "-"}")
        logUploadStage(
            "stage=complete id=${attachment.id} remote=$remoteId http=${completeResult.wireDiagnostics.httpCode ?: "-"}"
        )

        return when (completeResult) {
            is AgentApiResult.Success -> {
                val meta = completeResult.data.attachment
                val remoteUploadStatus = completeResult.data.effectiveUploadStatus.lowercase(Locale.US)
                val remoteExtractionStatus = completeResult.data.effectiveExtractionStatus
                val effectiveThreadId = meta?.threadId?.takeIf { it.isNotBlank() } ?: session.resolvedThreadId
                if (!completeResult.data.ok || remoteUploadStatus != "ready") {
                    failOutcome(
                        attachment,
                        "completing",
                        "ATTACHMENT_NOT_READY",
                        "Attachment verification did not complete ($remoteUploadStatus).",
                        completeResult.wireDiagnostics.httpCode,
                        effectiveThreadId,
                        remoteId,
                        session.fileName,
                        session.contentType,
                        session.byteSize,
                        remoteExtractionStatus
                    )
                } else {
                    uploadSessions.remove(attachment.id)
                    val resolvedId = meta?.id?.takeIf { it.isNotBlank() } ?: remoteId
                    val readyAtt = attachment.copy(
                        name = meta?.fileName?.takeIf { it.isNotBlank() } ?: session.fileName,
                        remoteAttachmentId = resolvedId,
                        attachmentId = resolvedId,
                        uploadId = null,
                        sizeBytes = session.byteSize,
                        mimeType = meta?.contentType?.takeIf { it.isNotBlank() && it != "application/octet-stream" }
                            ?: session.contentType,
                        sha256 = session.sha256,
                        uploadStatus = AgentAttachmentUploadStatus.READY.wireValue,
                        extractionStatus = remoteExtractionStatus,
                        uploadProgress = 1f,
                        failedStage = null,
                        errorCode = null,
                        httpStatusCode = completeResult.wireDiagnostics.httpCode,
                        errorMessage = null
                    )
                    stageEvents.add("ready")
                    onProgress(readyAtt)
                    val diag = recordDiag(
                        readyAtt.remoteAttachmentId,
                        readyAtt.name,
                        readyAtt.mimeType,
                        session.byteSize,
                        null,
                        null,
                        AgentAttachmentUploadStatus.READY.wireValue
                    )
                    AttachmentUploadOutcome(
                        attachment = readyAtt,
                        resolvedThreadId = effectiveThreadId,
                        isSuccess = true,
                        httpStatusCode = completeResult.wireDiagnostics.httpCode,
                        diagnostics = diag
                    )
                }
            }
            is AgentApiResult.HttpError -> failOutcome(
                attachment,
                "completing",
                completeResult.errorCode ?: "COMPLETE_UPLOAD_HTTP_${completeResult.httpCode}",
                completeResult.message,
                completeResult.httpCode,
                session.resolvedThreadId,
                remoteId,
                session.fileName,
                session.contentType,
                session.byteSize,
                null
            )
            is AgentApiResult.UnauthorizedSessionExpired -> failOutcome(
                attachment,
                "completing",
                completeResult.errorCode,
                completeResult.message,
                completeResult.httpCode,
                session.resolvedThreadId,
                remoteId,
                session.fileName,
                session.contentType,
                session.byteSize,
                null
            )
            is AgentApiResult.NetworkError -> failOutcome(
                attachment,
                "completing",
                if (completeResult.isTimeout) "NETWORK_TIMEOUT" else "NETWORK_ERROR",
                completeResult.message,
                null,
                session.resolvedThreadId,
                remoteId,
                session.fileName,
                session.contentType,
                session.byteSize,
                null
            )
        }
    }

    private fun prepareAttachmentPayload(
        attachment: AgentAttachment,
        rawBytes: ByteArray
    ): Result<PreparedAttachmentPayload> {
        val resolvedMime = resolveAttachmentContentType(attachment.name, attachment.mimeType)
        if (resolvedMime != null && resolvedMime in ALLOWED_ATTACHMENT_CONTENT_TYPES) {
            // Spec v1.2 §4: Upload original image bytes untouched.
            // ONLY if an image exceeds the 15 MB limit, shrink proportionally to max 2048px long side
            // with EXIF orientation applied and strictly no crop.
            if (resolvedMime.startsWith("image/", ignoreCase = true) && rawBytes.size.toLong() > MAX_ATTACHMENT_BYTES) {
                val shrunk = AgentAttachmentMediaHelper.shrinkImageProportionally(
                    rawBytes = rawBytes,
                    maxBytes = MAX_ATTACHMENT_BYTES,
                    maxLongSidePx = AgentAttachmentMediaHelper.MAX_OVERSIZED_IMAGE_LONG_SIDE_PX
                )
                if (shrunk != null && shrunk.isNotEmpty() && shrunk.size.toLong() <= MAX_ATTACHMENT_BYTES) {
                    val baseName = attachment.name.substringBeforeLast('.').ifBlank { "image" }
                    return Result.success(
                        PreparedAttachmentPayload(
                            fileName = "$baseName.jpg",
                            contentType = "image/jpeg",
                            bytes = shrunk
                        )
                    )
                }
            }
            return Result.success(
                PreparedAttachmentPayload(
                    fileName = attachment.name,
                    contentType = resolvedMime,
                    bytes = rawBytes
                )
            )
        }

        if (isUnsupportedImageCandidate(attachment.name, attachment.mimeType)) {
            val convertedJpeg = convertImageBytesToJpeg(rawBytes)
            if (convertedJpeg != null && convertedJpeg.isNotEmpty()) {
                val baseName = attachment.name.substringBeforeLast('.').ifBlank { "image" }
                return Result.success(
                    PreparedAttachmentPayload(
                        fileName = "$baseName.jpg",
                        contentType = "image/jpeg",
                        bytes = convertedJpeg
                    )
                )
            }
            return Result.failure(
                IllegalArgumentException(
                    "Unsupported image format (${attachment.mimeType}). Please convert the image to JPEG, PNG, or WebP."
                )
            )
        }

        return Result.failure(
            IllegalArgumentException(
                "Unsupported file format for '${attachment.name}'. Supported formats: JPEG, PNG, WebP, PDF, TXT, Markdown, CSV, RTF, Word, Excel, and PowerPoint."
            )
        )
    }

    private fun convertImageBytesToJpeg(rawBytes: ByteArray): ByteArray? {
        if (!hasRecognizedImageHeader(rawBytes)) return null
        return runCatching {
            val decoded = BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size) ?: return@runCatching null
            val oriented = AgentAttachmentMediaHelper.applyExifOrientation(decoded, rawBytes)
            try {
                if (oriented.width <= 0 || oriented.height <= 0) return@runCatching null
                val fullJpeg = ByteArrayOutputStream().use { out ->
                    if (oriented.compress(Bitmap.CompressFormat.JPEG, 92, out)) {
                        out.toByteArray().takeIf { it.isNotEmpty() }
                    } else {
                        null
                    }
                }
                if (fullJpeg != null && fullJpeg.size.toLong() <= MAX_ATTACHMENT_BYTES) {
                    fullJpeg
                } else {
                    AgentAttachmentMediaHelper.shrinkImageProportionally(
                        rawBytes = rawBytes,
                        maxBytes = MAX_ATTACHMENT_BYTES,
                        maxLongSidePx = AgentAttachmentMediaHelper.MAX_OVERSIZED_IMAGE_LONG_SIDE_PX
                    )
                }
            } finally {
                oriented.recycle()
            }
        }.getOrNull()
    }

    private fun hasRecognizedImageHeader(bytes: ByteArray): Boolean {
        if (bytes.size < 4) return false
        val b0 = bytes[0].toInt() and 0xFF
        val b1 = bytes[1].toInt() and 0xFF
        val b2 = bytes[2].toInt() and 0xFF
        val b3 = bytes[3].toInt() and 0xFF
        // PNG, JPEG, GIF, BMP, TIFF (LE/BE)
        if (b0 == 0x89 && b1 == 0x50 && b2 == 0x4E && b3 == 0x47) return true
        if (b0 == 0xFF && b1 == 0xD8 && b2 == 0xFF) return true
        if (b0 == 0x47 && b1 == 0x49 && b2 == 0x46 && b3 == 0x38) return true
        if (b0 == 0x42 && b1 == 0x4D) return true
        if ((b0 == 0x49 && b1 == 0x49 && b2 == 0x2A && b3 == 0x00) ||
            (b0 == 0x4D && b1 == 0x4D && b2 == 0x00 && b3 == 0x2A)
        ) return true
        // WEBP (RIFF....WEBP)
        if (bytes.size >= 12 && b0 == 0x52 && b1 == 0x49 && b2 == 0x46 && b3 == 0x46 &&
            bytes[8] == 0x57.toByte() && bytes[9] == 0x45.toByte() &&
            bytes[10] == 0x42.toByte() && bytes[11] == 0x50.toByte()
        ) return true
        // HEIC/HEIF/AVIF (ISO BMFF 'ftyp' box at bytes 4..7)
        if (bytes.size >= 12 &&
            bytes[4] == 0x66.toByte() && bytes[5] == 0x74.toByte() &&
            bytes[6] == 0x79.toByte() && bytes[7] == 0x70.toByte()
        ) return true
        return false
    }

    fun persistRunSnapshot(
        run: AgentRun,
        accountUserId: String = currentAccountUserId()
    ) {
        val normalized = run.normalized()
        if (normalized.effectiveIsIncognito) return
        val json = runCatching { apiClient.toJson(normalized) }.getOrNull() ?: return
        lastPersistedRunJsonByAccount[accountUserId] = json
        snapshotPrefs?.edit()
            ?.putString(accountPrefKey(KEY_LAST_RUN_JSON, accountUserId), json)
            ?.putString(accountPrefKey(KEY_LAST_CONVERSATION_ID, accountUserId), normalized.conversationId)
            ?.putString(accountPrefKey(KEY_LAST_INTERACTION_ID, accountUserId), normalized.effectiveInteractionId)
            ?.apply()
    }

    fun getPersistedRunSnapshotJson(accountUserId: String = currentAccountUserId()): String? {
        lastPersistedRunJsonByAccount[accountUserId]?.let { return it }
        val scoped = snapshotPrefs?.getString(accountPrefKey(KEY_LAST_RUN_JSON, accountUserId), null)
        if (!scoped.isNullOrBlank()) return scoped
        return if (accountUserId == DEFAULT_AGENT_ACCOUNT_ID) {
            snapshotPrefs?.getString(KEY_LAST_RUN_JSON, null)
        } else {
            null
        }
    }

    fun restoreRunSnapshot(
        json: String? = getPersistedRunSnapshotJson(),
        accountUserId: String = currentAccountUserId()
    ): AgentRun? {
        val raw = json ?: getPersistedRunSnapshotJson(accountUserId)
        if (raw.isNullOrBlank()) return null
        return runCatching { apiClient.parseAgentRunJson(raw) }.getOrNull()
    }

    fun clearPersistedSnapshot(accountUserId: String = currentAccountUserId()) {
        lastPersistedRunJsonByAccount.remove(accountUserId)
        snapshotPrefs?.edit()
            ?.remove(accountPrefKey(KEY_LAST_RUN_JSON, accountUserId))
            ?.remove(accountPrefKey(KEY_LAST_CONVERSATION_ID, accountUserId))
            ?.remove(accountPrefKey(KEY_LAST_INTERACTION_ID, accountUserId))
            ?.apply()
    }

    /**
     * Persists a pending message submission (including its canonical `clientMessageId`, exact message text,
     * attachment IDs, and `threadId`) so retries after timeouts or process restarts reuse the exact same
     * submission identity until the server confirms or definitively resolves it.
     */
    fun persistPendingSubmission(
        submission: com.example.agent.model.AgentPendingSubmission,
        accountUserId: String = currentAccountUserId()
    ) {
        if (submission.isIncognito) return
        val sanitized = submission.copy(
            attachments = submission.attachments.map { it.sanitizedForWireContext() }
        )
        val json = runCatching { apiClient.toPendingSubmissionJson(sanitized) }.getOrNull() ?: return
        pendingSubmissionJsonByAccount[accountUserId] = json
        snapshotPrefs?.edit()
            ?.putString(accountPrefKey(KEY_PENDING_SUBMISSION_JSON, accountUserId), json)
            ?.apply()
    }

    /**
     * Restores any unresolved persisted pending submission for [accountUserId].
     */
    fun restorePendingSubmission(
        accountUserId: String = currentAccountUserId()
    ): com.example.agent.model.AgentPendingSubmission? {
        val raw = pendingSubmissionJsonByAccount[accountUserId]
            ?: snapshotPrefs?.getString(accountPrefKey(KEY_PENDING_SUBMISSION_JSON, accountUserId), null)
        if (raw.isNullOrBlank()) return null
        return runCatching { apiClient.parsePendingSubmissionJson(raw) }.getOrNull()
    }

    /**
     * Clears the persisted pending submission once the server confirms or definitively resolves it.
     */
    fun clearPendingSubmission(accountUserId: String = currentAccountUserId()) {
        pendingSubmissionJsonByAccount.remove(accountUserId)
        snapshotPrefs?.edit()
            ?.remove(accountPrefKey(KEY_PENDING_SUBMISSION_JSON, accountUserId))
            ?.apply()
    }

    private fun persistHistoryCacheForAccount(
        accountUserId: String,
        threads: List<AgentConversationThread>
    ) {
        val nonIncognito = threads.filter { !it.isIncognito }
            .sortedByDescending { it.updatedAt }
            .take(MAX_PERSISTED_THREADS)
        val json = runCatching {
            apiClient.toHistoryJson(AgentConversationHistoryList(threads = nonIncognito))
        }.getOrNull() ?: return
        lastPersistedHistoryJsonByAccount[accountUserId] = json
        snapshotPrefs?.edit()
            ?.putString(accountPrefKey(KEY_CONVERSATION_HISTORY_JSON, accountUserId), json)
            ?.apply()
    }

    fun getConversationHistory(accountUserId: String = currentAccountUserId()): List<AgentConversationThread> {
        cachedThreadsByAccount[accountUserId]?.let { cached ->
            return cached.filter { !it.isIncognito }.sortedByDescending { it.updatedAt }
        }
        val raw = lastPersistedHistoryJsonByAccount[accountUserId]
            ?: snapshotPrefs?.getString(accountPrefKey(KEY_CONVERSATION_HISTORY_JSON, accountUserId), null)
            ?: if (accountUserId == DEFAULT_AGENT_ACCOUNT_ID) {
                snapshotPrefs?.getString(KEY_CONVERSATION_HISTORY_JSON, null)
            } else {
                null
            }
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            apiClient.parseHistoryJson(raw)?.threads.orEmpty()
                .filter { !it.isIncognito }
                .sortedByDescending { it.updatedAt }
        }.getOrDefault(emptyList())
    }

    fun upsertConversationThread(
        thread: AgentConversationThread,
        accountUserId: String = currentAccountUserId()
    ) {
        if (thread.isIncognito || thread.messages.isEmpty()) return
        val existingList = getConversationHistory(accountUserId)
        val previous = existingList.firstOrNull { it.conversationId == thread.conversationId }
        val resolvedTitle = resolvePersistentTitle(
            incomingTitle = thread.title,
            incomingHasServerTitle = thread.hasServerTitle,
            existingTitle = previous?.title,
            existingHasServerTitle = previous?.hasServerTitle == true
        )
        val effectiveThread = thread.copy(
            title = resolvedTitle.first,
            hasServerTitle = resolvedTitle.second
        )
        val updated = (listOf(effectiveThread) + existingList.filterNot { it.conversationId == thread.conversationId })
            .sortedByDescending { it.updatedAt }
            .take(MAX_PERSISTED_THREADS)
        cachedThreadsByAccount[accountUserId] = updated
        persistHistoryCacheForAccount(accountUserId, updated)
        if (agentChatDao != null) {
            ioPersistenceScope.launch {
                runCatching { saveThreadToRoom(effectiveThread, accountUserId = accountUserId) }
            }
        }
    }

    fun getConversationThread(
        conversationId: String,
        accountUserId: String = currentAccountUserId()
    ): AgentConversationThread? {
        return getConversationHistory(accountUserId).firstOrNull { it.conversationId == conversationId }
    }

    private fun resolvePersistentTitle(
        incomingTitle: String?,
        incomingHasServerTitle: Boolean,
        existingTitle: String?,
        existingHasServerTitle: Boolean
    ): Pair<String, Boolean> {
        val cleanIncoming = incomingTitle?.trim()?.takeIf { it.isNotBlank() }
        val cleanExisting = existingTitle?.trim()?.takeIf { it.isNotBlank() }
        return when {
            // Established server title is immutable against local fallback renames
            existingHasServerTitle && cleanExisting != null && !incomingHasServerTitle ->
                cleanExisting to true
            incomingHasServerTitle && cleanIncoming != null ->
                cleanIncoming to true
            existingHasServerTitle && cleanExisting != null ->
                cleanExisting to true
            cleanExisting != null && cleanExisting != "New conversation" && cleanExisting != "Conversation" ->
                cleanExisting to false
            cleanIncoming != null ->
                cleanIncoming to incomingHasServerTitle
            else ->
                "Conversation" to false
        }
    }

    // ========================================================================
    // Account-Scoped Room Cache Persistence for Threads, Messages, Artifacts & Active Runs
    // ========================================================================

    suspend fun loadAllThreadsFromRoom(
        accountUserId: String = currentAccountUserId()
    ): List<AgentConversationThread> {
        val dao = agentChatDao ?: return getConversationHistory(accountUserId).filter { !it.isArchived }
        return withContext(Dispatchers.IO) {
            val threadEntities = dao.getAllThreadsForAccount(accountUserId)
            val hydrated = threadEntities.map { entity ->
                val messages = dao.getMessagesForThreadForAccount(accountUserId, entity.threadId)
                    .map { it.toDomain() }
                entity.toDomain(messages)
            }.sortedByDescending { it.updatedAt }
            cachedThreadsByAccount[accountUserId] = hydrated
            hydrated
        }
    }

    suspend fun loadPinnedThreadsFromRoom(
        accountUserId: String = currentAccountUserId()
    ): List<AgentConversationThread> {
        val dao = agentChatDao
        if (dao == null) {
            return getConversationHistory(accountUserId)
                .filter { !it.isArchived && it.isPinned }
                .sortedWith(
                    compareByDescending<AgentConversationThread> { it.pinnedAt ?: 0L }
                        .thenByDescending { it.updatedAt }
                )
                .take(5)
        }
        return withContext(Dispatchers.IO) {
            dao.getPinnedThreadsForAccount(accountUserId).map { entity ->
                val messages = dao.getMessagesForThreadForAccount(accountUserId, entity.threadId)
                    .map { it.toDomain() }
                entity.toDomain(messages)
            }.take(5)
        }
    }

    suspend fun loadArchivedThreadsFromRoom(
        accountUserId: String = currentAccountUserId()
    ): List<AgentConversationThread> {
        val dao = agentChatDao
        if (dao == null) {
            return cachedArchivedThreadsByAccount[accountUserId].orEmpty()
                .filter { !it.isIncognito && it.isArchived }
                .sortedByDescending { it.archivedAt ?: it.updatedAt }
        }
        return withContext(Dispatchers.IO) {
            val entities = dao.getArchivedThreadsForAccount(accountUserId)
            val hydrated = entities.map { entity ->
                val messages = dao.getMessagesForThreadForAccount(accountUserId, entity.threadId)
                    .map { it.toDomain() }
                entity.toDomain(messages)
            }.sortedWith(
                compareByDescending<AgentConversationThread> { it.archivedAt ?: 0L }
                    .thenByDescending { it.updatedAt }
            )
            cachedArchivedThreadsByAccount[accountUserId] = hydrated
            hydrated
        }
    }

    suspend fun loadProjectsFromRoom(
        accountUserId: String = currentAccountUserId()
    ): List<AgentProject> {
        val dao = agentChatDao
        if (dao == null) {
            return cachedProjectsByAccount[accountUserId].orEmpty()
        }
        return withContext(Dispatchers.IO) {
            val entities = dao.getProjectsForAccount(accountUserId)
            val projects = entities.map { entity ->
                AgentProject(
                    id = entity.projectId,
                    name = entity.name,
                    createdAt = Instant.ofEpochMilli(entity.createdAt).toString(),
                    updatedAt = Instant.ofEpochMilli(entity.updatedAt).toString(),
                    threadCount = entity.threadCount
                )
            }
            if (projects.isNotEmpty()) {
                cachedProjectsByAccount[accountUserId] = projects
            }
            projects
        }
    }

    suspend fun loadProjectThreadsFromRoom(
        projectId: String,
        accountUserId: String = currentAccountUserId()
    ): List<AgentConversationThread> {
        val cleanProjectId = projectId.trim()
        if (cleanProjectId.isBlank()) return emptyList()
        val dao = agentChatDao
        if (dao == null) {
            return getConversationHistory(accountUserId)
                .filter { !it.isArchived && it.projectId == cleanProjectId }
                .sortedByDescending { it.updatedAt }
        }
        return withContext(Dispatchers.IO) {
            dao.getProjectThreadsForAccount(accountUserId, cleanProjectId).map { entity ->
                val messages = dao.getMessagesForThreadForAccount(accountUserId, entity.threadId)
                    .map { it.toDomain() }
                entity.toDomain(messages)
            }.sortedByDescending { it.updatedAt }
        }
    }

    suspend fun loadThreadFromRoom(
        threadId: String,
        accountUserId: String = currentAccountUserId()
    ): CachedThreadSnapshot? {
        val dao = agentChatDao
        if (dao == null) {
            val legacy = getConversationThread(threadId, accountUserId) ?: return null
            return CachedThreadSnapshot(thread = legacy)
        }
        return withContext(Dispatchers.IO) {
            val entity = dao.getThreadByIdForAccount(accountUserId, threadId)
            if (entity == null) {
                val legacy = getConversationThread(threadId, accountUserId) ?: return@withContext null
                return@withContext CachedThreadSnapshot(thread = legacy)
            }
            val messages = dao.getMessagesForThreadForAccount(accountUserId, threadId).map { it.toDomain() }
            val cursor = if (!entity.nextCursorBeforeCreatedAt.isNullOrBlank() || !entity.nextCursorBeforeId.isNullOrBlank()) {
                AgentThreadCursor(
                    beforeCreatedAt = entity.nextCursorBeforeCreatedAt,
                    beforeId = entity.nextCursorBeforeId
                )
            } else {
                null
            }
            CachedThreadSnapshot(
                thread = entity.toDomain(messages),
                hasMore = entity.hasMoreHistory,
                nextCursor = cursor,
                lastSyncedAt = entity.lastSyncedAt
            )
        }
    }

    /**
     * Persists a pending local user message (`clientMessageId`) into Room BEFORE calling `/api/v1/agent/start`
     * so retries and restarts never lose the submission identity or create duplicate user messages.
     */
    suspend fun persistPendingUserMessageToRoom(
        threadId: String,
        message: AgentMessage,
        titleHint: String? = null,
        isIncognito: Boolean = false,
        accountUserId: String = currentAccountUserId()
    ) {
        if (isIncognito || threadId.isBlank()) return
        val dao = agentChatDao ?: return
        withContext(Dispatchers.IO) {
            val prev = dao.getThreadByIdForAccount(accountUserId, threadId)
            val (resolvedTitle, hasServerTitle) = resolvePersistentTitle(
                incomingTitle = titleHint,
                incomingHasServerTitle = false,
                existingTitle = prev?.title,
                existingHasServerTitle = prev?.hasServerTitle == true
            )
            val now = maxOf(message.createdAt, prev?.updatedAt ?: 0L, clockMillis())
            dao.upsertThread(
                AgentThreadEntity(
                    accountUserId = accountUserId,
                    threadId = threadId,
                    title = resolvedTitle,
                    hasServerTitle = hasServerTitle,
                    subtitle = message.content.take(96).ifBlank { prev?.subtitle ?: "" },
                    isIncognito = false,
                    interactionId = prev?.interactionId,
                    lastRunId = prev?.lastRunId,
                    createdAt = prev?.createdAt?.takeIf { it > 0L } ?: message.createdAt,
                    updatedAt = now,
                    lastSyncedAt = prev?.lastSyncedAt ?: 0L,
                    hasMoreHistory = prev?.hasMoreHistory ?: false,
                    nextCursorBeforeCreatedAt = prev?.nextCursorBeforeCreatedAt,
                    nextCursorBeforeId = prev?.nextCursorBeforeId,
                    elapsedSeconds = prev?.elapsedSeconds,
                    lastStructuredResponseJson = prev?.lastStructuredResponseJson,
                    archivedAt = prev?.archivedAt,
                    pinnedAt = prev?.pinnedAt,
                    projectId = prev?.projectId
                )
            )
            dao.upsertMessage(message.toEntity(threadId, accountUserId))
        }
    }

    /**
     * Moves a pre-persisted pending local message from a temporary draft ID to the canonical server `threadId`
     * once `/api/v1/agent/start` assigns one, deleting the temporary draft row so no local phantom thread remains.
     */
    suspend fun migratePendingLocalThreadToServerThread(
        localDraftThreadId: String,
        serverThreadId: String,
        accountUserId: String = currentAccountUserId()
    ) {
        if (localDraftThreadId.isBlank() || serverThreadId.isBlank() || localDraftThreadId == serverThreadId) return
        val dao = agentChatDao ?: return
        withContext(Dispatchers.IO) {
            val draftMessages = dao.getMessagesForThreadForAccount(accountUserId, localDraftThreadId)
            if (draftMessages.isNotEmpty()) {
                dao.upsertMessages(draftMessages.map { it.copy(threadId = serverThreadId) })
            }
            dao.deleteMessagesForThreadForAccount(accountUserId, localDraftThreadId)
            dao.deleteThreadForAccount(accountUserId, localDraftThreadId)
        }
    }

    suspend fun saveThreadToRoom(
        thread: AgentConversationThread,
        hasMore: Boolean? = null,
        nextCursor: AgentThreadCursor? = null,
        lastSyncedAt: Long? = null,
        accountUserId: String = currentAccountUserId()
    ) {
        if (thread.isIncognito) return
        val dao = agentChatDao
        val prevEntity = if (dao != null) {
            withContext(Dispatchers.IO) {
                dao.getThreadByIdForAccount(accountUserId, thread.conversationId)
            }
        } else {
            null
        }
        val existingCache = getConversationHistory(accountUserId)
        val prevCached = existingCache.firstOrNull { it.conversationId == thread.conversationId }

        val (resolvedTitle, resolvedHasServerTitle) = resolvePersistentTitle(
            incomingTitle = thread.title,
            incomingHasServerTitle = thread.hasServerTitle,
            existingTitle = prevEntity?.title ?: prevCached?.title,
            existingHasServerTitle = (prevEntity?.hasServerTitle == true) || (prevCached?.hasServerTitle == true)
        )
        val normalizedThread = thread.copy(
            title = resolvedTitle,
            hasServerTitle = resolvedHasServerTitle,
            isIncognito = false
        )

        val updatedCache = (listOf(normalizedThread) + existingCache.filterNot { it.conversationId == thread.conversationId })
            .sortedByDescending { it.updatedAt }
            .take(MAX_PERSISTED_THREADS)
        cachedThreadsByAccount[accountUserId] = updatedCache
        persistHistoryCacheForAccount(accountUserId, updatedCache)

        if (dao == null) return
        withContext(Dispatchers.IO) {
            val prevMessages = dao.getMessagesForThreadForAccount(accountUserId, thread.conversationId)
            val normalizedMessages = normalizedThread.messages.map { raw ->
                val norm = raw.normalized()
                val srvId = norm.effectiveServerMessageId
                val matchingPrev = prevMessages.firstOrNull { prev ->
                    prev.id == norm.id ||
                        (!srvId.isNullOrBlank() && (prev.id == srvId || prev.serverMessageId == srvId)) ||
                        (!norm.clientMessageId.isNullOrBlank() && prev.clientMessageId == norm.clientMessageId) ||
                        (norm.role == "assistant" && !norm.effectiveRunId.isNullOrBlank() && prev.runId == norm.effectiveRunId)
                }
                val resolvedSeq = norm.seq?.takeIf { it > 0L }
                    ?: matchingPrev?.seq?.takeIf { it > 0L }
                val promoted = if (!srvId.isNullOrBlank() && (norm.id.startsWith("msg_user_") || norm.id.startsWith("msg_assistant_"))) {
                    norm.copy(id = srvId, serverMessageId = srvId, seq = resolvedSeq)
                } else {
                    norm.copy(seq = resolvedSeq)
                }
                promoted
            }

            val threadEntity = AgentThreadEntity(
                accountUserId = accountUserId,
                threadId = normalizedThread.conversationId,
                title = resolvedTitle,
                hasServerTitle = resolvedHasServerTitle,
                subtitle = normalizedThread.subtitle.ifBlank { prevEntity?.subtitle ?: "" },
                isIncognito = false,
                interactionId = normalizedThread.interactionId ?: prevEntity?.interactionId,
                lastRunId = normalizedThread.runId ?: prevEntity?.lastRunId,
                createdAt = prevEntity?.createdAt?.takeIf { it > 0L }
                    ?: normalizedThread.createdAt.takeIf { it > 0L }
                    ?: normalizedThread.updatedAt,
                updatedAt = maxOf(normalizedThread.updatedAt, prevEntity?.updatedAt ?: 0L),
                lastSyncedAt = lastSyncedAt ?: prevEntity?.lastSyncedAt ?: 0L,
                hasMoreHistory = hasMore ?: prevEntity?.hasMoreHistory ?: false,
                nextCursorBeforeCreatedAt = nextCursor?.beforeCreatedAt ?: prevEntity?.nextCursorBeforeCreatedAt,
                nextCursorBeforeId = nextCursor?.beforeId ?: prevEntity?.nextCursorBeforeId,
                elapsedSeconds = normalizedThread.elapsedSeconds ?: prevEntity?.elapsedSeconds,
                lastStructuredResponseJson = normalizedThread.structuredResponse?.let {
                    runCatching { apiClient.toStructuredResponseJson(it) }.getOrNull()
                } ?: prevEntity?.lastStructuredResponseJson,
                archivedAt = normalizedThread.archivedAt ?: prevEntity?.archivedAt,
                pinnedAt = normalizedThread.pinnedAt ?: prevEntity?.pinnedAt,
                projectId = normalizedThread.projectId ?: prevEntity?.projectId
            )
            dao.upsertThread(threadEntity)

            if (normalizedMessages.isNotEmpty()) {
                val newEntities = normalizedMessages.map { msg -> msg.toEntity(normalizedThread.conversationId, accountUserId) }
                val newIds = newEntities.map { it.id }.toSet()
                // Remove obsolete local optimistic rows that were promoted to confirmed serverMessageIds
                // as well as empty in-flight/failed assistant placeholders that were never completed.
                val supersededLocalIds = prevMessages.filter { prev ->
                    prev.id !in newIds && (
                        (!prev.clientMessageId.isNullOrBlank() &&
                            normalizedMessages.any { it.clientMessageId == prev.clientMessageId }) ||
                            (!prev.serverMessageId.isNullOrBlank() &&
                                normalizedMessages.any { it.effectiveServerMessageId == prev.serverMessageId }) ||
                            (!prev.runId.isNullOrBlank() &&
                                prev.role == "assistant" &&
                                normalizedMessages.any { it.effectiveRunId == prev.runId && it.role == "assistant" }) ||
                            (prev.role == "assistant" &&
                                prev.status != "completed" &&
                                prev.content.isBlank() &&
                                prev.structuredResponseJson.isNullOrBlank())
                        )
                }.map { it.id }
                if (supersededLocalIds.isNotEmpty()) {
                    dao.deleteMessagesByIdsForAccount(accountUserId, normalizedThread.conversationId, supersededLocalIds)
                }
                dao.upsertMessages(newEntities)

                val artifacts = extractArtifactsFromMessages(
                    threadId = normalizedThread.conversationId,
                    messages = normalizedMessages,
                    accountUserId = accountUserId
                )
                if (artifacts.isNotEmpty()) {
                    dao.upsertArtifacts(artifacts)
                }
            }
        }
    }

    suspend fun saveActiveRunToRoom(
        runId: String,
        threadId: String?,
        clientMessageId: String?,
        interactionId: String?,
        prompt: String,
        status: String,
        accountUserId: String = currentAccountUserId()
    ) {
        if (runId.isBlank()) return
        val dao = agentChatDao ?: return
        withContext(Dispatchers.IO) {
            dao.upsertActiveRun(
                AgentActiveRunEntity(
                    accountUserId = accountUserId,
                    runId = runId,
                    threadId = sanitizeServerConversationId(threadId),
                    clientMessageId = clientMessageId,
                    interactionId = interactionId,
                    prompt = prompt,
                    status = status,
                    updatedAt = clockMillis()
                )
            )
        }
    }

    suspend fun loadActiveRunsFromRoom(
        accountUserId: String = currentAccountUserId()
    ): List<AgentActiveRunEntity> {
        val dao = agentChatDao ?: return emptyList()
        return withContext(Dispatchers.IO) {
            dao.getActiveRunsForAccount(accountUserId)
        }
    }

    suspend fun loadActiveRunsForThreadFromRoom(
        threadId: String,
        accountUserId: String = currentAccountUserId()
    ): List<AgentActiveRunEntity> {
        val dao = agentChatDao ?: return emptyList()
        return withContext(Dispatchers.IO) {
            dao.getActiveRunsForThread(accountUserId, threadId)
        }
    }

    suspend fun clearActiveRunFromRoom(
        runId: String,
        accountUserId: String = currentAccountUserId()
    ) {
        if (runId.isBlank()) return
        val dao = agentChatDao ?: return
        withContext(Dispatchers.IO) {
            dao.deleteActiveRun(accountUserId, runId)
        }
    }

    suspend fun clearActiveRunsForThreadFromRoom(
        threadId: String,
        accountUserId: String = currentAccountUserId()
    ) {
        if (threadId.isBlank()) return
        val dao = agentChatDao ?: return
        withContext(Dispatchers.IO) {
            dao.deleteActiveRunsForThread(accountUserId, threadId)
        }
    }

    suspend fun getPersistedArtifactsForThread(
        threadId: String,
        accountUserId: String = currentAccountUserId()
    ): List<AgentArtifactEntity> {
        val dao = agentChatDao ?: return emptyList()
        return withContext(Dispatchers.IO) {
            dao.getArtifactsForThreadForAccount(accountUserId, threadId)
        }
    }

    suspend fun getPersistedArtifactById(
        artifactId: String,
        accountUserId: String = currentAccountUserId()
    ): AgentArtifactEntity? {
        val dao = agentChatDao ?: return null
        return withContext(Dispatchers.IO) {
            dao.getArtifactByIdForAccount(accountUserId, artifactId)
        }
    }

    fun hasRoomDatabase(): Boolean = agentChatDao != null

    /**
     * Spec v1.2 §2.2 & §2.5: Reactive Room Flow emitting the thread's messages ordered strictly
     * by server `seq` ascending — single source of truth for the chat screen.
     */
    fun observeThreadMessagesFromRoom(
        threadId: String,
        accountUserId: String = currentAccountUserId()
    ): Flow<List<AgentMessage>> {
        val dao = agentChatDao ?: return emptyFlow()
        if (threadId.isBlank()) return emptyFlow()
        return dao.observeMessagesForThreadForAccount(accountUserId, threadId)
            .map { entities -> orderThreadMessagesByTurn(entities.map { it.toDomain() }) }
    }

    /**
     * Reactive Room Flow emitting all non-incognito threads for [accountUserId] ordered newest first.
     */
    fun observeAccountThreadsFromRoom(
        accountUserId: String = currentAccountUserId()
    ): Flow<List<AgentConversationThread>> {
        val dao = agentChatDao ?: return emptyFlow()
        return dao.observeAllThreadsForAccount(accountUserId)
            .map { entities -> entities.map { it.toDomain(emptyList()) } }
    }

    suspend fun getMaxConfirmedSeqFromRoom(
        threadId: String,
        accountUserId: String = currentAccountUserId()
    ): Long {
        val dao = agentChatDao ?: return 0L
        if (threadId.isBlank()) return 0L
        return withContext(Dispatchers.IO) {
            dao.getMaxConfirmedSeqForThread(accountUserId, threadId) ?: 0L
        }
    }

    suspend fun getNextLocalSeqFromRoom(
        threadId: String,
        accountUserId: String = currentAccountUserId()
    ): Long {
        val dao = agentChatDao ?: return 1L
        if (threadId.isBlank()) return 1L
        return withContext(Dispatchers.IO) {
            (dao.getMaxSeqForThread(accountUserId, threadId) ?: 0L) + 1L
        }
    }

    /**
     * Spec v1.2 §2.4: Reconciles `/api/v1/agent/start` confirmation into Room in one place:
     * - Migrates draft thread if needed.
     * - Updates the local user row matching `clientMessageId` with `userMessageId`, `userSeq`, `status = "completed"`.
     * - Upserts a single assistant placeholder row (`assistantMessageId`, `assistantSeq`, `runId`, `status`)
     *   without ever appending a duplicate assistant row.
     */
    suspend fun reconcileStartRunInRoom(
        serverThreadId: String,
        localDraftThreadId: String?,
        clientMessageId: String,
        userMessageId: String?,
        userSeq: Long?,
        assistantMessageId: String?,
        assistantSeq: Long?,
        assistantStatus: String?,
        runId: String?,
        structuredResponse: com.example.agent.model.AgentStructuredResponse? = null,
        fallbackUserContent: String = "",
        fallbackUserAttachments: List<AgentAttachment> = emptyList(),
        titleHint: String? = null,
        hasServerTitleHint: Boolean = false,
        isIncognito: Boolean = false,
        accountUserId: String = currentAccountUserId()
    ) {
        if (isIncognito || serverThreadId.isBlank()) return
        val dao = agentChatDao ?: return
        withContext(Dispatchers.IO) {
            if (!localDraftThreadId.isNullOrBlank() && localDraftThreadId != serverThreadId) {
                val draftMessages = dao.getMessagesForThreadForAccount(accountUserId, localDraftThreadId)
                if (draftMessages.isNotEmpty()) {
                    dao.upsertMessages(draftMessages.map { it.copy(threadId = serverThreadId) })
                }
                dao.deleteMessagesForThreadForAccount(accountUserId, localDraftThreadId)
                dao.deleteThreadForAccount(accountUserId, localDraftThreadId)
            }

            val now = clockMillis()
            val prevThread = dao.getThreadByIdForAccount(accountUserId, serverThreadId)
            val (resolvedTitle, hasServerTitle) = resolvePersistentTitle(
                incomingTitle = titleHint,
                incomingHasServerTitle = hasServerTitleHint,
                existingTitle = prevThread?.title,
                existingHasServerTitle = prevThread?.hasServerTitle == true
            )
            dao.upsertThread(
                AgentThreadEntity(
                    accountUserId = accountUserId,
                    threadId = serverThreadId,
                    title = resolvedTitle,
                    hasServerTitle = hasServerTitle,
                    subtitle = fallbackUserContent.take(96).ifBlank { prevThread?.subtitle ?: "" },
                    isIncognito = false,
                    interactionId = prevThread?.interactionId,
                    lastRunId = runId ?: prevThread?.lastRunId,
                    createdAt = prevThread?.createdAt?.takeIf { it > 0L } ?: now,
                    updatedAt = maxOf(now, prevThread?.updatedAt ?: 0L),
                    lastSyncedAt = prevThread?.lastSyncedAt ?: 0L,
                    hasMoreHistory = prevThread?.hasMoreHistory ?: false,
                    nextCursorBeforeCreatedAt = prevThread?.nextCursorBeforeCreatedAt,
                    nextCursorBeforeId = prevThread?.nextCursorBeforeId,
                    elapsedSeconds = prevThread?.elapsedSeconds,
                    lastStructuredResponseJson = prevThread?.lastStructuredResponseJson,
                    archivedAt = prevThread?.archivedAt,
                    pinnedAt = prevThread?.pinnedAt,
                    projectId = prevThread?.projectId
                )
            )

            val existingMsgs = dao.getMessagesForThreadForAccount(accountUserId, serverThreadId)
            val maxSeq = existingMsgs.maxOfOrNull { it.seq } ?: 0L

            // 1. Reconcile user message by clientMessageId
            val existingUser = existingMsgs.firstOrNull {
                it.role == "user" && (
                    it.clientMessageId == clientMessageId ||
                        it.id == "msg_user_$clientMessageId" ||
                        it.id == clientMessageId ||
                        (!userMessageId.isNullOrBlank() && (it.id == userMessageId || it.serverMessageId == userMessageId))
                    )
            }
            val canonicalUserId = userMessageId?.takeIf { it.isNotBlank() }
                ?: existingUser?.serverMessageId
                ?: existingUser?.id
                ?: "msg_user_$clientMessageId"
            val resolvedUserSeq = userSeq?.takeIf { it > 0L }
                ?: existingUser?.seq?.takeIf { it > 0L }
                ?: (maxSeq + 1L)

            if (existingUser != null && existingUser.id != canonicalUserId) {
                dao.deleteMessagesByIdsForAccount(accountUserId, serverThreadId, listOf(existingUser.id))
            }
            val updatedUser = (existingUser?.toDomain() ?: AgentMessage(
                id = canonicalUserId,
                role = "user",
                content = fallbackUserContent,
                createdAt = now,
                attachments = fallbackUserAttachments,
                clientMessageId = clientMessageId
            )).copy(
                id = canonicalUserId,
                serverMessageId = userMessageId?.takeIf { it.isNotBlank() } ?: existingUser?.serverMessageId,
                clientMessageId = clientMessageId,
                isPendingLocal = false,
                seq = resolvedUserSeq,
                status = "completed"
            )
            dao.upsertMessage(updatedUser.toEntity(serverThreadId, accountUserId))

            // 2. Reconcile or upsert single assistant placeholder/reply by assistantMessageId or runId
            val cleanAssistantId = assistantMessageId?.takeIf { it.isNotBlank() }
            val cleanRunId = runId?.takeIf { it.isNotBlank() }
            if (cleanAssistantId != null || cleanRunId != null) {
                val existingAssistant = existingMsgs.firstOrNull {
                    it.role == "assistant" && (
                        (cleanAssistantId != null && (it.id == cleanAssistantId || it.serverMessageId == cleanAssistantId)) ||
                            (cleanRunId != null && (it.runId == cleanRunId || it.id == "msg_assistant_$cleanRunId"))
                        )
                }
                val canonicalAssistantId = cleanAssistantId
                    ?: existingAssistant?.serverMessageId
                    ?: existingAssistant?.id
                    ?: "msg_assistant_$cleanRunId"
                val resolvedAssistantSeq = assistantSeq?.takeIf { it > 0L }
                    ?: existingAssistant?.seq?.takeIf { it > 0L }
                    ?: (resolvedUserSeq + 1L)
                val resolvedAssistantStatus = assistantStatus?.takeIf { it.isNotBlank() }
                    ?: if (structuredResponse != null) "completed" else "running"

                if ((resolvedAssistantStatus == "failed" || resolvedAssistantStatus == "cancelled") &&
                    structuredResponse == null &&
                    existingAssistant?.content.isNullOrBlank() &&
                    existingAssistant?.structuredResponseJson.isNullOrBlank()
                ) {
                    if (existingAssistant != null) {
                        dao.deleteMessagesByIdsForAccount(accountUserId, serverThreadId, listOf(existingAssistant.id))
                    }
                    return@withContext
                }

                if (existingAssistant != null && existingAssistant.id != canonicalAssistantId) {
                    dao.deleteMessagesByIdsForAccount(accountUserId, serverThreadId, listOf(existingAssistant.id))
                }
                val updatedAssistant = (existingAssistant?.toDomain() ?: AgentMessage(
                    id = canonicalAssistantId,
                    role = "assistant",
                    content = structuredResponse?.summaryText.orEmpty(),
                    createdAt = now + 1L,
                    structuredResponse = structuredResponse,
                    turnRunId = cleanRunId,
                    runId = cleanRunId
                )).copy(
                    id = canonicalAssistantId,
                    serverMessageId = cleanAssistantId ?: existingAssistant?.serverMessageId,
                    turnRunId = cleanRunId ?: existingAssistant?.runId,
                    runId = cleanRunId ?: existingAssistant?.runId,
                    content = structuredResponse?.summaryText?.takeIf { it.isNotBlank() }
                        ?: existingAssistant?.content.orEmpty(),
                    structuredResponse = structuredResponse ?: existingAssistant?.toDomain()?.structuredResponse,
                    isPendingLocal = resolvedAssistantStatus != "completed",
                    seq = resolvedAssistantSeq,
                    status = resolvedAssistantStatus
                )
                dao.upsertMessage(updatedAssistant.toEntity(serverThreadId, accountUserId))
            }
        }
    }

    /**
     * Marks a local pending user message as failed in Room (Spec v1.2 §2.2 status = "failed").
     */
    suspend fun markPendingUserMessageFailedInRoom(
        threadId: String,
        clientMessageId: String,
        accountUserId: String = currentAccountUserId()
    ) {
        if (threadId.isBlank() || clientMessageId.isBlank()) return
        val dao = agentChatDao ?: return
        withContext(Dispatchers.IO) {
            val msgs = dao.getMessagesForThreadForAccount(accountUserId, threadId)
            val target = msgs.firstOrNull {
                it.role == "user" && (it.clientMessageId == clientMessageId || it.id == "msg_user_$clientMessageId")
            } ?: return@withContext
            dao.upsertMessage(target.copy(status = "failed", isPendingLocal = true))
        }
    }

    private fun AgentMessage.toEntity(
        threadId: String,
        accountUserId: String = currentAccountUserId()
    ): AgentMessageEntity {
        val normalized = this.normalized()
        val canonicalId = normalized.serverMessageId?.takeIf { it.isNotBlank() } ?: normalized.id
        return AgentMessageEntity(
            accountUserId = accountUserId,
            id = canonicalId,
            threadId = threadId,
            serverMessageId = normalized.serverMessageId,
            clientMessageId = normalized.clientMessageId,
            runId = normalized.effectiveRunId,
            role = normalized.role,
            content = normalized.content,
            createdAt = normalized.createdAt,
            createdAtIso = normalized.createdAtIso
                ?: runCatching { Instant.ofEpochMilli(normalized.createdAt).toString() }.getOrNull(),
            isPendingLocal = normalized.isPendingLocal,
            structuredResponseJson = normalized.structuredResponse?.let {
                runCatching { apiClient.toStructuredResponseJson(it) }.getOrNull()
            },
            attachmentsJson = normalized.attachments.takeIf { it.isNotEmpty() }?.let {
                runCatching { apiClient.toAttachmentsJson(it) }.getOrNull()
            },
            elapsedSeconds = normalized.elapsedSeconds,
            completedStepsJson = normalized.completedSteps.takeIf { it.isNotEmpty() }?.let {
                runCatching { apiClient.toStringListJson(it) }.getOrNull()
            },
            feedbackRating = normalized.effectiveFeedbackRating,
            seq = normalized.seq ?: 0L,
            status = normalized.effectiveStatus
        )
    }

    private fun AgentMessageEntity.toDomain(): AgentMessage {
        return AgentMessage(
            id = id,
            role = role,
            content = content,
            createdAt = createdAt,
            createdAtIso = createdAtIso,
            structuredResponse = structuredResponseJson?.let {
                runCatching { apiClient.parseStructuredResponseJson(it) }.getOrNull()
            },
            attachments = attachmentsJson?.let {
                runCatching { apiClient.parseAttachmentsJson(it) }.getOrDefault(emptyList())
            }.orEmpty(),
            elapsedSeconds = elapsedSeconds,
            completedSteps = completedStepsJson?.let {
                runCatching { apiClient.parseStringListJson(it) }.getOrDefault(emptyList())
            }.orEmpty(),
            clientMessageId = clientMessageId,
            serverMessageId = serverMessageId,
            turnRunId = runId,
            runId = runId,
            isPendingLocal = isPendingLocal,
            feedbackRating = AgentMessage.normalizeFeedbackRating(feedbackRating),
            seq = seq,
            status = status
        )
    }

    private fun AgentThreadEntity.toDomain(messages: List<AgentMessage>): AgentConversationThread {
        return AgentConversationThread(
            conversationId = threadId,
            interactionId = interactionId,
            runId = lastRunId,
            title = title,
            subtitle = subtitle,
            updatedAt = updatedAt,
            createdAt = if (createdAt > 0L) createdAt else updatedAt,
            hasServerTitle = hasServerTitle,
            isIncognito = isIncognito,
            messages = messages,
            structuredResponse = lastStructuredResponseJson?.let {
                runCatching { apiClient.parseStructuredResponseJson(it) }.getOrNull()
            },
            elapsedSeconds = elapsedSeconds,
            archivedAt = archivedAt,
            pinnedAt = pinnedAt,
            projectId = projectId
        )
    }
}
