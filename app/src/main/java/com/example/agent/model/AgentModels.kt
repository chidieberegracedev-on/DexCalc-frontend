package com.example.agent.model

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import java.util.Locale
import java.util.TimeZone
import java.util.UUID

/**
 * Risk classification for local Android tools exposed to the DexCalc AI Agent.
 */
enum class ToolRiskClassification {
    READ_ONLY,
    REVERSIBLE_WRITE,
    DESTRUCTIVE_OR_SENSITIVE;

    val requiresExplicitUserApproval: Boolean
        get() = this == DESTRUCTIVE_OR_SENSITIVE
}

/**
 * Canonical agent run lifecycle states matching the backend v1 specification.
 */
enum class AgentRunStatus(val wireName: String) {
    IDLE("idle"),
    PLANNING("planning"),
    SKILL_LOADED("skill_loaded"),
    EXECUTING_LOCAL_TOOLS("executing_local_tools"),
    AWAITING_CONTINUATION("awaiting_continuation"),
    AWAITING_APPROVAL("awaiting_approval"),
    STREAMING_RESPONSE("streaming_response"),
    COMPLETED("completed"),
    FAILED("failed"),
    CANCELLED("cancelled");

    val isTerminal: Boolean
        get() = this == COMPLETED || this == FAILED || this == CANCELLED

    companion object {
        fun fromWireName(value: String?): AgentRunStatus {
            val normalized = value?.trim()?.lowercase() ?: return IDLE
            return entries.firstOrNull { it.wireName == normalized }
                ?: when (normalized) {
                    "queued", "created", "starting", "submitted", "pending", "thinking", "started", "waiting" -> PLANNING
                    "running", "in_progress", "processing", "working", "tool_started", "tool_completed",
                    "requires_action", "awaiting_tool_results", "awaiting_tools", "running_tools", "tool_calls", "tool_use" -> EXECUTING_LOCAL_TOOLS
                    "awaiting_continue", "continuing" -> AWAITING_CONTINUATION
                    "assistant_delta", "streaming" -> STREAMING_RESPONSE
                    "pending_approval", "requires_approval", "requires_user_approval" -> AWAITING_APPROVAL
                    "done", "succeeded", "finished", "success" -> COMPLETED
                    "error", "errored", "timeout", "timed_out", "incomplete" -> FAILED
                    "canceled", "aborted" -> CANCELLED
                    else -> IDLE
                }
        }
    }
}

/**
 * Real backend progress event types emitted during an agent run.
 */
enum class AgentEventType(val wireValue: String) {
    PLANNING("planning"),
    ROUTE_SELECTED("route_selected"),
    SKILL_ACTIVATED("skill_activated"),
    SKILL_LOADED("skill_loaded"),
    SERVER_TOOL_STARTED("server_tool_started"),
    SERVER_TOOL_COMPLETED("server_tool_completed"),
    TOOL_VALIDATION_FAILED("tool_validation_failed"),
    TOOL_STARTED("tool_started"),
    TOOL_COMPLETED("tool_completed"),
    BUILD_PLAN_STARTED("build_plan_started"),
    BUILD_PLAN_COMPLETED("build_plan_completed"),
    BUILD_FILE_STARTED("build_file_started"),
    BUILD_FILE_COMPLETED("build_file_completed"),
    BLOCK_COMPLETED("block.completed"),
    AWAITING_APPROVAL("awaiting_approval"),
    ASSISTANT_DELTA("assistant_delta"),
    COMPLETED("completed"),
    FAILED("failed"),
    CANCELLED("cancelled"),
    UNKNOWN("unknown");

    companion object {
        fun fromWireValue(raw: String?): AgentEventType {
            val clean = raw?.trim()?.lowercase() ?: return UNKNOWN
            if (clean.isEmpty()) return UNKNOWN
            return entries.firstOrNull { it != UNKNOWN && it.wireValue == clean }
                ?: when (clean) {
                    "queued", "starting", "started", "in_progress" -> PLANNING
                    "tool_call", "tool_running" -> TOOL_STARTED
                    "tool_result", "tool_done" -> TOOL_COMPLETED
                    "pending_approval", "requires_approval" -> AWAITING_APPROVAL
                    "delta", "text_delta" -> ASSISTANT_DELTA
                    "done", "succeeded", "finished" -> COMPLETED
                    "error", "errored" -> FAILED
                    "canceled", "aborted" -> CANCELLED
                    else -> UNKNOWN
                }
        }
    }
}

/**
 * Real-time or polled progress event emitted during an agent run.
 */
@JsonClass(generateAdapter = true)
data class AgentEvent(
    @Json(name = "id") val id: String = "evt_${System.nanoTime()}",
    @Json(name = "runId") val runId: String = "",
    @Json(name = "type") val type: String = AgentEventType.PLANNING.wireValue,
    @Json(name = "timestamp") val timestamp: Long = System.currentTimeMillis(),
    @Json(name = "title") val title: String? = null,
    @Json(name = "message") val message: String? = null,
    @Json(name = "skillId") val skillId: String? = null,
    @Json(name = "toolId") val toolId: String? = null,
    @Json(name = "toolRequestId") val toolRequestId: String? = null,
    @Json(name = "deltaText") val deltaText: String? = null,
    @Json(name = "errorCode") val errorCode: String? = null,
    @Json(name = "route") val route: String? = null,
    @Json(name = "blockType") val blockType: String? = null,
    @Json(name = "fileName") val fileName: String? = null,
    @Json(name = "messageId") val eventMessageId: String? = null,
    @Json(name = "assistantMessageId") val assistantMessageId: String? = null,
    /** Plain-language explanation of what the server is doing in this step and why (shown under the step title). */
    @Json(name = "detail") val detail: String? = null
) {
    val parsedType: AgentEventType
        get() = AgentEventType.fromWireValue(type)

    val effectiveAssistantMessageId: String?
        get() = assistantMessageId?.trim()?.takeIf { it.isNotBlank() }
            ?: eventMessageId?.trim()?.takeIf { it.isNotBlank() }
}

/**
 * Upload status for multimodal composer attachments in the 3-step upload pipeline.
 * Strictly models storage upload lifecycle (`pending_upload`/`pending`, `uploading`, `ready`, `failed`),
 * separate from backend document extraction status ([AgentAttachmentExtractionStatus]).
 */
enum class AgentAttachmentUploadStatus(val wireValue: String) {
    SELECTED("selected"),
    PENDING("pending"),
    PREPARING("preparing"),
    UPLOAD_URL_READY("upload_url_ready"),
    UPLOADING("uploading"),
    COMPLETING("completing"),
    READY("ready"),
    FAILED("failed");

    val isInProgress: Boolean
        get() = this == SELECTED ||
            this == PENDING ||
            this == PREPARING ||
            this == UPLOAD_URL_READY ||
            this == UPLOADING ||
            this == COMPLETING

    companion object {
        fun fromWire(value: String?): AgentAttachmentUploadStatus {
            val clean = value?.trim()?.lowercase() ?: return READY
            return when (clean) {
                "selected" -> SELECTED
                "pending", "pending_upload" -> PENDING
                "preparing" -> PREPARING
                "upload_url_ready" -> UPLOAD_URL_READY
                "uploading" -> UPLOADING
                "completing" -> COMPLETING
                "ready" -> READY
                "failed", "error" -> FAILED
                else -> READY
            }
        }
    }
}

/**
 * Separate backend document-processing / text-extraction lifecycle status.
 * An uploaded attachment with `uploadStatus == ready` remains sendable to `/start` even while
 * extraction is still `pending` or `processing`.
 */
enum class AgentAttachmentExtractionStatus(val wireValue: String) {
    PENDING("pending"),
    PROCESSING("processing"),
    READY("ready"),
    COMPLETED("completed"),
    FAILED("failed"),
    SKIPPED("skipped");

    val isInProgress: Boolean
        get() = this == PENDING || this == PROCESSING

    companion object {
        fun fromWire(value: String?): AgentAttachmentExtractionStatus? {
            val clean = value?.trim()?.lowercase()?.takeIf { it.isNotEmpty() } ?: return null
            return when (clean) {
                "pending", "queued" -> PENDING
                "processing", "extracting", "in_progress", "running" -> PROCESSING
                "ready", "done", "succeeded" -> READY
                "completed" -> COMPLETED
                "failed", "error" -> FAILED
                "skipped", "not_applicable", "none" -> SKIPPED
                else -> null
            }
        }
    }
}

/**
 * Selected attachment on a user message or composer draft.
 */
@JsonClass(generateAdapter = true)
data class AgentAttachment(
    @Json(name = "id") val id: String = "att_${System.nanoTime()}",
    @Json(name = "name") val name: String,
    @Json(name = "mimeType") val mimeType: String = "application/octet-stream",
    @Json(name = "sizeBytes") val sizeBytes: Long? = null,
    @Json(name = "uriString") val uriString: String? = null,
    @Json(name = "kind") val kind: String = "file", // "photo" | "camera" | "file"
    @Json(name = "statusNote") val statusNote: String? = null,
    @Json(name = "remoteAttachmentId") val remoteAttachmentId: String? = null,
    @Json(name = "uploadStatus") val uploadStatus: String = AgentAttachmentUploadStatus.READY.wireValue,
    @Json(name = "extractionStatus") val extractionStatus: String? = null,
    @Json(name = "uploadProgress") val uploadProgress: Float = 1f,
    @Json(name = "sha256") val sha256: String? = null,
    @Json(name = "previewUrl") val previewUrl: String? = null,
    @Json(name = "errorMessage") val errorMessage: String? = null,
    @Json(name = "pageCount") val pageCount: Int? = null,
    @Json(name = "failedStage") val failedStage: String? = null,
    @Json(name = "errorCode") val errorCode: String? = null,
    @Json(name = "httpStatusCode") val httpStatusCode: Int? = null,
    @Json(name = "localTempFilePath") val localTempFilePath: String? = null,
    @Json(name = "uploadId") val uploadId: String? = null,
    @Json(name = "attachmentId") val attachmentId: String? = null,
    @Json(name = "thumbUrl") val thumbUrl: String? = null,
    @Json(name = "downloadUrl") val downloadUrl: String? = null,
    @Json(name = "signedUrl") val signedUrl: String? = null,
    @Json(name = "isFromLibrary") val isFromLibrary: Boolean = false
) {
    /**
     * Strictly the permanent account-wide Library item ID (`agent_user_uploads.id`).
     * Never falls back to a thread-scoped `attachmentId` / `remoteAttachmentId`, and rejects URLs,
     * local URIs, storage paths, filenames, or synthetic local prefix IDs.
     */
    val libraryUploadId: String?
        get() = uploadId?.trim()?.takeIf { isValidServerIdentifier(it) }

    /**
     * Strictly the conversation/thread-scoped attachment ID (`agent_thread_attachments.id`).
     * Kept separate from [libraryUploadId] so a prior thread's attachment ID is never sent as an `uploadId`.
     */
    val threadScopedAttachmentId: String?
        get() = (attachmentId ?: remoteAttachmentId)
            ?.trim()
            ?.takeIf { isValidServerIdentifier(it) && it != libraryUploadId }

    /**
     * Identifier used for preview/download resolution (`libraryUploadId` preferred, falling back to
     * `threadScopedAttachmentId`). Do NOT use this blindly as a Library `uploadId` in `/start` requests;
     * use [libraryUploadId] and [threadScopedAttachmentId] separately.
     */
    val effectiveUploadId: String?
        get() = libraryUploadId ?: threadScopedAttachmentId

    val effectiveThumbUrl: String?
        get() = thumbUrl?.trim()?.takeIf { it.isNotBlank() }
            ?: previewUrl?.trim()?.takeIf { it.isNotBlank() }
            ?: signedUrl?.trim()?.takeIf { it.isNotBlank() }

    val effectivePreviewUrl: String?
        get() = previewUrl?.trim()?.takeIf { it.isNotBlank() }
            ?: signedUrl?.trim()?.takeIf { it.isNotBlank() }
            ?: downloadUrl?.trim()?.takeIf { it.isNotBlank() }
            ?: thumbUrl?.trim()?.takeIf { it.isNotBlank() }

    val parsedUploadStatus: AgentAttachmentUploadStatus
        get() = AgentAttachmentUploadStatus.fromWire(uploadStatus)

    val parsedExtractionStatus: AgentAttachmentExtractionStatus?
        get() = AgentAttachmentExtractionStatus.fromWire(extractionStatus)

    val isExtractionInProgress: Boolean
        get() = parsedExtractionStatus?.isInProgress == true

    /**
     * Returns a copy safe for sending to backend `clientContext.attachments` or persisting in Room
     * without leaking internal app cache paths, local `file://`/`content://` URIs, or signed URLs.
     */
    fun sanitizedForWireContext(): AgentAttachment = copy(
        localTempFilePath = null,
        uriString = null,
        previewUrl = null,
        thumbUrl = null,
        downloadUrl = null,
        signedUrl = null
    )

    /**
     * Concise, truthful failure diagnostic text for the attachment card UI (preserves backend/HTTP detail).
     */
    val conciseFailureLabel: String
        get() {
            val code = errorCode?.trim().orEmpty()
            val msg = errorMessage?.trim().orEmpty()
            return when {
                code == "UNSUPPORTED_IMAGE_FORMAT" || code == "UNSUPPORTED_ATTACHMENT_TYPE" -> "Unsupported type"
                code == "ATTACHMENT_TOO_LARGE" -> "File > 15 MB"
                code == "ATTACHMENT_EMPTY" -> "Empty file"
                code == "ATTACHMENT_READ_ERROR" -> "Read failed"
                code == "AUTH_REQUIRED" || httpStatusCode == 401 -> "Sign in required"
                httpStatusCode != null -> "Error $httpStatusCode"
                msg.isNotBlank() && msg.length <= 24 -> msg
                code.isNotBlank() -> code.lowercase(Locale.US).replace('_', ' ').replaceFirstChar { it.uppercase() }
                else -> "Upload failed"
            }
        }

    val isImage: Boolean
        get() = mimeType.startsWith("image/", ignoreCase = true) ||
            kind.equals("photo", ignoreCase = true) ||
            kind.equals("camera", ignoreCase = true) ||
            name.endsWith(".png", ignoreCase = true) ||
            name.endsWith(".jpg", ignoreCase = true) ||
            name.endsWith(".jpeg", ignoreCase = true) ||
            name.endsWith(".webp", ignoreCase = true)

    val isPdf: Boolean
        get() = mimeType.equals("application/pdf", ignoreCase = true) ||
            name.endsWith(".pdf", ignoreCase = true)

    val isWordDocument: Boolean
        get() = mimeType.equals("application/vnd.openxmlformats-officedocument.wordprocessingml.document", ignoreCase = true) ||
            mimeType.equals("application/msword", ignoreCase = true) ||
            name.endsWith(".docx", ignoreCase = true) ||
            name.endsWith(".doc", ignoreCase = true)

    val isSpreadsheet: Boolean
        get() = mimeType.equals("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", ignoreCase = true) ||
            mimeType.equals("application/vnd.ms-excel", ignoreCase = true) ||
            mimeType.equals("text/csv", ignoreCase = true) ||
            name.endsWith(".xlsx", ignoreCase = true) ||
            name.endsWith(".xls", ignoreCase = true) ||
            name.endsWith(".csv", ignoreCase = true)

    val isPresentation: Boolean
        get() = mimeType.equals("application/vnd.openxmlformats-officedocument.presentationml.presentation", ignoreCase = true) ||
            mimeType.equals("application/vnd.ms-powerpoint", ignoreCase = true) ||
            name.endsWith(".pptx", ignoreCase = true) ||
            name.endsWith(".ppt", ignoreCase = true)

    val fileTypeBadge: String
        get() = when {
            isPdf -> "PDF"
            name.endsWith(".docx", ignoreCase = true) ||
                mimeType.equals("application/vnd.openxmlformats-officedocument.wordprocessingml.document", ignoreCase = true) -> "DOCX"
            name.endsWith(".doc", ignoreCase = true) || mimeType.equals("application/msword", ignoreCase = true) -> "DOC"
            name.endsWith(".xlsx", ignoreCase = true) ||
                mimeType.equals("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", ignoreCase = true) -> "XLSX"
            name.endsWith(".xls", ignoreCase = true) || mimeType.equals("application/vnd.ms-excel", ignoreCase = true) -> "XLS"
            name.endsWith(".pptx", ignoreCase = true) ||
                mimeType.equals("application/vnd.openxmlformats-officedocument.presentationml.presentation", ignoreCase = true) -> "PPTX"
            name.endsWith(".ppt", ignoreCase = true) || mimeType.equals("application/vnd.ms-powerpoint", ignoreCase = true) -> "PPT"
            name.endsWith(".csv", ignoreCase = true) || mimeType.equals("text/csv", ignoreCase = true) -> "CSV"
            name.endsWith(".md", ignoreCase = true) || name.endsWith(".markdown", ignoreCase = true) ||
                mimeType.equals("text/markdown", ignoreCase = true) -> "MD"
            name.endsWith(".rtf", ignoreCase = true) || mimeType.equals("application/rtf", ignoreCase = true) ||
                mimeType.equals("text/rtf", ignoreCase = true) -> "RTF"
            name.endsWith(".txt", ignoreCase = true) || mimeType.equals("text/plain", ignoreCase = true) -> "TXT"
            isImage -> "IMG"
            else -> "FILE"
        }

    val fileTypeDisplayLabel: String
        get() = when {
            isPdf -> "PDF document"
            isWordDocument -> "Word document"
            name.endsWith(".csv", ignoreCase = true) || mimeType.equals("text/csv", ignoreCase = true) -> "CSV spreadsheet"
            isSpreadsheet -> "Spreadsheet"
            isPresentation -> "Presentation"
            name.endsWith(".md", ignoreCase = true) || name.endsWith(".markdown", ignoreCase = true) ||
                mimeType.equals("text/markdown", ignoreCase = true) -> "Markdown"
            name.endsWith(".rtf", ignoreCase = true) || mimeType.equals("application/rtf", ignoreCase = true) ||
                mimeType.equals("text/rtf", ignoreCase = true) -> "RTF document"
            name.endsWith(".txt", ignoreCase = true) || mimeType.equals("text/plain", ignoreCase = true) -> "Text document"
            isImage -> "Image"
            else -> "Document"
        }

    companion object {
        fun isValidServerIdentifier(raw: String?): Boolean {
            val trimmed = raw?.trim() ?: return false
            if (trimmed.isEmpty()) return false
            val lower = trimmed.lowercase(Locale.US)
            if (lower.startsWith("att_local_") ||
                lower.startsWith("att_dup_") ||
                lower.startsWith("att_retry_") ||
                lower.startsWith("att_real_") ||
                lower.startsWith("msg_user_") ||
                lower.startsWith("msg_assistant_") ||
                lower.startsWith("local_") ||
                lower.startsWith("http://") ||
                lower.startsWith("https://") ||
                lower.startsWith("content://") ||
                lower.startsWith("file://") ||
                trimmed.contains('/') ||
                trimmed.contains('\\')
            ) {
                return false
            }
            // Reject auto-generated local attachment IDs from AgentAttachment default `att_<nanoTime>` or `att_<uuid>`
            if (lower.startsWith("att_") && (trimmed.substring(4).all { it.isDigit() } || trimmed.length > 36)) {
                return false
            }
            val dotIdx = trimmed.lastIndexOf('.')
            if (dotIdx > 0 && dotIdx < trimmed.length - 1) {
                val ext = lower.substring(dotIdx + 1)
                if (ext in setOf("jpg", "jpeg", "png", "webp", "heic", "heif", "pdf", "txt", "csv", "json", "md", "html")) {
                    return false
                }
            }
            return true
        }
    }
}

/**
 * Conversation message in an agent thread.
 */
@JsonClass(generateAdapter = true)
data class AgentMessage(
    @Json(name = "id") val id: String = "msg_${System.nanoTime()}",
    @Json(name = "role") val role: String = "assistant", // "user" | "assistant" | "system" | "tool"
    @Json(name = "content") val content: String = "",
    @Json(name = "createdAt") val createdAt: Long = System.currentTimeMillis(),
    @Json(name = "structuredResponse") val structuredResponse: AgentStructuredResponse? = null,
    @Json(name = "attachments") val attachments: List<AgentAttachment> = emptyList(),
    @Json(name = "elapsedSeconds") val elapsedSeconds: Int? = null,
    @Json(name = "completedSteps") val completedSteps: List<String> = emptyList(),
    @Json(name = "clientMessageId") val clientMessageId: String? = null,
    @Json(name = "serverMessageId") val serverMessageId: String? = null,
    @Json(name = "turnRunId") val turnRunId: String? = null,
    @Json(name = "runId") val runId: String? = null,
    @Json(name = "assistant") val assistant: AgentStructuredResponse? = null,
    @Json(name = "createdAtIso") val createdAtIso: String? = null,
    @Json(name = "isPendingLocal") val isPendingLocal: Boolean = false,
    @Json(name = "feedbackRating") val feedbackRating: String? = null,
    @Json(name = "feedback") val feedback: String? = null,
    @Json(name = "rating") val rating: String? = null,
    @Json(name = "userFeedback") val userFeedback: String? = null,
    @Json(name = "seq") val seq: Long? = null,
    @Json(name = "status") val status: String? = null // "sending" | "running" | "completed" | "failed"
) {
    val effectiveRunId: String?
        get() = turnRunId?.takeIf { it.isNotBlank() } ?: runId?.takeIf { it.isNotBlank() }

    val effectiveStructuredResponse: AgentStructuredResponse?
        get() = structuredResponse ?: assistant

    val effectiveFeedbackRating: String?
        get() = normalizeFeedbackRating(feedbackRating ?: feedback ?: rating ?: userFeedback)

    /**
     * Normalized message lifecycle status per DexCalc AI Chat Spec v1.2 section 2.3.
     */
    val effectiveStatus: String
        get() = when (status?.trim()?.lowercase(Locale.US)) {
            "sending" -> "sending"
            "running", "in_progress", "planning", "awaiting_continuation", "awaiting_approval" -> "running"
            "failed", "error", "cancelled" -> "failed"
            "completed", "done" -> "completed"
            else -> if (isPendingLocal) "sending" else "completed"
        }

    /**
     * Stable list key per DexCalc AI Chat Spec v1.2 section 2.5:
     * prefers immutable `clientMessageId` (when present) so local-to-server reconciliation
     * never changes a user row's Compose key, otherwise uses server `messageId` or `id`.
     */
    val stableUiKey: String
        get() = clientMessageId?.trim()?.takeIf { it.isNotBlank() }
            ?: effectiveServerMessageId
            ?: id

    /**
     * Returns the stable server-assigned message ID suitable for feedback and regenerate API calls.
     * Never returns synthetic local IDs (`msg_assistant_*`, `msg_user_*`, `msg_*`), `runId`, or `clientMessageId`.
     */
    val effectiveServerMessageId: String?
        get() {
            val candidate = serverMessageId?.trim()?.takeIf { it.isNotBlank() }
                ?: id.trim().takeIf { raw ->
                    raw.isNotBlank() &&
                        !raw.startsWith("msg_assistant_") &&
                        !raw.startsWith("msg_user_") &&
                        !raw.startsWith("msg_") &&
                        !raw.startsWith("run_") &&
                        raw != effectiveRunId &&
                        raw != clientMessageId
                }
            return candidate?.takeIf {
                !it.startsWith("msg_assistant_") &&
                    !it.startsWith("msg_user_") &&
                    !it.startsWith("msg_") &&
                    !it.startsWith("run_") &&
                    it != effectiveRunId &&
                    it != clientMessageId
            }
        }

    /**
     * True when this message has a persisted backend-assigned `messageId` (never a synthetic local ID,
     * `runId`, or `clientMessageId`) and is no longer a local pending submission.
     */
    val hasPersistedServerMessageId: Boolean
        get() = !isPendingLocal && !effectiveServerMessageId.isNullOrBlank()

    val isVisibleInChat: Boolean
        get() = role.equals("user", ignoreCase = true) || role.equals("assistant", ignoreCase = true)

    /**
     * Collapses legacy `assistant` response alias into `structuredResponse`, unifies `runId`/`turnRunId`,
     * normalizes feedback aliases into `feedbackRating`, and keeps permanent Library `uploadId`
     * strictly separate from thread-scoped `attachmentId` / `remoteAttachmentId`.
     */
    fun normalized(): AgentMessage {
        val mergedStructured = effectiveStructuredResponse
        val mergedRunId = effectiveRunId
        val mergedFeedback = effectiveFeedbackRating
        val normalizedAttachments = attachments.map { att ->
            val cleanUploadId = att.libraryUploadId
            val cleanThreadAttId = att.threadScopedAttachmentId
                ?: att.id.takeIf {
                    !att.isFromLibrary &&
                        cleanUploadId == null &&
                        AgentAttachment.isValidServerIdentifier(it)
                }
            if (att.uploadId != cleanUploadId ||
                att.attachmentId != cleanThreadAttId ||
                att.remoteAttachmentId != cleanThreadAttId
            ) {
                att.copy(
                    uploadId = cleanUploadId,
                    attachmentId = cleanThreadAttId,
                    remoteAttachmentId = cleanThreadAttId
                )
            } else {
                att
            }
        }
        return copy(
            structuredResponse = mergedStructured,
            assistant = null,
            attachments = normalizedAttachments,
            turnRunId = mergedRunId,
            runId = mergedRunId,
            feedbackRating = mergedFeedback,
            feedback = null,
            rating = null,
            userFeedback = null
        )
    }

    companion object {
        fun normalizeFeedbackRating(raw: String?): String? {
            return when (raw?.trim()?.lowercase(Locale.US)) {
                "up", "good", "thumbs_up", "positive" -> "up"
                "down", "bad", "thumbs_down", "negative" -> "down"
                else -> null
            }
        }
    }
}

