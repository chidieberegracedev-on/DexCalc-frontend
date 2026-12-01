package com.example.agent.auth

import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import com.example.agent.config.AgentConfig
import com.squareup.moshi.JsonClass
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

/**
 * Represents the current authentication state for DexCalc Agent & Onboarding.
 * Note: Core offline calculators, plans, and schedules remain local-first.
 */
sealed class AgentAuthSessionState {
    object Unauthenticated : AgentAuthSessionState()

    data class GuestSession(
        val guestSessionId: String,
        val accessToken: String,
        val expiresAtEpochMillis: Long
    ) : AgentAuthSessionState()

    data class AuthenticatedUser(
        val userId: String,
        val email: String?,
        val accessToken: String,
        val refreshToken: String?,
        val expiresAtEpochMillis: Long,
        val displayName: String? = null
    ) : AgentAuthSessionState()

    data class Expired(
        val previousUserId: String?,
        val reason: String = "Session token expired"
    ) : AgentAuthSessionState()
}

@JsonClass(generateAdapter = true)
data class SupabaseGoTrueUser(
    val id: String = "",
    val email: String? = null,
    val email_confirmed_at: String? = null,
    val confirmation_sent_at: String? = null,
    val user_metadata: Map<String, Any?>? = null,
    val identities: List<Map<String, Any?>>? = null
) {
    fun extractDisplayName(): String? {
        val meta = user_metadata ?: return null
        val raw = (meta["display_name"] as? String)
            ?: (meta["full_name"] as? String)
            ?: (meta["name"] as? String)
        return raw?.trim()?.takeIf { it.isNotEmpty() }?.take(80)
    }
}

@JsonClass(generateAdapter = true)
data class SupabaseGoTrueTokenResponse(
    val access_token: String? = null,
    val refresh_token: String? = null,
    val expires_in: Long? = null,
    val expires_at: Long? = null,
    val token_type: String? = null,
    val user: SupabaseGoTrueUser? = null,
    // Fields when /auth/v1/signup returns a User object directly (autoconfirm = false)
    val id: String? = null,
    val email: String? = null,
    val confirmation_sent_at: String? = null,
    val user_metadata: Map<String, Any?>? = null,
    val identities: List<Map<String, Any?>>? = null
)

@JsonClass(generateAdapter = true)
data class SupabaseAuthSettings(
    val external: Map<String, Boolean> = emptyMap(),
    val disable_signup: Boolean = false,
    val mailer_autoconfirm: Boolean = false,
    val phone_autoconfirm: Boolean = false,
    val sms_provider: String? = null
) {
    val isGoogleEnabled: Boolean
        get() = external["google"] == true
}

sealed class SupabaseSignUpResult {
    data class SessionEstablished(
        val session: AgentAuthSessionState.AuthenticatedUser
    ) : SupabaseSignUpResult()

    data class ConfirmationRequired(
        val email: String,
        val userId: String?,
        val displayName: String?
    ) : SupabaseSignUpResult()
}

class SupabaseAuthException(
    val statusCode: Int,
    val errorCode: String?,
    val userMessage: String,
    val rawMessage: String = userMessage,
    val isEmailNotConfirmed: Boolean = false,
    val isInvalidCredentials: Boolean = false,
    val isUserAlreadyExists: Boolean = false,
    val isInvalidOtp: Boolean = false,
    val isRateLimited: Boolean = false,
    val isProviderDisabled: Boolean = false,
    val isNetworkError: Boolean = false,
    cause: Throwable? = null
) : IllegalStateException(userMessage, cause)

/**
 * Abstraction for providing Supabase/backend Bearer tokens to [com.example.agent.network.AgentApiClient].
 */
interface AgentSessionTokenProvider {
    val sessionState: StateFlow<AgentAuthSessionState>

    /**
     * Restores any previously persisted Supabase session at startup.
     */
    fun restorePersistedSession(): AgentAuthSessionState

    /**
     * Returns a valid Bearer token if available and not expired, or null if unauthenticated/expired.
     */
    suspend fun getValidBearerToken(nowEpochMillis: Long = System.currentTimeMillis()): String?

    /**
     * Attempts to refresh an expired session token. Returns the new access token if successful, or null.
     */
    suspend fun refreshSessionToken(): String?

    /**
     * Marks the current session as expired (e.g. upon receiving HTTP 401 from the backend).
     */
    fun markSessionExpired(reason: String = "Backend returned HTTP 401 Unauthorized")

    /**
     * Clears the current session state.
     */
    fun clearSession()
}

/**
 * Configurable [AgentSessionTokenProvider] supporting:
 * - Startup session restoration from SharedPreferences (`dexcalc_supabase_auth_prefs`)
 * - Supabase GoTrue token refresh (`POST {supabaseUrl}/auth/v1/token?grant_type=refresh_token`)
 * - Supabase GoTrue email/password sign-up (`POST {supabaseUrl}/auth/v1/signup`)
 * - Supabase GoTrue email/password sign-in (`POST {supabaseUrl}/auth/v1/token?grant_type=password`)
 * - Supabase GoTrue 6-digit OTP verification (`POST {supabaseUrl}/auth/v1/verify`) for signup & recovery
 * - Supabase GoTrue OTP resend (`POST {supabaseUrl}/auth/v1/resend` and `/auth/v1/recover`)
 * - Supabase GoTrue password update (`PUT {supabaseUrl}/auth/v1/user`)
 * - Supabase GoTrue Google OAuth URL construction & deep-link callback token extraction
 * - Strict verification that the Supabase publishable key is never used as a user JWT access token
 */
