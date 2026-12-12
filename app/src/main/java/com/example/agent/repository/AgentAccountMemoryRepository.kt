package com.example.agent.repository

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.example.agent.model.AgentAccountMemoryJsonParser
import com.example.agent.model.AgentAccountProfile
import com.example.agent.model.AgentAvatarUploadReservation
import com.example.agent.model.AgentMemoryExportData
import com.example.agent.model.AgentMemoryItem
import com.example.agent.model.AgentMemoryListResult
import com.example.agent.model.AgentMemorySettings
import com.example.agent.model.AgentMemorySummary
import com.example.agent.network.AgentApiClient
import com.example.agent.network.AgentApiResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.util.Locale

/**
 * Validated avatar image bytes ready for the 3-step Supabase Storage signed upload flow.
 */
data class PreparedAvatarPayload(
    val bytes: ByteArray,
    val contentType: String,
    val fileName: String
)

/**
 * Repository extension methods on [AgentRepository] for the DexCalc Account, Profile, Avatar,
 * and Memory backend endpoints (`/api/v1/agent/memory`).
 *
 * Strict Memory State Invariants:
 * - Never assumes memory is OFF by default.
 * - Never calls `set_enabled` automatically when loading Account, DexCalc AI, Summary, or Data Controls.
 * - Preserves existing server memory settings until the user explicitly toggles memory.
 * - Loads AI summary (`?mode=summary`) independently of whether memory is enabled or paused.
 */

/**
 * Loads the authenticated user's profile (`GET /api/v1/agent/memory?mode=profile`).
 */
suspend fun AgentRepository.getAccountProfile(
    fallbackUserId: String = currentAccountUserId(),
    fallbackEmail: String = "",
    fallbackDisplayName: String = ""
): AgentApiResult<AgentAccountProfile> {
    return when (val raw = apiClient.getAgentMemoryRaw(mode = "profile")) {
        is AgentApiResult.Success -> {
            val profile = AgentAccountMemoryJsonParser.parseProfile(
                rawJson = raw.data,
                fallbackUserId = fallbackUserId,
                fallbackEmail = fallbackEmail,
                fallbackDisplayName = fallbackDisplayName
            )
            AgentApiResult.Success(profile, raw.wireDiagnostics)
        }
        is AgentApiResult.HttpError -> raw
        is AgentApiResult.UnauthorizedSessionExpired -> raw
        is AgentApiResult.NetworkError -> raw
    }
}

/**
 * Updates the user's account `displayName` and/or `preferredName` ("What should DexCalc call you?")
 * via `POST /api/v1/agent/memory` with `{"action": "update_profile", ...}`.
 */
suspend fun AgentRepository.updateAccountProfile(
    displayName: String? = null,
    preferredName: String? = null,
    fallbackProfile: AgentAccountProfile? = null
): AgentApiResult<AgentAccountProfile> {
    val payload = JSONObject().apply {
        put("action", "update_profile")
        if (displayName != null) {
            put("displayName", displayName.trim().take(80))
        }
        if (preferredName != null) {
            put("preferredName", preferredName.trim().take(80))
        }
    }.toString()

    return when (val raw = apiClient.postAgentMemoryRaw(payload)) {
        is AgentApiResult.Success -> {
            val parsed = AgentAccountMemoryJsonParser.parseProfile(
                rawJson = raw.data,
                fallbackUserId = fallbackProfile?.userId ?: currentAccountUserId(),
                fallbackEmail = fallbackProfile?.email.orEmpty(),
                fallbackDisplayName = displayName?.trim() ?: fallbackProfile?.displayName.orEmpty()
            )
            val reconciled = parsed.copy(
                displayName = if (displayName != null && parsed.displayName.isBlank()) displayName.trim() else parsed.displayName,
                preferredName = if (preferredName != null && parsed.preferredName.isBlank() && preferredName.isNotBlank()) {
                    preferredName.trim()
                } else if (preferredName != null && preferredName.isBlank()) {
                    ""
                } else {
                    parsed.preferredName.ifBlank { fallbackProfile?.preferredName.orEmpty() }
                },
                email = parsed.email.ifBlank { fallbackProfile?.email.orEmpty() },
                signInMethod = parsed.signInMethod.ifBlank { fallbackProfile?.signInMethod ?: "email" },
                avatarUrl = parsed.avatarUrl ?: fallbackProfile?.avatarUrl,
                googleAvatarUrl = parsed.googleAvatarUrl ?: fallbackProfile?.googleAvatarUrl,
                customAvatarUrl = parsed.customAvatarUrl ?: fallbackProfile?.customAvatarUrl,
                avatarSource = if (parsed.avatarSource == "none" && fallbackProfile != null && fallbackProfile.avatarSource != "none") {
                    fallbackProfile.avatarSource
                } else {
                    parsed.avatarSource
                }
            )
            AgentApiResult.Success(reconciled, raw.wireDiagnostics)
        }
        is AgentApiResult.HttpError -> raw
        is AgentApiResult.UnauthorizedSessionExpired -> raw
        is AgentApiResult.NetworkError -> raw
    }
}