/**
 * Persisted conversation thread entry for the full-screen History page.
 */
@JsonClass(generateAdapter = true)
data class AgentConversationThread(
    @Json(name = "conversationId") val conversationId: String,
    @Json(name = "interactionId") val interactionId: String? = null,
    @Json(name = "runId") val runId: String? = null,
    @Json(name = "title") val title: String,
    @Json(name = "subtitle") val subtitle: String,
    @Json(name = "updatedAt") val updatedAt: Long = System.currentTimeMillis(),
    @Json(name = "createdAt") val createdAt: Long = updatedAt,
    @Json(name = "archivedAt") val archivedAt: Long? = null,
    @Json(name = "pinnedAt") val pinnedAt: Long? = null,
    @Json(name = "projectId") val projectId: String? = null,
    @Json(name = "hasServerTitle") val hasServerTitle: Boolean = false,
    @Json(name = "isIncognito") val isIncognito: Boolean = false,
    @Json(name = "messages") val messages: List<AgentMessage> = emptyList(),
    @Json(name = "events") val events: List<AgentEvent> = emptyList(),
    @Json(name = "structuredResponse") val structuredResponse: AgentStructuredResponse? = null,
    @Json(name = "elapsedSeconds") val elapsedSeconds: Int? = null
) {
    val isArchived: Boolean
        get() = (archivedAt ?: 0L) > 0L

    val isPinned: Boolean
        get() = !isArchived && (pinnedAt ?: 0L) > 0L
}

@JsonClass(generateAdapter = true)
data class AgentConversationHistoryList(
    @Json(name = "threads") val threads: List<AgentConversationThread> = emptyList()
)

/**
 * Request from the backend asking the Android app to execute an allowlisted local tool.
 */
@JsonClass(generateAdapter = true)
data class AgentToolRequest(
    @Json(name = "requestId") val requestId: String,
    @Json(name = "toolCallId") val toolCallId: String? = null,
    @Json(name = "toolId") val toolId: String,
    @Json(name = "arguments") val arguments: Map<String, Any?> = emptyMap(),
    @Json(name = "idempotencyKey") val idempotencyKey: String? = null,
    @Json(name = "requiresApproval") val requiresApproval: Boolean = false,
    @Json(name = "reason") val reason: String? = null
) {
    val effectiveToolCallId: String
        get() = toolCallId?.takeIf { it.isNotBlank() } ?: requestId
}

/**
 * Result produced by the Android app after validating and executing an [AgentToolRequest].
 */
@JsonClass(generateAdapter = true)
data class AgentToolResult(
    @Json(name = "requestId") val requestId: String,
    @Json(name = "toolCallId") val toolCallId: String = requestId,
    @Json(name = "toolId") val toolId: String,
    @Json(name = "status") val status: String, // "success" | "error" | "rejected_unauthorized" | "awaiting_approval" | "deduplicated"
    @Json(name = "output") val output: Map<String, Any?> = emptyMap(),
    @Json(name = "errorCode") val errorCode: String? = null,
    @Json(name = "errorMessage") val errorMessage: String? = null,
    @Json(name = "executedAt") val executedAt: Long = System.currentTimeMillis(),
    @Json(name = "fromIdempotencyCache") val fromIdempotencyCache: Boolean = false
) {
    val isSuccess: Boolean
        get() = status == STATUS_SUCCESS || status == STATUS_DEDUPLICATED

    companion object {
        const val STATUS_SUCCESS = "success"
        const val STATUS_DEDUPLICATED = "deduplicated"
        const val STATUS_ERROR = "error"
        const val STATUS_REJECTED_UNAUTHORIZED = "rejected_unauthorized"
        const val STATUS_AWAITING_APPROVAL = "awaiting_approval"
    }
}

/**
 * Explicit user confirmation request before executing a destructive or sensitive tool.
 * Rendered exclusively from top-level `pendingApprovals[]`.
 */
@JsonClass(generateAdapter = true)
data class AgentApprovalRequest(
    @Json(name = "approvalId") val approvalId: String,
    @Json(name = "runId") val runId: String = "",
    @Json(name = "toolRequest") val toolRequest: AgentToolRequest = AgentToolRequest(
        requestId = "req_$approvalId",
        toolId = "plan.delete"
    ),
    @Json(name = "title") val title: String,
    @Json(name = "description") val description: String,
    @Json(name = "impactSummary") val impactSummary: String = "",
    @Json(name = "riskClassification") val riskClassification: String = ToolRiskClassification.DESTRUCTIVE_OR_SENSITIVE.name,
    @Json(name = "confirmLabel") val confirmLabel: String? = null,
    @Json(name = "declineLabel") val declineLabel: String? = null,
    @Json(name = "rejectLabel") val rejectLabel: String? = null,
    @Json(name = "createdAt") val createdAt: Long = System.currentTimeMillis()
)

/**
 * Structured response payload returned by the DexCalc Agent for native Compose rendering (v1.0).
 *
 * Contract rules (`DEXCALC_AGENT_RESPONSE_BLOCKS_V1.md`):
 * - `summaryText`: short spoken/plain summary for accessibility, notifications, thread previews,
 *   and fallback rendering ONLY when `blocks` is empty. When `blocks` is non-empty, `summaryText`
 *   must NOT be rendered as an extra visible paragraph above `blocks`.
 * - `blocks`: ordered list of typed UI blocks (max 16).
 * - `continuationSuggestions`: optional next-prompt chips (max 5). Tapping populates the composer
 *   draft without auto-submitting.
 * - `isPartial` / `partialReason`: indicates whether part of the request could not be completed.
 */
@JsonClass(generateAdapter = true)
data class AgentStructuredResponse(
    @Json(name = "version") val version: String? = "1.0",
    @Json(name = "schemaVersion") val schemaVersion: String? = null,
    @Json(name = "mode") val mode: String = "answer",
    @Json(name = "title") val title: String? = null,
    @Json(name = "summaryText") val summaryText: String = "",
    @Json(name = "blocks") val blocks: List<AgentUiBlock> = emptyList(),
    @Json(name = "continuationSuggestions") val continuationSuggestions: List<AgentContinuationSuggestion> = emptyList(),
    @Json(name = "continuationChips") val continuationChips: List<AgentContinuationChip> = emptyList(),
    @Json(name = "isPartial") val isPartial: Boolean = false,
    @Json(name = "partialReason") val partialReason: String? = null,
    @Json(name = "partialMessage") val partialMessage: String? = null
) {
    /**
     * Canonical effective schema version across backend `schemaVersion` and `version` fields.
     */
    val effectiveVersion: String
        get() = schemaVersion?.trim()?.takeIf { it.isNotBlank() }
            ?: version?.trim()?.takeIf { it.isNotBlank() }
            ?: "1.0"

    /**
     * Unified list of continuation suggestions across v1.0 `continuationSuggestions` and legacy `continuationChips`.
     */
    val effectiveContinuationSuggestions: List<AgentContinuationSuggestion>
        get() = if (continuationSuggestions.isNotEmpty()) {
            continuationSuggestions
        } else {
            continuationChips.map {
                AgentContinuationSuggestion(
                    id = it.id,
                    label = it.label,
                    prompt = it.prompt,
                    iconType = it.iconType
                )
            }
        }

    /**
     * Unified partial reason across v1.0 `partialReason` and legacy `partialMessage`.
     */
    val effectivePartialReason: String?
        get() = partialReason?.takeIf { it.isNotBlank() } ?: partialMessage?.takeIf { it.isNotBlank() }
}

/**
 * Native UI block within an [AgentStructuredResponse] (v1.0 specification).
 *
 * Canonical 14 v1.0 block types:
 * 1. `heading` -> [AgentHeadingBlock] (`text`, `level` "1"|"2"|"3")
 * 2. `paragraph` -> [AgentParagraphBlock] (`text`, `tone` "normal"|"muted"|"positive"|"warning"|"critical")
 * 3. `list` -> [AgentListBlock] (`title`, `ordered`, `items: List<AgentListItem>`)
 * 4. `table` -> [AgentTableBlock] (`title`, `headers`, `rows`, `caption`)
 * 5. `metrics` -> [AgentMetricsBlock] (`title`, `metrics: List<AgentMetricItem>`)
 * 6. `chart` -> [AgentChartBlock] (`title`, `description`, `chart: AgentChartSpec`)
 * 7. `calculation_card` -> [AgentCalculationCard] (`title`, `calculation: AgentCalculationCardData`, `actions`)
 * 8. `plan_preview` -> [AgentPlanPreviewCard] (`title`, `plan: AgentPlanPreviewData`, `actions`)
 * 9. `schedule_preview` -> [AgentSchedulePreviewCard] (`title`, `schedule: AgentSchedulePreviewData`, `actions`)
 * 10. `checklist` -> [AgentChecklistBlock] (`title`, `checklist: AgentChecklistData`)
 * 11. `document_summary` -> [AgentDocumentSummaryCard] (`title`, `document: AgentDocumentSummaryData`)
 * 12. `copy_card` -> [AgentCopyCard] (`title`, `copy: AgentCopyCardData`)
 * 13. `partial_result` -> [AgentPartialResultCard] (`title`, `partial: AgentPartialResultData`)
 * 14. `error_card` -> [AgentErrorCard] (`title`, `error: AgentErrorCardData`)
 */
