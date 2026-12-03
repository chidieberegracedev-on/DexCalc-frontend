package com.example.agent.config

import com.example.BuildConfig
import java.net.URI

/**
 * Central configuration for the DexCalc AI Agent production backend integration.
 *
 * Architecture & Security Rules:
 * - Production Backend Host: `https://dexcalculator-backend.vercel.app/` (Vercel Node.js 22 + TypeScript, region dub1 Dublin)
 * - Database & Auth: Dedicated DexCalc Supabase project
 * - AI Runtime: OpenAI Responses API / backend runtime invoked exclusively by the Vercel backend
 * - CRITICAL: `OPENAI_API_KEY`, `GEMINI_API_KEY`, `SUPABASE_SECRET_KEY`, and Supabase `service_role` keys
 *   must NEVER be included in the Android application.
 */
data class AgentConfig(
    val baseUrl: String = DEFAULT_BACKEND_BASE_URL,
    val isAgentEnabled: Boolean = isValidBackendConfiguration(baseUrl),
    val supabaseUrl: String = DEFAULT_SUPABASE_URL,
    val supabaseAnonPublicKey: String = DEFAULT_SUPABASE_ANON_KEY,
    val connectTimeoutSeconds: Long = 15L,
    val readTimeoutSeconds: Long = 20L,
    val writeTimeoutSeconds: Long = 20L,
    val maxIdempotentGetRetries: Int = 2,
    val appVersionName: String = BuildConfig.VERSION_NAME,
    val appVersionCode: Int = BuildConfig.VERSION_CODE
) {
    init {
        assertNoForbiddenServerSecrets(baseUrl, "baseUrl")
        assertNoForbiddenServerSecrets(supabaseUrl, "supabaseUrl")
        assertNoForbiddenServerSecrets(supabaseAnonPublicKey, "supabaseAnonPublicKey")
    }

    /**
     * Normalized base URL guaranteed to end with `/` and have no duplicate `/api` suffix.
     */
    val normalizedBaseUrl: String
        get() = normalizeBaseUrl(baseUrl)

    /**
     * Returns true when `isAgentEnabled` is true and `normalizedBaseUrl` passes HTTPS and host validation.
     */
    val isReadyForLiveTraffic: Boolean
        get() = isAgentEnabled && isValidBackendConfiguration(normalizedBaseUrl)

    /**
     * Returns true when a valid HTTPS Supabase project URL and publishable key are configured
     * for direct client-side Supabase GoTrue token refresh.
     */
    val isSupabaseClientConfigured: Boolean
        get() = supabaseUrl.trim().startsWith("https://") &&
            !supabaseUrl.contains("pending-", ignoreCase = true) &&
            !supabaseUrl.contains("placeholder.invalid", ignoreCase = true) &&
            supabaseAnonPublicKey.isNotBlank()

    companion object {
        const val PRODUCTION_BACKEND_BASE_URL: String = "https://dexcalculator-backend.vercel.app/"

        val DEFAULT_BACKEND_BASE_URL: String = BuildConfig.DEXCALC_API_BASE_URL
            .trim()
            .takeIf { it.isNotEmpty() }
            ?: PRODUCTION_BACKEND_BASE_URL

        val DEFAULT_SUPABASE_URL: String = BuildConfig.DEXCALC_SUPABASE_URL.trim()
        val DEFAULT_SUPABASE_ANON_KEY: String = BuildConfig.DEXCALC_SUPABASE_PUBLISHABLE_KEY.trim()

        val DEFAULT_AGENT_ENABLED: Boolean = isValidBackendConfiguration(DEFAULT_BACKEND_BASE_URL)

        const val ENDPOINT_HEALTH = "api/health"
        const val ENDPOINT_SKILLS = "api/v1/agent/skills"
        const val ENDPOINT_START = "api/v1/agent/start"
        const val ENDPOINT_CONTINUE = "api/v1/agent/continue"
        const val ENDPOINT_APPROVE = "api/v1/agent/approve"
        const val ENDPOINT_CANCEL = "api/v1/agent/cancel"
        const val ENDPOINT_STATUS = "api/v1/agent/status"
        const val ENDPOINT_ATTACHMENTS_UPLOAD_URL = "api/v1/agent/attachments/upload-url"
        const val ENDPOINT_ATTACHMENTS_COMPLETE = "api/v1/agent/attachments/complete"
        const val ENDPOINT_ATTACHMENTS_RESOLVE = "api/v1/agent/attachments/resolve"
        const val ENDPOINT_ARTIFACTS_RESOLVE = "api/v1/agent/artifacts/resolve"
        const val ENDPOINT_ARTIFACTS_PREVIEW = "api/v1/agent/artifacts/preview"
        const val ENDPOINT_ARTIFACTS_RESOLVE_FILE = "api/v1/agent/artifacts/resolve-file"
        const val ENDPOINT_ARTIFACTS_LIST = "api/v1/agent/artifacts/list"
        const val ENDPOINT_ARTIFACTS_TYPED_PREVIEW = "api/v1/agent/artifacts/typed-preview"
        const val ENDPOINT_ARTIFACTS_RENAME = "api/v1/agent/artifacts/rename"
        const val ENDPOINT_ARTIFACTS_DELETE = "api/v1/agent/artifacts/delete"
        const val ENDPOINT_MEMORY = "api/v1/agent/memory"

        private val FORBIDDEN_SECRET_PATTERNS = listOf(
            "OPENAI_API_KEY",
            "GEMINI_API_KEY",
            "SUPABASE_SECRET_KEY",
            "SUPABASE_SERVICE_ROLE_KEY",
            "AIzaSy",
            "sb_secret_",
            "service_role",
            "sk-proj-",
            "sk-live-"
        )

        /**
         * Normalizes a backend base URL so it ends with `/` and strips accidental trailing `/api/` or `/api/v1/`
         * to prevent duplicated API paths when combined with Retrofit relative paths (`api/...`).
         */
        fun normalizeBaseUrl(rawUrl: String): String {
            var cleaned = rawUrl.trim()
            if (cleaned.isEmpty()) return ""
            cleaned = cleaned.trimEnd('/')
            if (cleaned.endsWith("/api/v1", ignoreCase = true)) {
                cleaned = cleaned.dropLast("/api/v1".length)
            } else if (cleaned.endsWith("/api", ignoreCase = true)) {
                cleaned = cleaned.dropLast("/api".length)
            }
            return "$cleaned/"
        }

        /**
         * Validates that [rawUrl] is a well-formed HTTPS backend URL and not an unconfigured placeholder.
         */
        fun isValidBackendConfiguration(rawUrl: String): Boolean {
            val normalized = normalizeBaseUrl(rawUrl)
            if (!normalized.startsWith("https://")) return false
            if (normalized.contains("placeholder.invalid", ignoreCase = true)) return false
            return try {
                assertNoForbiddenServerSecrets(normalized, "baseUrl")
                val uri = URI(normalized)
                val host = uri.host?.lowercase().orEmpty()
                uri.scheme.equals("https", ignoreCase = true) &&
                    host.isNotBlank() &&
                    host.contains(".") &&
                    !host.endsWith(".invalid")
            } catch (_: Exception) {
                false
            }
        }

        /**
         * Enforces that server-side secrets (OpenAI API key, Gemini API key, Supabase secret/service-role key)
         * are never transmitted from or embedded in the Android client.
         */
        fun assertNoForbiddenServerSecrets(value: String, fieldName: String = "parameter") {
            for (pattern in FORBIDDEN_SECRET_PATTERNS) {
                if (value.contains(pattern, ignoreCase = true)) {
                    throw SecurityException(
                        "Forbidden server secret pattern '$pattern' detected in Android client $fieldName. " +
                            "OpenAI, Gemini, and Supabase server secrets must remain strictly on the Vercel backend."
                    )
                }
            }
        }

        /**
         * Ensures the Supabase publishable/anon key is never confused with a user's Supabase JWT access token.
         */
        fun assertValidUserAccessToken(
            accessToken: String,
            configuredPublishableKey: String = DEFAULT_SUPABASE_ANON_KEY
        ) {
            val clean = accessToken.trim()
            assertNoForbiddenServerSecrets(clean, "Authorization Bearer token")
            if (clean.startsWith("sb_publishable_", ignoreCase = true)) {
                throw SecurityException(
                    "Supabase publishable key ('sb_publishable_*') cannot be used as a user Bearer access token."
                )
            }
            if (configuredPublishableKey.isNotBlank() && clean == configuredPublishableKey.trim()) {
                throw SecurityException(
                    "Supabase publishable/anon key must not be used in place of the authenticated user's JWT access token."
                )
            }
        }
    }
}