/**
 * Step 1 of Avatar Upload: requests signed upload info from the backend
 * (`POST /api/v1/agent/memory` with `{"action": "create_avatar_upload", "contentType": "...", "byteSize": ...}`).
 */
suspend fun AgentRepository.createAvatarUpload(
    contentType: String,
    byteSize: Long
): AgentApiResult<AgentAvatarUploadReservation> {
    val cleanMime = contentType.trim().lowercase(Locale.US)
    if (cleanMime !in AgentAvatarUploadReservation.SUPPORTED_AVATAR_MIME_TYPES) {
        return AgentApiResult.HttpError(
            httpCode = 400,
            errorCode = "INVALID_AVATAR_TYPE",
            errorBody = null,
            message = "Please choose a JPEG, PNG, or WebP image."
        )
    }
    if (byteSize <= 0L) {
        return AgentApiResult.HttpError(
            httpCode = 400,
            errorCode = "EMPTY_AVATAR_FILE",
            errorBody = null,
            message = "Selected image is empty."
        )
    }
    if (byteSize > AgentAvatarUploadReservation.MAX_AVATAR_BYTES) {
        return AgentApiResult.HttpError(
            httpCode = 400,
            errorCode = "AVATAR_TOO_LARGE",
            errorBody = null,
            message = "Profile photo must be 5 MB or smaller."
        )
    }

    val payload = JSONObject().apply {
        put("action", "create_avatar_upload")
        put("contentType", cleanMime)
        put("byteSize", byteSize)
    }.toString()

    return when (val raw = apiClient.postAgentMemoryRaw(payload)) {
        is AgentApiResult.Success -> {
            val reservation = AgentAccountMemoryJsonParser.parseAvatarUploadReservation(
                rawJson = raw.data,
                requestedContentType = cleanMime
            )
            if (reservation.path.isBlank() && reservation.signedUrl.isNullOrBlank()) {
                AgentApiResult.HttpError(
                    httpCode = 500,
                    errorCode = "INVALID_UPLOAD_RESERVATION",
                    errorBody = raw.data,
                    message = "Unable to prepare profile photo upload."
                )
            } else {
                AgentApiResult.Success(reservation, raw.wireDiagnostics)
            }
        }
        is AgentApiResult.HttpError -> raw
        is AgentApiResult.UnauthorizedSessionExpired -> raw
        is AgentApiResult.NetworkError -> raw
    }
}

/**
 * Step 2 of Avatar Upload: uploads raw image bytes directly to Supabase Storage signed upload URL.
 */
suspend fun AgentRepository.uploadAvatarBytesToSignedUrl(
    reservation: AgentAvatarUploadReservation,
    bytes: ByteArray
): AgentApiResult<Unit> {
    return apiClient.uploadToSignedUrl(
        bucket = reservation.bucket,
        path = reservation.path,
        token = reservation.token,
        signedUrl = reservation.signedUrl,
        contentType = reservation.contentType,
        data = bytes
    )
}

