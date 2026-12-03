package com.example.agent.model

import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

/**
 * Canonical account profile returned by `GET /api/v1/agent/memory?mode=profile`
 * and `POST /api/v1/agent/memory` (`update_profile`, `complete_avatar_upload`, `delete_avatar`).
 */
data class AgentAccountProfile(
    val userId: String = "",
    val email: String = "",
    val displayName: String = "",
    val preferredName: String = "",
    val signInMethod: String = "email",
    val authProviders: List<String> = emptyList(),
    val avatarUrl: String? = null,
    val googleAvatarUrl: String? = null,
    val customAvatarUrl: String? = null,
    val avatarSource: String = "none",
    val avatarPath: String? = null,
    val createdAt: String? = null,
    val updatedAt: String? = null
) {
    /**
     * Returns true when the user authenticated with Google (`signInMethod == "google"` or `"google"` in `authProviders`).
     */
    val isGoogleAccount: Boolean
        get() {
            if (signInMethod.contains("google", ignoreCase = true)) return true
            if (authProviders.any { it.contains("google", ignoreCase = true) }) return true
            return false
        }

    /**
     * Human-readable sign-in method label displayed in the Account section (`"Google"` or `"Email and password"`).
     */
    val signInMethodDisplayLabel: String
        get() = if (isGoogleAccount) "Google" else "Email and password"

    /**
     * Returns true when the user has a custom uploaded profile avatar in Supabase Storage.
     */
    val hasCustomAvatar: Boolean
        get() = avatarSource.equals("custom", ignoreCase = true) ||
            !customAvatarUrl.isNullOrBlank() ||
            !avatarPath.isNullOrBlank()

    /**
     * Resolved avatar URL where a custom uploaded avatar takes precedence over the Google avatar.
     * Returns null when the account has no custom avatar and no Google avatar (renders generic profile icon).
     */
    val effectiveAvatarUrl: String?
        get() {
            val custom = customAvatarUrl?.trim()?.takeIf { it.isNotEmpty() }
            if (custom != null) return custom
            if (avatarSource.equals("none", ignoreCase = true)) {
                return null
            }
            val primary = avatarUrl?.trim()?.takeIf { it.isNotEmpty() }
            if (primary != null) return primary
            val google = googleAvatarUrl?.trim()?.takeIf { it.isNotEmpty() }
            if (google != null) return google
            return null
        }

    /**
     * Returns the display name if non-blank, otherwise falls back to email or `"DexCalc Account"`.
     */
    val displayNameOrEmailFallback: String
        get() = displayName.trim().takeIf { it.isNotEmpty() }
            ?: email.trim().takeIf { it.isNotEmpty() }
            ?: "DexCalc Account"
}

/**
 * Signed upload reservation returned by `POST /api/v1/agent/memory` with
 * `{"action": "create_avatar_upload", "contentType": "...", "byteSize": ...}`.
 */
data class AgentAvatarUploadReservation(
    val bucket: String = "avatars",
    val path: String,
    val token: String,
    val signedUrl: String? = null,
    val contentType: String = "image/jpeg",
    val maxBytes: Long = MAX_AVATAR_BYTES
) {
    companion object {
        const val MAX_AVATAR_BYTES: Long = 5L * 1024L * 1024L
        val SUPPORTED_AVATAR_MIME_TYPES = setOf(
            "image/jpeg",
            "image/png",
            "image/webp"
        )
    }
}

/**
 * User AI memory settings returned by `GET /api/v1/agent/memory?mode=settings`
 * and `POST /api/v1/agent/memory` (`set_enabled`, `set_incognito`).
 *
 * CRITICAL: Never assume `enabled` is false unless returned by the backend.
 */
data class AgentMemorySettings(
    val enabled: Boolean,
    val paused: Boolean = !enabled,
    val consentAccepted: Boolean = enabled,
    val consentRecordedAt: String? = null,
    val incognito: Boolean = false,
    val memoryCount: Int = 0,
    val updatedAt: String? = null
) {
    val statusDisplayLabel: String
        get() = if (enabled) "Enabled" else "Paused"
}

/**
 * Structured section inside "What DexCalc knows about you" (`GET /api/v1/agent/memory?mode=summary`).
 */
data class AgentMemorySummarySection(
    val title: String,
    val items: List<String>
)

