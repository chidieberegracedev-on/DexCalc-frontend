package com.example.money.data.remote

import com.example.agent.auth.AgentAuthSessionState
import com.example.agent.auth.AgentSessionTokenProvider
import com.example.agent.config.AgentConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import retrofit2.Response
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import java.io.IOException
import java.util.concurrent.TimeUnit

sealed class MoneyRemoteResult<out T> {
    data class Success<T>(val data: T) : MoneyRemoteResult<T>()
    data class AuthRequired(val reason: String, val isGuest: Boolean = false) : MoneyRemoteResult<Nothing>()
    data class Offline(val message: String, val cause: Throwable? = null) : MoneyRemoteResult<Nothing>()
    data class ServerError(val httpCode: Int, val message: String) : MoneyRemoteResult<Nothing>()
}

/**
 * Authenticated Supabase PostgREST client for Money Manager ledger synchronization.
 *
 * Security invariants:
 * - Only operates when an active [AgentAuthSessionState.AuthenticatedUser] session exists.
 * - Never embeds or sends a Supabase service-role key; uses `config.supabaseAnonPublicKey` in
 *   `apikey` and the user's verified JWT in `Authorization: Bearer`.
 * - Enforces `AgentConfig.assertValidUserAccessToken` so the publishable key is never mistaken
 *   for a user JWT.
 * - Automatically attempts a single token refresh & retry on HTTP 401 before marking expired.
 */