@JsonClass(generateAdapter = true)
data class AgentUiBlock(
    @Json(name = "id") val id: String = "blk_${System.nanoTime()}",
    @Json(name = "type") val type: String = "paragraph",
    @Json(name = "title") val title: String? = null,
    @Json(name = "label") val label: String? = null,
    // Fallback text for unknown or voice-read block types (Stage 1 / Agent Block Spec)
    @Json(name = "fallbackText") val fallbackText: String? = null,
    @Json(name = "fallback_text") val fallbackTextSnake: String? = null,
    // v1.0 Heading & Paragraph fields (+ markdown alias)
    @Json(name = "text") val text: String? = null,
    @Json(name = "markdown") val markdown: String? = null,
    @Json(name = "level") val level: String? = null, // "1" | "2" | "3"
    @Json(name = "tone") val tone: String? = null, // "normal" | "muted" | "positive" | "warning" | "critical"
    // v1.0 List fields
    @Json(name = "ordered") val ordered: Boolean = false,
    @Json(name = "listStyle") val listStyle: String? = null,
    @Json(name = "items") val listItems: List<AgentListItem> = emptyList(),
    // v1.0 Table fields
    @Json(name = "headers") val headers: List<String> = emptyList(),
    @Json(name = "rows") val rows: List<List<String>> = emptyList(),
    @Json(name = "caption") val caption: String? = null,
    // v1.0 Metrics fields
    @Json(name = "metrics") val metrics: List<AgentMetricItem> = emptyList(),
    // v1.0 Chart fields (+ Stage 1 scatter & inline chart aliases + V2 interactive chart specs)
    @Json(name = "description") val description: String? = null,
    @Json(name = "chart") val chart: AgentChartSpec? = null,
    @Json(name = "style") val style: String? = null,
    @Json(name = "lineStyle") val lineStyle: String? = null,
    @Json(name = "headline") val headline: String? = null,
    @Json(name = "takeaway") val takeaway: String? = null,
    @Json(name = "series") val series: List<AgentChartSeries> = emptyList(),
    @Json(name = "xLabels") val xLabels: List<String> = emptyList(),
    @Json(name = "valuePrefix") val valuePrefix: String? = null,
    @Json(name = "valueSuffix") val valueSuffix: String? = null,
    @Json(name = "allowDataEditing") val allowDataEditing: Boolean? = null,
    @Json(name = "dateRanges") val dateRanges: List<AgentChartDateRange> = emptyList(),
    @Json(name = "interaction") val interaction: AgentChartInteractionSpec? = null,
    // Stage 1 Code Block fields
    @Json(name = "codeBlock") val codeBlock: AgentCodeBlockData? = null,
    @Json(name = "language") val language: String? = null,
    @Json(name = "content") val content: String? = null,
    @Json(name = "code") val code: String? = null,
    @Json(name = "fileName") val fileName: String? = null,
    // Stage 1 Citation / Source fields
    @Json(name = "citation") val citation: AgentCitationData? = null,
    @Json(name = "illustration") val illustration: AgentSvgIllustrationData? = null,
    @Json(name = "htmlCard") val htmlCard: AgentHtmlCardData? = null,
    @Json(name = "mediaList") val mediaList: AgentMediaListData? = null,
    @Json(name = "sources") val sources: List<AgentCitationSource> = emptyList(),
    // Stage 1 & V2 Diagram / Canvas / Flow fields
    @Json(name = "diagram") val diagram: AgentDiagramData? = null,
    @Json(name = "nodes") val nodes: List<AgentDiagramNode> = emptyList(),
    @Json(name = "edges") val edges: List<AgentDiagramEdge> = emptyList(),
    @Json(name = "groups") val groups: List<AgentDiagramGroup> = emptyList(),
    @Json(name = "layout") val layout: String? = null,
    @Json(name = "highlight") val highlight: String? = null,
    @Json(name = "expandable") val expandable: Boolean? = null,
    // Stage 2 Options Card fields
    @Json(name = "options") val options: AgentOptionsCardData? = null,
    @Json(name = "question") val question: String? = null,
    @Json(name = "select") val select: String? = null,
    @Json(name = "choices") val choices: List<String> = emptyList(),
    // Stage 2 Draft Card fields
    @Json(name = "draft") val draft: AgentDraftCardData? = null,
    @Json(name = "kind") val kind: String? = null,
    @Json(name = "subject") val subject: String? = null,
    @Json(name = "variants") val variants: List<AgentDraftVariant> = emptyList(),
    // Stage 2 Recipe Card fields
    @Json(name = "recipe") val recipe: AgentRecipeCardData? = null,
    // Stage 2 Map / Place & Itinerary Card fields
    @Json(name = "map") val map: AgentMapCardData? = null,
    // Stage 2 Image Gallery Card fields
    @Json(name = "imageGallery") val imageGallery: AgentImagesCardData? = null,
    @Json(name = "images") val images: List<AgentGalleryImageItem> = emptyList(),
    @Json(name = "query") val query: String? = null,
    // Stage 2 Sports Card fields
    @Json(name = "sports") val sports: AgentSportsCardData? = null,
    // Stage 2 Election Card fields
    @Json(name = "election") val election: AgentElectionCardData? = null,
    // Stage 2 Connector Recommendation Card fields
    @Json(name = "connector") val connector: AgentConnectorCardData? = null,
    @Json(name = "connectorOptions") val connectorOptions: List<AgentConnectorOption> = emptyList(),
    // v1.0 Calculation Card fields
    @Json(name = "calculation") val calculation: AgentCalculationCardData? = null,
    // v1.0 Plan Preview fields
    @Json(name = "plan") val plan: AgentPlanPreviewData? = null,
    // v1.0 Schedule Preview fields
    @Json(name = "schedule") val schedule: AgentSchedulePreviewData? = null,
    // v1.0 Checklist fields
    @Json(name = "checklist") val checklist: AgentChecklistData? = null,
    // v1.0 Document Summary fields
    @Json(name = "document") val document: AgentDocumentSummaryData? = null,
    @Json(name = "documentSummary") val documentSummary: AgentDocumentSummaryData? = null,
    // Part C Document Reference fields (metadata + Library/artifact identity only; never signed URLs or bytes)
    @Json(name = "documentReference") val documentReference: AgentDocumentReferenceData? = null,
    @Json(name = "document_reference") val documentReferenceSnake: AgentDocumentReferenceData? = null,
    @Json(name = "reference") val reference: AgentDocumentReferenceData? = null,
    @Json(name = "resourceType") val resourceType: String? = null,
    @Json(name = "resourceId") val resourceId: String? = null,
    @Json(name = "uploadId") val uploadId: String? = null,
    @Json(name = "pageCount") val pageCount: Int? = null,
    @Json(name = "excerpt") val excerpt: String? = null,
    // v1.0 Copy Card fields
    @Json(name = "copy") val copy: AgentCopyCardData? = null,
    // v1.0 Partial Result fields
    @Json(name = "partial") val partial: AgentPartialResultData? = null,
    // v1.0 Error Card fields
    @Json(name = "error") val error: AgentErrorCardData? = null,
    // V2 Interactive Calculator Block fields
    @Json(name = "interactiveCalculator") val interactiveCalculator: AgentInteractiveCalculatorData? = null,
    @Json(name = "calculator") val calculatorWidget: AgentInteractiveCalculatorData? = null,
    @Json(name = "calculatorId") val calculatorId: String? = null,
    @Json(name = "currencyCode") val currencyCode: String? = null,
    @Json(name = "currencySymbol") val currencySymbol: String? = null,
    @Json(name = "primaryLabel") val primaryLabel: String? = null,
    @Json(name = "inputs") val calculatorInputs: List<AgentCalculatorInputSpec> = emptyList(),
    @Json(name = "fixedInputs") val fixedInputs: List<AgentFixedCalculatorInput> = emptyList(),
    // V2 Website, File Artifact, Download, and Bundle Artifact Block fields
    @Json(name = "website") val website: AgentWebsiteBlockData? = null,
    @Json(name = "file") val file: AgentFileArtifactData? = null,
    @Json(name = "download") val download: AgentDownloadBlockData? = null,
    @Json(name = "bundle") val bundle: AgentBundleBlockData? = null,
    @Json(name = "html") val html: String? = null,
    @Json(name = "entryFile") val entryFile: String? = null,
    @Json(name = "files") val artifactFiles: List<AgentArtifactFileEntry> = emptyList(),
    @Json(name = "devices") val devices: List<String> = emptyList(),
    @Json(name = "artifactId") val artifactId: String? = null,
    @Json(name = "previewUrl") val previewUrl: String? = null,
    @Json(name = "downloadUrl") val downloadUrl: String? = null,
    @Json(name = "fileCount") val fileCount: Int? = null,
    @Json(name = "byteSize") val byteSize: Long? = null,
    @Json(name = "sizeBytes") val sizeBytes: Long? = null,
    @Json(name = "downloadExpiresInSeconds") val downloadExpiresInSeconds: Int? = null,
    @Json(name = "mimeType") val mimeType: String? = null,
    @Json(name = "mime") val mime: String? = null,
    @Json(name = "contentType") val contentType: String? = null,
    @Json(name = "encoding") val encoding: String? = null,
    @Json(name = "format") val format: String? = null,
    @Json(name = "projectName") val projectName: String? = null,
    // v1.0 Block Actions (for calculation_card, plan_preview, schedule_preview)
    @Json(name = "actions") val actions: List<AgentBlockAction> = emptyList(),
    // Backward-compatible legacy fields for existing unit tests
    @Json(name = "subtitle") val subtitle: String? = null,
    @Json(name = "body") val body: String? = null,
    @Json(name = "badgeText") val badgeText: String? = null,
    @Json(name = "tableHeaders") val tableHeaders: List<String> = emptyList(),
    @Json(name = "tableRows") val tableRows: List<List<String>> = emptyList(),
    @Json(name = "chartPoints") val chartPoints: List<AgentChartPoint> = emptyList(),
    @Json(name = "calculationCard") val calculationCard: AgentCalculationCardData? = null,
    @Json(name = "planPreview") val planPreview: AgentPlanPreviewData? = null,
    @Json(name = "schedulePreview") val schedulePreview: AgentSchedulePreviewData? = null,
    @Json(name = "scheduleItems") val scheduleItems: List<AgentSchedulePreviewData> = emptyList(),
    @Json(name = "checklistItems") val checklistItems: List<AgentChecklistRow> = emptyList(),
    @Json(name = "copyText") val copyText: String? = null,
    @Json(name = "approvalRequest") val approvalRequest: AgentApprovalRequest? = null,
    @Json(name = "errorCode") val errorCode: String? = null,
    @Json(name = "isRecoverable") val isRecoverable: Boolean = true
) {
    /**
     * Backward-compatible constructor accepting `items: List<String>` for legacy unit tests.
     */
    constructor(
        id: String = "blk_${System.nanoTime()}",
        type: String = "paragraph",
        title: String? = null,
        subtitle: String? = null,
        body: String? = null,
        badgeText: String? = null,
        items: List<String>,
        ordered: Boolean = false,
        tableHeaders: List<String> = emptyList(),
        tableRows: List<List<String>> = emptyList(),
        metrics: List<AgentMetricItem> = emptyList(),
        chartPoints: List<AgentChartPoint> = emptyList(),
        calculationCard: AgentCalculationCardData? = null,
        planPreview: AgentPlanPreviewData? = null,
        schedulePreview: AgentSchedulePreviewData? = null,
        scheduleItems: List<AgentSchedulePreviewData> = emptyList(),
        checklistItems: List<AgentChecklistRow> = emptyList(),
        copyText: String? = null,
        actions: List<AgentBlockAction> = emptyList(),
        approvalRequest: AgentApprovalRequest? = null,
        errorCode: String? = null,
        isRecoverable: Boolean = true
    ) : this(
        id = id,
        type = type,
        title = title,
        ordered = ordered,
        listItems = items.mapIndexed { idx, s ->
            AgentListItem(id = "item_${idx + 1}", text = s, detail = null)
        },
        metrics = metrics,
        actions = actions,
        subtitle = subtitle,
        body = body,
        badgeText = badgeText,
        tableHeaders = tableHeaders,
        tableRows = tableRows,
        chartPoints = chartPoints,
        calculationCard = calculationCard,
        planPreview = planPreview,
        schedulePreview = schedulePreview,
        scheduleItems = scheduleItems,
        checklistItems = checklistItems,
        copyText = copyText,
        approvalRequest = approvalRequest,
        errorCode = errorCode,
        isRecoverable = isRecoverable
    )

    val effectiveFallbackText: String?
        get() = fallbackText?.takeIf { it.isNotBlank() }
            ?: fallbackTextSnake?.takeIf { it.isNotBlank() }

    val effectiveTitle: String?
        get() = title?.takeIf { it.isNotBlank() } ?: label?.takeIf { it.isNotBlank() }

    val effectiveHeadingText: String
        get() = text?.takeIf { it.isNotBlank() }
            ?: title?.takeIf { it.isNotBlank() }
            ?: body.orEmpty()

    val effectiveParagraphText: String
        get() = text?.takeIf { it.isNotBlank() }
            ?: markdown?.takeIf { it.isNotBlank() }
            ?: body?.takeIf { it.isNotBlank() }
            ?: content?.takeIf { it.isNotBlank() }
            ?: title.orEmpty()

    val effectiveTableHeaders: List<String>
        get() = headers.ifEmpty { tableHeaders }

    val effectiveTableRows: List<List<String>>
        get() = rows.ifEmpty { tableRows }

    val effectiveCalculation: AgentCalculationCardData?
        get() = calculation ?: calculationCard

    val effectivePlan: AgentPlanPreviewData?
        get() = plan ?: planPreview

    val effectiveSchedules: List<AgentSchedulePreviewData>
        get() = when {
            schedule != null -> listOf(schedule)
            schedulePreview != null -> listOf(schedulePreview)
            scheduleItems.isNotEmpty() -> scheduleItems
            else -> emptyList()
        }

    val effectiveChart: AgentChartSpec?
        get() = chart?.let { spec ->
            spec.copy(
                lineStyle = spec.lineStyle ?: lineStyle,
                valuePrefix = spec.valuePrefix ?: valuePrefix,
                valueSuffix = spec.valueSuffix ?: valueSuffix,
                allowDataEditing = spec.allowDataEditing ?: allowDataEditing,
                dateRanges = spec.dateRanges.ifEmpty { dateRanges },
                interaction = spec.interaction ?: interaction
            )
        } ?: when {
            series.isNotEmpty() -> AgentChartSpec(
                chartType = style ?: "line",
                lineStyle = lineStyle,
                headline = headline,
                takeaway = takeaway ?: description ?: subtitle,
                xLabels = xLabels,
                valuePrefix = valuePrefix,
                valueSuffix = valueSuffix,
                allowDataEditing = allowDataEditing,
                dateRanges = dateRanges,
                interaction = interaction,
                series = series
            )
            chartPoints.isNotEmpty() -> AgentChartSpec(
                chartType = style ?: "bar",
                lineStyle = lineStyle,
                xAxisLabel = null,
                yAxisLabel = null,
                valuePrefix = valuePrefix ?: "$",
                valueSuffix = valueSuffix,
                legendVisible = false,
                headline = headline,
                takeaway = takeaway ?: description ?: subtitle,
                allowDataEditing = allowDataEditing,
                dateRanges = dateRanges,
                interaction = interaction,
                series = listOf(
                    AgentChartSeries(
                        id = "s_default",
                        label = effectiveTitle ?: "Series",
                        points = chartPoints
                    )
                )
            )
            else -> null
        }

    val effectiveCodeBlock: AgentCodeBlockData?
        get() = codeBlock ?: run {
            val rawCode = code?.takeIf { it.isNotBlank() }
                ?: content?.takeIf { it.isNotBlank() }
                ?: text?.takeIf { it.isNotBlank() }
                ?: body?.takeIf { it.isNotBlank() }
            if (rawCode != null) {
                AgentCodeBlockData(
                    label = effectiveTitle ?: language?.let { "Code block · $it" } ?: "Code block",
                    language = language ?: "text",
                    content = rawCode,
                    fileName = fileName
                )
            } else {
                null
            }
        }

    val effectiveCitation: AgentCitationData?
        get() = citation ?: run {
            val claim = text?.takeIf { it.isNotBlank() }
                ?: body?.takeIf { it.isNotBlank() }
                ?: content?.takeIf { it.isNotBlank() }
            if (claim != null || sources.isNotEmpty()) {
                AgentCitationData(
                    text = claim.orEmpty(),
                    sources = sources
                )
            } else {
                null
            }
        }

    val effectiveDiagram: AgentDiagramData?
        get() = diagram?.let { d ->
            d.copy(
                label = d.label.takeIf { it.isNotBlank() && it != "Diagram" } ?: effectiveTitle ?: d.label.ifBlank { "Diagram" },
                groups = d.groups.ifEmpty { groups },
                layout = d.layout.ifBlank { layout ?: "horizontal" },
                expandable = d.expandable ?: expandable
            )
        } ?: if (nodes.isNotEmpty()) {
            AgentDiagramData(
                label = effectiveTitle ?: "Diagram",
                description = description ?: subtitle,
                layout = layout ?: "horizontal",
                nodes = nodes,
                edges = edges,
                groups = groups,
                highlight = highlight,
                expandable = expandable
            )
        } else {
            null
        }

    val effectiveOptions: AgentOptionsCardData?
        get() = options ?: if (choices.isNotEmpty() || !question.isNullOrBlank()) {
            AgentOptionsCardData(
                question = question ?: effectiveTitle ?: "Choose an option",
                select = select ?: "single",
                choices = choices
            )
        } else {
            null
        }

    val effectiveDraft: AgentDraftCardData?
        get() = draft ?: when {
            variants.isNotEmpty() -> AgentDraftCardData(
                kind = kind ?: "email",
                variants = variants
            )
            !body.isNullOrBlank() || !content.isNullOrBlank() || !text.isNullOrBlank() -> AgentDraftCardData(
                kind = kind ?: "email",
                variants = listOf(
                    AgentDraftVariant(
                        id = "var_1",
                        label = effectiveTitle ?: "Draft",
                        subject = subject ?: subtitle,
                        body = body ?: content ?: text.orEmpty()
                    )
                )
            )
            else -> null
        }

    val effectiveRecipe: AgentRecipeCardData?
        get() = recipe

    val effectiveMap: AgentMapCardData?
        get() = map

    val effectiveImageGallery: AgentImagesCardData?
        get() = imageGallery ?: if (images.isNotEmpty()) {
            AgentImagesCardData(
                query = query ?: effectiveTitle,
                images = images
            )
        } else {
            null
        }

    val effectiveSports: AgentSportsCardData?
        get() = sports

    val effectiveElection: AgentElectionCardData?
        get() = election

    val effectiveConnector: AgentConnectorCardData?
        get() = connector ?: if (connectorOptions.isNotEmpty()) {
            AgentConnectorCardData(options = connectorOptions)
        } else {
            null
        }

    val effectiveChecklist: AgentChecklistData?
        get() = checklist ?: if (checklistItems.isNotEmpty()) {
            val planIdStr = checklistItems.firstOrNull()?.planId?.toString()
            AgentChecklistData(
                checklistId = id,
                planId = planIdStr,
                title = title ?: "Checklist",
                completedCount = checklistItems.count { it.isChecked },
                totalCount = checklistItems.size,
                items = checklistItems.map { row ->
                    AgentChecklistItemData(
                        id = row.id.toString(),
                        text = row.text,
                        detail = null,
                        checked = row.isChecked,
                        canToggle = true
                    )
                }
            )
        } else {
            null
        }

    val effectiveOrdered: Boolean
        get() = ordered ||
            listStyle.equals("ordered", ignoreCase = true) ||
            listStyle.equals("numbered", ignoreCase = true) ||
            style.equals("ordered", ignoreCase = true) ||
            style.equals("numbered", ignoreCase = true)

    val effectiveDocument: AgentDocumentSummaryData?
        get() = document ?: documentSummary

    val effectiveDocumentReference: AgentDocumentReferenceData?
        get() {
            val nested = documentReference ?: documentReferenceSnake ?: reference
            if (nested != null) {
                return nested.copy(
                    title = nested.title?.takeIf { it.isNotBlank() } ?: effectiveTitle,
                    fileName = nested.fileName?.takeIf { it.isNotBlank() } ?: fileName,
                    mimeType = nested.mimeType?.takeIf { it.isNotBlank() } ?: mimeType ?: mime ?: contentType,
                    sizeBytes = nested.sizeBytes ?: nested.byteSize ?: sizeBytes ?: byteSize,
                    pageCount = nested.pageCount ?: pageCount,
                    description = nested.description?.takeIf { it.isNotBlank() } ?: description ?: subtitle,
                    excerpt = nested.excerpt?.takeIf { it.isNotBlank() } ?: excerpt,
                    resourceType = nested.resourceType.ifBlank { resourceType ?: "" },
                    resourceId = nested.resourceId?.takeIf { it.isNotBlank() } ?: resourceId,
                    uploadId = nested.uploadId?.takeIf { it.isNotBlank() } ?: uploadId,
                    artifactId = nested.artifactId?.takeIf { it.isNotBlank() } ?: artifactId
                ).takeIf { it.effectiveResourceId.isNotBlank() || it.effectiveTitle.isNotBlank() }
            }
            val normalizedType = type.trim().lowercase(Locale.US)
            val isDocRefType = normalizedType in setOf(
                "document_reference",
                "doc_reference",
                "doc_ref",
                "file_reference"
            )
            if (!isDocRefType) return null
            val candidateId = resourceId?.trim()?.takeIf { it.isNotBlank() }
                ?: uploadId?.trim()?.takeIf { it.isNotBlank() }
                ?: artifactId?.trim()?.takeIf { it.isNotBlank() }
            if (candidateId == null && effectiveTitle.isNullOrBlank() && fileName.isNullOrBlank()) return null
            return AgentDocumentReferenceData(
                resourceType = resourceType ?: if (!artifactId.isNullOrBlank() && uploadId.isNullOrBlank()) "artifact" else "upload",
                kind = kind,
                resourceId = resourceId,
                uploadId = uploadId,
                artifactId = artifactId,
                title = effectiveTitle,
                fileName = fileName,
                mimeType = mimeType ?: mime ?: contentType,
                sizeBytes = sizeBytes ?: byteSize,
                pageCount = pageCount,
                subtitle = subtitle,
                description = description,
                excerpt = excerpt
            )
        }

    val effectiveCopy: AgentCopyCardData?
        get() = copy?.let { c ->
            c.copy(
                label = c.label.ifBlank { label ?: title ?: "Copy" },
                kind = c.kind?.takeIf { it.isNotBlank() } ?: kind,
                format = c.format?.takeIf { it.isNotBlank() } ?: format
            )
        } ?: (copyText ?: text ?: content)?.takeIf {
            type.trim().lowercase(Locale.US) in setOf("copy_card", "copy") && it.isNotBlank()
        }?.let { raw ->
            AgentCopyCardData(
                label = label ?: title ?: "Copy",
                text = raw,
                contentType = format ?: contentType ?: "plain_text",
                format = format,
                kind = kind,
                message = subtitle
            )
        } ?: copyText?.takeIf { it.isNotBlank() }?.let { raw ->
            AgentCopyCardData(
                label = label ?: title ?: "Copy",
                text = raw,
                contentType = format ?: contentType ?: "plain_text",
                format = format,
                kind = kind,
                message = null
            )
        }

    val effectivePartial: AgentPartialResultData?
        get() = partial ?: if (type == "partial_result" || type == "partial" || type == "warning") {
            AgentPartialResultData(
                message = body ?: text ?: title ?: "Part of this request could not be completed.",
                reason = subtitle,
                missingInformation = listItems.map { it.text },
                canRetry = isRecoverable,
                retryLabel = "Retry",
                relatedOperationId = null
            )
        } else {
            null
        }

    val effectiveError: AgentErrorCardData?
        get() = error ?: if (type == "error_card" || type == "error") {
            AgentErrorCardData(
                code = errorCode ?: "AGENT_ERROR",
                message = body ?: text ?: title ?: "An error occurred while completing this step.",
                recoverable = isRecoverable,
                retryLabel = if (isRecoverable) "Retry" else null,
                relatedOperationId = null
            )
        } else {
            null
        }

    val effectiveInteractiveCalculator: AgentInteractiveCalculatorData?
        get() = (interactiveCalculator ?: calculatorWidget)?.let { ic ->
            ic.copy(
                title = ic.title?.takeIf { it.isNotBlank() } ?: effectiveTitle,
                description = ic.description?.takeIf { it.isNotBlank() } ?: description ?: subtitle,
                fixedInputs = ic.fixedInputs.ifEmpty { fixedInputs }
            )
        } ?: if (!calculatorId.isNullOrBlank() || calculatorInputs.isNotEmpty()) {
            AgentInteractiveCalculatorData(
                calculatorId = calculatorId.orEmpty(),
                title = effectiveTitle,
                description = description ?: subtitle,
                currencyCode = currencyCode ?: "USD",
                currencySymbol = currencySymbol ?: "$",
                primaryLabel = primaryLabel ?: "Result",
                inputs = calculatorInputs,
                fixedInputs = fixedInputs,
                supportingMetrics = metrics
            )
        } else {
            null
        }

    val effectiveWebsite: AgentWebsiteBlockData?
        get() = website?.let { w ->
            val resolvedTitle = when {
                w.title.isBlank() -> effectiveTitle ?: w.entryFile.ifBlank { "Website preview" }
                w.title == "Website preview" && !effectiveTitle.isNullOrBlank() -> effectiveTitle!!
                else -> w.title
            }
            w.copy(
                title = resolvedTitle,
                description = w.description?.takeIf { it.isNotBlank() } ?: description ?: subtitle
            )
        } ?: if (
            !html.isNullOrBlank() ||
            !previewUrl.isNullOrBlank() ||
            !entryFile.isNullOrBlank() ||
            (type.lowercase() in setOf("website", "website_preview", "web_preview", "site", "html_preview") && !artifactId.isNullOrBlank())
        ) {
            AgentWebsiteBlockData(
                title = effectiveTitle ?: entryFile ?: fileName ?: "Website preview",
                description = description ?: subtitle,
                html = html,
                entryFile = entryFile ?: fileName ?: "index.html",
                files = artifactFiles,
                devices = devices.ifEmpty { listOf("phone", "tablet", "desktop") },
                artifactId = artifactId,
                previewUrl = previewUrl,
                downloadUrl = downloadUrl,
                fileCount = fileCount ?: artifactFiles.size.takeIf { it > 0 } ?: 1,
                byteSize = byteSize ?: sizeBytes,
                downloadExpiresInSeconds = downloadExpiresInSeconds
            )
        } else {
            null
        }

    val effectiveDownload: AgentDownloadBlockData?
        get() = when {
            download != null -> download.copy(
                title = download.title?.takeIf { it.isNotBlank() } ?: effectiveTitle,
                fileName = download.fileName.ifBlank { fileName ?: effectiveTitle ?: "download" },
                description = download.description?.takeIf { it.isNotBlank() } ?: description ?: subtitle,
                mime = download.mime ?: mime,
                contentType = download.contentType ?: contentType,
                encoding = download.encoding ?: encoding,
                content = download.content ?: content,
                artifactId = download.artifactId ?: artifactId,
                downloadUrl = download.downloadUrl ?: downloadUrl
            )
            file != null -> AgentDownloadBlockData(
                title = file.title?.takeIf { it.isNotBlank() } ?: effectiveTitle,
                description = file.description?.takeIf { it.isNotBlank() } ?: description ?: subtitle,
                artifactId = file.artifactId ?: artifactId,
                fileName = file.fileName.ifBlank { fileName ?: file.title ?: effectiveTitle ?: "download.txt" },
                mimeType = file.mimeType?.takeIf { it.isNotBlank() }
                    ?: file.mime?.takeIf { it.isNotBlank() }
                    ?: file.contentType?.takeIf { it.isNotBlank() }
                    ?: mimeType?.takeIf { it.isNotBlank() }
                    ?: mime?.takeIf { it.isNotBlank() }
                    ?: contentType?.takeIf { it.isNotBlank() }
                    ?: "application/octet-stream",
                mime = file.mime ?: mime,
                contentType = file.contentType ?: contentType,
                encoding = file.encoding ?: encoding,
                content = file.content ?: content,
                byteSize = file.byteSize ?: byteSize ?: sizeBytes,
                downloadUrl = file.downloadUrl ?: downloadUrl,
                downloadExpiresInSeconds = file.downloadExpiresInSeconds ?: downloadExpiresInSeconds
            )
            type.lowercase() in setOf("download", "file", "file_download", "file_artifact") &&
                (!fileName.isNullOrBlank() || !downloadUrl.isNullOrBlank() || !artifactId.isNullOrBlank() || !content.isNullOrBlank() || !effectiveTitle.isNullOrBlank()) -> {
                AgentDownloadBlockData(
                    title = effectiveTitle,
                    artifactId = artifactId,
                    fileName = fileName ?: effectiveTitle ?: "download.txt",
                    mimeType = mimeType ?: mime ?: contentType ?: format ?: "application/octet-stream",
                    mime = mime,
                    contentType = contentType,
                    encoding = encoding,
                    content = content,
                    byteSize = byteSize ?: sizeBytes,
                    downloadUrl = downloadUrl,
                    downloadExpiresInSeconds = downloadExpiresInSeconds,
                    description = description ?: subtitle,
                    format = format
                )
            }
            else -> null
        }

    val effectiveBundle: AgentBundleBlockData?
        get() = bundle?.let { b ->
            b.copy(
                title = b.title.ifBlank { projectName ?: effectiveTitle ?: "Project bundle" },
                description = b.description?.takeIf { it.isNotBlank() } ?: description ?: subtitle
            )
        } ?: if (
            type.lowercase() in setOf("bundle", "zip_bundle", "project_bundle") ||
            (artifactFiles.isNotEmpty() && type.lowercase() !in setOf("website", "website_preview", "web_preview", "site", "html_preview"))
        ) {
            AgentBundleBlockData(
                artifactId = artifactId,
                title = projectName ?: effectiveTitle ?: fileName ?: "Project bundle",
                description = description ?: subtitle,
                entryFile = entryFile ?: artifactFiles.firstOrNull { it.isEntry }?.path ?: artifactFiles.firstOrNull()?.path,
                files = artifactFiles,
                downloadUrl = downloadUrl,
                fileCount = fileCount ?: artifactFiles.size,
                byteSize = byteSize ?: sizeBytes ?: artifactFiles.sumOf { it.effectiveByteSize ?: 0L }.takeIf { it > 0L },
                downloadExpiresInSeconds = downloadExpiresInSeconds
            )
        } else {
            null
        }
}

/**
 * Item inside an [AgentUiBlock] of type `list` (`AgentListBlock`).
 */
@JsonClass(generateAdapter = true)
data class AgentListItem(
    @Json(name = "id") val id: String = "li_${System.nanoTime()}",
    @Json(name = "text") val text: String,
    @Json(name = "detail") val detail: String? = null
)

/**
 * Metric item inside an [AgentUiBlock] of type `metrics` (`AgentMetricsBlock`) or calculation supporting metrics.
 */
@JsonClass(generateAdapter = true)
data class AgentMetricItem(
    @Json(name = "id") val id: String = "m_${System.nanoTime()}",
    @Json(name = "label") val label: String,
    @Json(name = "value") val value: String,
    @Json(name = "unit") val unit: String? = null,
    @Json(name = "comparison") val comparison: String? = null,
    @Json(name = "trend") val trend: String? = null, // "up" | "down" | "flat" | "unknown"
    @Json(name = "description") val description: String? = null,
    @Json(name = "positive") val positive: Boolean? = null,
    // Backward-compatible legacy fields
    @Json(name = "delta") val delta: String? = null,
    @Json(name = "isPositive") val isPositive: Boolean? = null
) {
    constructor(
        label: String,
        value: String,
        delta: String? = null,
        isPositive: Boolean? = null
    ) : this(
        id = "m_${System.nanoTime()}",
        label = label,
        value = value,
        unit = null,
        comparison = delta,
        trend = when (isPositive) {
            true -> "up"
            false -> "down"
            null -> null
        },
        description = null,
        positive = isPositive,
        delta = delta,
        isPositive = isPositive
    )

    val effectiveComparison: String?
        get() = comparison?.takeIf { it.isNotBlank() } ?: delta?.takeIf { it.isNotBlank() }

    val effectiveTrend: String
        get() = trend?.lowercase() ?: when (positive ?: isPositive) {
            true -> "up"
            false -> "down"
            null -> "unknown"
        }
}

/**
 * Chart specification inside an [AgentUiBlock] of type `chart` (`AgentChartBlock`).
 * Supports `line`, `bar`, `scatter`, `area`, and `donut`.
 * Preserves numeric chart data as numbers (`Double`) in the model layer.
 */