/**
 * AI summary of what DexCalc knows about the user (`GET /api/v1/agent/memory?mode=summary`).
 */
data class AgentMemorySummary(
    val summary: String = "",
    val sections: List<AgentMemorySummarySection> = emptyList(),
    val memoryCount: Int = 0,
    val updatedAt: String? = null,
    val memoryEnabled: Boolean? = null
) {
    val isEmpty: Boolean
        get() = summary.isBlank() && sections.all { it.items.isEmpty() }
}

/**
 * Individual saved memory record returned by `GET /api/v1/agent/memory?mode=list` or `?mode=history`.
 */
data class AgentMemoryItem(
    val id: String,
    val content: String,
    val category: String? = null,
    val source: String? = null,
    val createdAt: String? = null,
    val updatedAt: String? = null
)

/**
 * Paginated or filtered list of saved memories returned by `GET /api/v1/agent/memory?mode=list`.
 */
data class AgentMemoryListResult(
    val items: List<AgentMemoryItem> = emptyList(),
    val totalCount: Int = items.size,
    val nextCursor: String? = null,
    val hasMore: Boolean = false
)

/**
 * Exported memory payload returned by `GET /api/v1/agent/memory?mode=export`.
 */
data class AgentMemoryExportData(
    val rawJson: String,
    val exportedAt: String? = null,
    val memoryCount: Int = 0
)

/**
 * Defensive JSON parsers and request builders for `/api/v1/agent/memory`.
 * Supports both direct top-level fields and nested `profile`, `settings`, `summary`, `upload`, `data`,
 * `memories`, or `items` envelopes from the deployed Vercel backend.
 */
object AgentAccountMemoryJsonParser {

    private fun JSONObject.optNonBlankString(vararg keys: String): String? {
        for (key in keys) {
            if (!has(key) || isNull(key)) continue
            val raw = optString(key, "").trim()
            if (raw.isNotEmpty() && !raw.equals("null", ignoreCase = true)) {
                return raw
            }
        }
        return null
    }

    private fun JSONObject.optBooleanOrNull(vararg keys: String): Boolean? {
        for (key in keys) {
            if (!has(key) || isNull(key)) continue
            val raw = opt(key)
            when (raw) {
                is Boolean -> return raw
                is Number -> return raw.toInt() != 0
                is String -> {
                    val trimmed = raw.trim().lowercase(Locale.US)
                    if (trimmed == "true" || trimmed == "1" || trimmed == "enabled" || trimmed == "active" || trimmed == "on") return true
                    if (trimmed == "false" || trimmed == "0" || trimmed == "paused" || trimmed == "disabled" || trimmed == "off") return false
                }
            }
        }
        return null
    }

    private fun JSONObject.optIntOrDefault(default: Int, vararg keys: String): Int {
        for (key in keys) {
            if (!has(key) || isNull(key)) continue
            val raw = opt(key)
            when (raw) {
                is Number -> return raw.toInt()
                is String -> raw.trim().toIntOrNull()?.let { return it }
            }
        }
        return default
    }

    private fun JSONObject.optLongOrDefault(default: Long, vararg keys: String): Long {
        for (key in keys) {
            if (!has(key) || isNull(key)) continue
            val raw = opt(key)
            when (raw) {
                is Number -> return raw.toLong()
                is String -> raw.trim().toLongOrNull()?.let { return it }
            }
        }
        return default
    }

    private fun unwrapObject(root: JSONObject, vararg wrapperKeys: String): JSONObject {
        for (key in wrapperKeys) {
            val child = root.optJSONObject(key)
            if (child != null) return child
        }
        val dataObj = root.optJSONObject("data")
        if (dataObj != null) {
            for (key in wrapperKeys) {
                val grandChild = dataObj.optJSONObject(key)
                if (grandChild != null) return grandChild
            }
            return dataObj
        }
        return root
    }