/**
 * Step 3 of Avatar Upload: finalizes the avatar upload on the backend
 * (`POST /api/v1/agent/memory` with `{"action": "complete_avatar_upload", "path": path}`).
 */
suspend fun AgentRepository.completeAvatarUpload(
    path: String,
    fallbackProfile: AgentAccountProfile? = null
): AgentApiResult<AgentAccountProfile> {
    val payload = JSONObject().apply {
        put("action", "complete_avatar_upload")
        put("path", path.trim())
    }.toString()

    return when (val raw = apiClient.postAgentMemoryRaw(payload)) {
        is AgentApiResult.Success -> {
            val parsed = AgentAccountMemoryJsonParser.parseProfile(
                rawJson = raw.data,
                fallbackUserId = fallbackProfile?.userId ?: currentAccountUserId(),
                fallbackEmail = fallbackProfile?.email.orEmpty(),
                fallbackDisplayName = fallbackProfile?.displayName.orEmpty()
            )
            val resolved = parsed.copy(
                avatarSource = parsed.avatarSource.takeIf { it != "none" } ?: "custom",
                avatarPath = parsed.avatarPath ?: path.trim(),
                preferredName = parsed.preferredName.ifBlank { fallbackProfile?.preferredName.orEmpty() }
            )
            AgentApiResult.Success(resolved, raw.wireDiagnostics)
        }
        is AgentApiResult.HttpError -> raw
        is AgentApiResult.UnauthorizedSessionExpired -> raw
        is AgentApiResult.NetworkError -> raw
    }
}

/**
 * Executes the complete 3-step custom avatar upload pipeline:
 * 1. `create_avatar_upload`
 * 2. `uploadToSignedUrl`
 * 3. `complete_avatar_upload`
 * Followed by refreshing the profile if the completion response omitted full profile fields.
 */
suspend fun AgentRepository.uploadAndCompleteAvatar(
    bytes: ByteArray,
    contentType: String,
    fallbackProfile: AgentAccountProfile? = null
): AgentApiResult<AgentAccountProfile> {
    val cleanMime = resolveAvatarMimeType(fileName = "", rawMimeType = contentType) ?: contentType.trim().lowercase(Locale.US)
    val step1 = createAvatarUpload(contentType = cleanMime, byteSize = bytes.size.toLong())
    val reservation = when (step1) {
        is AgentApiResult.Success -> step1.data
        is AgentApiResult.HttpError -> return step1
        is AgentApiResult.UnauthorizedSessionExpired -> return step1
        is AgentApiResult.NetworkError -> return step1
    }

    when (val step2 = uploadAvatarBytesToSignedUrl(reservation = reservation, bytes = bytes)) {
        is AgentApiResult.Success -> Unit
        is AgentApiResult.HttpError -> return step2
        is AgentApiResult.UnauthorizedSessionExpired -> return step2
        is AgentApiResult.NetworkError -> return step2
    }

    val step3 = completeAvatarUpload(path = reservation.path, fallbackProfile = fallbackProfile)
    if (step3 is AgentApiResult.Success) {
        val completedProfile = step3.data
        if (!completedProfile.effectiveAvatarUrl.isNullOrBlank()) {
            return step3
        }
        // Refresh profile from server to obtain the canonical signed/public avatarUrl
        val refreshed = getAccountProfile(
            fallbackUserId = completedProfile.userId,
            fallbackEmail = completedProfile.email,
            fallbackDisplayName = completedProfile.displayName
        )
        if (refreshed is AgentApiResult.Success) {
            return refreshed
        }
    }
    return step3
}

/**
 * Removes the user's custom uploaded profile picture (`POST /api/v1/agent/memory` with `{"action": "delete_avatar"}`).
 * If the user has a Google avatar, falls back to the Google avatar; otherwise falls back to the generic profile icon.
 */