@JsonClass(generateAdapter = true)
data class AgentChartSpec(
    @Json(name = "chartType") val chartType: String = "line", // "line" | "bar" | "scatter" | "area" | "donut"
    @Json(name = "style") val style: String? = null,
    @Json(name = "lineStyle") val lineStyle: String? = null, // "smooth" | "straight" | "stepped"
    @Json(name = "showAreaFill") val showAreaFill: Boolean? = null,
    @Json(name = "showPoints") val showPoints: Boolean? = null,
    @Json(name = "showStatistics") val showStatistics: Boolean? = null,
    @Json(name = "showRangeSelector") val showRangeSelector: Boolean? = null,
    @Json(name = "headline") val headline: String? = null,
    @Json(name = "takeaway") val takeaway: String? = null,
    @Json(name = "xAxisLabel") val xAxisLabel: String? = null,
    @Json(name = "yAxisLabel") val yAxisLabel: String? = null,
    @Json(name = "xUnit") val xUnit: String? = null,
    @Json(name = "yUnit") val yUnit: String? = null,
    @Json(name = "xLabels") val xLabels: List<String> = emptyList(),
    @Json(name = "valuePrefix") val valuePrefix: String? = null,
    @Json(name = "valueSuffix") val valueSuffix: String? = null,
    @Json(name = "currencyCode") val currencyCode: String? = null,
    @Json(name = "legendVisible") val legendVisible: Boolean = false,
    @Json(name = "isSample") val isSample: Boolean = false,
    @Json(name = "allowDataEditing") val allowDataEditing: Boolean? = null,
    @Json(name = "dateRanges") val dateRanges: List<AgentChartDateRange> = emptyList(),
    @Json(name = "defaultDateRange") val defaultDateRange: String? = null,
    @Json(name = "interaction") val interaction: AgentChartInteractionSpec? = null,
    @Json(name = "series") val series: List<AgentChartSeries> = emptyList()
) {
    val effectiveChartType: String
        get() {
            val raw = (style?.takeIf { it.isNotBlank() } ?: chartType).trim().lowercase()
            return when (raw) {
                "smooth", "straight", "stepped" -> "line"
                else -> raw
            }
        }

    val effectiveLineStyle: String
        get() {
            val raw = (lineStyle ?: interaction?.lineStyle ?: style).orEmpty().trim().lowercase()
            return when (raw) {
                "straight", "linear" -> "straight"
                "stepped", "step" -> "stepped"
                else -> "smooth"
            }
        }

    val isDataEditingAllowed: Boolean
        get() = interaction?.allowDataEditing == true || allowDataEditing == true

    val isInspectable: Boolean
        get() = interaction?.inspectable ?: true

    val isStatisticsVisible: Boolean
        get() = interaction?.showStatistics ?: showStatistics ?: true

    val isRangeSelectorVisible: Boolean
        get() = interaction?.showRangeSelector ?: showRangeSelector ?: true

    val effectiveDateRanges: List<AgentChartDateRange>
        get() = (interaction?.dateRanges?.takeIf { it.isNotEmpty() } ?: dateRanges)
}

@JsonClass(generateAdapter = true)
data class AgentChartInteractionSpec(
    @Json(name = "allowDataEditing") val allowDataEditing: Boolean = false,
    @Json(name = "inspectable") val inspectable: Boolean = true,
    @Json(name = "dateRanges") val dateRanges: List<AgentChartDateRange> = emptyList(),
    @Json(name = "defaultRange") val defaultRange: String? = null,
    @Json(name = "lineStyle") val lineStyle: String? = null,
    @Json(name = "showAreaFill") val showAreaFill: Boolean? = null,
    @Json(name = "showPoints") val showPoints: Boolean? = null,
    @Json(name = "showStatistics") val showStatistics: Boolean? = null,
    @Json(name = "showRangeSelector") val showRangeSelector: Boolean? = null
)

@JsonClass(generateAdapter = true)
data class AgentChartDateRange(
    @Json(name = "id") val id: String = "",
    @Json(name = "key") val key: String? = null,
    @Json(name = "label") val label: String = "",
    @Json(name = "pointCount") val pointCount: Int? = null,
    @Json(name = "count") val count: Int? = null,
    @Json(name = "months") val months: Int? = null
) {
    val effectiveId: String
        get() = id.ifBlank { key ?: label }

    val effectiveLabel: String
        get() = label.ifBlank { id.ifBlank { key.orEmpty() } }

    val effectivePointCount: Int?
        get() = pointCount ?: count ?: months ?: run {
            val digits = effectiveLabel.filter { it.isDigit() }.toIntOrNull()
            digits
        }
}

@JsonClass(generateAdapter = true)
data class AgentChartSeries(
    @Json(name = "id") val id: String = "s_${System.nanoTime()}",
    @Json(name = "label") val label: String = "",
    @Json(name = "name") val name: String? = null,
    @Json(name = "color") val color: String? = null,
    @Json(name = "lineStyle") val lineStyle: String? = null,
    @Json(name = "points") val points: List<AgentChartPoint> = emptyList(),
    @Json(name = "values") val values: List<Double> = emptyList()
) {
    val effectiveLabel: String
        get() = label.ifBlank { name.orEmpty() }

    fun resolvedPoints(xLabels: List<String> = emptyList()): List<AgentChartPoint> {
        return if (points.isNotEmpty()) {
            points
        } else {
            values.mapIndexed { idx, num ->
                AgentChartPoint(
                    label = xLabels.getOrNull(idx) ?: "${idx + 1}",
                    value = num,
                    xValue = idx.toDouble()
                )
            }
        }
    }
}

@JsonClass(generateAdapter = true)
data class AgentChartPoint(
    @Json(name = "label") val label: String = "",
    @Json(name = "value") val value: Double = 0.0,
    @Json(name = "secondaryValue") val secondaryValue: Double? = null,
    @Json(name = "xValue") val xValue: Double? = null
)

// ============================================================================
// Stage 1 & V2 Rich Content Models (Code, Citations, Diagrams/Canvas)
// ============================================================================

/**
 * Code block payload (`code` -> `AgentCodeBlock`).
 * Displayed as safely escaped monospace text with a real clipboard Copy action; never executed.
 */
@JsonClass(generateAdapter = true)
data class AgentCodeBlockData(
    @Json(name = "label") val label: String = "Code block",
    @Json(name = "language") val language: String = "text",
    @Json(name = "content") val content: String = "",
    @Json(name = "fileName") val fileName: String? = null
)

/**
 * Citation / source block payload (`citation` / `cite` -> `AgentCitationBlock`).
 */
@JsonClass(generateAdapter = true)
data class AgentCitationData(
    @Json(name = "text") val text: String = "",
    @Json(name = "sources") val sources: List<AgentCitationSource> = emptyList()
)

@JsonClass(generateAdapter = true)
data class AgentCitationSource(
    @Json(name = "id") val id: String = "src_${System.nanoTime()}",
    @Json(name = "title") val title: String = "",
    @Json(name = "url") val url: String? = null,
    @Json(name = "domain") val domain: String? = null,
    @Json(name = "faviconUrl") val faviconUrl: String? = null
)

/** `svg_illustration`: a sanitized SVG drawn by the model, rendered theme-aware inside the chat. */
@JsonClass(generateAdapter = true)
data class AgentSvgIllustrationData(
    @Json(name = "svg") val svg: String = "",
    @Json(name = "altText") val altText: String = "",
    @Json(name = "caption") val caption: String? = null,
    @Json(name = "aspectRatio") val aspectRatio: Double = 1.5
)

/** `media_list`: points with a picture beside (or above) each one, so images sit inside the explanation. */
@JsonClass(generateAdapter = true)
data class AgentMediaListData(
    @Json(name = "layout") val layout: String = "thumbnails", // "thumbnails" | "feature"
    @Json(name = "items") val items: List<AgentMediaListItem> = emptyList()
)

@JsonClass(generateAdapter = true)
data class AgentMediaListItem(
    @Json(name = "id") val id: String = "",
    @Json(name = "title") val title: String = "",
    @Json(name = "text") val text: String = "",
    @Json(name = "imageUrl") val imageUrl: String? = null,
    @Json(name = "imageAlt") val imageAlt: String = "",
    @Json(name = "sourceUrl") val sourceUrl: String? = null,
    @Json(name = "sourceLabel") val sourceLabel: String? = null,
    @Json(name = "badge") val badge: String? = null,
    @Json(name = "size") val size: String = "small" // "small" | "medium" | "large"
)

/** `html_card`: sanitized HTML + CSS shown as a compact in-chat panel (no scripts; https links open in the browser on tap). */
@JsonClass(generateAdapter = true)
data class AgentHtmlCardData(
    @Json(name = "html") val html: String = "",
    @Json(name = "css") val css: String? = null,
    @Json(name = "altText") val altText: String = "",
    @Json(name = "caption") val caption: String? = null,
    @Json(name = "heightDp") val heightDp: Int = 280
)

/**
 * Structured diagram / interactive canvas / process flow payload (`diagram` / `canvas` / `flow` -> `AgentDiagramBlock`).
 */
@JsonClass(generateAdapter = true)
data class AgentDiagramData(
    @Json(name = "label") val label: String = "Diagram",
    @Json(name = "title") val title: String? = null,
    @Json(name = "description") val description: String? = null,
    @Json(name = "layout") val layout: String = "horizontal", // "horizontal" | "vertical"
    @Json(name = "nodes") val nodes: List<AgentDiagramNode> = emptyList(),
    @Json(name = "edges") val edges: List<AgentDiagramEdge> = emptyList(),
    @Json(name = "groups") val groups: List<AgentDiagramGroup> = emptyList(),
    @Json(name = "highlight") val highlight: String? = null,
    @Json(name = "expandable") val expandable: Boolean? = null,
    @Json(name = "isSample") val isSample: Boolean = false
) {
    val effectiveTitle: String
        get() = title?.takeIf { it.isNotBlank() } ?: label.ifBlank { "Diagram" }

    val isVerticalLayout: Boolean
        get() = layout.trim().equals("vertical", ignoreCase = true) ||
            layout.trim().equals("top_to_bottom", ignoreCase = true) ||
            layout.trim().equals("tb", ignoreCase = true)
}

@JsonClass(generateAdapter = true)
data class AgentDiagramNode(
    @Json(name = "id") val id: String = "node_${System.nanoTime()}",
    @Json(name = "text") val text: String = "",
    @Json(name = "label") val label: String? = null,
    @Json(name = "title") val title: String? = null,
    @Json(name = "subtitle") val subtitle: String? = null,
    @Json(name = "description") val description: String? = null,
    @Json(name = "detail") val detail: String? = null,
    @Json(name = "group") val group: String? = null,
    @Json(name = "groupId") val groupId: String? = null,
    @Json(name = "stage") val stage: String? = null,
    @Json(name = "x") val x: Double? = null,
    @Json(name = "y") val y: Double? = null,
    @Json(name = "column") val column: Int? = null,
    @Json(name = "row") val row: Int? = null,
    @Json(name = "category") val category: String? = null,
    @Json(name = "status") val status: String? = null
) {
    val effectiveLabel: String
        get() = text.ifBlank { label ?: title ?: id }

    val effectiveDescription: String?
        get() = description?.takeIf { it.isNotBlank() }
            ?: detail?.takeIf { it.isNotBlank() }
            ?: subtitle?.takeIf { it.isNotBlank() }

    val effectiveGroup: String?
        get() = group?.takeIf { it.isNotBlank() }
            ?: groupId?.takeIf { it.isNotBlank() }
            ?: stage?.takeIf { it.isNotBlank() }
}

@JsonClass(generateAdapter = true)
data class AgentDiagramEdge(
    @Json(name = "id") val id: String? = null,
    @Json(name = "from") val from: String = "",
    @Json(name = "to") val to: String = "",
    @Json(name = "label") val label: String? = null,
    @Json(name = "type") val type: String? = null,
    @Json(name = "relationship") val relationship: String? = null,
    @Json(name = "relation") val relation: String? = null
) {
    val effectiveType: String?
        get() = type?.takeIf { it.isNotBlank() }
            ?: relationship?.takeIf { it.isNotBlank() }
            ?: relation?.takeIf { it.isNotBlank() }
}

@JsonClass(generateAdapter = true)
data class AgentDiagramGroup(
    @Json(name = "id") val id: String = "grp_${System.nanoTime()}",
    @Json(name = "label") val label: String = "",
    @Json(name = "title") val title: String? = null,
    @Json(name = "order") val order: Int? = null
) {
    val effectiveLabel: String
        get() = label.ifBlank { title ?: id }
}

// ============================================================================
// Stage 2 Interactive & Rich Native Card Models
// ============================================================================

/**
 * Options card payload (`options` / `opts` -> `AgentOptionsCard`).
 * Supports `single`, `multi`, and `rank` selection modes.
 */
@JsonClass(generateAdapter = true)
data class AgentOptionsCardData(
    @Json(name = "question") val question: String = "",
    @Json(name = "select") val select: String = "single", // "single" | "multi" | "rank"
    @Json(name = "choices") val choices: List<String> = emptyList(),
    @Json(name = "submitLabel") val submitLabel: String = "Continue"
)

/**
 * Draft card payload (`draft` -> `AgentDraftCard`).
 * Supports `email`, `text`/`message`, and `social`/`other` drafts with copy and inline edit.
 */
@JsonClass(generateAdapter = true)
data class AgentDraftCardData(
    @Json(name = "kind") val kind: String = "email", // "email" | "text" | "message" | "social" | "other"
    @Json(name = "recipient") val recipient: String? = null,
    @Json(name = "variants") val variants: List<AgentDraftVariant> = emptyList()
)

@JsonClass(generateAdapter = true)
data class AgentDraftVariant(
    @Json(name = "id") val id: String = "var_${System.nanoTime()}",
    @Json(name = "label") val label: String = "Draft",
    @Json(name = "subject") val subject: String? = null,
    @Json(name = "body") val body: String = ""
)

/**
 * Recipe card payload (`recipe` -> `AgentRecipeCard`) with scalable servings and per-step timers.
 */
@JsonClass(generateAdapter = true)
data class AgentRecipeCardData(
    @Json(name = "title") val title: String = "",
    @Json(name = "baseServings") val baseServings: Int = 2,
    @Json(name = "ingredients") val ingredients: List<AgentRecipeIngredient> = emptyList(),
    @Json(name = "steps") val steps: List<AgentRecipeStep> = emptyList(),
    @Json(name = "notes") val notes: String? = null
)

@JsonClass(generateAdapter = true)
data class AgentRecipeIngredient(
    @Json(name = "id") val id: String = "ing_${System.nanoTime()}",
    @Json(name = "name") val name: String = "",
    @Json(name = "amount") val amount: Double = 0.0,
    @Json(name = "unit") val unit: String? = null
)

@JsonClass(generateAdapter = true)
data class AgentRecipeStep(
    @Json(name = "id") val id: String = "stp_${System.nanoTime()}",
    @Json(name = "title") val title: String = "",
    @Json(name = "text") val text: String = "",
    @Json(name = "timerSeconds") val timerSeconds: Int? = null
)

/**
 * Map / place and itinerary card payload (`map` -> `AgentMapCard`).
 */
@JsonClass(generateAdapter = true)
data class AgentMapCardData(
    @Json(name = "mode") val mode: String = "markers", // "markers" | "itinerary"
    @Json(name = "title") val title: String? = null,
    @Json(name = "locations") val locations: List<AgentMapLocation> = emptyList(),
    @Json(name = "days") val days: List<AgentMapDay> = emptyList(),
    @Json(name = "travelMode") val travelMode: String? = null,
    @Json(name = "providerConnected") val providerConnected: Boolean = true,
    @Json(name = "isSample") val isSample: Boolean = false
)

@JsonClass(generateAdapter = true)
data class AgentMapLocation(
    @Json(name = "id") val id: String = "loc_${System.nanoTime()}",
    @Json(name = "name") val name: String = "",
    @Json(name = "lat") val lat: Double? = null,
    @Json(name = "lng") val lng: Double? = null,
    @Json(name = "placeId") val placeId: String? = null,
    @Json(name = "distanceLabel") val distanceLabel: String? = null,
    @Json(name = "note") val note: String? = null
) {
    val hasValidCoordinates: Boolean
        get() = lat != null && lng != null &&
            lat in -90.0..90.0 && lng in -180.0..180.0
}

@JsonClass(generateAdapter = true)
data class AgentMapDay(
    @Json(name = "id") val id: String = "day_${System.nanoTime()}",
    @Json(name = "title") val title: String = "",
    @Json(name = "locations") val locations: List<AgentMapLocation> = emptyList()
)

/**
 * Image gallery card payload (`images` / `imgs` -> `AgentImageGalleryCard`).
 */
@JsonClass(generateAdapter = true)
data class AgentImagesCardData(
    @Json(name = "query") val query: String? = null,
    @Json(name = "images") val images: List<AgentGalleryImageItem> = emptyList(),
    @Json(name = "isSample") val isSample: Boolean = false
)

@JsonClass(generateAdapter = true)
data class AgentGalleryImageItem(
    @Json(name = "id") val id: String = "img_${System.nanoTime()}",
    @Json(name = "url") val url: String? = null,
    @Json(name = "caption") val caption: String? = null
)

/**
 * Sports / results card payload (`sports` / `score` -> `AgentSportsCard`).
 */
@JsonClass(generateAdapter = true)
data class AgentSportsCardData(
    @Json(name = "league") val league: String = "",
    @Json(name = "games") val games: List<AgentSportsGame> = emptyList(),
    @Json(name = "standings") val standings: List<AgentSportsStandingRow> = emptyList(),
    @Json(name = "asOf") val asOf: String? = null,
    @Json(name = "source") val source: String? = null,
    @Json(name = "providerConnected") val providerConnected: Boolean = false,
    @Json(name = "isSample") val isSample: Boolean = false
)

@JsonClass(generateAdapter = true)
data class AgentSportsGame(
    @Json(name = "id") val id: String = "gm_${System.nanoTime()}",
    @Json(name = "home") val home: String = "",
    @Json(name = "away") val away: String = "",
    @Json(name = "scoreHome") val scoreHome: Int? = null,
    @Json(name = "scoreAway") val scoreAway: Int? = null,
    @Json(name = "status") val status: String = "Scheduled"
)

@JsonClass(generateAdapter = true)
data class AgentSportsStandingRow(
    @Json(name = "team") val team: String = "",
    @Json(name = "record") val record: String = "",
    @Json(name = "rank") val rank: Int? = null
)

/**
 * Election / results card payload (`election` / `elect` -> `AgentElectionCard`).
 */
@JsonClass(generateAdapter = true)
data class AgentElectionCardData(
    @Json(name = "race") val race: String = "",
    @Json(name = "asOf") val asOf: String = "",
    @Json(name = "source") val source: String = "Associated Press",
    @Json(name = "rows") val rows: List<AgentElectionRow> = emptyList(),
    @Json(name = "providerConnected") val providerConnected: Boolean = false,
    @Json(name = "isSample") val isSample: Boolean = false
)

@JsonClass(generateAdapter = true)
data class AgentElectionRow(
    @Json(name = "label") val label: String = "",
    @Json(name = "value") val value: Double = 0.0,
    @Json(name = "displayValue") val displayValue: String? = null,
    @Json(name = "isLeading") val isLeading: Boolean = false
)

/**
 * Connector recommendation card payload (`connector` / `conn` -> `AgentConnectorCard`).
 */
@JsonClass(generateAdapter = true)
data class AgentConnectorCardData(
    @Json(name = "title") val title: String? = null,
    @Json(name = "options") val options: List<AgentConnectorOption> = emptyList()
)

@JsonClass(generateAdapter = true)
data class AgentConnectorOption(
    @Json(name = "id") val id: String = "conn_${System.nanoTime()}",
    @Json(name = "name") val name: String = "",
    @Json(name = "reason") val reason: String = "",
    @Json(name = "actionLabel") val actionLabel: String? = null,
    @Json(name = "isSupportedInApp") val isSupportedInApp: Boolean = false,
    @Json(name = "isConnected") val isConnected: Boolean = false
)

/**
 * Calculation breakdown row (`label`, `value`) in v1.0 `calculation_card`.
 */
@JsonClass(generateAdapter = true)
data class AgentBreakdownRow(
    @Json(name = "label") val label: String = "",
    @Json(name = "value") val value: String = ""
)

/**
 * Calculation payload inside an [AgentUiBlock] of type `calculation_card` (`AgentCalculationCard`).
 */
@JsonClass(generateAdapter = true)
data class AgentCalculationCardData(
    @Json(name = "calculatorId") val calculatorId: String = "",
    @Json(name = "calculatorTitle") val calculatorTitle: String = "",
    @Json(name = "primaryLabel") val primaryLabel: String = "",
    @Json(name = "primaryValue") val primaryValue: String = "",
    @Json(name = "primaryResult") val primaryResult: String = "",
    @Json(name = "currencyCode") val currencyCode: String? = null,
    @Json(name = "inputsSummary") val inputsSummary: String = "",
    @Json(name = "savedCalculationId") val savedCalculationId: String? = null,
    @Json(name = "supportingMetrics") val supportingMetrics: List<AgentMetricItem> = emptyList(),
    @Json(name = "breakdown") val breakdown: List<AgentBreakdownRow> = emptyList(),
    @Json(name = "breakdownRows") val breakdownRows: List<AgentMetricItem> = emptyList()
) {
    /**
     * Backward-compatible constructor accepting `savedCalculationId: Long?` and `primaryResult`.
     */
    constructor(
        calculatorId: String,
        calculatorTitle: String,
        primaryLabel: String,
        primaryResult: String,
        inputsSummary: String,
        savedCalculationId: Long? = null,
        supportingMetrics: List<AgentMetricItem> = emptyList(),
        breakdownRows: List<AgentMetricItem> = emptyList()
    ) : this(
        calculatorId = calculatorId,
        calculatorTitle = calculatorTitle,
        primaryLabel = primaryLabel,
        primaryValue = primaryResult,
        primaryResult = primaryResult,
        currencyCode = null,
        inputsSummary = inputsSummary,
        savedCalculationId = savedCalculationId?.toString(),
        supportingMetrics = supportingMetrics,
        breakdown = breakdownRows.map { AgentBreakdownRow(label = it.label, value = it.value) },
        breakdownRows = breakdownRows
    )

    val effectivePrimaryValue: String
        get() = primaryValue.ifBlank { primaryResult }

    val effectiveBreakdown: List<AgentBreakdownRow>
        get() = if (breakdown.isNotEmpty()) {
            breakdown
        } else {
            breakdownRows.map { AgentBreakdownRow(label = it.label, value = it.value) }
        }
}

/**
 * Plan preview payload inside an [AgentUiBlock] of type `plan_preview` (`AgentPlanPreviewCard`).
 */
@JsonClass(generateAdapter = true)
data class AgentPlanPreviewData(
    @Json(name = "planId") val planId: String = "",
    @Json(name = "title") val title: String = "",
    @Json(name = "planType") val planType: String = "",
    @Json(name = "description") val description: String? = null,
    @Json(name = "targetAmountFormatted") val targetAmountFormatted: String? = null,
    @Json(name = "deadlineFormatted") val deadlineFormatted: String? = null,
    @Json(name = "progressPercent") val progressPercent: Double = 0.0,
    @Json(name = "completedCount") val completedCount: Int = 0,
    @Json(name = "totalCount") val totalCount: Int = 0,
    @Json(name = "status") val status: String = "active", // "active" | "archived" | "completed"
    @Json(name = "highlights") val highlights: List<String> = emptyList(),
    // Backward-compatible legacy fields
    @Json(name = "targetLabel") val targetLabel: String? = null,
    @Json(name = "statusBadge") val statusBadge: String? = null
) {
    /**
     * Backward-compatible constructor accepting `planId: Long` and `progressPercent: Int`.
     */
    constructor(
        planId: Long,
        title: String,
        planType: String,
        completedCount: Int,
        totalCount: Int,
        progressPercent: Int,
        highlights: List<String> = emptyList(),
        targetLabel: String? = null,
        statusBadge: String? = "Active"
    ) : this(
        planId = planId.toString(),
        title = title,
        planType = planType,
        description = null,
        targetAmountFormatted = targetLabel,
        deadlineFormatted = null,
        progressPercent = progressPercent.toDouble(),
        completedCount = completedCount,
        totalCount = totalCount,
        status = statusBadge?.lowercase() ?: "active",
        highlights = highlights,
        targetLabel = targetLabel,
        statusBadge = statusBadge
    )

    val effectiveTargetLabel: String?
        get() = listOfNotNull(
            targetAmountFormatted?.takeIf { it.isNotBlank() },
            deadlineFormatted?.takeIf { it.isNotBlank() }?.let { "By $it" }
        ).joinToString(" · ").takeIf { it.isNotBlank() }
            ?: targetLabel?.takeIf { it.isNotBlank() }

    val effectiveStatusLabel: String
        get() = statusBadge?.takeIf { it.isNotBlank() }
            ?: status.replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.US) else it.toString() }
}