    fun parseProfile(
        rawJson: String,
        fallbackUserId: String = "",
        fallbackEmail: String = "",
        fallbackDisplayName: String = ""
    ): AgentAccountProfile {
        val root = runCatching { JSONObject(rawJson) }.getOrNull() ?: JSONObject()
        val obj = unwrapObject(root, "profile", "account", "user")

        val providers = mutableListOf<String>()
        val providersArr = obj.optJSONArray("authProviders")
            ?: obj.optJSONArray("providers")
            ?: root.optJSONArray("authProviders")
            ?: root.optJSONArray("providers")
        if (providersArr != null) {
            for (i in 0 until providersArr.length()) {
                val p = providersArr.optString(i, "").trim()
                if (p.isNotEmpty()) providers.add(p)
            }
        }

        val rawSignInMethod = obj.optNonBlankString("signInMethod", "sign_in_method", "authProvider", "provider", "authMethod")
            ?: root.optNonBlankString("signInMethod", "sign_in_method", "authProvider", "provider")
            ?: providers.firstOrNull { it.contains("google", ignoreCase = true) }
            ?: providers.firstOrNull()
            ?: "email"

        val customAvatarUrl = obj.optNonBlankString("customAvatarUrl", "custom_avatar_url")
            ?: root.optNonBlankString("customAvatarUrl", "custom_avatar_url")
        val googleAvatarUrl = obj.optNonBlankString("googleAvatarUrl", "google_avatar_url", "providerAvatarUrl", "oauthAvatarUrl")
            ?: root.optNonBlankString("googleAvatarUrl", "google_avatar_url", "providerAvatarUrl")
        val avatarUrl = obj.optNonBlankString("avatarUrl", "avatar_url", "picture", "photoUrl")
            ?: root.optNonBlankString("avatarUrl", "avatar_url", "picture", "photoUrl")
        val avatarPath = obj.optNonBlankString("avatarPath", "avatar_path", "customAvatarPath")
            ?: root.optNonBlankString("avatarPath", "avatar_path")

        val rawAvatarSource = obj.optNonBlankString("avatarSource", "avatar_source")
            ?: root.optNonBlankString("avatarSource", "avatar_source")
            ?: when {
                !customAvatarUrl.isNullOrBlank() || !avatarPath.isNullOrBlank() -> "custom"
                !avatarUrl.isNullOrBlank() && rawSignInMethod.contains("google", ignoreCase = true) -> "google"
                !avatarUrl.isNullOrBlank() -> "custom"
                !googleAvatarUrl.isNullOrBlank() -> "google"
                else -> "none"
            }

        val userId = obj.optNonBlankString("userId", "user_id", "id")
            ?: root.optNonBlankString("userId", "user_id", "id")
            ?: fallbackUserId

        val email = obj.optNonBlankString("email")
            ?: root.optNonBlankString("email")
            ?: fallbackEmail

        val hasExplicitDisplayName = obj.has("displayName") || obj.has("display_name") || obj.has("name") || obj.has("fullName")
        val displayName = if (hasExplicitDisplayName) {
            obj.optNonBlankString("displayName", "display_name", "name", "fullName").orEmpty()
        } else {
            obj.optNonBlankString("displayName", "display_name", "name", "fullName")
                ?: root.optNonBlankString("displayName", "display_name", "name")
                ?: fallbackDisplayName
        }

        val preferredName = obj.optNonBlankString("preferredName", "preferred_name", "nickname", "aiPreferredName", "callMe")
            ?: root.optNonBlankString("preferredName", "preferred_name", "nickname")
            ?: ""

        return AgentAccountProfile(
            userId = userId,
            email = email,
            displayName = displayName,
            preferredName = preferredName,
            signInMethod = rawSignInMethod,
            authProviders = if (providers.isNotEmpty()) providers else listOf(rawSignInMethod),
            avatarUrl = avatarUrl,
            googleAvatarUrl = googleAvatarUrl,
            customAvatarUrl = customAvatarUrl,
            avatarSource = rawAvatarSource,
            avatarPath = avatarPath,
            createdAt = obj.optNonBlankString("createdAt", "created_at") ?: root.optNonBlankString("createdAt", "created_at"),
            updatedAt = obj.optNonBlankString("updatedAt", "updated_at") ?: root.optNonBlankString("updatedAt", "updated_at")
        )
    }