suspend fun AgentRepository.deleteCustomAvatar(
    fallbackProfile: AgentAccountProfile? = null
): AgentApiResult<AgentAccountProfile> {
    val payload = JSONObject().apply {
        put("action", "delete_avatar")
    }.toString()

    return when (val raw = apiClient.postAgentMemoryRaw(payload)) {
        is AgentApiResult.Success -> {
            val root = runCatching { JSONObject(raw.data) }.getOrNull() ?: JSONObject()
            val obj = root.optJSONObject("profile") ?: root.optJSONObject("data") ?: root
            val hasExplicitAvatarInResponse = obj.has("avatarUrl") || obj.has("avatar_url") || obj.has("avatarSource") || obj.has("avatar_source")
            val parsed = AgentAccountMemoryJsonParser.parseProfile(
                rawJson = raw.data,
                fallbackUserId = fallbackProfile?.userId ?: currentAccountUserId(),
                fallbackEmail = fallbackProfile?.email.orEmpty(),
                fallbackDisplayName = fallbackProfile?.displayName.orEmpty()
            )
            val fallbackGoogleUrl = parsed.googleAvatarUrl ?: fallbackProfile?.googleAvatarUrl
            val resolved = if (hasExplicitAvatarInResponse) {
                parsed.copy(
                    customAvatarUrl = null,
                    avatarPath = null,
                    preferredName = parsed.preferredName.ifBlank { fallbackProfile?.preferredName.orEmpty() }
                )
            } else {
                val nextSource = if (!fallbackGoogleUrl.isNullOrBlank()) "google" else "none"
                parsed.copy(
                    customAvatarUrl = null,
                    avatarPath = null,
                    avatarUrl = fallbackGoogleUrl,
                    googleAvatarUrl = fallbackGoogleUrl,
                    avatarSource = nextSource,
                    preferredName = parsed.preferredName.ifBlank { fallbackProfile?.preferredName.orEmpty() }
                )
            }
            AgentApiResult.Success(resolved, raw.wireDiagnostics)
        }
        is AgentApiResult.HttpError -> raw
        is AgentApiResult.UnauthorizedSessionExpired -> raw
        is AgentApiResult.NetworkError -> raw
    }
}

/**
 * Permanently deletes the user's DexCalc account and AI workspace
 * (`POST /api/v1/agent/memory` with `{"action": "delete_account", "confirmEmail": "<email>", "confirm": true}`).
 */
suspend fun AgentRepository.deleteAccount(
    confirmEmail: String
): AgentApiResult<Boolean> {
    val cleanEmail = confirmEmail.trim()
    if (cleanEmail.isEmpty()) {
        return AgentApiResult.HttpError(
            httpCode = 400,
            errorCode = "CONFIRM_EMAIL_REQUIRED",
            errorBody = null,
            message = "Please enter your account email address to confirm."
        )
    }
    val payload = JSONObject().apply {
        put("action", "delete_account")
        put("confirmEmail", cleanEmail)
        put("email", cleanEmail)
        put("confirm", true)
    }.toString()

    return when (val raw = apiClient.postAgentMemoryRaw(payload)) {
        is AgentApiResult.Success -> AgentApiResult.Success(true, raw.wireDiagnostics)
        is AgentApiResult.HttpError -> raw
        is AgentApiResult.UnauthorizedSessionExpired -> raw
        is AgentApiResult.NetworkError -> raw
    }
}

/**
 * Fetches the user's real current AI memory settings (`GET /api/v1/agent/memory?mode=settings`).
 * CRITICAL: Never sends `set_enabled` on read and never fabricates an OFF default when the network call fails.
 */
suspend fun AgentRepository.getMemorySettings(): AgentApiResult<AgentMemorySettings> {
    return when (val raw = apiClient.getAgentMemoryRaw(mode = "settings")) {
        is AgentApiResult.Success -> {
            val settings = AgentAccountMemoryJsonParser.parseMemorySettings(raw.data)
            AgentApiResult.Success(settings, raw.wireDiagnostics)
        }
        is AgentApiResult.HttpError -> raw
        is AgentApiResult.UnauthorizedSessionExpired -> raw
        is AgentApiResult.NetworkError -> raw
    }
}