/**
 * Schedule preview payload inside an [AgentUiBlock] of type `schedule_preview` (`AgentSchedulePreviewCard`).
 */
@JsonClass(generateAdapter = true)
data class AgentSchedulePreviewData(
    @Json(name = "scheduleId") val scheduleId: String = "",
    @Json(name = "title") val title: String = "",
    @Json(name = "scheduleType") val scheduleType: String = "reminder", // "task" | "reminder" | "event" | "financial_date"
    @Json(name = "formattedDateTime") val formattedDateTime: String = "",
    @Json(name = "timezone") val timezone: String? = null,
    @Json(name = "allDay") val allDay: Boolean = false,
    @Json(name = "recurrenceSummary") val recurrenceSummary: String? = null,
    @Json(name = "reminderOffsetMinutes") val reminderOffsetMinutes: Int? = null,
    @Json(name = "amountFormatted") val amountFormatted: String? = null,
    @Json(name = "category") val category: String? = null,
    @Json(name = "status") val status: String = "scheduled", // "scheduled" | "completed" | "cancelled"
    @Json(name = "startAtMillis") val startAtMillis: Long? = null
)

/**
 * Checklist payload inside an [AgentUiBlock] of type `checklist` (`AgentChecklistBlock`).
 */
@JsonClass(generateAdapter = true)
data class AgentChecklistData(
    @Json(name = "checklistId") val checklistId: String = "",
    @Json(name = "planId") val planId: String? = null,
    @Json(name = "title") val title: String = "",
    @Json(name = "completedCount") val completedCount: Int = 0,
    @Json(name = "totalCount") val totalCount: Int = 0,
    @Json(name = "items") val items: List<AgentChecklistItemData> = emptyList()
)

@JsonClass(generateAdapter = true)
data class AgentChecklistItemData(
    @Json(name = "id") val id: String = "chk_${System.nanoTime()}",
    @Json(name = "text") val text: String = "",
    @Json(name = "detail") val detail: String? = null,
    @Json(name = "checked") val checked: Boolean = false,
    @Json(name = "canToggle") val canToggle: Boolean = true
)

/**
 * Legacy checklist row preserved for existing unit test constructors.
 */
@JsonClass(generateAdapter = true)
data class AgentChecklistRow(
    @Json(name = "id") val id: Long,
    @Json(name = "planId") val planId: Long,
    @Json(name = "text") val text: String,
    @Json(name = "isChecked") val isChecked: Boolean
)

/**
 * Document summary payload inside an [AgentUiBlock] of type `document_summary` (`AgentDocumentSummaryCard`).
 */
@JsonClass(generateAdapter = true)
data class AgentDocumentSummaryData(
    @Json(name = "fileName") val fileName: String = "",
    @Json(name = "mimeType") val mimeType: String = "application/pdf",
    @Json(name = "pageCount") val pageCount: Int? = null,
    @Json(name = "summary") val summary: String = "",
    @Json(name = "keyFigures") val keyFigures: List<AgentMetricItem> = emptyList(),
    @Json(name = "dates") val dates: List<AgentDocumentDateItem> = emptyList(),
    @Json(name = "warnings") val warnings: List<String> = emptyList(),
    @Json(name = "sourceReferences") val sourceReferences: List<AgentDocumentSourceRef> = emptyList()
)

@JsonClass(generateAdapter = true)
data class AgentDocumentDateItem(
    @Json(name = "label") val label: String = "",
    @Json(name = "date") val date: String = ""
)

@JsonClass(generateAdapter = true)
data class AgentDocumentSourceRef(
    @Json(name = "label") val label: String = "",
    @Json(name = "page") val page: Int? = null
)

/**
 * Part C: Lightweight document reference payload inside an [AgentUiBlock] of type `document_reference`.
 * Carries verified document metadata and exact Library/artifact identity only — never raw file bytes,
 * internal storage paths, or persisted signed URLs. Fresh preview URLs are resolved strictly on tap.
 */
@JsonClass(generateAdapter = true)
data class AgentDocumentReferenceData(
    @Json(name = "resourceType") val resourceType: String = "", // "upload" | "artifact"
    @Json(name = "source") val source: String? = null,
    @Json(name = "kind") val kind: String? = null,
    @Json(name = "resourceId") val resourceId: String? = null,
    @Json(name = "uploadId") val uploadId: String? = null,
    @Json(name = "artifactId") val artifactId: String? = null,
    @Json(name = "id") val id: String? = null,
    @Json(name = "title") val title: String? = null,
    @Json(name = "fileName") val fileName: String? = null,
    @Json(name = "name") val name: String? = null,
    @Json(name = "mimeType") val mimeType: String? = null,
    @Json(name = "mime") val mime: String? = null,
    @Json(name = "contentType") val contentType: String? = null,
    @Json(name = "sizeBytes") val sizeBytes: Long? = null,
    @Json(name = "byteSize") val byteSize: Long? = null,
    @Json(name = "pageCount") val pageCount: Int? = null,
    @Json(name = "subtitle") val subtitle: String? = null,
    @Json(name = "description") val description: String? = null,
    @Json(name = "excerpt") val excerpt: String? = null,
    @Json(name = "section") val section: String? = null,
    @Json(name = "page") val page: Int? = null,
    @Json(name = "createdAt") val createdAt: String? = null,
    @Json(name = "previewUrl") val previewUrl: String? = null,
    @Json(name = "downloadUrl") val downloadUrl: String? = null,
    @Json(name = "format") val format: String? = null
) {
    val effectiveResourceType: String
        get() {
            val raw = listOfNotNull(
                resourceType.takeIf { it.isNotBlank() },
                source?.takeIf { it.isNotBlank() },
                kind?.takeIf { it.isNotBlank() }
            ).firstOrNull()?.trim()?.lowercase(Locale.US).orEmpty()
            return when {
                raw in setOf("artifact", "generated_artifact", "generated", "agent_artifact") -> "artifact"
                raw in setOf("upload", "library", "library_upload", "user_upload", "attachment") -> "upload"
                !artifactId.isNullOrBlank() && uploadId.isNullOrBlank() -> "artifact"
                else -> "upload"
            }
        }

    val isGeneratedArtifact: Boolean
        get() = effectiveResourceType == "artifact"

    val effectiveResourceId: String
        get() = when {
            isGeneratedArtifact -> artifactId?.trim()?.takeIf { it.isNotBlank() }
                ?: resourceId?.trim()?.takeIf { it.isNotBlank() }
                ?: id?.trim()?.takeIf { it.isNotBlank() }
                .orEmpty()
            else -> uploadId?.trim()?.takeIf { it.isNotBlank() }
                ?: resourceId?.trim()?.takeIf { it.isNotBlank() }
                ?: id?.trim()?.takeIf { it.isNotBlank() }
                ?: artifactId?.trim()?.takeIf { it.isNotBlank() }
                .orEmpty()
        }

    val effectiveTitle: String
        get() = title?.trim()?.takeIf { it.isNotBlank() }
            ?: fileName?.trim()?.takeIf { it.isNotBlank() }
            ?: name?.trim()?.takeIf { it.isNotBlank() }
            ?: "Referenced document"

    val effectiveFileName: String
        get() = fileName?.trim()?.takeIf { it.isNotBlank() }
            ?: name?.trim()?.takeIf { it.isNotBlank() }
            ?: title?.trim()?.takeIf { it.isNotBlank() }
            ?: "document"

    val effectiveMimeType: String
        get() {
            val explicit = mimeType?.trim()?.takeIf { it.isNotBlank() }
                ?: mime?.trim()?.takeIf { it.isNotBlank() }
                ?: contentType?.trim()?.takeIf { it.isNotBlank() }
            if (explicit != null) return explicit.substringBefore(';').trim().lowercase(Locale.US)
            val ext = effectiveFileName.substringAfterLast('.', "").lowercase(Locale.US)
            return when (ext) {
                "pdf" -> "application/pdf"
                "png" -> "image/png"
                "jpg", "jpeg" -> "image/jpeg"
                "webp" -> "image/webp"
                "md", "markdown" -> "text/markdown"
                "txt" -> "text/plain"
                "csv" -> "text/csv"
                "json" -> "application/json"
                "docx" -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
                "doc" -> "application/msword"
                "xlsx" -> "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
                "xls" -> "application/vnd.ms-excel"
                "pptx" -> "application/vnd.openxmlformats-officedocument.presentationml.presentation"
                "ppt" -> "application/vnd.ms-powerpoint"
                else -> "application/octet-stream"
            }
        }

    val effectiveSizeBytes: Long?
        get() = sizeBytes ?: byteSize

    val isPdf: Boolean
        get() = effectiveMimeType == "application/pdf" ||
            effectiveFileName.endsWith(".pdf", ignoreCase = true)

    val isImage: Boolean
        get() = effectiveMimeType.startsWith("image/") ||
            effectiveFileName.endsWith(".png", ignoreCase = true) ||
            effectiveFileName.endsWith(".jpg", ignoreCase = true) ||
            effectiveFileName.endsWith(".jpeg", ignoreCase = true) ||
            effectiveFileName.endsWith(".webp", ignoreCase = true)

    val isTextPreviewable: Boolean
        get() = effectiveMimeType in setOf(
            "text/plain",
            "text/markdown",
            "text/csv",
            "application/json",
            "text/x-markdown"
        ) || effectiveFileName.substringAfterLast('.', "").lowercase(Locale.US) in setOf(
            "txt", "md", "markdown", "csv", "json"
        )

    val fileTypeBadge: String
        get() = when {
            isPdf -> "PDF"
            isImage -> "IMG"
            effectiveMimeType == "text/markdown" || effectiveFileName.endsWith(".md", ignoreCase = true) -> "MD"
            effectiveMimeType == "text/csv" || effectiveFileName.endsWith(".csv", ignoreCase = true) -> "CSV"
            effectiveMimeType == "application/json" || effectiveFileName.endsWith(".json", ignoreCase = true) -> "JSON"
            effectiveMimeType == "text/plain" || effectiveFileName.endsWith(".txt", ignoreCase = true) -> "TXT"
            effectiveFileName.endsWith(".docx", ignoreCase = true) -> "DOCX"
            effectiveFileName.endsWith(".doc", ignoreCase = true) -> "DOC"
            effectiveFileName.endsWith(".xlsx", ignoreCase = true) -> "XLSX"
            effectiveFileName.endsWith(".xls", ignoreCase = true) -> "XLS"
            effectiveFileName.endsWith(".pptx", ignoreCase = true) -> "PPTX"
            effectiveFileName.endsWith(".ppt", ignoreCase = true) -> "PPT"
            else -> "FILE"
        }
}

/**
 * Copy card payload inside an [AgentUiBlock] of type `copy_card` (`AgentCopyCard`).
 */
@JsonClass(generateAdapter = true)
data class AgentCopyCardData(
    @Json(name = "label") val label: String = "Copy",
    @Json(name = "text") val text: String = "",
    @Json(name = "contentType") val contentType: String = "plain_text", // "plain_text" | "markdown" | "csv"
    @Json(name = "format") val format: String? = null,
    @Json(name = "kind") val kind: String? = null,
    @Json(name = "message") val message: String? = null
) {
    val effectiveFormat: String
        get() = (format?.takeIf { it.isNotBlank() } ?: contentType)
            .trim()
            .lowercase(Locale.US)
            .let { raw ->
                when (raw) {
                    "md", "markdown", "text/markdown" -> "markdown"
                    "csv", "text/csv" -> "csv"
                    "code" -> "code"
                    else -> "plain_text"
                }
            }

    val effectiveCategoryLabel: String
        get() = (kind?.trim()?.takeIf { it.isNotBlank() }
            ?: label.trim().takeIf { it.isNotBlank() && !it.equals("Copy", ignoreCase = true) }
            ?: "COPYABLE")
            .replace('_', ' ')
            .uppercase(Locale.US)
}

/**
 * Partial result payload inside an [AgentUiBlock] of type `partial_result` (`AgentPartialResultCard`).
 */
@JsonClass(generateAdapter = true)
data class AgentPartialResultData(
    @Json(name = "message") val message: String = "",
    @Json(name = "reason") val reason: String? = null,
    @Json(name = "missingInformation") val missingInformation: List<String> = emptyList(),
    @Json(name = "canRetry") val canRetry: Boolean = false,
    @Json(name = "retryLabel") val retryLabel: String? = null,
    @Json(name = "relatedOperationId") val relatedOperationId: String? = null
) {
    companion object {
        fun formatReasonLabel(reason: String?): String? {
            val raw = reason?.trim()?.takeIf { it.isNotBlank() } ?: return null
            return when (raw.lowercase(Locale.US)) {
                "missing_information" -> "Missing information"
                "unreadable_attachment" -> "Couldn't read attachment"
                "incomplete_data" -> "Incomplete data"
                "tool_failed" -> "Action failed"
                "permission_required" -> "Permission needed"
                "partial_processing" -> "Partly processed"
                else -> raw
            }
        }
    }

    val effectiveReasonLabel: String?
        get() = formatReasonLabel(reason)
}

/**
 * Error card payload inside an [AgentUiBlock] of type `error_card` (`AgentErrorCard`).
 */
@JsonClass(generateAdapter = true)
data class AgentErrorCardData(
    @Json(name = "code") val code: String = "AGENT_ERROR",
    @Json(name = "message") val message: String = "",
    @Json(name = "recoverable") val recoverable: Boolean = true,
    @Json(name = "retryLabel") val retryLabel: String? = null,
    @Json(name = "relatedOperationId") val relatedOperationId: String? = null
)

/**
 * Finite allowlisted block action inside `calculation_card`, `plan_preview`, and `schedule_preview`.
 *
 * Supported `actionType` values (`DEXCALC_AGENT_RESPONSE_BLOCKS_V1.md` Section 5):
 * - `open_plan` (requires `targetId`)
 * - `open_schedule` (requires `targetId`)
 * - `open_calculator` (requires `calculatorId`)
 * - `open_saved_calculation` (requires `targetId`)
 * - `copy_text` (requires `copyText`)
 * - `continue_prompt` (requires `prompt`)
 */
@JsonClass(generateAdapter = true)
data class AgentBlockAction(
    @Json(name = "id") val id: String = "act_${System.nanoTime()}",
    @Json(name = "label") val label: String = "",
    @Json(name = "actionType") val actionType: String = "",
    @Json(name = "targetId") val targetId: String? = null,
    @Json(name = "calculatorId") val calculatorId: String? = null,
    @Json(name = "prompt") val prompt: String? = null,
    @Json(name = "copyText") val copyText: String? = null,
    // Backward-compatible legacy fields for older unit test payloads
    @Json(name = "route") val route: String? = null,
    @Json(name = "toolRequest") val toolRequest: AgentToolRequest? = null,
    @Json(name = "isPrimary") val isPrimary: Boolean = false
) {
    companion object {
        val FINITE_ALLOWED_ACTION_TYPES = setOf(
            "open_plan",
            "open_schedule",
            "open_calculator",
            "open_saved_calculation",
            "copy_text",
            "continue_prompt"
        )
    }
}

typealias AgentActionButtonData = AgentBlockAction

/**
 * Continuation suggestion chip at the end of an assistant response (`AgentContinuationSuggestions`).
 * Tapping populates the composer draft without auto-submitting.
 */
@JsonClass(generateAdapter = true)
data class AgentContinuationSuggestion(
    @Json(name = "id") val id: String = "sug_${System.nanoTime()}",
    @Json(name = "label") val label: String,
    @Json(name = "prompt") val prompt: String,
    @Json(name = "iconType") val iconType: String? = null
) {
    companion object {
        val ALLOWED_ICON_TYPES = setOf(
            "sparkle",
            "calendar",
            "document",
            "trend",
            "target",
            "calculator",
            "plan",
            "chart",
            "check",
            "copy",
            "file",
            "refresh",
            "alert"
        )
    }
}

typealias AgentContinuationChip = AgentContinuationSuggestion

/**
 * Full state of an Agent Run returned by `/start`, `/continue`, `/approve`, `/cancel`, and `/status`.
 * Supports both flat responses and `{ "ok": true, "run": { ... } }` envelope responses,
 * as well as `threadId` / `conversationId` and `structuredResponse` / `assistant` aliases.
 */
@JsonClass(generateAdapter = true)
data class AgentRun(
    @Json(name = "ok") val ok: Boolean? = null,
    @Json(name = "runId") val runId: String = "",
    @Json(name = "threadId") val threadId: String? = null,
    @Json(name = "conversationId") val conversationId: String? = null,
    @Json(name = "status") val status: String = "idle",
    @Json(name = "interactionId") val interactionId: String? = null,
    @Json(name = "responseId") val responseId: String? = null,
    @Json(name = "previousResponseId") val previousResponseId: String? = null,
    @Json(name = "activeSkills") val activeSkills: List<String> = emptyList(),
    @Json(name = "events") val events: List<AgentEvent> = emptyList(),
    @Json(name = "pendingToolRequests") val pendingToolRequests: List<AgentToolRequest> = emptyList(),
    @Json(name = "pendingApprovals") val pendingApprovals: List<AgentApprovalRequest> = emptyList(),
    @Json(name = "messages") val messages: List<AgentMessage> = emptyList(),
    @Json(name = "structuredResponse") val structuredResponse: AgentStructuredResponse? = null,
    @Json(name = "assistant") val assistant: AgentStructuredResponse? = null,
    @Json(name = "errorCode") val errorCode: String? = null,
    @Json(name = "errorMessage") val errorMessage: String? = null,
    @Json(name = "outputText") val outputText: String? = null,
    @Json(name = "reply") val reply: String? = null,
    @Json(name = "thread") val thread: AgentThreadMetadata? = null,
    @Json(name = "threadTitle") val threadTitle: String? = null,
    @Json(name = "incognito") val incognito: Boolean? = null,
    @Json(name = "updatedAt") val updatedAt: Long = System.currentTimeMillis(),
    @Json(name = "run") val run: AgentRun? = null,
    @Json(name = "assistantMessageId") val assistantMessageId: String? = null,
    @Json(name = "messageId") val messageId: String? = null,
    @Json(name = "userMessageId") val userMessageId: String? = null,
    @Json(name = "userSeq") val userSeq: Long? = null,
    @Json(name = "clientMessageId") val clientMessageId: String? = null,
    @Json(name = "assistantSeq") val assistantSeq: Long? = null,
    @Json(name = "assistantMessageStatus") val assistantMessageStatus: String? = null
) {
    val parsedStatus: AgentRunStatus
        get() = AgentRunStatus.fromWireName(status)

    /**
     * Resolves the stable backend-assigned assistant message ID from the top-level run envelope,
     * completed run events, or the latest assistant message in `messages`.
     */
    val effectiveAssistantMessageId: String?
        get() = assistantMessageId?.trim()?.takeIf { it.isNotBlank() }
            ?: messageId?.trim()?.takeIf { it.isNotBlank() }
            ?: events.lastOrNull { !it.effectiveAssistantMessageId.isNullOrBlank() }?.effectiveAssistantMessageId
            ?: run {
                val lastUserIdx = messages.indexOfLast { it.role.equals("user", ignoreCase = true) }
                messages.drop(if (lastUserIdx >= 0) lastUserIdx + 1 else 0)
                    .lastOrNull { it.role.equals("assistant", ignoreCase = true) }
                    ?.effectiveServerMessageId
            }

    /**
     * Resolves the OpenAI Responses API interaction/response ID across top-level or alias fields.
     */
    val effectiveInteractionId: String?
        get() = interactionId?.takeIf { it.isNotBlank() }
            ?: responseId?.takeIf { it.isNotBlank() }
            ?: previousResponseId?.takeIf { it.isNotBlank() }

    /**
     * Resolves the thread/conversation ID across `conversationId`, `threadId`, and nested `thread.effectiveId`.
     */
    val effectiveConversationId: String?
        get() = conversationId?.takeIf { it.isNotBlank() }
            ?: threadId?.takeIf { it.isNotBlank() }
            ?: thread?.effectiveId

    /**
     * Resolves the authoritative backend-persisted conversation title from `threadTitle` or `thread.title`.
     */
    val effectiveThreadTitle: String?
        get() = threadTitle?.trim()?.takeIf { it.isNotBlank() }
            ?: thread?.effectiveTitle

    /**
     * True when the backend explicitly flagged this run/thread as incognito.
     */
    val effectiveIsIncognito: Boolean
        get() = incognito == true || thread?.effectiveIsIncognito == true

    /**
     * Resolves the authoritative structured response across `structuredResponse` and `assistant`.
     * Rule: Prefer `structuredResponse`, fall back to `assistant`, NEVER render both.
     */
    val effectiveStructuredResponse: AgentStructuredResponse?
        get() = structuredResponse ?: assistant

    /**
     * Unwraps `{ "ok": true, "run": { ... } }` envelope if the backend nested the run object,
     * normalizes `threadId` -> `conversationId` and `assistant` -> `structuredResponse` (clearing
     * `assistant` so only a single authoritative `structuredResponse` exists), preserves
     * `thread` / `threadTitle` / `incognito` / `assistantMessageId` / `seq` metadata, and preserves
     * top-level plain-text replies only when no `structuredResponse` or assistant message exists.
     */
    fun normalized(): AgentRun {
        val base = run?.let { inner ->
            val resolvedStructured = inner.effectiveStructuredResponse ?: effectiveStructuredResponse
            val resolvedConvId = inner.effectiveConversationId ?: effectiveConversationId
            val resolvedThread = inner.thread ?: thread
            val resolvedThreadTitle = inner.effectiveThreadTitle ?: effectiveThreadTitle
            val resolvedIncognito = inner.incognito ?: incognito ?: resolvedThread?.effectiveIsIncognito
            val resolvedAssistantMsgId = inner.effectiveAssistantMessageId ?: effectiveAssistantMessageId
            inner.copy(
                ok = inner.ok ?: ok,
                threadId = inner.threadId ?: threadId ?: resolvedConvId,
                conversationId = resolvedConvId,
                interactionId = inner.effectiveInteractionId ?: effectiveInteractionId,
                messages = inner.messages.map { it.normalized() },
                structuredResponse = resolvedStructured,
                assistant = null,
                outputText = inner.outputText ?: outputText,
                reply = inner.reply ?: reply,
                thread = resolvedThread,
                threadTitle = resolvedThreadTitle,
                incognito = resolvedIncognito,
                assistantMessageId = resolvedAssistantMsgId,
                messageId = inner.messageId ?: messageId,
                userMessageId = inner.userMessageId ?: userMessageId,
                userSeq = inner.userSeq ?: userSeq,
                clientMessageId = inner.clientMessageId ?: clientMessageId,
                assistantSeq = inner.assistantSeq ?: assistantSeq,
                assistantMessageStatus = inner.assistantMessageStatus ?: assistantMessageStatus
            )
        } ?: copy(
            threadId = threadId ?: effectiveConversationId,
            conversationId = effectiveConversationId,
            interactionId = effectiveInteractionId,
            messages = messages.map { it.normalized() },
            structuredResponse = effectiveStructuredResponse,
            assistant = null,
            threadTitle = effectiveThreadTitle,
            incognito = incognito ?: thread?.effectiveIsIncognito,
            assistantMessageId = effectiveAssistantMessageId
        )

        val fallbackText = base.outputText?.trim()?.takeIf { it.isNotBlank() }
            ?: base.reply?.trim()?.takeIf { it.isNotBlank() }

        val hasCurrentRunAssistantInMessages = if (base.runId.isNotBlank()) {
            base.messages.any {
                it.role == "assistant" &&
                    it.turnRunId == base.runId &&
                    (it.content.isNotBlank() || it.structuredResponse != null)
            } || (base.messages.lastOrNull()?.let { last ->
                last.role == "assistant" &&
                    last.turnRunId == null &&
                    (last.content.isNotBlank() || last.structuredResponse != null)
            } == true)
        } else {
            base.messages.lastOrNull()?.let { last ->
                last.role == "assistant" && (last.content.isNotBlank() || last.structuredResponse != null)
            } == true
        }

        return if (fallbackText != null &&
            base.structuredResponse == null &&
            !hasCurrentRunAssistantInMessages &&
            base.parsedStatus == AgentRunStatus.COMPLETED
        ) {
            val stableServerId = base.effectiveAssistantMessageId
            base.copy(
                messages = base.messages + AgentMessage(
                    id = stableServerId ?: "msg_assistant_${base.runId.ifBlank { System.nanoTime().toString() }}",
                    role = "assistant",
                    content = fallbackText,
                    serverMessageId = stableServerId,
                    turnRunId = base.runId.takeIf { it.isNotBlank() },
                    seq = base.assistantSeq,
                    status = base.assistantMessageStatus ?: "completed"
                )
            )
        } else {
            base
        }
    }
}