    fun parseAvatarUploadReservation(
        rawJson: String,
        requestedContentType: String
    ): AgentAvatarUploadReservation {
        val root = runCatching { JSONObject(rawJson) }.getOrNull() ?: JSONObject()
        val obj = unwrapObject(root, "upload", "avatarUpload", "reservation")

        val bucket = obj.optNonBlankString("bucket", "bucketId", "bucket_id")
            ?: root.optNonBlankString("bucket", "bucketId")
            ?: "avatars"
        val path = obj.optNonBlankString("path", "objectPath", "storagePath", "filePath", "key")
            ?: root.optNonBlankString("path", "objectPath", "storagePath", "key")
            ?: ""
        val token = obj.optNonBlankString("token", "uploadToken", "signedToken")
            ?: root.optNonBlankString("token", "uploadToken")
            ?: ""
        val signedUrl = obj.optNonBlankString("signedUrl", "signed_url", "uploadUrl", "upload_url", "url")
            ?: root.optNonBlankString("signedUrl", "signed_url", "uploadUrl", "upload_url", "url")
        val contentType = obj.optNonBlankString("contentType", "content_type", "mimeType")
            ?: root.optNonBlankString("contentType", "content_type")
            ?: requestedContentType
        val maxBytes = obj.optLongOrDefault(
            AgentAvatarUploadReservation.MAX_AVATAR_BYTES,
            "maxBytes",
            "max_bytes",
            "maxSizeBytes"
        )

        return AgentAvatarUploadReservation(
            bucket = bucket,
            path = path,
            token = token,
            signedUrl = signedUrl,
            contentType = contentType,
            maxBytes = maxBytes
        )
    }

    fun parseMemorySettings(rawJson: String): AgentMemorySettings {
        val root = runCatching { JSONObject(rawJson) }.getOrNull() ?: JSONObject()
        val obj = unwrapObject(root, "settings", "memorySettings", "preferences")

        val explicitStatus = obj.optNonBlankString("status", "state", "memoryStatus")
            ?: root.optNonBlankString("status", "state", "memoryStatus")
        val explicitPaused = obj.optBooleanOrNull("paused", "isPaused", "memoryPaused")
            ?: root.optBooleanOrNull("paused", "isPaused", "memoryPaused")
        val explicitEnabled = obj.optBooleanOrNull("enabled", "memoryEnabled", "isEnabled", "active")
            ?: root.optBooleanOrNull("enabled", "memoryEnabled", "isEnabled", "active")

        val resolvedEnabled = when {
            explicitEnabled != null -> explicitEnabled
            explicitPaused != null -> !explicitPaused
            explicitStatus != null -> explicitStatus.equals("enabled", ignoreCase = true) ||
                explicitStatus.equals("active", ignoreCase = true) ||
                explicitStatus.equals("on", ignoreCase = true)
            else -> false
        }

        val resolvedPaused = explicitPaused ?: !resolvedEnabled
        val consentRecordedAt = obj.optNonBlankString("consentRecordedAt", "consent_recorded_at", "consentedAt", "consentTimestamp")
            ?: root.optNonBlankString("consentRecordedAt", "consent_recorded_at", "consentedAt")
        val explicitConsent = obj.optBooleanOrNull("consentAccepted", "consent_accepted", "consentGiven", "hasConsent", "consented")
            ?: root.optBooleanOrNull("consentAccepted", "consent_accepted", "consentGiven", "hasConsent", "consented")
        val resolvedConsent = explicitConsent ?: (!consentRecordedAt.isNullOrBlank() || resolvedEnabled)

        val incognito = obj.optBooleanOrNull("incognito", "incognitoMode", "isIncognito")
            ?: root.optBooleanOrNull("incognito", "incognitoMode", "isIncognito")
            ?: false

        val memoryCount = obj.optIntOrDefault(
            root.optIntOrDefault(0, "memoryCount", "memory_count", "totalMemories", "count"),
            "memoryCount",
            "memory_count",
            "totalMemories",
            "count"
        )

        val updatedAt = obj.optNonBlankString("updatedAt", "updated_at", "lastUpdatedAt")
            ?: root.optNonBlankString("updatedAt", "updated_at")

        return AgentMemorySettings(
            enabled = resolvedEnabled,
            paused = resolvedPaused,
            consentAccepted = resolvedConsent,
            consentRecordedAt = consentRecordedAt,
            incognito = incognito,
            memoryCount = memoryCount,
            updatedAt = updatedAt
        )
    }