class ConfigurableAgentSessionTokenProvider(
    initialState: AgentAuthSessionState = AgentAuthSessionState.Unauthenticated,
    private val context: Context? = null,
    private val config: AgentConfig = AgentConfig(),
    private val tokenRefreshCallback: (suspend (refreshToken: String?) -> AgentAuthSessionState?)? = null
) : AgentSessionTokenProvider {

    companion object {
        const val PREFS_NAME = "dexcalc_supabase_auth_prefs"
        private const val KEY_SESSION_TYPE = "session_type"
        private const val KEY_USER_ID = "user_id"
        private const val KEY_EMAIL = "email"
        private const val KEY_DISPLAY_NAME = "display_name"
        private const val KEY_ACCESS_TOKEN = "access_token"
        private const val KEY_REFRESH_TOKEN = "refresh_token"
        private const val KEY_EXPIRES_AT = "expires_at_epoch_millis"
        private const val KEY_PENDING_DISPLAY_NAME = "pending_signup_display_name"
        private const val KEY_PENDING_EMAIL = "pending_signup_email"

        /** Exact Supabase GoTrue OTP type constant for signup email confirmation. */
        const val OTP_TYPE_SIGNUP = "signup"

        /** Exact Supabase GoTrue OTP type constant for password recovery OTP verification. */
        const val OTP_TYPE_RECOVERY = "recovery"

        /** Registered deep-link callback URI for Supabase OAuth flows. */
        const val OAUTH_CALLBACK_URI = "dexcalc://auth/callback"
    }

    private val prefs: SharedPreferences? = context?.applicationContext?.getSharedPreferences(
        PREFS_NAME,
        Context.MODE_PRIVATE
    )

    internal val moshi: Moshi by lazy {
        Moshi.Builder()
            .addLast(KotlinJsonAdapterFactory())
            .build()
    }

    internal val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(config.connectTimeoutSeconds, TimeUnit.SECONDS)
            .readTimeout(config.readTimeoutSeconds, TimeUnit.SECONDS)
            .writeTimeout(config.writeTimeoutSeconds, TimeUnit.SECONDS)
            .build()
    }

    private val _sessionState = MutableStateFlow(initialState)
    override val sessionState: StateFlow<AgentAuthSessionState> = _sessionState.asStateFlow()

    /**
     * Holds a short-lived recovery access token after a recovery OTP is verified (`type = "recovery"`),
     * used exclusively to authorize `PUT /auth/v1/user` on the New Password screen before signing out.
     */
    @Volatile
    private var pendingRecoveryAccessToken: String? = null

    init {
        if (initialState is AgentAuthSessionState.Unauthenticated && prefs != null) {
            restorePersistedSession()
        } else if (initialState !is AgentAuthSessionState.Unauthenticated) {
            validateAndPersistSession(initialState)
        }
    }

    override fun restorePersistedSession(): AgentAuthSessionState {
        val storage = prefs ?: return _sessionState.value
        val type = storage.getString(KEY_SESSION_TYPE, null) ?: return _sessionState.value
        val accessToken = storage.getString(KEY_ACCESS_TOKEN, null).orEmpty()
        val expiresAt = storage.getLong(KEY_EXPIRES_AT, 0L)

        val restored: AgentAuthSessionState = when (type) {
            "authenticated_user" -> {
                val userId = storage.getString(KEY_USER_ID, null).orEmpty()
                val email = storage.getString(KEY_EMAIL, null)
                val displayName = storage.getString(KEY_DISPLAY_NAME, null)
                val refreshToken = storage.getString(KEY_REFRESH_TOKEN, null)
                if (userId.isNotBlank() && accessToken.isNotBlank()) {
                    val isValid = runCatching {
                        AgentConfig.assertValidUserAccessToken(accessToken, config.supabaseAnonPublicKey)
                    }.isSuccess
                    if (isValid) {
                        AgentAuthSessionState.AuthenticatedUser(
                            userId = userId,
                            email = email,
                            accessToken = accessToken,
                            refreshToken = refreshToken,
                            expiresAtEpochMillis = expiresAt,
                            displayName = displayName
                        )
                    } else {
                        AgentAuthSessionState.Unauthenticated
                    }
                } else {
                    AgentAuthSessionState.Unauthenticated
                }
            }
            "guest_session" -> {
                val guestId = storage.getString(KEY_USER_ID, null).orEmpty()
                if (guestId.isNotBlank() && accessToken.isNotBlank()) {
                    val isValid = runCatching {
                        AgentConfig.assertValidUserAccessToken(accessToken, config.supabaseAnonPublicKey)
                    }.isSuccess
                    if (isValid) {
                        AgentAuthSessionState.GuestSession(
                            guestSessionId = guestId,
                            accessToken = accessToken,
                            expiresAtEpochMillis = expiresAt
                        )
                    } else {
                        AgentAuthSessionState.Unauthenticated
                    }
                } else {
                    AgentAuthSessionState.Unauthenticated
                }
            }
            "expired" -> {
                val prevUserId = storage.getString(KEY_USER_ID, null)
                AgentAuthSessionState.Expired(
                    previousUserId = prevUserId,
                    reason = "Restored expired session"
                )
            }
            else -> AgentAuthSessionState.Unauthenticated
        }

        _sessionState.value = restored
        return restored
    }

    /**
     * Updates the current session (e.g. after Supabase sign-in or session restoration) and persists it.
     */
    fun updateSession(newState: AgentAuthSessionState) {
        validateAndPersistSession(newState)
        _sessionState.value = newState
    }

    fun savePendingSignupDisplayName(email: String, displayName: String) {
        val cleanName = displayName.trim().take(80)
        prefs?.edit()
            ?.putString(KEY_PENDING_EMAIL, email.trim().lowercase())
            ?.putString(KEY_PENDING_DISPLAY_NAME, cleanName)
            ?.apply()
    }

    fun getPendingSignupDisplayName(email: String? = null): String? {
        val savedName = prefs?.getString(KEY_PENDING_DISPLAY_NAME, null)?.trim()?.takeIf { it.isNotEmpty() }
        if (savedName != null) {
            val savedEmail = prefs?.getString(KEY_PENDING_EMAIL, null)
            if (email == null || savedEmail == null || savedEmail.equals(email.trim(), ignoreCase = true)) {
                return savedName
            }
        }
        return (_sessionState.value as? AgentAuthSessionState.AuthenticatedUser)?.displayName
    }

    private fun validateAndPersistSession(state: AgentAuthSessionState) {
        when (state) {
            is AgentAuthSessionState.AuthenticatedUser -> {
                AgentConfig.assertValidUserAccessToken(state.accessToken, config.supabaseAnonPublicKey)
                prefs?.edit()
                    ?.putString(KEY_SESSION_TYPE, "authenticated_user")
                    ?.putString(KEY_USER_ID, state.userId)
                    ?.putString(KEY_EMAIL, state.email)
                    ?.putString(KEY_DISPLAY_NAME, state.displayName)
                    ?.putString(KEY_ACCESS_TOKEN, state.accessToken)
                    ?.putString(KEY_REFRESH_TOKEN, state.refreshToken)
                    ?.putLong(KEY_EXPIRES_AT, state.expiresAtEpochMillis)
                    ?.apply()
            }
            is AgentAuthSessionState.GuestSession -> {
                AgentConfig.assertValidUserAccessToken(state.accessToken, config.supabaseAnonPublicKey)
                prefs?.edit()
                    ?.putString(KEY_SESSION_TYPE, "guest_session")
                    ?.putString(KEY_USER_ID, state.guestSessionId)
                    ?.remove(KEY_EMAIL)
                    ?.remove(KEY_DISPLAY_NAME)
                    ?.putString(KEY_ACCESS_TOKEN, state.accessToken)
                    ?.remove(KEY_REFRESH_TOKEN)
                    ?.putLong(KEY_EXPIRES_AT, state.expiresAtEpochMillis)
                    ?.apply()
            }
            is AgentAuthSessionState.Expired -> {
                prefs?.edit()
                    ?.putString(KEY_SESSION_TYPE, "expired")
                    ?.putString(KEY_USER_ID, state.previousUserId)
                    ?.remove(KEY_ACCESS_TOKEN)
                    ?.apply()
            }
            is AgentAuthSessionState.Unauthenticated -> {
                prefs?.edit()?.clear()?.apply()
            }
        }
    }

    override suspend fun getValidBearerToken(nowEpochMillis: Long): String? {
        return when (val current = _sessionState.value) {
            is AgentAuthSessionState.Unauthenticated -> null
            is AgentAuthSessionState.Expired -> refreshSessionToken()
            is AgentAuthSessionState.GuestSession -> {
                if (current.expiresAtEpochMillis <= nowEpochMillis) {
                    refreshSessionToken()
                } else {
                    val token = current.accessToken.takeIf { it.isNotBlank() } ?: return null
                    AgentConfig.assertValidUserAccessToken(token, config.supabaseAnonPublicKey)
                    token
                }
            }
            is AgentAuthSessionState.AuthenticatedUser -> {
                if (current.expiresAtEpochMillis <= nowEpochMillis) {
                    refreshSessionToken()
                } else {
                    val token = current.accessToken.takeIf { it.isNotBlank() } ?: return null
                    AgentConfig.assertValidUserAccessToken(token, config.supabaseAnonPublicKey)
                    token
                }
            }
        }
    }

    override suspend fun refreshSessionToken(): String? {
        val current = _sessionState.value
        val refreshToken = (current as? AgentAuthSessionState.AuthenticatedUser)?.refreshToken
            ?: prefs?.getString(KEY_REFRESH_TOKEN, null)
        val previousUserId = (current as? AgentAuthSessionState.AuthenticatedUser)?.userId
            ?: prefs?.getString(KEY_USER_ID, null)

        // 1. Custom callback override (used by tests or custom auth flow)
        val callback = tokenRefreshCallback
        if (callback != null) {
            val refreshed = runCatching { callback(refreshToken) }.getOrNull()
            if (refreshed != null) {
                updateSession(refreshed)
                return when (refreshed) {
                    is AgentAuthSessionState.AuthenticatedUser -> refreshed.accessToken
                    is AgentAuthSessionState.GuestSession -> refreshed.accessToken
                    else -> null
                }
            }
        }

        // 2. Supabase GoTrue REST refresh when Supabase URL + publishable key and refresh_token are available
        if (!refreshToken.isNullOrBlank() && config.isSupabaseClientConfigured) {
            val refreshedViaSupabase = refreshViaSupabaseGoTrue(refreshToken, previousUserId)
            if (refreshedViaSupabase != null) {
                updateSession(refreshedViaSupabase)
                return refreshedViaSupabase.accessToken
            }
        }

        val expiredState = AgentAuthSessionState.Expired(
            previousUserId = previousUserId,
            reason = "Session expired and could not be refreshed"
        )
        validateAndPersistSession(expiredState)
        _sessionState.value = expiredState
        return null
    }

    /**
     * Fetches the live Supabase Auth settings (`/auth/v1/settings`) to inspect enabled providers and confirmation settings.
     */
    suspend fun fetchAuthSettings(): Result<SupabaseAuthSettings> = withContext(Dispatchers.IO) {
        if (!config.isSupabaseClientConfigured) {
            return@withContext Result.failure(
                IllegalStateException("Supabase client URL and publishable key are not configured.")
            )
        }
        runCatching {
            val baseSupabaseUrl = config.supabaseUrl.trim().trimEnd('/')
            val request = Request.Builder()
                .url("$baseSupabaseUrl/auth/v1/settings")
                .addHeader("apikey", config.supabaseAnonPublicKey.trim())
                .get()
                .build()
            httpClient.newCall(request).execute().use { response ->
                val bodyStr = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    throw parseSupabaseError(response.code, bodyStr, "Could not load authentication settings.")
                }
                moshi.adapter(SupabaseAuthSettings::class.java).fromJson(bodyStr)
                    ?: SupabaseAuthSettings()
            }
        }
    }

    /**
     * Registers a user via Supabase GoTrue (`POST /auth/v1/signup`) with `display_name` metadata.
     * Returns [SupabaseSignUpResult.ConfirmationRequired] when email OTP confirmation is required,
     * or [SupabaseSignUpResult.SessionEstablished] if auto-confirmed.
     */
    suspend fun signUpWithOnboarding(
        email: String,
        password: String,
        displayName: String
    ): Result<SupabaseSignUpResult> = withContext(Dispatchers.IO) {
        if (!config.isSupabaseClientConfigured) {
            return@withContext Result.failure(
                IllegalStateException("Supabase client URL and publishable key are not configured.")
            )
        }
        runCatching {
            val cleanEmail = email.trim()
            val cleanName = displayName.trim().take(80)
            savePendingSignupDisplayName(cleanEmail, cleanName)

            val baseSupabaseUrl = config.supabaseUrl.trim().trimEnd('/')
            val url = "$baseSupabaseUrl/auth/v1/signup"
            val payloadMap = mapOf(
                "email" to cleanEmail,
                "password" to password,
                "data" to mapOf(
                    "full_name" to cleanName,
                    "display_name" to cleanName
                )
            )
            val payloadJson = moshi.adapter(Map::class.java).toJson(payloadMap)
            val request = Request.Builder()
                .url(url)
                .addHeader("apikey", config.supabaseAnonPublicKey.trim())
                .addHeader("Content-Type", "application/json")
                .post(payloadJson.toRequestBody("application/json".toMediaType()))
                .build()

            try {
                httpClient.newCall(request).execute().use { response ->
                    val bodyStr = response.body?.string().orEmpty()
                    if (!response.isSuccessful) {
                        throw parseSupabaseError(response.code, bodyStr, "Could not create your account. Try again.")
                    }
                    val parsed = moshi.adapter(SupabaseGoTrueTokenResponse::class.java).fromJson(bodyStr)
                        ?: throw IllegalStateException("Invalid response from authentication server.")

                    // Check if GoTrue returned an obfuscated already-registered user (identities == emptyList)
                    val identities = parsed.user?.identities ?: parsed.identities
                    if (identities != null && identities.isEmpty()) {
                        throw SupabaseAuthException(
                            statusCode = 409,
                            errorCode = "user_already_exists",
                            userMessage = "An account with this email already exists. Try signing in instead.",
                            isUserAlreadyExists = true
                        )
                    }

                    val accessToken = parsed.access_token?.takeIf { it.isNotBlank() }
                    if (accessToken != null) {
                        val expiresAtMillis = when {
                            parsed.expires_at != null -> parsed.expires_at * 1000L
                            parsed.expires_in != null -> System.currentTimeMillis() + (parsed.expires_in * 1000L)
                            else -> System.currentTimeMillis() + 3_600_000L
                        }
                        val resolvedName = parsed.user?.extractDisplayName() ?: cleanName
                        val authState = AgentAuthSessionState.AuthenticatedUser(
                            userId = parsed.user?.id?.takeIf { it.isNotBlank() }
                                ?: parsed.id?.takeIf { it.isNotBlank() }
                                ?: cleanEmail,
                            email = parsed.user?.email ?: parsed.email ?: cleanEmail,
                            accessToken = accessToken,
                            refreshToken = parsed.refresh_token,
                            expiresAtEpochMillis = expiresAtMillis,
                            displayName = resolvedName
                        )
                        updateSession(authState)
                        SupabaseSignUpResult.SessionEstablished(authState)
                    } else {
                        val userId = parsed.user?.id?.takeIf { it.isNotBlank() } ?: parsed.id
                        SupabaseSignUpResult.ConfirmationRequired(
                            email = parsed.user?.email ?: parsed.email ?: cleanEmail,
                            userId = userId,
                            displayName = cleanName
                        )
                    }
                }
            } catch (e: SupabaseAuthException) {
                throw e
            } catch (e: java.io.IOException) {
                throw SupabaseAuthException(
                    statusCode = 0,
                    errorCode = "network_error",
                    userMessage = "Check your internet connection and try again.",
                    rawMessage = e.message ?: "Network error",
                    isNetworkError = true,
                    cause = e
                )
            }
        }
    }

    /**
     * Authenticates a user directly against the dedicated DexCalc Supabase project using email/password
     * and persists the returned JWT session.
     */
    suspend fun signInWithSupabaseEmailPassword(
        email: String,
        password: String
    ): Result<AgentAuthSessionState.AuthenticatedUser> = withContext(Dispatchers.IO) {
        if (!config.isSupabaseClientConfigured) {
            return@withContext Result.failure(
                IllegalStateException("Supabase client URL and publishable key are not configured.")
            )
        }
        runCatching {
            val cleanEmail = email.trim()
            val baseSupabaseUrl = config.supabaseUrl.trim().trimEnd('/')
            val url = "$baseSupabaseUrl/auth/v1/token?grant_type=password"
            val payloadJson = moshi.adapter(Map::class.java).toJson(
                mapOf("email" to cleanEmail, "password" to password)
            )
            val request = Request.Builder()
                .url(url)
                .addHeader("apikey", config.supabaseAnonPublicKey.trim())
                .addHeader("Content-Type", "application/json")
                .post(payloadJson.toRequestBody("application/json".toMediaType()))
                .build()

            try {
                httpClient.newCall(request).execute().use { response ->
                    val bodyStr = response.body?.string().orEmpty()
                    if (!response.isSuccessful) {
                        throw parseSupabaseError(
                            response.code,
                            bodyStr,
                            "That password doesn’t match. Try again or reset it."
                        )
                    }
                    val parsed = moshi.adapter(SupabaseGoTrueTokenResponse::class.java).fromJson(bodyStr)
                        ?: throw IllegalStateException("Invalid Supabase token response")
                    val accessToken = parsed.access_token?.takeIf { it.isNotBlank() }
                        ?: throw IllegalStateException("Missing access_token in Supabase response")
                    val expiresAtMillis = when {
                        parsed.expires_at != null -> parsed.expires_at * 1000L
                        parsed.expires_in != null -> System.currentTimeMillis() + (parsed.expires_in * 1000L)
                        else -> System.currentTimeMillis() + 3_600_000L
                    }
                    val displayName = parsed.user?.extractDisplayName()
                        ?: getPendingSignupDisplayName(cleanEmail)
                    val authState = AgentAuthSessionState.AuthenticatedUser(
                        userId = parsed.user?.id?.takeIf { it.isNotBlank() } ?: cleanEmail,
                        email = parsed.user?.email ?: cleanEmail,
                        accessToken = accessToken,
                        refreshToken = parsed.refresh_token,
                        expiresAtEpochMillis = expiresAtMillis,
                        displayName = displayName
                    )
                    updateSession(authState)
                    authState
                }
            } catch (e: SupabaseAuthException) {
                throw e
            } catch (e: java.io.IOException) {
                throw SupabaseAuthException(
                    statusCode = 0,
                    errorCode = "network_error",
                    userMessage = "Check your internet connection and try again.",
                    rawMessage = e.message ?: "Network error",
                    isNetworkError = true,
                    cause = e
                )
            }
        }
    }

    /**
     * Legacy helper preserved for compatibility with existing callers/tests.
     */
    suspend fun signUpWithSupabaseEmailPassword(
        email: String,
        password: String
    ): Result<AgentAuthSessionState.AuthenticatedUser> = withContext(Dispatchers.IO) {
        val result = signUpWithOnboarding(email = email, password = password, displayName = "")
        result.mapCatching { outcome ->
            when (outcome) {
                is SupabaseSignUpResult.SessionEstablished -> outcome.session
                is SupabaseSignUpResult.ConfirmationRequired -> {
                    throw SupabaseAuthException(
                        statusCode = 200,
                        errorCode = "email_not_confirmed",
                        userMessage = "Check your inbox for the 6-digit verification code.",
                        isEmailNotConfirmed = true
                    )
                }
            }
        }
    }

    /**
     * Verifies a 6-digit email OTP (`POST /auth/v1/verify`) for either signup (`type = "signup"`)
     * or password recovery (`type = "recovery"`).
     */
    suspend fun verifyEmailOtp(
        email: String,
        token: String,
        type: String = OTP_TYPE_SIGNUP
    ): Result<AgentAuthSessionState.AuthenticatedUser> = withContext(Dispatchers.IO) {
        if (!config.isSupabaseClientConfigured) {
            return@withContext Result.failure(
                IllegalStateException("Supabase client URL and publishable key are not configured.")
            )
        }
        runCatching {
            val cleanEmail = email.trim()
            val cleanToken = token.trim()
            val baseSupabaseUrl = config.supabaseUrl.trim().trimEnd('/')
            val url = "$baseSupabaseUrl/auth/v1/verify"
            val payloadJson = moshi.adapter(Map::class.java).toJson(
                mapOf(
                    "type" to type,
                    "email" to cleanEmail,
                    "token" to cleanToken
                )
            )
            val request = Request.Builder()
                .url(url)
                .addHeader("apikey", config.supabaseAnonPublicKey.trim())
                .addHeader("Content-Type", "application/json")
                .post(payloadJson.toRequestBody("application/json".toMediaType()))
                .build()

            try {
                httpClient.newCall(request).execute().use { response ->
                    val bodyStr = response.body?.string().orEmpty()
                    if (!response.isSuccessful) {
                        throw parseSupabaseError(
                            response.code,
                            bodyStr,
                            "That code didn’t work. Check it and try again.",
                            defaultInvalidOtp = true
                        )
                    }
                    val parsed = moshi.adapter(SupabaseGoTrueTokenResponse::class.java).fromJson(bodyStr)
                        ?: throw SupabaseAuthException(
                            statusCode = response.code,
                            errorCode = "invalid_otp_response",
                            userMessage = "That code didn’t work. Check it and try again.",
                            isInvalidOtp = true
                        )
                    val accessToken = parsed.access_token?.takeIf { it.isNotBlank() }
                        ?: throw SupabaseAuthException(
                            statusCode = response.code,
                            errorCode = "missing_access_token",
                            userMessage = "That code didn’t work. Check it and try again.",
                            isInvalidOtp = true
                        )
                    val expiresAtMillis = when {
                        parsed.expires_at != null -> parsed.expires_at * 1000L
                        parsed.expires_in != null -> System.currentTimeMillis() + (parsed.expires_in * 1000L)
                        else -> System.currentTimeMillis() + 3_600_000L
                    }
                    val displayName = parsed.user?.extractDisplayName()
                        ?: getPendingSignupDisplayName(cleanEmail)
                    val authState = AgentAuthSessionState.AuthenticatedUser(
                        userId = parsed.user?.id?.takeIf { it.isNotBlank() } ?: cleanEmail,
                        email = parsed.user?.email ?: cleanEmail,
                        accessToken = accessToken,
                        refreshToken = parsed.refresh_token,
                        expiresAtEpochMillis = expiresAtMillis,
                        displayName = displayName
                    )
                    if (type == OTP_TYPE_RECOVERY) {
                        // Store recovery token for the subsequent PUT /auth/v1/user call without persisting a full signed-in session yet
                        pendingRecoveryAccessToken = accessToken
                    } else {
                        updateSession(authState)
                    }
                    authState
                }
            } catch (e: SupabaseAuthException) {
                throw e
            } catch (e: java.io.IOException) {
                throw SupabaseAuthException(
                    statusCode = 0,
                    errorCode = "network_error",
                    userMessage = "Check your internet connection and try again.",
                    rawMessage = e.message ?: "Network error",
                    isNetworkError = true,
                    cause = e
                )
            }
        }
    }

    /**
     * Resends a 6-digit OTP email for either signup verification (`POST /auth/v1/resend` with `type = "signup"`)
     * or password recovery (`POST /auth/v1/recover`).
     */
    suspend fun resendEmailOtp(
        email: String,
        type: String = OTP_TYPE_SIGNUP
    ): Result<Unit> = withContext(Dispatchers.IO) {
        if (type == OTP_TYPE_RECOVERY) {
            return@withContext sendPasswordRecoveryOtp(email)
        }
        if (!config.isSupabaseClientConfigured) {
            return@withContext Result.failure(
                IllegalStateException("Supabase client URL and publishable key are not configured.")
            )
        }
        runCatching {
            val cleanEmail = email.trim()
            val baseSupabaseUrl = config.supabaseUrl.trim().trimEnd('/')
            val url = "$baseSupabaseUrl/auth/v1/resend"
            val payloadJson = moshi.adapter(Map::class.java).toJson(
                mapOf(
                    "type" to OTP_TYPE_SIGNUP,
                    "email" to cleanEmail
                )
            )
            val request = Request.Builder()
                .url(url)
                .addHeader("apikey", config.supabaseAnonPublicKey.trim())
                .addHeader("Content-Type", "application/json")
                .post(payloadJson.toRequestBody("application/json".toMediaType()))
                .build()

            try {
                httpClient.newCall(request).execute().use { response ->
                    val bodyStr = response.body?.string().orEmpty()
                    if (!response.isSuccessful) {
                        throw parseSupabaseError(
                            response.code,
                            bodyStr,
                            "Could not resend the code right now. Please wait a moment and try again."
                        )
                    }
                }
            } catch (e: SupabaseAuthException) {
                throw e
            } catch (e: java.io.IOException) {
                throw SupabaseAuthException(
                    statusCode = 0,
                    errorCode = "network_error",
                    userMessage = "Check your internet connection and try again.",
                    rawMessage = e.message ?: "Network error",
                    isNetworkError = true,
                    cause = e
                )
            }
        }
    }

    /**
     * Sends a password recovery email containing a 6-digit reset OTP (`POST /auth/v1/recover`).
     */
    suspend fun sendPasswordRecoveryOtp(
        email: String
    ): Result<Unit> = withContext(Dispatchers.IO) {
        if (!config.isSupabaseClientConfigured) {
            return@withContext Result.failure(
                IllegalStateException("Supabase client URL and publishable key are not configured.")
            )
        }
        runCatching {
            val cleanEmail = email.trim()
            val baseSupabaseUrl = config.supabaseUrl.trim().trimEnd('/')
            val url = "$baseSupabaseUrl/auth/v1/recover"
            val payloadJson = moshi.adapter(Map::class.java).toJson(
                mapOf("email" to cleanEmail)
            )
            val request = Request.Builder()
                .url(url)
                .addHeader("apikey", config.supabaseAnonPublicKey.trim())
                .addHeader("Content-Type", "application/json")
                .post(payloadJson.toRequestBody("application/json".toMediaType()))
                .build()

            try {
                httpClient.newCall(request).execute().use { response ->
                    val bodyStr = response.body?.string().orEmpty()
                    if (!response.isSuccessful) {
                        throw parseSupabaseError(
                            response.code,
                            bodyStr,
                            "Could not send reset code right now. Please try again."
                        )
                    }
                }
            } catch (e: SupabaseAuthException) {
                throw e
            } catch (e: java.io.IOException) {
                throw SupabaseAuthException(
                    statusCode = 0,
                    errorCode = "network_error",
                    userMessage = "Check your internet connection and try again.",
                    rawMessage = e.message ?: "Network error",
                    isNetworkError = true,
                    cause = e
                )
            }
        }
    }

    /**
     * Updates the authenticated user's password (`PUT /auth/v1/user`) using the recovery session token
     * (or current active bearer token), then signs out the temporary recovery session so the user
     * can sign in cleanly with their new password.
     */
    suspend fun updatePasswordAfterRecovery(
        newPassword: String,
        explicitRecoveryToken: String? = null
    ): Result<Unit> = withContext(Dispatchers.IO) {
        if (!config.isSupabaseClientConfigured) {
            return@withContext Result.failure(
                IllegalStateException("Supabase client URL and publishable key are not configured.")
            )
        }
        runCatching {
            val bearerToken = explicitRecoveryToken
                ?: pendingRecoveryAccessToken
                ?: getValidBearerToken()
                ?: throw SupabaseAuthException(
                    statusCode = 401,
                    errorCode = "recovery_session_missing",
                    userMessage = "Your reset session expired. Please request a new reset code."
                )
            AgentConfig.assertValidUserAccessToken(bearerToken, config.supabaseAnonPublicKey)

            val baseSupabaseUrl = config.supabaseUrl.trim().trimEnd('/')
            val url = "$baseSupabaseUrl/auth/v1/user"
            val payloadJson = moshi.adapter(Map::class.java).toJson(
                mapOf("password" to newPassword)
            )
            val request = Request.Builder()
                .url(url)
                .addHeader("apikey", config.supabaseAnonPublicKey.trim())
                .addHeader("Authorization", "Bearer $bearerToken")
                .addHeader("Content-Type", "application/json")
                .put(payloadJson.toRequestBody("application/json".toMediaType()))
                .build()

            try {
                httpClient.newCall(request).execute().use { response ->
                    val bodyStr = response.body?.string().orEmpty()
                    if (!response.isSuccessful) {
                        throw parseSupabaseError(
                            response.code,
                            bodyStr,
                            "Could not update your password. Try a different password."
                        )
                    }
                }
                // Sign out the temporary recovery token so the user logs in fresh on "Back to sign in"
                runCatching {
                    val logoutReq = Request.Builder()
                        .url("$baseSupabaseUrl/auth/v1/logout")
                        .addHeader("apikey", config.supabaseAnonPublicKey.trim())
                        .addHeader("Authorization", "Bearer $bearerToken")
                        .post("".toRequestBody("application/json".toMediaType()))
                        .build()
                    httpClient.newCall(logoutReq).execute().close()
                }
                pendingRecoveryAccessToken = null
                clearSession()
            } catch (e: SupabaseAuthException) {
                throw e
            } catch (e: java.io.IOException) {
                throw SupabaseAuthException(
                    statusCode = 0,
                    errorCode = "network_error",
                    userMessage = "Check your internet connection and try again.",
                    rawMessage = e.message ?: "Network error",
                    isNetworkError = true,
                    cause = e
                )
            }
        }
    }

    /**
     * Builds the Supabase Google OAuth authorize URL (`GET /auth/v1/authorize?provider=google&redirect_to=...`).
     */
    fun buildGoogleOAuthAuthorizeUrl(redirectUri: String = OAUTH_CALLBACK_URI): String {
        val baseSupabaseUrl = config.supabaseUrl.trim().trimEnd('/')
        val encodedRedirect = URLEncoder.encode(redirectUri, "UTF-8")
        return "$baseSupabaseUrl/auth/v1/authorize?provider=google&redirect_to=$encodedRedirect"
    }

    /**
     * Parses a deep-link callback URI (`dexcalc://auth/callback#access_token=...` or `?error=...`),
     * fetches the authenticated user profile from `/auth/v1/user`, and persists the session.
     */
    suspend fun handleOAuthCallbackUri(
        uri: Uri
    ): Result<AgentAuthSessionState.AuthenticatedUser> = withContext(Dispatchers.IO) {
        runCatching {
            val fragmentParams = parseUrlEncodedParams(uri.encodedFragment.orEmpty())
            val queryParams = parseUrlEncodedParams(uri.encodedQuery.orEmpty())
            val allParams = queryParams + fragmentParams

            val error = allParams["error"]
            val errorDescription = allParams["error_description"] ?: allParams["error_code"]
            if (!error.isNullOrBlank() || !errorDescription.isNullOrBlank()) {
                val message = (errorDescription ?: error ?: "Google sign-in was cancelled.")
                    .replace('+', ' ')
                throw SupabaseAuthException(
                    statusCode = 400,
                    errorCode = error ?: "oauth_error",
                    userMessage = message
                )
            }

            val accessToken = allParams["access_token"]?.takeIf { it.isNotBlank() }
                ?: throw SupabaseAuthException(
                    statusCode = 400,
                    errorCode = "missing_oauth_token",
                    userMessage = "Google sign-in did not return an active session."
                )
            val refreshToken = allParams["refresh_token"]
            val expiresIn = allParams["expires_in"]?.toLongOrNull() ?: 3600L
            val expiresAtMillis = allParams["expires_at"]?.toLongOrNull()?.times(1000L)
                ?: (System.currentTimeMillis() + expiresIn * 1000L)

            val user = fetchGoTrueUser(accessToken)
            val userId = user?.id?.takeIf { it.isNotBlank() }
                ?: throw SupabaseAuthException(
                    statusCode = 401,
                    errorCode = "invalid_oauth_user",
                    userMessage = "Could not verify Google account details."
                )
            val authState = AgentAuthSessionState.AuthenticatedUser(
                userId = userId,
                email = user.email,
                accessToken = accessToken,
                refreshToken = refreshToken,
                expiresAtEpochMillis = expiresAtMillis,
                displayName = user.extractDisplayName()
            )
            updateSession(authState)
            authState
        }
    }

    /**
     * Fetches the current authenticated user object from `GET /auth/v1/user`.
     */
    suspend fun fetchGoTrueUser(accessToken: String): SupabaseGoTrueUser? = withContext(Dispatchers.IO) {
        runCatching {
            val baseSupabaseUrl = config.supabaseUrl.trim().trimEnd('/')
            val request = Request.Builder()
                .url("$baseSupabaseUrl/auth/v1/user")
                .addHeader("apikey", config.supabaseAnonPublicKey.trim())
                .addHeader("Authorization", "Bearer $accessToken")
                .get()
                .build()
            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@use null
                val bodyStr = response.body?.string().orEmpty()
                moshi.adapter(SupabaseGoTrueUser::class.java).fromJson(bodyStr)
            }
        }.getOrNull()
    }

    /**
     * Signs out from Supabase (`/auth/v1/logout`) and clears the local session token without touching Room data.
     */
    suspend fun signOutFromSupabase() = withContext(Dispatchers.IO) {
        val currentToken = (_sessionState.value as? AgentAuthSessionState.AuthenticatedUser)?.accessToken
        clearSession()
        if (!currentToken.isNullOrBlank() && config.isSupabaseClientConfigured) {
            runCatching {
                val baseSupabaseUrl = config.supabaseUrl.trim().trimEnd('/')
                val request = Request.Builder()
                    .url("$baseSupabaseUrl/auth/v1/logout")
                    .addHeader("apikey", config.supabaseAnonPublicKey.trim())
                    .addHeader("Authorization", "Bearer $currentToken")
                    .post("".toRequestBody("application/json".toMediaType()))
                    .build()
                httpClient.newCall(request).execute().close()
            }
        }
    }

    private fun parseUrlEncodedParams(raw: String): Map<String, String> {
        if (raw.isBlank()) return emptyMap()
        return raw.split("&")
            .mapNotNull { part ->
                val idx = part.indexOf('=')
                if (idx <= 0) null
                else {
                    val k = Uri.decode(part.substring(0, idx))
                    val v = Uri.decode(part.substring(idx + 1))
                    k to v
                }
            }
            .toMap()
    }

    internal fun parseSupabaseError(
        statusCode: Int,
        bodyStr: String,
        fallbackUserMessage: String,
        defaultInvalidOtp: Boolean = false
    ): SupabaseAuthException {
        val mapType = Types.newParameterizedType(Map::class.java, String::class.java, Any::class.java)
        val parsedMap: Map<String, Any?>? = runCatching {
            moshi.adapter<Map<String, Any?>>(mapType).fromJson(bodyStr)
        }.getOrNull()

        val errorCode = (parsedMap?.get("error_code") as? String)
            ?: (parsedMap?.get("error") as? String)
        val serverMsg = (parsedMap?.get("msg") as? String)
            ?: (parsedMap?.get("message") as? String)
            ?: (parsedMap?.get("error_description") as? String)
            ?: ""

        val lowerMsg = serverMsg.lowercase()
        val lowerCode = errorCode?.lowercase().orEmpty()

        val isEmailNotConfirmed = lowerCode == "email_not_confirmed" ||
            lowerMsg.contains("email not confirmed")
        val isInvalidCredentials = lowerCode == "invalid_credentials" ||
            lowerMsg.contains("invalid login credentials")
        val isUserAlreadyExists = lowerCode == "user_already_exists" ||
            lowerCode == "email_exists" ||
            lowerMsg.contains("already registered") ||
            lowerMsg.contains("already been registered")
        val isInvalidOtp = defaultInvalidOtp ||
            lowerCode == "otp_expired" ||
            lowerCode == "otp_disabled" ||
            lowerMsg.contains("token has expired or is invalid") ||
            lowerMsg.contains("invalid otp")
        val isRateLimited = statusCode == 429 ||
            lowerCode.contains("rate_limit") ||
            lowerCode == "over_email_send_rate_limit" ||
            lowerMsg.contains("rate limit") ||
            lowerMsg.contains("for security purposes, you can only request this")
        val isProviderDisabled = lowerCode == "validation_failed" && lowerMsg.contains("provider is not enabled") ||
            lowerMsg.contains("unsupported provider")

        val friendlyMessage = when {
            isEmailNotConfirmed -> "Your email isn’t verified yet. Tap below to enter or resend your 6-digit code."
            isInvalidCredentials -> "That password doesn’t match. Try again or reset it."
            isUserAlreadyExists -> "An account with this email already exists. Try signing in instead."
            isRateLimited -> if (serverMsg.isNotBlank()) serverMsg else "Please wait a moment before requesting another code."
            isInvalidOtp -> "That code didn’t work. Check it and try again."
            isProviderDisabled -> "Google sign-in is not currently enabled on the authentication server. Please use email and password."
            serverMsg.isNotBlank() -> serverMsg
            else -> fallbackUserMessage
        }

        return SupabaseAuthException(
            statusCode = statusCode,
            errorCode = errorCode,
            userMessage = friendlyMessage,
            rawMessage = serverMsg.ifBlank { bodyStr },
            isEmailNotConfirmed = isEmailNotConfirmed,
            isInvalidCredentials = isInvalidCredentials,
            isUserAlreadyExists = isUserAlreadyExists,
            isInvalidOtp = isInvalidOtp,
            isRateLimited = isRateLimited,
            isProviderDisabled = isProviderDisabled
        )
    }

    private suspend fun refreshViaSupabaseGoTrue(
        refreshToken: String,
        previousUserId: String?
    ): AgentAuthSessionState.AuthenticatedUser? = withContext(Dispatchers.IO) {
        runCatching {
            val baseSupabaseUrl = config.supabaseUrl.trim().trimEnd('/')
            val url = "$baseSupabaseUrl/auth/v1/token?grant_type=refresh_token"
            val payloadJson = moshi.adapter(Map::class.java).toJson(
                mapOf("refresh_token" to refreshToken)
            )
            val request = Request.Builder()
                .url(url)
                .addHeader("apikey", config.supabaseAnonPublicKey.trim())
                .addHeader("Content-Type", "application/json")
                .post(payloadJson.toRequestBody("application/json".toMediaType()))
                .build()

            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@use null
                val bodyStr = response.body?.string().orEmpty()
                val parsed = moshi.adapter(SupabaseGoTrueTokenResponse::class.java).fromJson(bodyStr)
                    ?: return@use null
                val accessToken = parsed.access_token?.takeIf { it.isNotBlank() } ?: return@use null
                val expiresAtMillis = when {
                    parsed.expires_at != null -> parsed.expires_at * 1000L
                    parsed.expires_in != null -> System.currentTimeMillis() + (parsed.expires_in * 1000L)
                    else -> System.currentTimeMillis() + 3_600_000L
                }
                val displayName = parsed.user?.extractDisplayName()
                    ?: prefs?.getString(KEY_DISPLAY_NAME, null)
                AgentAuthSessionState.AuthenticatedUser(
                    userId = parsed.user?.id?.takeIf { it.isNotBlank() } ?: previousUserId ?: "supabase_user",
                    email = parsed.user?.email ?: prefs?.getString(KEY_EMAIL, null),
                    accessToken = accessToken,
                    refreshToken = parsed.refresh_token ?: refreshToken,
                    expiresAtEpochMillis = expiresAtMillis,
                    displayName = displayName
                )
            }
        }.getOrNull()
    }

    override fun markSessionExpired(reason: String) {
        val prevUserId = (_sessionState.value as? AgentAuthSessionState.AuthenticatedUser)?.userId
            ?: prefs?.getString(KEY_USER_ID, null)
        val expiredState = AgentAuthSessionState.Expired(
            previousUserId = prevUserId,
            reason = reason
        )
        validateAndPersistSession(expiredState)
        _sessionState.value = expiredState
    }

    override fun clearSession() {
        pendingRecoveryAccessToken = null
        validateAndPersistSession(AgentAuthSessionState.Unauthenticated)
        _sessionState.value = AgentAuthSessionState.Unauthenticated
    }
}