// ============================================================================
// Wire Request & Response DTOs for the Production Vercel Backend Contract (v1)
// ============================================================================

@JsonClass(generateAdapter = true)
data class AgentHealthChecks(
    @Json(name = "supabaseConfigured") val supabaseConfigured: Boolean = false,
    @Json(name = "supabaseReachable") val supabaseReachable: Boolean = false,
    @Json(name = "openaiConfigured") val openaiConfigured: Boolean = false
)

@JsonClass(generateAdapter = true)
data class AgentHealthResponse(
    @Json(name = "ok") val ok: Boolean = true,
    @Json(name = "status") val status: String = "ok",
    @Json(name = "region") val region: String? = null,
    @Json(name = "version") val version: String? = null,
    @Json(name = "service") val service: String? = null,
    @Json(name = "environment") val environment: String? = null,
    @Json(name = "checks") val checks: AgentHealthChecks? = null,
    @Json(name = "missingEnvironment") val missingEnvironment: List<String> = emptyList(),
    @Json(name = "timestamp") val timestamp: Long = System.currentTimeMillis(),
    @Json(name = "timestampIso") val timestampIso: String? = null
) {
    val isHealthy: Boolean
        get() = ok && status.equals("ok", ignoreCase = true)
}

@JsonClass(generateAdapter = true)
data class AgentSkillDescriptor(
    @Json(name = "id") val id: String,
    @Json(name = "name") val name: String,
    @Json(name = "description") val description: String,
    @Json(name = "supportedTools") val supportedTools: List<String> = emptyList()
)

@JsonClass(generateAdapter = true)
data class AgentSkillsResponse(
    @Json(name = "ok") val ok: Boolean = true,
    @Json(name = "skills") val skills: List<AgentSkillDescriptor> = emptyList()
)

@JsonClass(generateAdapter = true)
data class AgentBackendErrorDetail(
    @Json(name = "code") val code: String? = null,
    @Json(name = "message") val message: String? = null
)

@JsonClass(generateAdapter = true)
data class AgentBackendErrorEnvelope(
    @Json(name = "ok") val ok: Boolean = false,
    @Json(name = "error") val error: AgentBackendErrorDetail? = null
)

@JsonClass(generateAdapter = true)
data class AgentClientContext(
    @Json(name = "defaultCurrency") val defaultCurrency: String = "USD",
    @Json(name = "selectedTaxCountry") val selectedTaxCountry: String = "United States",
    @Json(name = "currentRoute") val currentRoute: String? = null,
    @Json(name = "availableToolIds") val availableToolIds: List<String> = emptyList(),
    @Json(name = "availableCalculatorIds") val availableCalculatorIds: List<String> = emptyList(),
    @Json(name = "appVersion") val appVersion: String = "20.0",
    @Json(name = "timezone") val timezone: String = TimeZone.getDefault().id,
    @Json(name = "timezoneId") val timezoneId: String = TimeZone.getDefault().id,
    @Json(name = "locale") val locale: String = Locale.getDefault().toLanguageTag(),
    @Json(name = "previousInteractionId") val previousInteractionId: String? = null,
    @Json(name = "attachments") val attachments: List<AgentAttachment> = emptyList()
)

@JsonClass(generateAdapter = true)
data class AgentStartAttachmentRef(
    @Json(name = "uploadId") val uploadId: String
)

@JsonClass(generateAdapter = true)
data class AgentStartRequest(
    @Json(name = "prompt") val prompt: String,
    @Json(name = "message") val message: String? = prompt,
    @Json(name = "clientMessageId") val clientMessageId: String = UUID.randomUUID().toString(),
    @Json(name = "conversationId") val conversationId: String? = null,
    @Json(name = "threadId") val threadId: String? = conversationId,
    @Json(name = "attachmentIds") val attachmentIds: List<String> = emptyList(),
    @Json(name = "attachments") val attachments: List<AgentStartAttachmentRef>? = null,
    @Json(name = "incognito") val incognito: Boolean? = null,
    @Json(name = "clientContext") val clientContext: AgentClientContext = AgentClientContext()
)

@JsonClass(generateAdapter = true)
data class AgentContinueRequest(
    @Json(name = "runId") val runId: String,
    @Json(name = "interactionId") val interactionId: String? = null,
    @Json(name = "toolResults") val toolResults: List<AgentToolResult> = emptyList()
)

@JsonClass(generateAdapter = true)
data class AgentApproveRequest(
    @Json(name = "runId") val runId: String,
    @Json(name = "approvalId") val approvalId: String,
    @Json(name = "approved") val approved: Boolean,
    @Json(name = "toolResult") val toolResult: AgentToolResult? = null,
    @Json(name = "userNote") val userNote: String? = null
)

@JsonClass(generateAdapter = true)
data class AgentCancelRequest(
    @Json(name = "runId") val runId: String,
    @Json(name = "reason") val reason: String? = "User cancelled run"
)

// ============================================================================
// Multimodal Attachment Upload & Resolution DTOs (DEXCALC_ANDROID_BACKEND_CONTRACT_V1)
// ============================================================================

@JsonClass(generateAdapter = true)
data class AgentAttachmentUploadUrlRequest(
    @Json(name = "threadId") val threadId: String? = null,
    @Json(name = "fileName") val fileName: String,
    @Json(name = "contentType") val contentType: String,
    @Json(name = "byteSize") val byteSize: Long
)

@JsonClass(generateAdapter = true)
data class AgentAttachmentUploadUrlResponse(
    @Json(name = "ok") val ok: Boolean = true,
    @Json(name = "attachmentId") val attachmentId: String = "",
    @Json(name = "threadId") val threadId: String? = null,
    @Json(name = "storagePath") val storagePath: String? = null,
    @Json(name = "uploadUrl") val uploadUrl: String = "",
    @Json(name = "token") val token: String? = null,
    @Json(name = "method") val method: String? = "PUT",
    @Json(name = "headers") val headers: Map<String, String> = emptyMap(),
    @Json(name = "expiresInSeconds") val expiresInSeconds: Int? = 7200
)

@JsonClass(generateAdapter = true)
data class AgentAttachmentCompleteRequest(
    @Json(name = "attachmentId") val attachmentId: String,
    @Json(name = "byteSize") val byteSize: Long,
    @Json(name = "sha256") val sha256: String? = null
)

@JsonClass(generateAdapter = true)
data class AgentRemoteAttachmentMetadata(
    @Json(name = "id") val id: String = "",
    @Json(name = "threadId") val threadId: String? = null,
    @Json(name = "fileName") val fileName: String = "",
    @Json(name = "contentType") val contentType: String = "application/octet-stream",
    @Json(name = "byteSize") val byteSize: Long = 0L,
    @Json(name = "sha256") val sha256: String? = null,
    @Json(name = "status") val status: String = "ready",
    @Json(name = "extractionStatus") val extractionStatus: String? = null,
    @Json(name = "extractionError") val extractionError: String? = null,
    @Json(name = "createdAt") val createdAt: String? = null
)

@JsonClass(generateAdapter = true)
data class AgentAttachmentCompleteResponse(
    @Json(name = "ok") val ok: Boolean = true,
    @Json(name = "status") val status: String? = null,
    @Json(name = "extractionStatus") val extractionStatus: String? = null,
    @Json(name = "attachment") val attachment: AgentRemoteAttachmentMetadata? = null
) {
    val effectiveUploadStatus: String
        get() = attachment?.status?.trim()?.takeIf { it.isNotBlank() }
            ?: status?.trim()?.takeIf { it.isNotBlank() }
            ?: "ready"

    val effectiveExtractionStatus: String?
        get() = attachment?.extractionStatus?.trim()?.takeIf { it.isNotBlank() }
            ?: extractionStatus?.trim()?.takeIf { it.isNotBlank() }
}

@JsonClass(generateAdapter = true)
data class AgentAttachmentResolveRequest(
    @Json(name = "threadId") val threadId: String? = null,
    @Json(name = "attachmentIds") val attachmentIds: List<String>
)

@JsonClass(generateAdapter = true)
data class AgentResolvedAttachment(
    @Json(name = "id") val id: String = "",
    @Json(name = "threadId") val threadId: String? = null,
    @Json(name = "fileName") val fileName: String = "",
    @Json(name = "contentType") val contentType: String = "application/octet-stream",
    @Json(name = "byteSize") val byteSize: Long = 0L,
    @Json(name = "sha256") val sha256: String? = null,
    @Json(name = "status") val status: String = "ready",
    @Json(name = "extractionStatus") val extractionStatus: String? = null,
    @Json(name = "createdAt") val createdAt: String? = null,
    @Json(name = "signedUrl") val signedUrl: String = "",
    @Json(name = "expiresInSeconds") val expiresInSeconds: Int? = 3600
)

@JsonClass(generateAdapter = true)
data class AgentAttachmentResolveResponse(
    @Json(name = "ok") val ok: Boolean = true,
    @Json(name = "attachments") val attachments: List<AgentResolvedAttachment> = emptyList()
)

// ============================================================================
// V2 Expansion Block Models (Interactive Calculator, Website, Download, Bundle)
// ============================================================================

@JsonClass(generateAdapter = true)
data class AgentFixedCalculatorInput(
    @Json(name = "key") val key: String = "",
    @Json(name = "value") val value: String = ""
)

@JsonClass(generateAdapter = true)
data class AgentInteractiveCalculatorData(
    @Json(name = "calculatorId") val calculatorId: String = "",
    @Json(name = "title") val title: String? = null,
    @Json(name = "description") val description: String? = null,
    @Json(name = "currency") val currency: String? = null,
    @Json(name = "currencyCode") val currencyCode: String? = "USD",
    @Json(name = "currencySymbol") val currencySymbol: String? = "$",
    @Json(name = "primaryLabel") val primaryLabel: String = "Result",
    @Json(name = "initialValue") val initialValue: String? = null,
    @Json(name = "inputs") val inputs: List<AgentCalculatorInputSpec> = emptyList(),
    @Json(name = "fixedInputs") val fixedInputs: List<AgentFixedCalculatorInput> = emptyList(),
    @Json(name = "supportingMetrics") val supportingMetrics: List<AgentMetricItem> = emptyList(),
    @Json(name = "isSample") val isSample: Boolean = false
)

@JsonClass(generateAdapter = true)
data class AgentCalculatorInputSpec(
    @Json(name = "key") val key: String = "",
    @Json(name = "id") val id: String? = null,
    @Json(name = "name") val name: String? = null,
    @Json(name = "label") val label: String = "",
    @Json(name = "type") val type: String = "slider", // "slider" | "number" | "currency" | "percent" | "integer"
    @Json(name = "min") val min: Double = 0.0,
    @Json(name = "max") val max: Double = 100.0,
    @Json(name = "step") val step: Double = 1.0,
    @Json(name = "defaultValue") val defaultValue: Double? = null,
    @Json(name = "value") val value: Double? = null,
    @Json(name = "initialValue") val initialValue: Double? = null,
    @Json(name = "unit") val unit: String? = null,
    @Json(name = "format") val format: String? = null,
    @Json(name = "prefix") val prefix: String? = null,
    @Json(name = "suffix") val suffix: String? = null,
    @Json(name = "precision") val precision: Int? = null
) {
    val effectiveKey: String
        get() = key.ifBlank { id ?: name.orEmpty() }

    val effectiveLabel: String
        get() = label.ifBlank { effectiveKey }

    val safeMin: Double
        get() = if (min.isFinite()) min else 0.0

    val safeMax: Double
        get() = if (max.isFinite() && max > safeMin) max else safeMin + 100.0

    val safeStep: Double
        get() = if (step.isFinite() && step > 0.0) step else 1.0

    val effectiveInitialValue: Double
        get() {
            val raw = value ?: defaultValue ?: initialValue ?: safeMin
            return if (raw.isFinite()) raw.coerceIn(safeMin, safeMax) else safeMin
        }
}

@JsonClass(generateAdapter = true)
data class AgentArtifactFileEntry(
    @Json(name = "path") val path: String = "",
    @Json(name = "filePath") val filePath: String? = null,
    @Json(name = "fileName") val fileName: String? = null,
    @Json(name = "name") val name: String? = null,
    @Json(name = "mimeType") val mimeType: String? = null,
    @Json(name = "contentType") val contentType: String? = null,
    @Json(name = "type") val type: String? = null,
    @Json(name = "byteSize") val byteSize: Long? = null,
    @Json(name = "sizeBytes") val sizeBytes: Long? = null,
    @Json(name = "size") val size: Long? = null,
    @Json(name = "isEntry") val isEntry: Boolean = false,
    @Json(name = "content") val content: String? = null
) {
    /**
     * Sanitized relative path inside the project bundle; strips leading slashes, parent traversal,
     * and any accidentally echoed storage bucket prefix.
     */
    val sanitizedRelativePath: String
        get() {
            val raw = path.ifBlank { filePath ?: fileName ?: name ?: "file" }
                .trim()
                .replace('\\', '/')
                .removePrefix("/")
            val strippedStoragePrefix = raw
                .replace(Regex("^(?:users/[^/]+/)?artifacts/[^/]+/", RegexOption.IGNORE_CASE), "")
            val withoutTraversal = strippedStoragePrefix.split('/')
                .filter { it.isNotBlank() && it != "." && it != ".." }
                .joinToString("/")
            return withoutTraversal.ifBlank { "index.html" }
        }

    val effectiveFileName: String
        get() = fileName?.takeIf { it.isNotBlank() }
            ?: name?.takeIf { it.isNotBlank() }
            ?: sanitizedRelativePath.substringAfterLast('/')

    val effectiveMimeType: String
        get() = mimeType?.takeIf { it.isNotBlank() }
            ?: contentType?.takeIf { it.isNotBlank() }
            ?: type?.takeIf { it.isNotBlank() }
            ?: inferMimeTypeFromPath(sanitizedRelativePath)

    val effectiveByteSize: Long?
        get() = byteSize ?: sizeBytes ?: size ?: content?.toByteArray(Charsets.UTF_8)?.size?.toLong()

    companion object {
        fun inferMimeTypeFromPath(filePath: String): String {
            val lower = filePath.lowercase()
            return when {
                lower.endsWith(".html") || lower.endsWith(".htm") -> "text/html"
                lower.endsWith(".css") -> "text/css"
                lower.endsWith(".js") || lower.endsWith(".mjs") -> "application/javascript"
                lower.endsWith(".json") -> "application/json"
                lower.endsWith(".svg") -> "image/svg+xml"
                lower.endsWith(".csv") -> "text/csv"
                lower.endsWith(".md") -> "text/markdown"
                lower.endsWith(".txt") -> "text/plain"
                lower.endsWith(".pdf") -> "application/pdf"
                lower.endsWith(".zip") -> "application/zip"
                else -> "text/plain"
            }
        }
    }
}

@JsonClass(generateAdapter = true)
data class AgentWebsiteBlockData(
    @Json(name = "title") val title: String = "Website preview",
    @Json(name = "description") val description: String? = null,
    @Json(name = "html") val html: String? = null,
    @Json(name = "entryFile") val entryFile: String = "index.html",
    @Json(name = "files") val files: List<AgentArtifactFileEntry> = emptyList(),
    @Json(name = "devices") val devices: List<String> = listOf("phone", "tablet", "desktop"),
    @Json(name = "artifactId") val artifactId: String? = null,
    @Json(name = "previewUrl") val previewUrl: String? = null,
    @Json(name = "downloadUrl") val downloadUrl: String? = null,
    @Json(name = "fileCount") val fileCount: Int? = null,
    @Json(name = "byteSize") val byteSize: Long? = null,
    @Json(name = "downloadExpiresInSeconds") val downloadExpiresInSeconds: Int? = null
) {
    val effectiveEntryFileName: String
        get() = entryFile.trim().ifBlank {
            files.firstOrNull { it.isEntry }?.sanitizedRelativePath
                ?: files.firstOrNull()?.sanitizedRelativePath
                ?: "index.html"
        }

    val effectiveFileCount: Int
        get() = fileCount?.takeIf { it > 0 } ?: files.size.takeIf { it > 0 } ?: 1

    val effectiveByteSize: Long?
        get() = byteSize ?: files.sumOf { it.effectiveByteSize ?: 0L }.takeIf { it > 0L }
            ?: html?.toByteArray(Charsets.UTF_8)?.size?.toLong()?.takeIf { it > 0L }
}

/**
 * Exact nested `file` payload DTO for `type = "file_artifact"` blocks emitted by the DexCalc backend.
 */
@JsonClass(generateAdapter = true)
data class AgentFileArtifactData(
    @Json(name = "title") val title: String? = null,
    @Json(name = "description") val description: String? = null,
    @Json(name = "fileName") val fileName: String = "",
    @Json(name = "mimeType") val mimeType: String? = null,
    @Json(name = "mime") val mime: String? = null,
    @Json(name = "contentType") val contentType: String? = null,
    @Json(name = "encoding") val encoding: String? = null,
    @Json(name = "content") val content: String? = null,
    @Json(name = "artifactId") val artifactId: String? = null,
    @Json(name = "downloadUrl") val downloadUrl: String? = null,
    @Json(name = "byteSize") val byteSize: Long? = null,
    @Json(name = "downloadExpiresInSeconds") val downloadExpiresInSeconds: Int? = null
)

@JsonClass(generateAdapter = true)
data class AgentDownloadBlockData(
    @Json(name = "title") val title: String? = null,
    @Json(name = "artifactId") val artifactId: String? = null,
    @Json(name = "fileName") val fileName: String = "",
    @Json(name = "name") val name: String? = null,
    @Json(name = "mimeType") val mimeType: String = "application/octet-stream",
    @Json(name = "mime") val mime: String? = null,
    @Json(name = "contentType") val contentType: String? = null,
    @Json(name = "encoding") val encoding: String? = null,
    @Json(name = "content") val content: String? = null,
    @Json(name = "format") val format: String? = null, // pdf, md, txt, csv, json, html, docx, xlsx, pptx
    @Json(name = "sourceFormat") val sourceFormat: String? = null, // markdown, plain, csv, json, html, sheets_json, slides_json, files
    @Json(name = "byteSize") val byteSize: Long? = null,
    @Json(name = "sizeBytes") val sizeBytes: Long? = null,
    @Json(name = "downloadUrl") val downloadUrl: String? = null,
    @Json(name = "url") val url: String? = null,
    @Json(name = "downloadExpiresInSeconds") val downloadExpiresInSeconds: Int? = null,
    @Json(name = "expiresInSeconds") val expiresInSeconds: Int? = null,
    @Json(name = "description") val description: String? = null
) {
    val effectiveTitle: String?
        get() = title?.trim()?.takeIf { it.isNotBlank() }

    val effectiveFileName: String
        get() = fileName.ifBlank { name ?: "download.bin" }

    val effectiveFormat: String
        get() {
            val rawFmt = format?.trim()?.lowercase(Locale.US)?.takeIf { it.isNotBlank() }
            if (rawFmt != null && !rawFmt.contains("/")) return rawFmt
            val ext = effectiveFileName.substringAfterLast('.', "").lowercase(Locale.US)
            if (ext in setOf("pdf", "md", "markdown", "txt", "csv", "json", "html", "htm", "docx", "xlsx", "pptx", "zip")) {
                return when (ext) {
                    "markdown" -> "md"
                    "htm" -> "html"
                    else -> ext
                }
            }
            val m = (mime ?: mimeType).lowercase(Locale.US)
            return when {
                m.contains("pdf") -> "pdf"
                m.contains("wordprocessingml") || m.contains("msword") -> "docx"
                m.contains("spreadsheetml") || m.contains("ms-excel") -> "xlsx"
                m.contains("presentationml") || m.contains("ms-powerpoint") -> "pptx"
                m.contains("markdown") -> "md"
                m.contains("csv") -> "csv"
                m.contains("json") -> "json"
                m.contains("html") -> "html"
                m.startsWith("text/") -> "txt"
                else -> "bin"
            }
        }

    val effectiveMimeType: String
        get() = mime?.takeIf { it.isNotBlank() && it != "application/octet-stream" }
            ?: mimeType.takeIf { it.isNotBlank() && it != "application/octet-stream" }
            ?: contentType?.takeIf { it.isNotBlank() }
            ?: when (effectiveFormat) {
                "pdf" -> "application/pdf"
                "docx" -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
                "xlsx" -> "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
                "pptx" -> "application/vnd.openxmlformats-officedocument.presentationml.presentation"
                "md" -> "text/markdown"
                "txt" -> "text/plain"
                "csv" -> "text/csv"
                "json" -> "application/json"
                "html" -> "text/html"
                else -> AgentArtifactFileEntry.inferMimeTypeFromPath(effectiveFileName)
            }

    val isBase64Encoded: Boolean
        get() = encoding?.trim()?.equals("base64", ignoreCase = true) == true

    val isPdf: Boolean
        get() = effectiveMimeType.equals("application/pdf", ignoreCase = true) ||
            effectiveFileName.endsWith(".pdf", ignoreCase = true) ||
            format?.equals("pdf", ignoreCase = true) == true

    /**
     * Download filename guaranteed to carry the matching extension for PDF / Office / text downloads.
     */
    val effectiveDownloadFileName: String
        get() {
            val base = effectiveFileName.trim().ifBlank {
                when (effectiveFormat) {
                    "pdf" -> "document.pdf"
                    "docx" -> "document.docx"
                    "xlsx" -> "spreadsheet.xlsx"
                    "pptx" -> "slides.pptx"
                    "md" -> "document.md"
                    "txt" -> "document.txt"
                    "csv" -> "data.csv"
                    "json" -> "data.json"
                    "html" -> "page.html"
                    else -> "download.bin"
                }
            }
            return if (isPdf && !base.endsWith(".pdf", ignoreCase = true)) {
                "$base.pdf"
            } else {
                base
            }
        }

    val effectiveByteSize: Long?
        get() = byteSize ?: sizeBytes ?: content?.let { raw ->
            if (isBase64Encoded) {
                val cleaned = raw.trim().replace("\n", "").replace("\r", "")
                val padding = if (cleaned.endsWith("==")) 2 else if (cleaned.endsWith("=")) 1 else 0
                ((cleaned.length * 3L) / 4L - padding).coerceAtLeast(0L)
            } else {
                raw.toByteArray(Charsets.UTF_8).size.toLong()
            }
        }

    val effectiveDownloadUrl: String?
        get() = downloadUrl?.takeIf { it.isNotBlank() } ?: url?.takeIf { it.isNotBlank() }
}