/**
 * Enables or pauses AI memory (`POST /api/v1/agent/memory` with `{"action": "set_enabled", "enabled": ..., "consentAccepted": ...}`).
 * Only called in response to an explicit user toggle action.
 */
suspend fun AgentRepository.setMemoryEnabled(
    enabled: Boolean,
    consentAccepted: Boolean? = null
): AgentApiResult<AgentMemorySettings> {
    val payload = JSONObject().apply {
        put("action", "set_enabled")
        put("enabled", enabled)
        if (consentAccepted != null) {
            put("consentAccepted", consentAccepted)
            put("consent", consentAccepted)
        } else if (enabled) {
            put("consentAccepted", true)
            put("consent", true)
        }
    }.toString()

    return when (val raw = apiClient.postAgentMemoryRaw(payload)) {
        is AgentApiResult.Success -> {
            val root = runCatching { JSONObject(raw.data) }.getOrNull() ?: JSONObject()
            val hasExplicitEnabled = root.has("enabled") ||
                root.has("memoryEnabled") ||
                root.optJSONObject("settings")?.has("enabled") == true ||
                root.optJSONObject("data")?.has("enabled") == true
            val parsed = if (hasExplicitEnabled) {
                AgentAccountMemoryJsonParser.parseMemorySettings(raw.data)
            } else {
                AgentMemorySettings(
                    enabled = enabled,
                    paused = !enabled,
                    consentAccepted = consentAccepted ?: true
                )
            }
            AgentApiResult.Success(parsed, raw.wireDiagnostics)
        }
        is AgentApiResult.HttpError -> raw
        is AgentApiResult.UnauthorizedSessionExpired -> raw
        is AgentApiResult.NetworkError -> raw
    }
}

/**
 * Updates memory incognito mode (`POST /api/v1/agent/memory` with `{"action": "set_incognito", "incognito": ...}`).
 */
suspend fun AgentRepository.setMemoryIncognito(
    incognito: Boolean
): AgentApiResult<AgentMemorySettings> {
    val payload = JSONObject().apply {
        put("action", "set_incognito")
        put("incognito", incognito)
    }.toString()

    return when (val raw = apiClient.postAgentMemoryRaw(payload)) {
        is AgentApiResult.Success -> {
            val parsed = AgentAccountMemoryJsonParser.parseMemorySettings(raw.data)
            AgentApiResult.Success(parsed.copy(incognito = incognito), raw.wireDiagnostics)
        }
        is AgentApiResult.HttpError -> raw
        is AgentApiResult.UnauthorizedSessionExpired -> raw
        is AgentApiResult.NetworkError -> raw
    }
}

/**
 * Retrieves the "What DexCalc knows about you" AI summary (`GET /api/v1/agent/memory?mode=summary`).
 *
 * CRITICAL:
 * - Does NOT require memory to be enabled to view an existing summary.
 * - Does NOT hide an existing summary when memory is paused.
 * - Only sends `refresh=true` when the user explicitly taps Refresh.
 */
suspend fun AgentRepository.getMemorySummary(
    refresh: Boolean = false
): AgentApiResult<AgentMemorySummary> {
    val refreshParam = if (refresh) true else null
    return when (val raw = apiClient.getAgentMemoryRaw(mode = "summary", refresh = refreshParam)) {
        is AgentApiResult.Success -> {
            val summary = AgentAccountMemoryJsonParser.parseMemorySummary(raw.data)
            AgentApiResult.Success(summary, raw.wireDiagnostics)
        }
        is AgentApiResult.HttpError -> raw
        is AgentApiResult.UnauthorizedSessionExpired -> raw
        is AgentApiResult.NetworkError -> raw
    }
}

/**
 * Lists or searches saved memories (`GET /api/v1/agent/memory?mode=list` or `?mode=history`).
 */