class MoneySupabaseRemoteDataSource(
    private val config: AgentConfig = AgentConfig(),
    private val tokenProvider: AgentSessionTokenProvider,
    private val okHttpClientOverride: OkHttpClient? = null,
    private val apiOverride: MoneySupabaseApi? = null
) {
    private val moshi = MoneySupabaseJson.buildMoshi()

    private val okHttpClient: OkHttpClient by lazy {
        okHttpClientOverride ?: OkHttpClient.Builder()
            .connectTimeout(config.connectTimeoutSeconds, TimeUnit.SECONDS)
            .readTimeout(config.readTimeoutSeconds, TimeUnit.SECONDS)
            .writeTimeout(config.writeTimeoutSeconds, TimeUnit.SECONDS)
            .build()
    }

    private val restBaseUrl: String by lazy {
        val base = config.supabaseUrl.trim().trimEnd('/')
        if (base.endsWith("/rest/v1", ignoreCase = true)) {
            "$base/"
        } else {
            "$base/rest/v1/"
        }
    }

    val api: MoneySupabaseApi by lazy {
        apiOverride ?: Retrofit.Builder()
            .baseUrl(restBaseUrl)
            .client(okHttpClient)
            .addConverterFactory(MoshiConverterFactory.create(moshi).withNullSerialization())
            .build()
            .create(MoneySupabaseApi::class.java)
    }

    /**
     * Executes an authenticated PostgREST call against the supplied [expectedUserId], ensuring
     * the session belongs to an authenticated user (never guest/unauthenticated), refreshing
     * expired tokens, and retrying once on HTTP 401.
     */
    suspend fun <T> executeAuthenticated(
        expectedUserId: String,
        preferHeader: String? = null,
        isWrite: Boolean = false,
        call: suspend (api: MoneySupabaseApi, headers: Map<String, String>, userFilter: String) -> Response<T>
    ): MoneyRemoteResult<T> = withContext(Dispatchers.IO) {
        if (!config.isSupabaseClientConfigured) {
            return@withContext MoneyRemoteResult.ServerError(0, "Supabase URL or key not configured")
        }

        val currentState = tokenProvider.sessionState.value
        when (currentState) {
            is AgentAuthSessionState.GuestSession ->
                return@withContext MoneyRemoteResult.AuthRequired("Guest mode stays on device", isGuest = true)
            is AgentAuthSessionState.Unauthenticated ->
                return@withContext MoneyRemoteResult.AuthRequired("Sign in required to sync")
            is AgentAuthSessionState.AuthenticatedUser -> {
                if (currentState.userId.isBlank() || currentState.userId != expectedUserId) {
                    return@withContext MoneyRemoteResult.AuthRequired("Active account changed")
                }
            }
            is AgentAuthSessionState.Expired -> {
                if (currentState.previousUserId != null && currentState.previousUserId != expectedUserId) {
                    return@withContext MoneyRemoteResult.AuthRequired("Session expired for another user")
                }
            }
        }

        val initialToken = tokenProvider.getValidBearerToken()
            ?: return@withContext MoneyRemoteResult.AuthRequired("Session expired. Sign in again to sync")

        // Re-verify session identity after potential refresh inside getValidBearerToken()
        val activeAfterRefresh = tokenProvider.sessionState.value as? AgentAuthSessionState.AuthenticatedUser
            ?: return@withContext MoneyRemoteResult.AuthRequired("Sign in required to sync")
        if (activeAfterRefresh.userId != expectedUserId) {
            return@withContext MoneyRemoteResult.AuthRequired("Active account mismatch")
        }

        val userFilter = "eq.$expectedUserId"
        val headers = buildHeaders(
            jwt = initialToken,
            preferHeader = preferHeader,
            includeContentType = isWrite
        )

        val firstResponse = try {
            call(api, headers, userFilter)
        } catch (e: IOException) {
            return@withContext MoneyRemoteResult.Offline("No internet connection", e)
        } catch (e: SecurityException) {
            return@withContext MoneyRemoteResult.AuthRequired(e.message ?: "Invalid session token")
        } catch (e: Exception) {
            return@withContext MoneyRemoteResult.ServerError(0, e.message ?: "Sync request failed")
        }

        if (firstResponse.code() == 401) {
            val refreshedToken = tokenProvider.refreshSessionToken()
            val refreshedUser = tokenProvider.sessionState.value as? AgentAuthSessionState.AuthenticatedUser
            if (refreshedToken.isNullOrBlank() || refreshedUser == null || refreshedUser.userId != expectedUserId) {
                tokenProvider.markSessionExpired("Supabase returned HTTP 401 Unauthorized")
                return@withContext MoneyRemoteResult.AuthRequired("Session expired. Please sign in again")
            }
            val retryHeaders = buildHeaders(
                jwt = refreshedToken,
                preferHeader = preferHeader,
                includeContentType = isWrite
            )
            val retryResponse = try {
                call(api, retryHeaders, userFilter)
            } catch (e: IOException) {
                return@withContext MoneyRemoteResult.Offline("No internet connection", e)
            } catch (e: Exception) {
                return@withContext MoneyRemoteResult.ServerError(0, e.message ?: "Sync retry failed")
            }
            return@withContext mapResponse(retryResponse, onUnauthorized = {
                tokenProvider.markSessionExpired("Supabase rejected refreshed token (HTTP 401)")
            })
        }

        mapResponse(firstResponse, onUnauthorized = {})
    }

    private fun buildHeaders(
        jwt: String,
        preferHeader: String?,
        includeContentType: Boolean
    ): Map<String, String> {
        val cleanAnonKey = config.supabaseAnonPublicKey.trim()
        AgentConfig.assertNoForbiddenServerSecrets(cleanAnonKey, "supabaseAnonPublicKey")
        AgentConfig.assertValidUserAccessToken(jwt, cleanAnonKey)

        val headers = linkedMapOf(
            "apikey" to cleanAnonKey,
            "Authorization" to "Bearer $jwt",
            "Accept" to "application/json"
        )
        if (includeContentType) {
            headers["Content-Type"] = "application/json"
        }
        if (!preferHeader.isNullOrBlank()) {
            headers["Prefer"] = preferHeader
        }
        return headers
    }

    private fun <T> mapResponse(
        response: Response<T>,
        onUnauthorized: () -> Unit
    ): MoneyRemoteResult<T> {
        val code = response.code()
        if (response.isSuccessful) {
            val body = response.body()
            if (body != null) {
                return MoneyRemoteResult.Success(body)
            }
            return MoneyRemoteResult.ServerError(code, "Empty response body from Supabase")
        }
        if (code == 401) {
            onUnauthorized()
            return MoneyRemoteResult.AuthRequired("Session expired. Please sign in again")
        }
        val errMsg = runCatching { response.errorBody()?.string() }.getOrNull().orEmpty().take(300)
        return MoneyRemoteResult.ServerError(
            httpCode = code,
            message = if (errMsg.isNotBlank()) "Sync error ($code): $errMsg" else "Sync error ($code)"
        )
    }

    companion object {
        const val PREFER_UPSERT_REPRESENTATION = "resolution=merge-duplicates,return=representation"
        const val PREFER_RETURN_REPRESENTATION = "return=representation"
    }
}