@JsonClass(generateAdapter = true)
data class AgentBundleBlockData(
    @Json(name = "artifactId") val artifactId: String? = null,
    @Json(name = "title") val title: String = "Project bundle",
    @Json(name = "projectName") val projectName: String? = null,
    @Json(name = "description") val description: String? = null,
    @Json(name = "entryFile") val entryFile: String? = null,
    @Json(name = "files") val files: List<AgentArtifactFileEntry> = emptyList(),
    @Json(name = "downloadUrl") val downloadUrl: String? = null,
    @Json(name = "fileCount") val fileCount: Int? = null,
    @Json(name = "byteSize") val byteSize: Long? = null,
    @Json(name = "downloadExpiresInSeconds") val downloadExpiresInSeconds: Int? = null
) {
    val effectiveTitle: String
        get() = projectName?.takeIf { it.isNotBlank() } ?: title.ifBlank { "Project bundle" }

    val effectiveEntryFile: String?
        get() = entryFile?.takeIf { it.isNotBlank() }
            ?: files.firstOrNull { it.isEntry }?.sanitizedRelativePath
            ?: files.firstOrNull { it.sanitizedRelativePath.endsWith(".html", ignoreCase = true) }?.sanitizedRelativePath

    val effectiveFileCount: Int
        get() = fileCount?.takeIf { it > 0 } ?: files.size

    val effectiveByteSize: Long?
        get() = byteSize ?: files.sumOf { it.effectiveByteSize ?: 0L }.takeIf { it > 0L }
}

// ============================================================================
// V2 Artifact Resolution & Preview Endpoint DTOs
// ============================================================================

@JsonClass(generateAdapter = true)
data class AgentArtifactResolveRequest(
    @Json(name = "artifactId") val artifactId: String,
    @Json(name = "threadId") val threadId: String? = null
)

@JsonClass(generateAdapter = true)
data class AgentResolvedArtifactPayload(
    @Json(name = "artifactId") val artifactId: String? = null,
    @Json(name = "id") val id: String? = null,
    @Json(name = "title") val title: String? = null,
    @Json(name = "fileName") val fileName: String? = null,
    @Json(name = "mimeType") val mimeType: String? = null,
    @Json(name = "mime") val mime: String? = null,
    @Json(name = "contentType") val contentType: String? = null,
    @Json(name = "encoding") val encoding: String? = null,
    @Json(name = "content") val content: String? = null,
    @Json(name = "entryFile") val entryFile: String? = null,
    @Json(name = "previewUrl") val previewUrl: String? = null,
    @Json(name = "previewToken") val previewToken: String? = null,
    @Json(name = "token") val token: String? = null,
    @Json(name = "downloadUrl") val downloadUrl: String? = null,
    @Json(name = "signedUrl") val signedUrl: String? = null,
    @Json(name = "byteSize") val byteSize: Long? = null,
    @Json(name = "fileCount") val fileCount: Int? = null,
    @Json(name = "expiresInSeconds") val expiresInSeconds: Int? = null,
    @Json(name = "downloadExpiresInSeconds") val downloadExpiresInSeconds: Int? = null,
    @Json(name = "files") val files: List<AgentArtifactFileEntry> = emptyList(),
    @Json(name = "html") val html: String? = null
)

@JsonClass(generateAdapter = true)
data class AgentArtifactResolveResponse(
    @Json(name = "ok") val ok: Boolean = true,
    @Json(name = "artifactId") val artifactId: String? = null,
    @Json(name = "title") val title: String? = null,
    @Json(name = "fileName") val fileName: String? = null,
    @Json(name = "mimeType") val mimeType: String? = null,
    @Json(name = "mime") val mime: String? = null,
    @Json(name = "contentType") val contentType: String? = null,
    @Json(name = "encoding") val encoding: String? = null,
    @Json(name = "content") val content: String? = null,
    @Json(name = "entryFile") val entryFile: String? = null,
    @Json(name = "previewUrl") val previewUrl: String? = null,
    @Json(name = "previewToken") val previewToken: String? = null,
    @Json(name = "token") val token: String? = null,
    @Json(name = "downloadUrl") val downloadUrl: String? = null,
    @Json(name = "signedUrl") val signedUrl: String? = null,
    @Json(name = "byteSize") val byteSize: Long? = null,
    @Json(name = "fileCount") val fileCount: Int? = null,
    @Json(name = "expiresInSeconds") val expiresInSeconds: Int? = null,
    @Json(name = "downloadExpiresInSeconds") val downloadExpiresInSeconds: Int? = null,
    @Json(name = "files") val files: List<AgentArtifactFileEntry> = emptyList(),
    @Json(name = "html") val html: String? = null,
    @Json(name = "artifact") val artifact: AgentResolvedArtifactPayload? = null
) {
    val effectiveArtifactId: String
        get() = artifactId?.takeIf { it.isNotBlank() }
            ?: artifact?.artifactId?.takeIf { it.isNotBlank() }
            ?: artifact?.id.orEmpty()

    val effectiveFileName: String?
        get() = fileName?.takeIf { it.isNotBlank() } ?: artifact?.fileName?.takeIf { it.isNotBlank() }

    val effectiveMimeType: String?
        get() = mime?.takeIf { it.isNotBlank() }
            ?: mimeType?.takeIf { it.isNotBlank() }
            ?: contentType?.takeIf { it.isNotBlank() }
            ?: artifact?.mime?.takeIf { it.isNotBlank() }
            ?: artifact?.mimeType?.takeIf { it.isNotBlank() }
            ?: artifact?.contentType?.takeIf { it.isNotBlank() }

    val effectiveEncoding: String?
        get() = encoding?.takeIf { it.isNotBlank() } ?: artifact?.encoding?.takeIf { it.isNotBlank() }

    val effectiveContent: String?
        get() = content?.takeIf { it.isNotEmpty() } ?: artifact?.content?.takeIf { it.isNotEmpty() }

    val effectivePreviewUrl: String?
        get() = previewUrl?.takeIf { it.isNotBlank() } ?: artifact?.previewUrl?.takeIf { it.isNotBlank() }

    val effectivePreviewToken: String?
        get() = previewToken?.takeIf { it.isNotBlank() }
            ?: token?.takeIf { it.isNotBlank() }
            ?: artifact?.previewToken?.takeIf { it.isNotBlank() }
            ?: artifact?.token?.takeIf { it.isNotBlank() }

    val effectiveDownloadUrl: String?
        get() = downloadUrl?.takeIf { it.isNotBlank() }
            ?: signedUrl?.takeIf { it.isNotBlank() }
            ?: artifact?.downloadUrl?.takeIf { it.isNotBlank() }
            ?: artifact?.signedUrl?.takeIf { it.isNotBlank() }

    val effectiveHtml: String?
        get() = html?.takeIf { it.isNotBlank() } ?: artifact?.html?.takeIf { it.isNotBlank() }

    val effectiveFiles: List<AgentArtifactFileEntry>
        get() = files.ifEmpty { artifact?.files.orEmpty() }
}

@JsonClass(generateAdapter = true)
data class AgentArtifactResolveFileRequest(
    @Json(name = "artifactId") val artifactId: String,
    @Json(name = "filePath") val filePath: String,
    @Json(name = "path") val path: String = filePath,
    @Json(name = "entryFile") val entryFile: String = filePath,
    @Json(name = "threadId") val threadId: String? = null
)

@JsonClass(generateAdapter = true)
data class AgentResolvedFilePayload(
    @Json(name = "filePath") val filePath: String? = null,
    @Json(name = "path") val path: String? = null,
    @Json(name = "fileName") val fileName: String? = null,
    @Json(name = "mimeType") val mimeType: String? = null,
    @Json(name = "contentType") val contentType: String? = null,
    @Json(name = "byteSize") val byteSize: Long? = null,
    @Json(name = "content") val content: String? = null,
    @Json(name = "text") val text: String? = null,
    @Json(name = "html") val html: String? = null,
    @Json(name = "downloadUrl") val downloadUrl: String? = null,
    @Json(name = "signedUrl") val signedUrl: String? = null,
    @Json(name = "expiresInSeconds") val expiresInSeconds: Int? = null
)

@JsonClass(generateAdapter = true)
data class AgentArtifactResolveFileResponse(
    @Json(name = "ok") val ok: Boolean = true,
    @Json(name = "artifactId") val artifactId: String? = null,
    @Json(name = "filePath") val filePath: String? = null,
    @Json(name = "path") val path: String? = null,
    @Json(name = "fileName") val fileName: String? = null,
    @Json(name = "mimeType") val mimeType: String? = null,
    @Json(name = "contentType") val contentType: String? = null,
    @Json(name = "byteSize") val byteSize: Long? = null,
    @Json(name = "content") val content: String? = null,
    @Json(name = "text") val text: String? = null,
    @Json(name = "html") val html: String? = null,
    @Json(name = "downloadUrl") val downloadUrl: String? = null,
    @Json(name = "signedUrl") val signedUrl: String? = null,
    @Json(name = "expiresInSeconds") val expiresInSeconds: Int? = null,
    @Json(name = "file") val file: AgentResolvedFilePayload? = null
) {
    val effectiveContent: String?
        get() = content?.takeIf { it.isNotEmpty() }
            ?: text?.takeIf { it.isNotEmpty() }
            ?: html?.takeIf { it.isNotEmpty() }
            ?: file?.content?.takeIf { it.isNotEmpty() }
            ?: file?.text?.takeIf { it.isNotEmpty() }
            ?: file?.html?.takeIf { it.isNotEmpty() }

    val effectiveDownloadUrl: String?
        get() = downloadUrl?.takeIf { it.isNotBlank() }
            ?: signedUrl?.takeIf { it.isNotBlank() }
            ?: file?.downloadUrl?.takeIf { it.isNotBlank() }
            ?: file?.signedUrl?.takeIf { it.isNotBlank() }

    val effectiveMimeType: String
        get() = mimeType?.takeIf { it.isNotBlank() }
            ?: contentType?.takeIf { it.isNotBlank() }
            ?: file?.mimeType?.takeIf { it.isNotBlank() }
            ?: file?.contentType?.takeIf { it.isNotBlank() }
            ?: "text/plain"
}

// ============================================================================
// Thread History Synchronization & Pagination DTOs (`GET /api/v1/agent/status?threadId=...`)
// ============================================================================

@JsonClass(generateAdapter = true)
data class AgentThreadCursor(
    @Json(name = "beforeCreatedAt") val beforeCreatedAt: String? = null,
    @Json(name = "beforeId") val beforeId: String? = null
)

@JsonClass(generateAdapter = true)
data class AgentThreadMetadata(
    @Json(name = "id") val id: String? = null,
    @Json(name = "threadId") val threadId: String? = null,
    @Json(name = "title") val title: String? = null,
    @Json(name = "subtitle") val subtitle: String? = null,
    @Json(name = "updatedAt") val updatedAt: Long = 0L,
    @Json(name = "createdAt") val createdAt: Long = 0L,
    @Json(name = "archivedAt") val archivedAt: Long? = null,
    @Json(name = "archivedAtIso") val archivedAtIso: String? = null,
    @Json(name = "pinnedAt") val pinnedAt: Long? = null,
    @Json(name = "pinnedAtIso") val pinnedAtIso: String? = null,
    @Json(name = "projectId") val projectId: String? = null,
    @Json(name = "lastMessageAt") val lastMessageAt: Long? = null,
    @Json(name = "lastMessageAtIso") val lastMessageAtIso: String? = null,
    @Json(name = "updatedAtIso") val updatedAtIso: String? = null,
    @Json(name = "createdAtIso") val createdAtIso: String? = null,
    @Json(name = "lastInteractionId") val lastInteractionId: String? = null,
    @Json(name = "incognito") val incognito: Boolean? = null,
    @Json(name = "isIncognito") val isIncognito: Boolean? = null,
    @Json(name = "activeRunId") val activeRunId: String? = null
) {
    val effectiveId: String?
        get() = threadId?.takeIf { it.isNotBlank() } ?: id?.takeIf { it.isNotBlank() }

    val effectiveTitle: String?
        get() = title?.trim()?.takeIf { it.isNotBlank() }

    val effectiveIsIncognito: Boolean
        get() = incognito == true || isIncognito == true

    val effectiveActivityTimestamp: Long
        get() = lastMessageAt?.takeIf { it > 0L } ?: updatedAt

    val effectiveActivityTimestampIso: String?
        get() = lastMessageAtIso?.takeIf { it.isNotBlank() } ?: updatedAtIso?.takeIf { it.isNotBlank() }

    val effectiveArchivedAtMillis: Long?
        get() = archivedAt?.takeIf { it > 0L }

    val effectivePinnedAtMillis: Long?
        get() = if (effectiveArchivedAtMillis != null) null else pinnedAt?.takeIf { it > 0L }

    val effectiveProjectId: String?
        get() = projectId?.trim()?.takeIf { it.isNotBlank() }
}

@JsonClass(generateAdapter = true)
data class AgentThreadsListCursor(
    @Json(name = "beforeUpdatedAt") val beforeUpdatedAt: String? = null,
    @Json(name = "beforeId") val beforeId: String? = null
)

/**
 * Account-wide conversation thread discovery response (`GET /api/v1/agent/status?mode=threads|archived|project&limit=50`).
 */
@JsonClass(generateAdapter = true)
data class AgentThreadsListResponse(
    @Json(name = "ok") val ok: Boolean = true,
    @Json(name = "mode") val mode: String? = null,
    @Json(name = "projectId") val projectId: String? = null,
    @Json(name = "threads") val threads: List<AgentThreadMetadata> = emptyList(),
    @Json(name = "pinnedThreads") val pinnedThreads: List<AgentThreadMetadata> = emptyList(),
    @Json(name = "archivedCount") val archivedCount: Int? = null,
    @Json(name = "hasMore") val hasMore: Boolean = false,
    @Json(name = "nextCursor") val nextCursor: AgentThreadsListCursor? = null,
    @Json(name = "serverTime") val serverTime: String? = null
)

@JsonClass(generateAdapter = true)
data class AgentProject(
    @Json(name = "id") val id: String,
    @Json(name = "name") val name: String,
    @Json(name = "createdAt") val createdAt: String? = null,
    @Json(name = "updatedAt") val updatedAt: String? = null,
    @Json(name = "threadCount") val threadCount: Int = 0
)

@JsonClass(generateAdapter = true)
data class AgentProjectsListResponse(
    @Json(name = "ok") val ok: Boolean = true,
    @Json(name = "mode") val mode: String? = "projects",
    @Json(name = "projects") val projects: List<AgentProject> = emptyList(),
    @Json(name = "serverTime") val serverTime: String? = null
)

@JsonClass(generateAdapter = true)
data class AgentThreadStatusResponse(
    @Json(name = "ok") val ok: Boolean = true,
    @Json(name = "mode") val mode: String? = null,
    @Json(name = "thread") val thread: AgentThreadMetadata? = null,
    @Json(name = "threadId") val threadId: String? = null,
    @Json(name = "conversationId") val conversationId: String? = null,
    @Json(name = "messages") val messages: List<AgentMessage> = emptyList(),
    @Json(name = "hasMore") val hasMore: Boolean = false,
    @Json(name = "nextAfterSeq") val nextAfterSeq: Long? = null,
    @Json(name = "nextCursor") val nextCursor: AgentThreadCursor? = null,
    @Json(name = "activeRuns") val activeRuns: List<AgentRun> = emptyList(),
    @Json(name = "serverTime") val serverTime: String? = null
) {
    val effectiveThreadId: String?
        get() = threadId?.takeIf { it.isNotBlank() }
            ?: thread?.effectiveId
            ?: conversationId?.takeIf { it.isNotBlank() }

    fun normalized(): AgentThreadStatusResponse = copy(
        threadId = effectiveThreadId,
        messages = messages.map { it.normalized() },
        activeRuns = activeRuns.map { it.normalized() }
    )
}

/**
 * Persisted pending message submission so retries across timeouts or process recreation
 * reuse the exact original `clientMessageId`, message text, attachment IDs, and `threadId`
 * until the server confirms or definitively resolves the submission.
 */
@JsonClass(generateAdapter = true)
data class AgentPendingSubmission(
    @Json(name = "clientMessageId") val clientMessageId: String,
    @Json(name = "localUserMessageId") val localUserMessageId: String,
    @Json(name = "prompt") val prompt: String,
    @Json(name = "rawPrompt") val rawPrompt: String = prompt,
    @Json(name = "threadId") val threadId: String? = null,
    @Json(name = "initialRequestThreadId") val initialRequestThreadId: String? = threadId,
    @Json(name = "localDraftThreadId") val localDraftThreadId: String? = null,
    @Json(name = "runId") val runId: String? = null,
    @Json(name = "startAcceptedByServer") val startAcceptedByServer: Boolean = false,
    @Json(name = "attachmentIds") val attachmentIds: List<String> = emptyList(),
    @Json(name = "attachments") val attachments: List<AgentAttachment> = emptyList(),
    @Json(name = "defaultCurrency") val defaultCurrency: String = "USD",
    @Json(name = "selectedTaxCountry") val selectedTaxCountry: String = "United States",
    @Json(name = "currentRoute") val currentRoute: String? = null,
    @Json(name = "isIncognito") val isIncognito: Boolean = false,
    @Json(name = "createdAtMillis") val createdAtMillis: Long = System.currentTimeMillis()
)

// ============================================================================
// Part B — Upload Library & Message Actions DTOs (Multiplexed Backend Contract)
// ============================================================================

@JsonClass(generateAdapter = true)
data class AgentLibraryUploadItem(
    @Json(name = "uploadId") val uploadId: String? = null,
    @Json(name = "id") val id: String? = null,
    @Json(name = "kind") val kind: String? = null, // "photo" | "file" | "image" | "document"
    @Json(name = "fileName") val fileName: String? = null,
    @Json(name = "name") val name: String? = null,
    @Json(name = "mime") val mime: String? = null,
    @Json(name = "mimeType") val mimeType: String? = null,
    @Json(name = "contentType") val contentType: String? = null,
    @Json(name = "byteSize") val byteSize: Long? = null,
    @Json(name = "sizeBytes") val sizeBytes: Long? = null,
    @Json(name = "sha256") val sha256: String? = null,
    @Json(name = "status") val status: String = "ready",
    @Json(name = "extractionStatus") val extractionStatus: String? = null,
    @Json(name = "url") val url: String? = null,
    @Json(name = "thumbUrl") val thumbUrl: String? = null,
    @Json(name = "previewUrl") val previewUrl: String? = null,
    @Json(name = "downloadUrl") val downloadUrl: String? = null,
    @Json(name = "signedUrl") val signedUrl: String? = null,
    @Json(name = "pageCount") val pageCount: Int? = null,
    @Json(name = "createdAt") val createdAt: String? = null,
    @Json(name = "updatedAt") val updatedAt: String? = null,
    @Json(name = "expiresInSeconds") val expiresInSeconds: Int? = null
) {
    val effectiveUploadId: String
        get() = uploadId?.trim()?.takeIf { it.isNotBlank() }
            ?: id?.trim()?.takeIf { it.isNotBlank() }
            ?: ""

    val effectiveFileName: String
        get() = fileName?.trim()?.takeIf { it.isNotBlank() }
            ?: name?.trim()?.takeIf { it.isNotBlank() }
            ?: if (isPhoto) "Photo" else "File"

    val effectiveMimeType: String
        get() = mime?.trim()?.takeIf { it.isNotBlank() }
            ?: mimeType?.trim()?.takeIf { it.isNotBlank() }
            ?: contentType?.trim()?.takeIf { it.isNotBlank() }
            ?: if (isPhoto) "image/jpeg" else "application/octet-stream"

    val effectiveByteSize: Long?
        get() = sizeBytes ?: byteSize

    val isPhoto: Boolean
        get() {
            val k = kind?.trim()?.lowercase(Locale.US)
            if (k == "photo" || k == "image" || k == "camera") return true
            if (k == "file" || k == "document") return false
            val m = (mime ?: mimeType ?: contentType).orEmpty().lowercase(Locale.US)
            if (m.startsWith("image/")) return true
            val n = effectiveFileName.lowercase(Locale.US)
            return n.endsWith(".jpg") || n.endsWith(".jpeg") || n.endsWith(".png") || n.endsWith(".webp")
        }

    val effectiveThumbUrl: String?
        get() = thumbUrl?.trim()?.takeIf { it.isNotBlank() }
            ?: url?.trim()?.takeIf { it.isNotBlank() }
            ?: previewUrl?.trim()?.takeIf { it.isNotBlank() }
            ?: signedUrl?.trim()?.takeIf { it.isNotBlank() }

    val effectivePreviewUrl: String?
        get() = url?.trim()?.takeIf { it.isNotBlank() }
            ?: previewUrl?.trim()?.takeIf { it.isNotBlank() }
            ?: signedUrl?.trim()?.takeIf { it.isNotBlank() }
            ?: downloadUrl?.trim()?.takeIf { it.isNotBlank() }
            ?: thumbUrl?.trim()?.takeIf { it.isNotBlank() }

    val effectiveDownloadUrl: String?
        get() = url?.trim()?.takeIf { it.isNotBlank() }
            ?: downloadUrl?.trim()?.takeIf { it.isNotBlank() }
            ?: signedUrl?.trim()?.takeIf { it.isNotBlank() }
            ?: previewUrl?.trim()?.takeIf { it.isNotBlank() }

    fun toReadyDraftAttachment(): AgentAttachment {
        val resolvedId = effectiveUploadId
        return AgentAttachment(
            id = "lib_$resolvedId",
            name = effectiveFileName,
            mimeType = effectiveMimeType,
            sizeBytes = effectiveByteSize,
            kind = if (isPhoto) "photo" else "file",
            remoteAttachmentId = null,
            attachmentId = null,
            uploadId = resolvedId,
            uploadStatus = AgentAttachmentUploadStatus.READY.wireValue,
            extractionStatus = extractionStatus,
            uploadProgress = 1f,
            sha256 = sha256,
            previewUrl = effectivePreviewUrl,
            thumbUrl = effectiveThumbUrl,
            downloadUrl = effectiveDownloadUrl,
            signedUrl = url ?: signedUrl,
            pageCount = pageCount,
            isFromLibrary = true
        )
    }
}