suspend fun AgentRepository.listSavedMemories(
    query: String? = null,
    limit: Int = 100,
    cursor: String? = null,
    includeHistoryMode: Boolean = false
): AgentApiResult<AgentMemoryListResult> {
    val mode = if (includeHistoryMode) "history" else "list"
    return when (val raw = apiClient.getAgentMemoryRaw(mode = mode, query = query, limit = limit, cursor = cursor)) {
        is AgentApiResult.Success -> {
            val listResult = AgentAccountMemoryJsonParser.parseMemoryList(raw.data)
            AgentApiResult.Success(listResult, raw.wireDiagnostics)
        }
        is AgentApiResult.HttpError -> raw
        is AgentApiResult.UnauthorizedSessionExpired -> raw
        is AgentApiResult.NetworkError -> raw
    }
}

/**
 * Creates/saves a new memory record (`POST /api/v1/agent/memory` with `{"action": "save", "content": "..."}`).
 */
suspend fun AgentRepository.saveMemoryItem(
    content: String,
    category: String? = null
): AgentApiResult<AgentMemoryItem> {
    val cleanContent = content.trim()
    if (cleanContent.isEmpty()) {
        return AgentApiResult.HttpError(
            httpCode = 400,
            errorCode = "EMPTY_MEMORY_CONTENT",
            errorBody = null,
            message = "Memory text cannot be empty."
        )
    }
    val payload = JSONObject().apply {
        put("action", "save")
        put("content", cleanContent)
        put("memory", cleanContent)
        put("text", cleanContent)
        if (!category.isNullOrBlank()) {
            put("category", category.trim())
        }
    }.toString()

    return when (val raw = apiClient.postAgentMemoryRaw(payload)) {
        is AgentApiResult.Success -> {
            val item = AgentAccountMemoryJsonParser.parseSingleSavedMemory(
                rawJson = raw.data,
                fallbackContent = cleanContent,
                fallbackCategory = category?.trim()
            )
            AgentApiResult.Success(item, raw.wireDiagnostics)
        }
        is AgentApiResult.HttpError -> raw
        is AgentApiResult.UnauthorizedSessionExpired -> raw
        is AgentApiResult.NetworkError -> raw
    }
}

/**
 * Updates an existing memory record (`POST /api/v1/agent/memory` with `{"action": "update", "memoryId": "...", "content": "..."}`).
 */
suspend fun AgentRepository.updateMemoryItem(
    memoryId: String,
    content: String,
    category: String? = null
): AgentApiResult<AgentMemoryItem> {
    val cleanId = memoryId.trim()
    val cleanContent = content.trim()
    if (cleanId.isEmpty() || cleanContent.isEmpty()) {
        return AgentApiResult.HttpError(
            httpCode = 400,
            errorCode = "INVALID_MEMORY_UPDATE",
            errorBody = null,
            message = "Memory content cannot be empty."
        )
    }
    val payload = JSONObject().apply {
        put("action", "update")
        put("memoryId", cleanId)
        put("id", cleanId)
        put("content", cleanContent)
        put("memory", cleanContent)
        put("text", cleanContent)
        if (!category.isNullOrBlank()) {
            put("category", category.trim())
        }
    }.toString()

    return when (val raw = apiClient.postAgentMemoryRaw(payload)) {
        is AgentApiResult.Success -> {
            val item = AgentAccountMemoryJsonParser.parseSingleSavedMemory(
                rawJson = raw.data,
                fallbackContent = cleanContent,
                fallbackCategory = category?.trim()
            ).copy(id = cleanId, content = cleanContent)
            AgentApiResult.Success(item, raw.wireDiagnostics)
        }
        is AgentApiResult.HttpError -> raw
        is AgentApiResult.UnauthorizedSessionExpired -> raw
        is AgentApiResult.NetworkError -> raw
    }
}

/**
 * Deletes an individual memory record (`POST /api/v1/agent/memory` with `{"action": "delete", "memoryId": "..."}`).
 */