    fun parseMemorySummary(rawJson: String): AgentMemorySummary {
        val root = runCatching { JSONObject(rawJson) }.getOrNull() ?: JSONObject()
        val summaryField = root.opt("summary")
        val obj = when (summaryField) {
            is JSONObject -> summaryField
            else -> unwrapObject(root, "data", "memorySummary")
        }

        val directSummaryText = when (summaryField) {
            is String -> summaryField.trim().takeIf { !it.equals("null", ignoreCase = true) }.orEmpty()
            else -> obj.optNonBlankString("summary", "text", "content", "overview", "markdown", "description")
                ?: root.optNonBlankString("text", "content", "overview", "markdown")
                ?: ""
        }

        val sections = mutableListOf<AgentMemorySummarySection>()
        val sectionsArr = obj.optJSONArray("sections")
            ?: root.optJSONArray("sections")
            ?: obj.optJSONArray("categories")
            ?: root.optJSONArray("categories")
        if (sectionsArr != null) {
            for (i in 0 until sectionsArr.length()) {
                val secObj = sectionsArr.optJSONObject(i) ?: continue
                val title = secObj.optNonBlankString("title", "heading", "category", "label", "name") ?: "Details"
                val items = mutableListOf<String>()
                val itemsArr = secObj.optJSONArray("items")
                    ?: secObj.optJSONArray("facts")
                    ?: secObj.optJSONArray("memories")
                    ?: secObj.optJSONArray("points")
                    ?: secObj.optJSONArray("bullets")
                if (itemsArr != null) {
                    for (j in 0 until itemsArr.length()) {
                        val el = itemsArr.opt(j)
                        val text = when (el) {
                            is String -> el.trim()
                            is JSONObject -> el.optNonBlankString("content", "text", "memory", "fact", "summary").orEmpty()
                            else -> ""
                        }
                        if (text.isNotEmpty()) items.add(text)
                    }
                } else {
                    val bodyText = secObj.optNonBlankString("content", "text", "summary", "body")
                    if (!bodyText.isNullOrBlank()) {
                        items.add(bodyText)
                    }
                }
                if (items.isNotEmpty()) {
                    sections.add(AgentMemorySummarySection(title = title, items = items))
                }
            }
        }

        // Also check if top-level or nested `highlights` / `facts` / `bullets` array is present
        if (sections.isEmpty()) {
            val bulletsArr = obj.optJSONArray("highlights")
                ?: obj.optJSONArray("facts")
                ?: obj.optJSONArray("bullets")
                ?: root.optJSONArray("highlights")
                ?: root.optJSONArray("facts")
                ?: root.optJSONArray("bullets")
            if (bulletsArr != null && bulletsArr.length() > 0) {
                val items = mutableListOf<String>()
                for (i in 0 until bulletsArr.length()) {
                    val el = bulletsArr.opt(i)
                    val text = when (el) {
                        is String -> el.trim()
                        is JSONObject -> el.optNonBlankString("content", "text", "memory", "fact").orEmpty()
                        else -> ""
                    }
                    if (text.isNotEmpty()) items.add(text)
                }
                if (items.isNotEmpty()) {
                    sections.add(AgentMemorySummarySection(title = "Key context", items = items))
                }
            }
        }

        val memoryCount = obj.optIntOrDefault(
            root.optIntOrDefault(
                sections.sumOf { it.items.size },
                "memoryCount",
                "memory_count",
                "totalMemories",
                "count"
            ),
            "memoryCount",
            "memory_count",
            "totalMemories",
            "count"
        )

        val updatedAt = obj.optNonBlankString("updatedAt", "updated_at", "lastUpdatedAt", "generatedAt", "lastGeneratedAt")
            ?: root.optNonBlankString("updatedAt", "updated_at", "lastUpdatedAt", "generatedAt")

        val memoryEnabled = obj.optBooleanOrNull("enabled", "memoryEnabled")
            ?: root.optBooleanOrNull("enabled", "memoryEnabled")

        return AgentMemorySummary(
            summary = directSummaryText,
            sections = sections,
            memoryCount = memoryCount,
            updatedAt = updatedAt,
            memoryEnabled = memoryEnabled
        )
    }

    fun parseMemoryItem(obj: JSONObject, fallbackIndex: Int = 0): AgentMemoryItem? {
        val content = obj.optNonBlankString(
            "content",
            "memory",
            "text",
            "fact",
            "value",
            "summary",
            "title",
            "description"
        ) ?: return null
        val id = obj.optNonBlankString("id", "memoryId", "memory_id", "key")
            ?: "mem_${fallbackIndex}_${content.hashCode()}"
        val category = obj.optNonBlankString("category", "type", "topic", "tag", "kind")
        val source = obj.optNonBlankString("source", "origin")
        val createdAt = obj.optNonBlankString("createdAt", "created_at", "timestamp")
        val updatedAt = obj.optNonBlankString("updatedAt", "updated_at")
        return AgentMemoryItem(
            id = id,
            content = content,
            category = category,
            source = source,
            createdAt = createdAt,
            updatedAt = updatedAt
        )
    }