@JsonClass(generateAdapter = true)
data class AgentLibraryUploadReserveRequest(
    @Json(name = "name") val name: String,
    @Json(name = "mime") val mime: String,
    @Json(name = "sizeBytes") val sizeBytes: Long,
    @Json(name = "sha256") val sha256: String,
    @Json(name = "fileName") val fileName: String = name,
    @Json(name = "mimeType") val mimeType: String = mime,
    @Json(name = "contentType") val contentType: String = mime,
    @Json(name = "byteSize") val byteSize: Long = sizeBytes,
    @Json(name = "kind") val kind: String? = null,
    @Json(name = "threadId") val threadId: String? = null
)

@JsonClass(generateAdapter = true)
data class AgentLibraryUploadTarget(
    @Json(name = "uploadUrl") val uploadUrl: String? = null,
    @Json(name = "url") val url: String? = null,
    @Json(name = "method") val method: String? = "PUT",
    @Json(name = "headers") val headers: Map<String, String> = emptyMap(),
    @Json(name = "expiresInSeconds") val expiresInSeconds: Int? = null
) {
    val effectiveUrl: String?
        get() = uploadUrl?.trim()?.takeIf { it.isNotBlank() } ?: url?.trim()?.takeIf { it.isNotBlank() }
}

@JsonClass(generateAdapter = true)
data class AgentLibraryUploadReserveResponse(
    @Json(name = "ok") val ok: Boolean = true,
    @Json(name = "deduplicated") val deduplicated: Boolean = false,
    @Json(name = "upload") val upload: AgentLibraryUploadItem? = null,
    @Json(name = "uploadId") val uploadId: String? = null,
    @Json(name = "threadId") val threadId: String? = null,
    @Json(name = "uploadUrl") val uploadUrl: String? = null,
    @Json(name = "method") val method: String? = "PUT",
    @Json(name = "headers") val headers: Map<String, String> = emptyMap(),
    @Json(name = "expiresInSeconds") val expiresInSeconds: Int? = 3600,
    @Json(name = "fileUpload") val fileUpload: AgentLibraryUploadTarget? = null,
    @Json(name = "thumbnailUploadUrl") val thumbnailUploadUrl: String? = null,
    @Json(name = "thumbnailMethod") val thumbnailMethod: String? = "PUT",
    @Json(name = "thumbnailHeaders") val thumbnailHeaders: Map<String, String> = emptyMap(),
    @Json(name = "thumbnailUpload") val thumbnailUpload: AgentLibraryUploadTarget? = null
) {
    val effectiveUploadId: String
        get() = upload?.effectiveUploadId?.takeIf { it.isNotBlank() }
            ?: uploadId?.trim()?.takeIf { it.isNotBlank() }
            ?: ""

    val effectiveUploadUrl: String?
        get() = uploadUrl?.trim()?.takeIf { it.isNotBlank() }
            ?: fileUpload?.effectiveUrl

    val effectiveMethod: String
        get() = (fileUpload?.method ?: method)?.trim()?.takeIf { it.isNotBlank() } ?: "PUT"

    val effectiveHeaders: Map<String, String>
        get() = if (headers.isNotEmpty()) headers else fileUpload?.headers.orEmpty()

    val effectiveThumbnailUploadUrl: String?
        get() = thumbnailUploadUrl?.trim()?.takeIf { it.isNotBlank() }
            ?: thumbnailUpload?.effectiveUrl

    val effectiveThumbnailMethod: String
        get() = (thumbnailUpload?.method ?: thumbnailMethod)?.trim()?.takeIf { it.isNotBlank() } ?: "PUT"

    val effectiveThumbnailHeaders: Map<String, String>
        get() = if (thumbnailHeaders.isNotEmpty()) thumbnailHeaders else thumbnailUpload?.headers.orEmpty()
}

@JsonClass(generateAdapter = true)
data class AgentLibraryUploadCompleteRequest(
    @Json(name = "uploadId") val uploadId: String,
    @Json(name = "sha256") val sha256: String,
    @Json(name = "byteSize") val byteSize: Long? = null
)

@JsonClass(generateAdapter = true)
data class AgentLibraryUploadCompleteResponse(
    @Json(name = "ok") val ok: Boolean = true,
    @Json(name = "upload") val upload: AgentLibraryUploadItem? = null,
    @Json(name = "status") val status: String? = null,
    @Json(name = "extractionStatus") val extractionStatus: String? = null
) {
    val effectiveStatus: String
        get() = upload?.status?.trim()?.takeIf { it.isNotBlank() }
            ?: status?.trim()?.takeIf { it.isNotBlank() }
            ?: "ready"
}

@JsonClass(generateAdapter = true)
data class AgentLibraryListResponse(
    @Json(name = "ok") val ok: Boolean = true,
    @Json(name = "items") val items: List<AgentLibraryUploadItem> = emptyList(),
    @Json(name = "uploads") val uploads: List<AgentLibraryUploadItem> = emptyList(),
    @Json(name = "nextCursor") val nextCursor: String? = null,
    @Json(name = "hasMore") val hasMore: Boolean = false
) {
    val effectiveItems: List<AgentLibraryUploadItem>
        get() = if (items.isNotEmpty()) items else uploads
}

@JsonClass(generateAdapter = true)
data class AgentLibrarySingleUploadResponse(
    @Json(name = "ok") val ok: Boolean = true,
    @Json(name = "upload") val upload: AgentLibraryUploadItem? = null,
    @Json(name = "uploadId") val uploadId: String? = null,
    @Json(name = "id") val id: String? = null,
    @Json(name = "fileName") val fileName: String? = null,
    @Json(name = "name") val name: String? = null,
    @Json(name = "mime") val mime: String? = null,
    @Json(name = "mimeType") val mimeType: String? = null,
    @Json(name = "contentType") val contentType: String? = null,
    @Json(name = "byteSize") val byteSize: Long? = null,
    @Json(name = "sizeBytes") val sizeBytes: Long? = null,
    @Json(name = "kind") val kind: String? = null,
    @Json(name = "status") val status: String? = null,
    @Json(name = "url") val url: String? = null,
    @Json(name = "thumbUrl") val thumbUrl: String? = null,
    @Json(name = "previewUrl") val previewUrl: String? = null,
    @Json(name = "downloadUrl") val downloadUrl: String? = null,
    @Json(name = "signedUrl") val signedUrl: String? = null,
    @Json(name = "expiresInSeconds") val expiresInSeconds: Int? = null
) {
    fun toEffectiveItem(): AgentLibraryUploadItem {
        val nested = upload
        return AgentLibraryUploadItem(
            uploadId = nested?.uploadId ?: uploadId ?: id,
            id = nested?.id ?: id ?: uploadId,
            kind = nested?.kind ?: kind,
            fileName = nested?.fileName ?: fileName,
            name = nested?.name ?: name,
            mime = nested?.mime ?: mime,
            mimeType = nested?.mimeType ?: mimeType,
            contentType = nested?.contentType ?: contentType,
            byteSize = nested?.byteSize ?: byteSize,
            sizeBytes = nested?.sizeBytes ?: sizeBytes,
            sha256 = nested?.sha256,
            status = nested?.status ?: status ?: "ready",
            extractionStatus = nested?.extractionStatus,
            url = nested?.url ?: url,
            thumbUrl = nested?.thumbUrl ?: thumbUrl,
            previewUrl = nested?.previewUrl ?: previewUrl,
            downloadUrl = nested?.downloadUrl ?: downloadUrl,
            signedUrl = nested?.signedUrl ?: signedUrl,
            pageCount = nested?.pageCount,
            createdAt = nested?.createdAt,
            updatedAt = nested?.updatedAt,
            expiresInSeconds = nested?.expiresInSeconds ?: expiresInSeconds
        )
    }
}

@JsonClass(generateAdapter = true)
data class AgentLibraryDeleteResponse(
    @Json(name = "ok") val ok: Boolean = true,
    @Json(name = "deleted") val deleted: Boolean = true,
    @Json(name = "uploadId") val uploadId: String? = null
)

@JsonClass(generateAdapter = true)
data class AgentFeedbackRequest(
    @Json(name = "action") val action: String = "feedback",
    @Json(name = "messageId") val messageId: String,
    @Json(name = "rating") val rating: String? = null,
    @Json(name = "reason") val reason: String? = null
)

@JsonClass(generateAdapter = true)
data class AgentFeedbackResponse(
    @Json(name = "ok") val ok: Boolean = true,
    @Json(name = "messageId") val messageId: String? = null,
    @Json(name = "rating") val rating: String? = null,
    @Json(name = "feedback") val feedback: String? = null
) {
    val effectiveRating: String?
        get() = AgentMessage.normalizeFeedbackRating(rating ?: feedback)
}

@JsonClass(generateAdapter = true)
data class AgentRegenerateRequest(
    @Json(name = "action") val action: String = "regenerate",
    @Json(name = "messageId") val messageId: String,
    @Json(name = "conversationId") val conversationId: String? = null,
    @Json(name = "threadId") val threadId: String? = null,
    @Json(name = "clientContext") val clientContext: AgentClientContext? = null
)

// ============================================================================
// DexCalc AI Chat Spec v1.2 — Thread Management, Search & Artifact Typed Preview DTOs
// ============================================================================

@JsonClass(generateAdapter = true)
data class AgentThreadActionRequest(
    @Json(name = "action") val action: String,
    @Json(name = "threadId") val threadId: String? = null,
    @Json(name = "threadIds") val threadIds: List<String>? = null,
    @Json(name = "title") val title: String? = null,
    @Json(name = "projectId") val projectId: String? = null,
    @Json(name = "name") val name: String? = null,
    @Json(name = "confirm") val confirm: Boolean? = null
)

@JsonClass(generateAdapter = true)
data class AgentThreadMutationResult(
    @Json(name = "id") val id: String? = null,
    @Json(name = "threadId") val threadId: String? = null,
    @Json(name = "title") val title: String? = null,
    @Json(name = "pinnedAt") val pinnedAt: String? = null,
    @Json(name = "archivedAt") val archivedAt: String? = null,
    @Json(name = "projectId") val projectId: String? = null,
    @Json(name = "updatedAt") val updatedAt: String? = null,
    @Json(name = "pinCount") val pinCount: Int = 0,
    @Json(name = "pinLimit") val pinLimit: Int = 5,
    @Json(name = "action") val action: String? = null,
    @Json(name = "affectedCount") val affectedCount: Int? = null,
    @Json(name = "threads") val threads: List<AgentThreadMetadata> = emptyList()
) {
    val effectiveId: String?
        get() = threadId?.trim()?.takeIf { it.isNotBlank() } ?: id?.trim()?.takeIf { it.isNotBlank() }

    val effectiveTitle: String?
        get() = title?.trim()?.takeIf { it.isNotBlank() }
}

@JsonClass(generateAdapter = true)
data class AgentThreadActionResponse(
    @Json(name = "ok") val ok: Boolean = true,
    @Json(name = "action") val action: String? = null,
    @Json(name = "threadId") val threadId: String? = null,
    @Json(name = "title") val title: String? = null,
    @Json(name = "projectId") val projectId: String? = null,
    @Json(name = "pinnedAt") val pinnedAt: String? = null,
    @Json(name = "archivedAt") val archivedAt: String? = null,
    @Json(name = "pinCount") val pinCount: Int? = null,
    @Json(name = "pinLimit") val pinLimit: Int? = null,
    @Json(name = "deleted") val deleted: Boolean? = null,
    @Json(name = "deletedIds") val deletedIds: List<String> = emptyList(),
    @Json(name = "thread") val thread: AgentThreadMetadata? = null,
    @Json(name = "result") val result: AgentThreadMutationResult? = null,
    @Json(name = "project") val project: AgentProject? = null,
    @Json(name = "movedThreadIds") val movedThreadIds: List<String> = emptyList()
)

@JsonClass(generateAdapter = true)
data class AgentThreadSearchResponse(
    @Json(name = "ok") val ok: Boolean = true,
    @Json(name = "query") val query: String? = null,
    @Json(name = "threads") val threads: List<AgentThreadMetadata> = emptyList(),
    @Json(name = "results") val results: List<AgentThreadMetadata> = emptyList()
) {
    val effectiveThreads: List<AgentThreadMetadata>
        get() = threads.ifEmpty { results }
}

@JsonClass(generateAdapter = true)
data class AgentArtifactListItem(
    @Json(name = "artifactId") val artifactId: String? = null,
    @Json(name = "id") val id: String? = null,
    @Json(name = "threadId") val threadId: String? = null,
    @Json(name = "messageId") val messageId: String? = null,
    @Json(name = "title") val title: String? = null,
    @Json(name = "fileName") val fileName: String? = null,
    @Json(name = "mimeType") val mimeType: String? = null,
    @Json(name = "format") val format: String? = null,
    @Json(name = "sourceFormat") val sourceFormat: String? = null,
    @Json(name = "artifactType") val artifactType: String? = null,
    @Json(name = "byteSize") val byteSize: Long? = null,
    @Json(name = "version") val version: Int? = null,
    @Json(name = "createdAt") val createdAt: Long = 0L,
    @Json(name = "createdAtIso") val createdAtIso: String? = null
) {
    val effectiveArtifactId: String
        get() = artifactId?.trim()?.takeIf { it.isNotBlank() } ?: id?.trim().orEmpty()

    val effectiveTitle: String
        get() = title?.trim()?.takeIf { it.isNotBlank() }
            ?: fileName?.trim()?.takeIf { it.isNotBlank() }
            ?: "Artifact"
}

@JsonClass(generateAdapter = true)
data class AgentArtifactListCursor(
    @Json(name = "beforeCreatedAt") val beforeCreatedAt: String? = null,
    @Json(name = "beforeId") val beforeId: String? = null
)

@JsonClass(generateAdapter = true)
data class AgentArtifactListResponse(
    @Json(name = "ok") val ok: Boolean = true,
    @Json(name = "artifacts") val artifacts: List<AgentArtifactListItem> = emptyList(),
    @Json(name = "items") val items: List<AgentArtifactListItem> = emptyList(),
    @Json(name = "hasMore") val hasMore: Boolean = false,
    @Json(name = "nextCursor") val nextCursor: AgentArtifactListCursor? = null
) {
    val effectiveArtifacts: List<AgentArtifactListItem>
        get() = artifacts.ifEmpty { items }
}

@JsonClass(generateAdapter = true)
data class AgentArtifactTypedPreviewRequest(
    @Json(name = "artifactId") val artifactId: String,
    @Json(name = "threadId") val threadId: String? = null,
    @Json(name = "sheetName") val sheetName: String? = null,
    @Json(name = "offset") val offset: Int? = null,
    @Json(name = "limit") val limit: Int? = null
)

@JsonClass(generateAdapter = true)
data class AgentTypedPreviewSheet(
    @Json(name = "name") val name: String = "Sheet1",
    @Json(name = "columns") val columns: List<String> = emptyList(),
    @Json(name = "headers") val headers: List<String> = emptyList(),
    @Json(name = "rows") val rows: List<List<String>> = emptyList(),
    @Json(name = "totalRows") val totalRows: Int? = null,
    @Json(name = "hasMore") val hasMore: Boolean = false,
    @Json(name = "nextOffset") val nextOffset: Int? = null
) {
    val effectiveColumns: List<String>
        get() = columns.ifEmpty { headers }
}

@JsonClass(generateAdapter = true)
data class AgentTypedPreviewSlide(
    @Json(name = "index") val index: Int = 0,
    @Json(name = "title") val title: String = "",
    @Json(name = "body") val body: String? = null,
    @Json(name = "bullets") val bullets: List<String> = emptyList(),
    @Json(name = "notes") val notes: String? = null,
    @Json(name = "speakerNotes") val speakerNotes: String? = null
) {
    val effectiveNotes: String?
        get() = notes?.takeIf { it.isNotBlank() } ?: speakerNotes?.takeIf { it.isNotBlank() }
}

@JsonClass(generateAdapter = true)
data class AgentArtifactTypedPreviewResponse(
    @Json(name = "ok") val ok: Boolean = true,
    @Json(name = "artifactId") val artifactId: String? = null,
    @Json(name = "kind") val kind: String? = null, // "pdf" | "markdown" | "text" | "code" | "table" | "slides" | "website" | "image"
    @Json(name = "previewKind") val previewKind: String? = null,
    @Json(name = "previewType") val previewType: String? = null,
    @Json(name = "title") val title: String? = null,
    @Json(name = "fileName") val fileName: String? = null,
    @Json(name = "mimeType") val mimeType: String? = null,
    @Json(name = "format") val format: String? = null,
    @Json(name = "sourceFormat") val sourceFormat: String? = null,
    @Json(name = "byteSize") val byteSize: Long? = null,
    @Json(name = "version") val version: Int? = null,
    @Json(name = "createdAt") val createdAt: Long? = null,
    @Json(name = "createdAtIso") val createdAtIso: String? = null,
    @Json(name = "content") val content: String? = null,
    @Json(name = "markdown") val markdown: String? = null,
    @Json(name = "text") val text: String? = null,
    @Json(name = "code") val code: String? = null,
    @Json(name = "language") val language: String? = null,
    @Json(name = "pageCount") val pageCount: Int? = null,
    @Json(name = "downloadUrl") val downloadUrl: String? = null,
    @Json(name = "pdfDownloadUrl") val pdfDownloadUrl: String? = null,
    @Json(name = "previewUrl") val previewUrl: String? = null,
    @Json(name = "previewToken") val previewToken: String? = null,
    @Json(name = "imageUrl") val imageUrl: String? = null,
    @Json(name = "sheets") val sheets: List<AgentTypedPreviewSheet> = emptyList(),
    @Json(name = "sheetNames") val sheetNames: List<String> = emptyList(),
    @Json(name = "activeSheet") val activeSheet: String? = null,
    @Json(name = "columns") val columns: List<String> = emptyList(),
    @Json(name = "headers") val headers: List<String> = emptyList(),
    @Json(name = "rows") val rows: List<List<String>> = emptyList(),
    @Json(name = "totalRows") val totalRows: Int? = null,
    @Json(name = "hasMore") val hasMore: Boolean = false,
    @Json(name = "nextOffset") val nextOffset: Int? = null,
    @Json(name = "slides") val slides: List<AgentTypedPreviewSlide> = emptyList(),
    @Json(name = "preview") val preview: AgentArtifactTypedPreviewResponse? = null,
    @Json(name = "artifact") val artifact: AgentArtifactListItem? = null
) {
    fun unwrapped(): AgentArtifactTypedPreviewResponse {
        val inner = preview ?: return this
        return inner.copy(
            ok = inner.ok && ok,
            artifactId = inner.artifactId ?: artifactId ?: artifact?.effectiveArtifactId,
            title = inner.title ?: title ?: artifact?.title,
            fileName = inner.fileName ?: fileName ?: artifact?.fileName,
            mimeType = inner.mimeType ?: mimeType ?: artifact?.mimeType,
            format = inner.format ?: format ?: artifact?.format,
            sourceFormat = inner.sourceFormat ?: sourceFormat ?: artifact?.sourceFormat,
            byteSize = inner.byteSize ?: byteSize ?: artifact?.byteSize,
            version = inner.version ?: version ?: artifact?.version,
            createdAt = inner.createdAt ?: createdAt ?: artifact?.createdAt,
            createdAtIso = inner.createdAtIso ?: createdAtIso ?: artifact?.createdAtIso,
            downloadUrl = inner.downloadUrl ?: downloadUrl,
            pdfDownloadUrl = inner.pdfDownloadUrl ?: pdfDownloadUrl,
            previewUrl = inner.previewUrl ?: previewUrl,
            previewToken = inner.previewToken ?: previewToken,
            imageUrl = inner.imageUrl ?: imageUrl,
            artifact = inner.artifact ?: artifact
        )
    }

    val effectiveKind: String
        get() {
            val raw = (previewType ?: kind ?: previewKind)?.trim()?.lowercase(Locale.US)?.takeIf { it.isNotBlank() }
            if (raw != null) return raw
            val fmt = (format ?: artifact?.format).orEmpty().lowercase(Locale.US)
            return when (fmt) {
                "pdf" -> "pdf"
                "md", "markdown", "docx" -> "markdown"
                "csv", "xlsx" -> "table"
                "pptx" -> "slides"
                "website" -> "website"
                "json", "html" -> "code"
                else -> "text"
            }
        }

    val effectivePreviewType: String
        get() = effectiveKind

    val effectiveTextContent: String
        get() = markdown?.takeIf { it.isNotEmpty() }
            ?: content?.takeIf { it.isNotEmpty() }
            ?: code?.takeIf { it.isNotEmpty() }
            ?: text.orEmpty()

    val effectiveText: String
        get() = effectiveTextContent

    val effectiveSheets: List<AgentTypedPreviewSheet>
        get() = when {
            sheets.isNotEmpty() -> sheets
            columns.isNotEmpty() || headers.isNotEmpty() || rows.isNotEmpty() -> listOf(
                AgentTypedPreviewSheet(
                    name = activeSheet?.takeIf { it.isNotBlank() } ?: sheetNames.firstOrNull() ?: "Sheet1",
                    columns = columns.ifEmpty { headers },
                    rows = rows,
                    totalRows = totalRows,
                    hasMore = hasMore,
                    nextOffset = nextOffset
                )
            )
            else -> emptyList()
        }
}

@JsonClass(generateAdapter = true)
data class AgentArtifactRenameRequest(
    @Json(name = "artifactId") val artifactId: String,
    @Json(name = "title") val title: String
)

@JsonClass(generateAdapter = true)
data class AgentArtifactRenameResponse(
    @Json(name = "ok") val ok: Boolean = true,
    @Json(name = "artifactId") val artifactId: String? = null,
    @Json(name = "title") val title: String? = null
)

@JsonClass(generateAdapter = true)
data class AgentArtifactDeleteRequest(
    @Json(name = "artifactId") val artifactId: String,
    @Json(name = "confirm") val confirm: Boolean = true
)

@JsonClass(generateAdapter = true)
data class AgentArtifactDeleteResponse(
    @Json(name = "ok") val ok: Boolean = true,
    @Json(name = "artifactId") val artifactId: String? = null,
    @Json(name = "deleted") val deleted: Boolean = true
)