suspend fun AgentRepository.deleteMemoryItem(
    memoryId: String
): AgentApiResult<Boolean> {
    val cleanId = memoryId.trim()
    if (cleanId.isEmpty()) {
        return AgentApiResult.HttpError(
            httpCode = 400,
            errorCode = "MEMORY_ID_REQUIRED",
            errorBody = null,
            message = "Memory ID is required."
        )
    }
    val payload = JSONObject().apply {
        put("action", "delete")
        put("memoryId", cleanId)
        put("id", cleanId)
    }.toString()

    return when (val raw = apiClient.postAgentMemoryRaw(payload)) {
        is AgentApiResult.Success -> AgentApiResult.Success(true, raw.wireDiagnostics)
        is AgentApiResult.HttpError -> raw
        is AgentApiResult.UnauthorizedSessionExpired -> raw
        is AgentApiResult.NetworkError -> raw
    }
}

/**
 * Deletes all saved memories for the user (`POST /api/v1/agent/memory` with `{"action": "delete_all", "confirm": true}`).
 */
suspend fun AgentRepository.deleteAllMemories(): AgentApiResult<Boolean> {
    val payload = JSONObject().apply {
        put("action", "delete_all")
        put("confirm", true)
    }.toString()

    return when (val raw = apiClient.postAgentMemoryRaw(payload)) {
        is AgentApiResult.Success -> AgentApiResult.Success(true, raw.wireDiagnostics)
        is AgentApiResult.HttpError -> raw
        is AgentApiResult.UnauthorizedSessionExpired -> raw
        is AgentApiResult.NetworkError -> raw
    }
}

/**
 * Exports all user memory data (`GET /api/v1/agent/memory?mode=export`).
 */
suspend fun AgentRepository.exportMemories(): AgentApiResult<AgentMemoryExportData> {
    return when (val raw = apiClient.getAgentMemoryRaw(mode = "export")) {
        is AgentApiResult.Success -> {
            val exportData = AgentAccountMemoryJsonParser.parseMemoryExport(raw.data)
            AgentApiResult.Success(exportData, raw.wireDiagnostics)
        }
        is AgentApiResult.HttpError -> raw
        is AgentApiResult.UnauthorizedSessionExpired -> raw
        is AgentApiResult.NetworkError -> raw
    }
}

/**
 * Resolves a supported avatar MIME type (`image/jpeg`, `image/png`, `image/webp`) from MIME header or filename.
 */
fun resolveAvatarMimeType(fileName: String, rawMimeType: String?): String? {
    val cleanMime = rawMimeType?.substringBefore(';')?.trim()?.lowercase(Locale.US).orEmpty()
    when (cleanMime) {
        "image/jpeg", "image/jpg" -> return "image/jpeg"
        "image/png" -> return "image/png"
        "image/webp" -> return "image/webp"
    }
    val ext = fileName.trim().substringAfterLast('.', "").lowercase(Locale.US)
    return when (ext) {
        "jpg", "jpeg" -> "image/jpeg"
        "png" -> "image/png"
        "webp" -> "image/webp"
        else -> null
    }
}

/**
 * Reads and validates an avatar image selected from Android's zero-permission Photo Picker (`PickVisualMedia`).
 * Enforces the 5 MB limit and supported image formats (`image/jpeg`, `image/png`, `image/webp`).
 */
