package com.example.agent.auth

import android.content.Context
import android.content.SharedPreferences
import com.example.agent.config.AgentConfig
import com.squareup.moshi.JsonClass
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

@JsonClass(generateAdapter = true)
data class UserProfile(
    val id: String,
    val display_name: String? = null,
    val onboarding_categories: List<String> = emptyList(),
    val onboarding_completed: Boolean = false,
    val created_at: String? = null,
    val updated_at: String? = null
)

data class OnboardingCategoryOption(
    val slug: String,
    val label: String
)

/**
 * Repository for reading and upserting the authenticated user's row in `public.profiles`
 * (`20261117155525_create_profiles_for_onboarding`) using the user's Supabase JWT access token.
 *
 * Strict compliance:
 * - Never marks onboarding complete locally before the profile has been confirmed saved to `public.profiles`.
 * - Enforces the 7-slug allow-list (`salary_tax`, `savings_goals`, `loans_repayments`, `invoices`,
 *   `business_costs`, `investments`, `document_understanding`).
 * - Preserves pending selections locally if the network fails so retry does not lose user choices.
 */
class SupabaseProfileRepository(
    context: Context? = null,
    private val config: AgentConfig = AgentConfig(),
    private val tokenProvider: ConfigurableAgentSessionTokenProvider
) {

    companion object {
        const val PREFS_NAME = "dexcalc_profile_cache_prefs"

        val CATEGORY_OPTIONS: List<OnboardingCategoryOption> = listOf(
            OnboardingCategoryOption("salary_tax", "Salary & tax"),
            OnboardingCategoryOption("savings_goals", "Savings goals"),
            OnboardingCategoryOption("loans_repayments", "Loans & repayments"),
            OnboardingCategoryOption("invoices", "Invoices"),
            OnboardingCategoryOption("business_costs", "Business costs"),
            OnboardingCategoryOption("investments", "Investments"),
            OnboardingCategoryOption("document_understanding", "Understanding documents")
        )

        val ALLOWED_CATEGORY_SLUGS: Set<String> = CATEGORY_OPTIONS.map { it.slug }.toSet()

        fun filterValidCategories(categories: Collection<String>): List<String> {
            return categories
                .map { it.trim() }
                .filter { it in ALLOWED_CATEGORY_SLUGS }
                .distinct()
        }

        fun sanitizeDisplayName(rawName: String?): String? {
            return rawName?.trim()?.takeIf { it.isNotEmpty() }?.take(80)
        }
    }

    private val prefs: SharedPreferences? = context?.applicationContext?.getSharedPreferences(
        PREFS_NAME,
        Context.MODE_PRIVATE
    )

    private val moshi: Moshi by lazy {
        Moshi.Builder()
            .addLast(KotlinJsonAdapterFactory())
            .build()
    }

    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(config.connectTimeoutSeconds, TimeUnit.SECONDS)
            .readTimeout(config.readTimeoutSeconds, TimeUnit.SECONDS)
            .writeTimeout(config.writeTimeoutSeconds, TimeUnit.SECONDS)
            .build()
    }

    /**
     * Fetches the authenticated user's profile row from `public.profiles`.
     * Returns `null` inside [Result.success] if no profile row exists yet for [userId].
     */
    suspend fun fetchProfile(
        userId: String,
        explicitAccessToken: String? = null
    ): Result<UserProfile?> = withContext(Dispatchers.IO) {
        if (!config.isSupabaseClientConfigured) {
            return@withContext Result.failure(
                IllegalStateException("Supabase client URL and publishable key are not configured.")
            )
        }
        runCatching {
            val cleanUserId = userId.trim()
            require(cleanUserId.isNotEmpty()) { "userId must not be blank" }

            val accessToken = explicitAccessToken ?: tokenProvider.getValidBearerToken()
                ?: throw SupabaseAuthException(
                    statusCode = 401,
                    errorCode = "unauthenticated",
                    userMessage = "Please sign in to load your profile."
                )
            AgentConfig.assertValidUserAccessToken(accessToken, config.supabaseAnonPublicKey)

            val baseSupabaseUrl = config.supabaseUrl.trim().trimEnd('/')
            val encodedId = URLEncoder.encode(cleanUserId, "UTF-8")
            val url = "$baseSupabaseUrl/rest/v1/profiles?id=eq.$encodedId&select=id,display_name,onboarding_categories,onboarding_completed,created_at,updated_at"

            val request = Request.Builder()
                .url(url)
                .addHeader("apikey", config.supabaseAnonPublicKey.trim())
                .addHeader("Authorization", "Bearer $accessToken")
                .addHeader("Accept", "application/json")
                .get()
                .build()

            httpClient.newCall(request).execute().use { response ->
                val bodyStr = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    throw IllegalStateException("Failed to fetch profile (HTTP ${response.code}): $bodyStr")
                }
                val listType = Types.newParameterizedType(List::class.java, UserProfile::class.java)
                val profiles = moshi.adapter<List<UserProfile>>(listType).fromJson(bodyStr).orEmpty()
                val profile = profiles.firstOrNull()
                if (profile != null) {
                    cacheConfirmedProfile(profile)
                }
                profile
            }
        }
    }

    /**
     * Upserts the authenticated user's profile row in `public.profiles` (`on_conflict=id`)
     * using `Prefer: resolution=merge-duplicates,return=representation`.
     *
     * Onboarding completion is ONLY marked in local storage after this write succeeds with HTTP 2xx.
     */
    suspend fun upsertOnboardingProfile(
        userId: String,
        displayName: String?,
        categories: Collection<String>,
        onboardingCompleted: Boolean = true,
        explicitAccessToken: String? = null
    ): Result<UserProfile> = withContext(Dispatchers.IO) {
        if (!config.isSupabaseClientConfigured) {
            return@withContext Result.failure(
                IllegalStateException("Supabase client URL and publishable key are not configured.")
            )
        }
        runCatching {
            val cleanUserId = userId.trim()
            require(cleanUserId.isNotEmpty()) { "Authenticated user ID is required to save profile." }

            val sanitizedCategories = filterValidCategories(categories)
            val sanitizedName = sanitizeDisplayName(displayName)
                ?: sanitizeDisplayName(tokenProvider.getPendingSignupDisplayName())

            // Persist pending choices locally before network call so user doesn't lose selections if offline
            savePendingOnboardingChoices(cleanUserId, sanitizedName, sanitizedCategories)

            val accessToken = explicitAccessToken ?: tokenProvider.getValidBearerToken()
                ?: throw SupabaseAuthException(
                    statusCode = 401,
                    errorCode = "unauthenticated",
                    userMessage = "Your session expired. Please sign in again to save your preferences."
                )
            AgentConfig.assertValidUserAccessToken(accessToken, config.supabaseAnonPublicKey)

            val baseSupabaseUrl = config.supabaseUrl.trim().trimEnd('/')
            val url = "$baseSupabaseUrl/rest/v1/profiles?on_conflict=id"

            val payloadMap = mutableMapOf<String, Any?>(
                "id" to cleanUserId,
                "onboarding_categories" to sanitizedCategories,
                "onboarding_completed" to onboardingCompleted
            )
            if (sanitizedName != null) {
                payloadMap["display_name"] = sanitizedName
            }

            val payloadJson = moshi.adapter(Map::class.java).toJson(payloadMap)
            val request = Request.Builder()
                .url(url)
                .addHeader("apikey", config.supabaseAnonPublicKey.trim())
                .addHeader("Authorization", "Bearer $accessToken")
                .addHeader("Content-Type", "application/json")
                .addHeader("Prefer", "resolution=merge-duplicates,return=representation")
                .post(payloadJson.toRequestBody("application/json".toMediaType()))
                .build()

            try {
                httpClient.newCall(request).execute().use { response ->
                    val bodyStr = response.body?.string().orEmpty()
                    if (!response.isSuccessful) {
                        throw IllegalStateException("Could not save your setup right now (HTTP ${response.code}). Tap Continue to retry.")
                    }
                    val listType = Types.newParameterizedType(List::class.java, UserProfile::class.java)
                    val returnedList = runCatching {
                        moshi.adapter<List<UserProfile>>(listType).fromJson(bodyStr)
                    }.getOrNull().orEmpty()

                    val savedProfile = returnedList.firstOrNull() ?: UserProfile(
                        id = cleanUserId,
                        display_name = sanitizedName,
                        onboarding_categories = sanitizedCategories,
                        onboarding_completed = onboardingCompleted
                    )
                    cacheConfirmedProfile(savedProfile)
                    clearPendingOnboardingChoices(cleanUserId)
                    savedProfile
                }
            } catch (e: java.io.IOException) {
                throw IllegalStateException("Check your internet connection and tap Continue to retry.", e)
            }
        }
    }

    fun getCachedConfirmedProfile(userId: String): UserProfile? {
        val storage = prefs ?: return null
        val cleanId = userId.trim()
        if (!storage.contains("confirmed_${cleanId}_completed")) return null
        val completed = storage.getBoolean("confirmed_${cleanId}_completed", false)
        val displayName = storage.getString("confirmed_${cleanId}_name", null)
        val catsRaw = storage.getString("confirmed_${cleanId}_categories", "").orEmpty()
        val categories = if (catsRaw.isBlank()) emptyList() else filterValidCategories(catsRaw.split(","))
        return UserProfile(
            id = cleanId,
            display_name = displayName,
            onboarding_categories = categories,
            onboarding_completed = completed
        )
    }

    fun getPendingCategories(userId: String): List<String> {
        val storage = prefs ?: return emptyList()
        val raw = storage.getString("pending_${userId.trim()}_categories", "").orEmpty()
        return if (raw.isBlank()) emptyList() else filterValidCategories(raw.split(","))
    }

    private fun cacheConfirmedProfile(profile: UserProfile) {
        val cleanId = profile.id.trim()
        prefs?.edit()
            ?.putBoolean("confirmed_${cleanId}_completed", profile.onboarding_completed)
            ?.putString("confirmed_${cleanId}_name", profile.display_name)
            ?.putString("confirmed_${cleanId}_categories", profile.onboarding_categories.joinToString(","))
            ?.apply()
    }

    private fun savePendingOnboardingChoices(
        userId: String,
        displayName: String?,
        categories: List<String>
    ) {
        val cleanId = userId.trim()
        prefs?.edit()
            ?.putString("pending_${cleanId}_name", displayName)
            ?.putString("pending_${cleanId}_categories", categories.joinToString(","))
            ?.apply()
    }

    private fun clearPendingOnboardingChoices(userId: String) {
        val cleanId = userId.trim()
        prefs?.edit()
            ?.remove("pending_${cleanId}_name")
            ?.remove("pending_${cleanId}_categories")
            ?.apply()
    }
}