    fun parseMemoryList(rawJson: String): AgentMemoryListResult {
        val trimmed = rawJson.trim()
        if (trimmed.startsWith("[")) {
            val arr = runCatching { JSONArray(trimmed) }.getOrNull() ?: JSONArray()
            val items = mutableListOf<AgentMemoryItem>()
            for (i in 0 until arr.length()) {
                val itemObj = arr.optJSONObject(i)
                if (itemObj != null) {
                    parseMemoryItem(itemObj, i)?.let { items.add(it) }
                } else {
                    val str = arr.optString(i, "").trim()
                    if (str.isNotEmpty()) {
                        items.add(AgentMemoryItem(id = "mem_$i", content = str))
                    }
                }
            }
            return AgentMemoryListResult(items = items, totalCount = items.size)
        }

        val root = runCatching { JSONObject(trimmed) }.getOrNull() ?: JSONObject()
        val dataObj = root.optJSONObject("data") ?: root
        val arr = dataObj.optJSONArray("memories")
            ?: dataObj.optJSONArray("items")
            ?: dataObj.optJSONArray("history")
            ?: dataObj.optJSONArray("results")
            ?: root.optJSONArray("memories")
            ?: root.optJSONArray("items")
            ?: root.optJSONArray("history")
            ?: root.optJSONArray("results")
            ?: JSONArray()

        val items = mutableListOf<AgentMemoryItem>()
        for (i in 0 until arr.length()) {
            val itemObj = arr.optJSONObject(i)
            if (itemObj != null) {
                parseMemoryItem(itemObj, i)?.let { items.add(it) }
            } else {
                val str = arr.optString(i, "").trim()
                if (str.isNotEmpty()) {
                    items.add(AgentMemoryItem(id = "mem_$i", content = str))
                }
            }
        }

        val totalCount = dataObj.optIntOrDefault(
            root.optIntOrDefault(items.size, "totalCount", "total", "count", "memoryCount"),
            "totalCount",
            "total",
            "count",
            "memoryCount"
        )
        val nextCursor = dataObj.optNonBlankString("nextCursor", "next_cursor", "cursor")
            ?: root.optNonBlankString("nextCursor", "next_cursor", "cursor")
        val hasMore = dataObj.optBooleanOrNull("hasMore", "has_more")
            ?: root.optBooleanOrNull("hasMore", "has_more")
            ?: (nextCursor != null)

        return AgentMemoryListResult(
            items = items,
            totalCount = maxOf(totalCount, items.size),
            nextCursor = nextCursor,
            hasMore = hasMore
        )
    }

    fun parseSingleSavedMemory(rawJson: String, fallbackContent: String, fallbackCategory: String? = null): AgentMemoryItem {
        val root = runCatching { JSONObject(rawJson) }.getOrNull() ?: JSONObject()
        val itemObj = root.optJSONObject("memory")
            ?: root.optJSONObject("item")
            ?: root.optJSONObject("data")
            ?: root
        return parseMemoryItem(itemObj, 0) ?: AgentMemoryItem(
            id = itemObj.optNonBlankString("id", "memoryId", "memory_id") ?: "mem_${System.currentTimeMillis()}",
            content = fallbackContent,
            category = fallbackCategory
        )
    }

    fun parseMemoryExport(rawJson: String): AgentMemoryExportData {
        val root = runCatching { JSONObject(rawJson) }.getOrNull()
        if (root == null) {
            return AgentMemoryExportData(rawJson = rawJson)
        }
        val prettyJson = runCatching { root.toString(2) }.getOrDefault(rawJson)
        val exportedAt = root.optNonBlankString("exportedAt", "exported_at", "timestamp", "serverTime")
            ?: root.optJSONObject("data")?.optNonBlankString("exportedAt", "exported_at")
        val listResult = parseMemoryList(rawJson)
        return AgentMemoryExportData(
            rawJson = prettyJson,
            exportedAt = exportedAt,
            memoryCount = listResult.totalCount
        )
    }
}