suspend fun readAndValidateAvatarUri(
    context: Context,
    uri: Uri
): Result<PreparedAvatarPayload> = withContext(Dispatchers.IO) {
    runCatching {
        var displayName = "avatar.jpg"
        runCatching {
            context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) {
                        val name = cursor.getString(idx)
                        if (!name.isNullOrBlank()) displayName = name
                    }
                }
            }
        }
        val rawMime = runCatching { context.contentResolver.getType(uri) }.getOrNull()
        val resolvedMime = resolveAvatarMimeType(displayName, rawMime)
            ?: throw IllegalArgumentException("Unsupported image format. Please choose a JPEG, PNG, or WebP photo.")

        val stream = when (uri.scheme?.lowercase(Locale.US)) {
            "file" -> uri.path?.let { File(it).takeIf(File::exists)?.inputStream() }
            else -> context.contentResolver.openInputStream(uri)
        } ?: throw IllegalStateException("Unable to read the selected photo.")

        // Phone photos are often 4-12 MB. Read up to 30 MB, then shrink to a profile-sized JPEG below the 5 MB limit.
        val maxBytes = AgentAvatarUploadReservation.MAX_AVATAR_BYTES
        val maxReadBytes = 30L * 1024 * 1024
        val original = stream.use { input ->
            val out = java.io.ByteArrayOutputStream()
            val buffer = ByteArray(16 * 1024)
            var total = 0L
            while (true) {
                val read = input.read(buffer)
                if (read <= 0) break
                total += read
                if (total > maxReadBytes) {
                    throw IllegalArgumentException("That photo is too large. Try a smaller one.")
                }
                out.write(buffer, 0, read)
            }
            out.toByteArray()
        }

        if (original.isEmpty()) {
            throw IllegalArgumentException("Selected photo is empty.")
        }

        val shrunk = shrinkAvatarImage(original)
        val bytes = shrunk ?: original
        val finalMime = if (shrunk != null) "image/jpeg" else resolvedMime
        if (bytes.size > maxBytes) {
            throw IllegalArgumentException("Profile photo must be 5 MB or smaller.")
        }

        PreparedAvatarPayload(
            bytes = bytes,
            contentType = finalMime,
            fileName = displayName
        )
    }
}


private const val AVATAR_MAX_EDGE_PX = 1024
private const val AVATAR_JPEG_QUALITY = 88

/**
 * Decodes the picked photo at a safe size, applies its EXIF rotation, and re-encodes it as a JPEG no larger than
 * [AVATAR_MAX_EDGE_PX] on its longest side (typically 100-400 KB). Returns null if the image cannot be decoded, in which
 * case the caller keeps the original bytes.
 */
internal fun shrinkAvatarImage(original: ByteArray): ByteArray? = runCatching {
    val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
    android.graphics.BitmapFactory.decodeByteArray(original, 0, original.size, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null

    var sample = 1
    while (bounds.outWidth / (sample * 2) >= AVATAR_MAX_EDGE_PX && bounds.outHeight / (sample * 2) >= AVATAR_MAX_EDGE_PX) sample *= 2
    val decoded = android.graphics.BitmapFactory.decodeByteArray(
        original, 0, original.size,
        android.graphics.BitmapFactory.Options().apply { inSampleSize = sample }
    ) ?: return@runCatching null

    val rotation = runCatching {
        when (android.media.ExifInterface(java.io.ByteArrayInputStream(original))
            .getAttributeInt(android.media.ExifInterface.TAG_ORIENTATION, android.media.ExifInterface.ORIENTATION_NORMAL)) {
            android.media.ExifInterface.ORIENTATION_ROTATE_90 -> 90f
            android.media.ExifInterface.ORIENTATION_ROTATE_180 -> 180f
            android.media.ExifInterface.ORIENTATION_ROTATE_270 -> 270f
            else -> 0f
        }
    }.getOrDefault(0f)

    val longest = maxOf(decoded.width, decoded.height)
    val scale = if (longest > AVATAR_MAX_EDGE_PX) AVATAR_MAX_EDGE_PX.toFloat() / longest else 1f
    val matrix = android.graphics.Matrix().apply {
        if (scale != 1f) postScale(scale, scale)
        if (rotation != 0f) postRotate(rotation)
    }
    val finalBitmap = if (scale != 1f || rotation != 0f) {
        android.graphics.Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true)
    } else decoded

    // JPEG has no transparency; flatten onto white so a transparent PNG does not turn black.
    val flat = android.graphics.Bitmap.createBitmap(finalBitmap.width, finalBitmap.height, android.graphics.Bitmap.Config.ARGB_8888)
    android.graphics.Canvas(flat).apply {
        drawColor(android.graphics.Color.WHITE)
        drawBitmap(finalBitmap, 0f, 0f, null)
    }
    val out = java.io.ByteArrayOutputStream()
    flat.compress(android.graphics.Bitmap.CompressFormat.JPEG, AVATAR_JPEG_QUALITY, out)
    out.toByteArray().takeIf { it.isNotEmpty() }
}.getOrNull()
