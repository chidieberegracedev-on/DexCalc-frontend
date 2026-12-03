package com.example.agent.network

import com.example.agent.auth.AgentAuthSessionState
import com.example.agent.auth.AgentSessionTokenProvider
import com.example.agent.config.AgentConfig
import com.example.data.db.DEFAULT_AGENT_ACCOUNT_ID
import com.example.agent.model.AgentApproveRequest
import com.example.agent.model.AgentArtifactDeleteRequest
import com.example.agent.model.AgentArtifactDeleteResponse
import com.example.agent.model.AgentArtifactListResponse
import com.example.agent.model.AgentArtifactRenameRequest
import com.example.agent.model.AgentArtifactRenameResponse
import com.example.agent.model.AgentArtifactResolveFileRequest
import com.example.agent.model.AgentArtifactResolveFileResponse
import com.example.agent.model.AgentArtifactResolveRequest
import com.example.agent.model.AgentArtifactResolveResponse
import com.example.agent.model.AgentArtifactTypedPreviewRequest
import com.example.agent.model.AgentArtifactTypedPreviewResponse
import com.example.agent.model.AgentAttachmentCompleteRequest
import com.example.agent.model.AgentAttachmentCompleteResponse
import com.example.agent.model.AgentAttachmentResolveRequest
import com.example.agent.model.AgentAttachmentResolveResponse
import com.example.agent.model.AgentAttachmentUploadUrlRequest
import com.example.agent.model.AgentAttachmentUploadUrlResponse
import com.example.agent.model.AgentBackendErrorEnvelope
import com.example.agent.model.AgentCancelRequest
import com.example.agent.model.AgentContinueRequest
import com.example.agent.model.AgentFeedbackResponse
import com.example.agent.model.AgentHealthResponse
import com.example.agent.model.AgentLibraryDeleteResponse
import com.example.agent.model.AgentLibraryListResponse
import com.example.agent.model.AgentLibrarySingleUploadResponse
import com.example.agent.model.AgentLibraryUploadCompleteRequest
import com.example.agent.model.AgentLibraryUploadCompleteResponse
import com.example.agent.model.AgentLibraryUploadReserveRequest
import com.example.agent.model.AgentLibraryUploadReserveResponse
import com.example.agent.model.AgentListItem
import com.example.agent.model.AgentRegenerateRequest
import com.example.agent.model.AgentRun
import com.example.agent.model.AgentSkillsResponse
import com.example.agent.model.AgentStartRequest
import com.example.agent.model.AgentThreadActionRequest
import com.example.agent.model.AgentThreadActionResponse
import com.example.agent.model.AgentThreadSearchResponse
import com.squareup.moshi.JsonAdapter
import com.squareup.moshi.JsonDataException
import com.squareup.moshi.JsonEncodingException
import com.squareup.moshi.JsonReader
import com.squareup.moshi.JsonWriter
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import retrofit2.Response
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import java.io.IOException
import java.lang.reflect.Type
import java.security.MessageDigest
import java.time.Instant
import java.time.OffsetDateTime
import java.util.concurrent.TimeUnit

/**
 * Redacted transport diagnostics for an [AgentApiClient] call (never includes tokens, signed URLs, or PII).
 */
data class AgentWireDiagnostics(
    val httpCode: Int? = null,
    val jwtAttached: Boolean = false
)

/**
 * Typed outcome of an [AgentApiClient] network call.
 */
sealed class AgentApiResult<out T> {
    abstract val wireDiagnostics: AgentWireDiagnostics

    data class Success<T>(
        val data: T,
        override val wireDiagnostics: AgentWireDiagnostics = AgentWireDiagnostics(httpCode = 200)
    ) : AgentApiResult<T>()

    data class UnauthorizedSessionExpired(
        val httpCode: Int = 401,
        val errorCode: String = "AUTH_REQUIRED",
        val message: String = "Authentication session expired or unauthorized",
        override val wireDiagnostics: AgentWireDiagnostics = AgentWireDiagnostics(httpCode = httpCode)
    ) : AgentApiResult<Nothing>()

    data class HttpError(
        val httpCode: Int,
        val errorCode: String? = null,
        val errorBody: String?,
        val message: String,
        override val wireDiagnostics: AgentWireDiagnostics = AgentWireDiagnostics(httpCode = httpCode)
    ) : AgentApiResult<Nothing>()

    data class NetworkError(
        val exception: Throwable,
        val isTimeout: Boolean,
        val message: String,
        override val wireDiagnostics: AgentWireDiagnostics = AgentWireDiagnostics()
    ) : AgentApiResult<Nothing>()
}

/**
 * Null-safe Moshi adapter factory so unexpected JSON `null` values for Kotlin non-null `List`, `Map`,
 * `String`, `Boolean`, `Int`, `Long`, or `Double` fields, string vs object `AgentListItem` / `choices` entries,
 * and nested object vs array `images` on `AgentUiBlock` never abort deserialization.
 */
private class NullSafeWireDefaultsFactory : JsonAdapter.Factory {
    private fun stripNullMapEntries(value: Any?): Any? {
        return when (value) {
            is Map<*, *> -> {
                val result = LinkedHashMap<String, Any?>()
                for ((k, v) in value) {
                    val keyStr = k as? String ?: continue
                    if (v != null) {
                        result[keyStr] = stripNullMapEntries(v)
                    }
                }
                result
            }
            is List<*> -> value.map { stripNullMapEntries(it) }
            else -> value
        }
    }

    override fun create(
        type: Type,
        annotations: Set<Annotation>,
        moshi: Moshi
    ): JsonAdapter<*>? {
        if (annotations.isNotEmpty()) return null
        val raw = Types.getRawType(type)
        return when {
            raw == com.example.agent.model.AgentStructuredResponse::class.java -> {
                val delegate = moshi.nextAdapter<com.example.agent.model.AgentStructuredResponse>(this, type, annotations)
                object : JsonAdapter<com.example.agent.model.AgentStructuredResponse>() {
                    override fun fromJson(reader: JsonReader): com.example.agent.model.AgentStructuredResponse? {
                        if (reader.peek() == JsonReader.Token.NULL) {
                            reader.nextNull<Any?>()
                            return null
                        }
                        if (reader.peek() != JsonReader.Token.BEGIN_OBJECT) {
                            return delegate.fromJson(reader)
                        }
                        val rawValue = reader.readJsonValue() as? Map<*, *> ?: return null
                        return delegate.fromJsonValue(stripNullMapEntries(rawValue))
                    }

                    override fun toJson(writer: JsonWriter, value: com.example.agent.model.AgentStructuredResponse?) {
                        delegate.toJson(writer, value)
                    }
                }
            }
            raw == com.example.agent.model.AgentUiBlock::class.java -> {
                val delegate = moshi.nextAdapter<com.example.agent.model.AgentUiBlock>(this, type, annotations)
                object : JsonAdapter<com.example.agent.model.AgentUiBlock>() {
                    override fun fromJson(reader: JsonReader): com.example.agent.model.AgentUiBlock? {
                        if (reader.peek() == JsonReader.Token.NULL) {
                            reader.nextNull<Any?>()
                            return null
                        }
                        if (reader.peek() != JsonReader.Token.BEGIN_OBJECT) {
                            return delegate.fromJson(reader)
                        }
                        @Suppress("UNCHECKED_CAST")
                        val rawValue = reader.readJsonValue() as? Map<String, Any?> ?: return null
                        val normalizedMap = LinkedHashMap<String, Any?>(rawValue)
                        val imagesField = normalizedMap["images"]
                        if (imagesField is Map<*, *>) {
                            if (normalizedMap["imageGallery"] == null) {
                                normalizedMap["imageGallery"] = imagesField
                            }
                            normalizedMap["images"] = (imagesField["images"] as? List<*>) ?: emptyList<Any?>()
                        }
                        return delegate.fromJsonValue(stripNullMapEntries(normalizedMap))
                    }

                    override fun toJson(writer: JsonWriter, value: com.example.agent.model.AgentUiBlock?) {
                        delegate.toJson(writer, value)
                    }
                }
            }
            raw == AgentListItem::class.java -> {
                val delegate = moshi.nextAdapter<AgentListItem>(this, type, annotations)
                object : JsonAdapter<AgentListItem>() {
                    override fun fromJson(reader: JsonReader): AgentListItem? {
                        return when (reader.peek()) {
                            JsonReader.Token.NULL -> {
                                reader.nextNull<Any?>()
                                null
                            }
                            JsonReader.Token.STRING -> {
                                val text = reader.nextString()
                                AgentListItem(
                                    id = "li_${text.hashCode()}",
                                    text = text,
                                    detail = null
                                )
                            }
                            else -> delegate.fromJson(reader)
                        }
                    }

                    override fun toJson(writer: JsonWriter, value: AgentListItem?) {
                        delegate.toJson(writer, value)
                    }
                }
            }
            raw == List::class.java -> {
                val delegate = moshi.nextAdapter<List<Any?>>(this, type, annotations)
                object : JsonAdapter<List<Any?>>() {
                    override fun fromJson(reader: JsonReader): List<Any?> {
                        if (reader.peek() == JsonReader.Token.NULL) {
                            reader.nextNull<Any?>()
                            return emptyList()
                        }
                        return delegate.fromJson(reader) ?: emptyList()
                    }

                    override fun toJson(writer: JsonWriter, value: List<Any?>?) {
                        if (value == null) {
                            writer.nullValue()
                        } else {
                            delegate.toJson(writer, value)
                        }
                    }
                }
            }
            raw == Map::class.java -> {
                val delegate = moshi.nextAdapter<Map<Any?, Any?>>(this, type, annotations)
                object : JsonAdapter<Map<Any?, Any?>>() {
                    override fun fromJson(reader: JsonReader): Map<Any?, Any?> {
                        if (reader.peek() == JsonReader.Token.NULL) {
                            reader.nextNull<Any?>()
                            return emptyMap()
                        }
                        return delegate.fromJson(reader) ?: emptyMap()
                    }

                    override fun toJson(writer: JsonWriter, value: Map<Any?, Any?>?) {
                        if (value == null) {
                            writer.nullValue()
                        } else {
                            delegate.toJson(writer, value)
                        }
                    }
                }
            }
            raw == String::class.java -> {
                object : JsonAdapter<String>() {
                    override fun fromJson(reader: JsonReader): String? {
                        return when (reader.peek()) {
                            JsonReader.Token.NULL -> {
                                reader.nextNull<Any?>()
                                null
                            }
                            JsonReader.Token.BEGIN_OBJECT -> {
                                val obj = reader.readJsonValue() as? Map<*, *>
                                val text = (obj?.get("text") as? String)?.takeIf { it.isNotBlank() }
                                    ?: (obj?.get("label") as? String)?.takeIf { it.isNotBlank() }
                                    ?: (obj?.get("title") as? String)?.takeIf { it.isNotBlank() }
                                    ?: (obj?.get("id") as? String)?.takeIf { it.isNotBlank() }
                                text.orEmpty()
                            }
                            JsonReader.Token.NUMBER, JsonReader.Token.BOOLEAN -> reader.nextString()
                            else -> reader.nextString()
                        }
                    }

                    override fun toJson(writer: JsonWriter, value: String?) {
                        writer.value(value)
                    }
                }
            }
            type == Boolean::class.javaPrimitiveType -> {
                object : JsonAdapter<Boolean>() {
                    override fun fromJson(reader: JsonReader): Boolean {
                        return when (reader.peek()) {
                            JsonReader.Token.NULL -> {
                                reader.nextNull<Any?>()
                                false
                            }
                            JsonReader.Token.STRING -> reader.nextString().trim().equals("true", ignoreCase = true)
                            else -> reader.nextBoolean()
                        }
                    }

                    override fun toJson(writer: JsonWriter, value: Boolean?) {
                        writer.value(value ?: false)
                    }
                }
            }
            type == Boolean::class.javaObjectType -> {
                object : JsonAdapter<Boolean>() {
                    override fun fromJson(reader: JsonReader): Boolean? {
                        return when (reader.peek()) {
                            JsonReader.Token.NULL -> {
                                reader.nextNull<Any?>()
                                null
                            }
                            JsonReader.Token.STRING -> reader.nextString().trim().equals("true", ignoreCase = true)
                            else -> reader.nextBoolean()
                        }
                    }

                    override fun toJson(writer: JsonWriter, value: Boolean?) {
                        if (value == null) writer.nullValue() else writer.value(value)
                    }
                }
            }
            type == Int::class.javaPrimitiveType -> {
                object : JsonAdapter<Int>() {
                    override fun fromJson(reader: JsonReader): Int {
                        return when (reader.peek()) {
                            JsonReader.Token.NULL -> {
                                reader.nextNull<Any?>()
                                0
                            }
                            JsonReader.Token.STRING -> reader.nextString().trim().toIntOrNull() ?: 0
                            else -> reader.nextInt()
                        }
                    }

                    override fun toJson(writer: JsonWriter, value: Int?) {
                        writer.value(value ?: 0)
                    }
                }
            }
            type == Int::class.javaObjectType -> {
                object : JsonAdapter<Int>() {
                    override fun fromJson(reader: JsonReader): Int? {
                        return when (reader.peek()) {
                            JsonReader.Token.NULL -> {
                                reader.nextNull<Any?>()
                                null
                            }
                            JsonReader.Token.STRING -> reader.nextString().trim().toIntOrNull()
                            else -> reader.nextInt()
                        }
                    }

                    override fun toJson(writer: JsonWriter, value: Int?) {
                        if (value == null) writer.nullValue() else writer.value(value)
                    }
                }
            }
            type == Long::class.javaPrimitiveType -> {
                object : JsonAdapter<Long>() {
                    override fun fromJson(reader: JsonReader): Long {
                        return when (reader.peek()) {
                            JsonReader.Token.NULL -> {
                                reader.nextNull<Any?>()
                                0L
                            }
                            JsonReader.Token.STRING -> {
                                val rawStr = reader.nextString().trim()
                                rawStr.toLongOrNull()
                                    ?: runCatching { Instant.parse(rawStr).toEpochMilli() }.getOrNull()
                                    ?: runCatching { OffsetDateTime.parse(rawStr).toInstant().toEpochMilli() }.getOrDefault(0L)
                            }
                            else -> reader.nextLong()
                        }
                    }

                    override fun toJson(writer: JsonWriter, value: Long?) {
                        writer.value(value ?: 0L)
                    }
                }
            }
            type == Long::class.javaObjectType -> {
                object : JsonAdapter<Long>() {
                    override fun fromJson(reader: JsonReader): Long? {
                        return when (reader.peek()) {
                            JsonReader.Token.NULL -> {
                                reader.nextNull<Any?>()
                                null
                            }
                            JsonReader.Token.STRING -> {
                                val rawStr = reader.nextString().trim()
                                if (rawStr.isEmpty()) {
                                    null
                                } else {
                                    rawStr.toLongOrNull()
                                        ?: runCatching { Instant.parse(rawStr).toEpochMilli() }.getOrNull()
                                        ?: runCatching { OffsetDateTime.parse(rawStr).toInstant().toEpochMilli() }.getOrNull()
                                }
                            }
                            else -> reader.nextLong()
                        }
                    }

                    override fun toJson(writer: JsonWriter, value: Long?) {
                        if (value == null) writer.nullValue() else writer.value(value)
                    }
                }
            }
            type == Double::class.javaPrimitiveType -> {
                object : JsonAdapter<Double>() {
                    override fun fromJson(reader: JsonReader): Double {
                        return when (reader.peek()) {
                            JsonReader.Token.NULL -> {
                                reader.nextNull<Any?>()
                                0.0
                            }
                            JsonReader.Token.STRING -> {
                                reader.nextString().trim().toDoubleOrNull() ?: 0.0
                            }
                            else -> reader.nextDouble()
                        }
                    }

                    override fun toJson(writer: JsonWriter, value: Double?) {
                        writer.value(value ?: 0.0)
                    }
                }
            }
            type == Double::class.javaObjectType -> {
                object : JsonAdapter<Double>() {
                    override fun fromJson(reader: JsonReader): Double? {
                        return when (reader.peek()) {
                            JsonReader.Token.NULL -> {
                                reader.nextNull<Any?>()
                                null
                            }
                            JsonReader.Token.STRING -> reader.nextString().trim().toDoubleOrNull()
                            else -> reader.nextDouble()
                        }
                    }

                    override fun toJson(writer: JsonWriter, value: Double?) {
                        if (value == null) writer.nullValue() else writer.value(value)
                    }
                }
            }
            else -> null
        }
    }
}

/**
 * Pluggable transport for Step 2 of the attachment upload pipeline (`PUT <uploadUrl>` with raw bytes).
 */
fun interface SignedUrlByteUploader {
    suspend fun uploadBytes(
        uploadUrl: String,
        bytes: ByteArray,
        contentType: String,
        headers: Map<String, String>
    ): AgentApiResult<Unit>
}

/**
 * Pluggable transport for downloading raw artifact bytes from a resolved URL (e.g., ZIP archive).
 */
fun interface ArtifactUrlFetcher {
    suspend fun fetchBytes(url: String): AgentApiResult<ByteArray>
}

/**
 * Typed HTTP client for the DexCalc AI Agent production backend (`https://dexcalculator-backend.vercel.app/`).
 *
 * Security & Reliability Guarantees:
 * - Never embeds `OPENAI_API_KEY`, `GEMINI_API_KEY`, `SUPABASE_SECRET_KEY`, or `service_role` keys.
 * - Never logs signed attachment upload URLs (`uploadUrl`) or Bearer JWTs.
 * - Attaches `Authorization: Bearer <token>` from [AgentSessionTokenProvider] when available.
 * - Verifies that the Supabase publishable key is never used in place of a user JWT access token.
 * - Detects HTTP 401 responses, attempts a single token refresh, and retries the request once if refreshed.
 * - Retries idempotent GET requests (`/api/health`, `/api/v1/agent/skills`, `/api/v1/agent/status`)
 *   up to [AgentConfig.maxIdempotentGetRetries] times on transient IO failures; never blindly retries
 *   non-idempotent `/start` mutations without the same `clientMessageId`.
 */
class AgentApiClient(
    private val config: AgentConfig = AgentConfig(),
    private val tokenProvider: AgentSessionTokenProvider,
    apiServiceOverride: AgentApiService? = null,
    private val signedUrlUploaderOverride: SignedUrlByteUploader? = null,
    private val artifactUrlFetcherOverride: ArtifactUrlFetcher? = null,
    private val okHttpClientOverride: OkHttpClient? = null
) {

    val moshi: Moshi = Moshi.Builder()
        .add(NullSafeWireDefaultsFactory())
        .addLast(KotlinJsonAdapterFactory())
        .build()

    private val okHttpClient: OkHttpClient by lazy {
        okHttpClientOverride ?: OkHttpClient.Builder()
            .connectTimeout(config.connectTimeoutSeconds, TimeUnit.SECONDS)
            .readTimeout(config.readTimeoutSeconds, TimeUnit.SECONDS)
            .writeTimeout(config.writeTimeoutSeconds, TimeUnit.SECONDS)
            .build()
    }

    private val apiService: AgentApiService by lazy {
        apiServiceOverride ?: Retrofit.Builder()
            .baseUrl(config.normalizedBaseUrl)
            .client(okHttpClient)
            .addConverterFactory(MoshiConverterFactory.create(moshi))
            .build()
            .create(AgentApiService::class.java)
    }

    /**
     * Returns the current strictly isolated account identifier used to scope Room persistence
     * and cross-device thread discovery.
     * - Authenticated Supabase user -> `userId`
     * - Guest session -> `guest:<guestSessionId>` (isolated from authenticated accounts)
     * - Expired session -> previous user ID if known, else [DEFAULT_AGENT_ACCOUNT_ID]
     * - Unauthenticated -> [DEFAULT_AGENT_ACCOUNT_ID]
     */
    fun currentAccountUserId(): String {
        return when (val session = tokenProvider.sessionState.value) {
            is AgentAuthSessionState.AuthenticatedUser ->
                session.userId.trim().takeIf { it.isNotBlank() } ?: DEFAULT_AGENT_ACCOUNT_ID
            is AgentAuthSessionState.GuestSession ->
                "guest:${session.guestSessionId.trim().ifBlank { "anonymous" }}"
            is AgentAuthSessionState.Expired ->
                session.previousUserId?.trim()?.takeIf { it.isNotBlank() } ?: DEFAULT_AGENT_ACCOUNT_ID
            AgentAuthSessionState.Unauthenticated -> DEFAULT_AGENT_ACCOUNT_ID
        }
    }

    /**
     * Returns true when an authenticated Supabase user session is active and eligible for
     * cross-device account thread synchronization.
     */
    fun isAuthenticatedCrossDeviceAccount(): Boolean {
        val session = tokenProvider.sessionState.value
        return session is AgentAuthSessionState.AuthenticatedUser &&
            session.userId.isNotBlank() &&
            session.accessToken.isNotBlank()
    }

    fun resolveAbsoluteUrl(rawUrl: String): String {
        val trimmed = rawUrl.trim()
        if (trimmed.isBlank()) return ""
        return if (trimmed.startsWith("http://", ignoreCase = true) ||
            trimmed.startsWith("https://", ignoreCase = true)
        ) {
            trimmed
        } else {
            config.normalizedBaseUrl + trimmed.removePrefix("/")
        }
    }

    suspend fun getHealth(): AgentApiResult<AgentHealthResponse> =
        executeWithPolicy(isIdempotentGet = true) { headers ->
            apiService.getHealth(headers)
        }

    suspend fun getSkills(): AgentApiResult<AgentSkillsResponse> =
        executeWithPolicy(isIdempotentGet = true) { headers ->
            apiService.getSkills(headers)
        }

    suspend fun startRun(request: AgentStartRequest): AgentApiResult<AgentRun> =
        mapNormalizedRun(
            executeWithPolicy(isIdempotentGet = false) { headers ->
                apiService.startRun(request, headers)
            }
        )

    suspend fun continueRun(request: AgentContinueRequest): AgentApiResult<AgentRun> =
        mapNormalizedRun(
            executeWithPolicy(isIdempotentGet = false) { headers ->
                apiService.continueRun(request, headers)
            }
        )

    suspend fun approveAction(request: AgentApproveRequest): AgentApiResult<AgentRun> =
        mapNormalizedRun(
            executeWithPolicy(isIdempotentGet = false) { headers ->
                apiService.approveAction(request, headers)
            }
        )

    suspend fun cancelRun(request: AgentCancelRequest): AgentApiResult<AgentRun> =
        mapNormalizedRun(
            executeWithPolicy(isIdempotentGet = false) { headers ->
                apiService.cancelRun(request, headers)
            }
        )

    suspend fun getRunStatus(runId: String): AgentApiResult<AgentRun> =
        mapNormalizedRun(
            executeWithPolicy(isIdempotentGet = true) { headers ->
                apiService.getRunStatus(runId, headers)
            }
        )

    /**
     * Fetches persisted conversation history ordered by `seq`, incremental `afterSeq` sync,
     * pagination cursor, and active runs for [threadId]
     * (`GET /api/v1/agent/status?mode=messages&threadId=<id>&afterSeq=<seq>&limit=100`).
     */
    suspend fun getThreadHistoryStatus(
        threadId: String,
        limit: Int = 100,
        beforeCreatedAt: String? = null,
        beforeId: String? = null,
        afterSeq: Long? = null
    ): AgentApiResult<com.example.agent.model.AgentThreadStatusResponse> {
        val v12 = executeWithPolicy(isIdempotentGet = true) { headers ->
            apiService.getThreadMessagesV12(
                mode = "messages",
                threadId = threadId,
                afterSeq = afterSeq,
                limit = limit,
                beforeCreatedAt = beforeCreatedAt,
                beforeId = beforeId,
                headers = headers
            )
        }
        val raw = if (v12 is AgentApiResult.NetworkError && v12.exception is UnsupportedOperationException) {
            executeWithPolicy(isIdempotentGet = true) { headers ->
                apiService.getThreadHistoryStatus(
                    threadId = threadId,
                    limit = if (limit == 100) 50 else limit,
                    beforeCreatedAt = beforeCreatedAt,
                    beforeId = beforeId,
                    headers = headers
                )
            }
        } else {
            v12
        }
        return when (raw) {
            is AgentApiResult.Success -> raw.copy(data = raw.data.normalized())
            is AgentApiResult.UnauthorizedSessionExpired -> raw
            is AgentApiResult.HttpError -> raw
            is AgentApiResult.NetworkError -> raw
        }
    }

    /**
     * Fetches account-wide conversation threads for the authenticated user
     * (`GET /api/v1/agent/status?mode=threads&limit=50&beforeUpdatedAt=...&beforeId=...`).
     */
    suspend fun getAccountThreads(
        limit: Int = 50,
        beforeUpdatedAt: String? = null,
        beforeId: String? = null
    ): AgentApiResult<com.example.agent.model.AgentThreadsListResponse> {
        val pairedBeforeUpdatedAt = if (!beforeUpdatedAt.isNullOrBlank() && !beforeId.isNullOrBlank()) beforeUpdatedAt else null
        val pairedBeforeId = if (pairedBeforeUpdatedAt != null) beforeId else null
        val v12 = executeWithPolicy(isIdempotentGet = true) { headers ->
            apiService.getThreadsV12(
                mode = "threads",
                limit = limit.coerceIn(1, 100),
                beforeUpdatedAt = pairedBeforeUpdatedAt,
                beforeId = pairedBeforeId,
                headers = headers
            )
        }
        return if (v12 is AgentApiResult.NetworkError && v12.exception is UnsupportedOperationException) {
            executeWithPolicy(isIdempotentGet = true) { headers ->
                apiService.getAccountThreads(
                    threads = 1,
                    limit = limit.coerceIn(1, 100),
                    beforeUpdatedAt = pairedBeforeUpdatedAt,
                    beforeId = pairedBeforeId,
                    headers = headers
                )
            }
        } else {
            v12
        }
    }

    /**
     * Fetches archived conversation threads (`GET /api/v1/agent/status?mode=archived&limit=50`).
     */
    suspend fun getArchivedThreads(
        limit: Int = 50,
        beforeUpdatedAt: String? = null,
        beforeId: String? = null
    ): AgentApiResult<com.example.agent.model.AgentThreadsListResponse> {
        val pairedBeforeUpdatedAt = if (!beforeUpdatedAt.isNullOrBlank() && !beforeId.isNullOrBlank()) beforeUpdatedAt else null
        val pairedBeforeId = if (pairedBeforeUpdatedAt != null) beforeId else null
        return executeWithPolicy(isIdempotentGet = true) { headers ->
            apiService.getArchivedThreads(
                mode = "archived",
                limit = limit.coerceIn(1, 100),
                beforeUpdatedAt = pairedBeforeUpdatedAt,
                beforeId = pairedBeforeId,
                headers = headers
            )
        }
    }

    /**
     * Fetches user projects (`GET /api/v1/agent/status?mode=projects`).
     */
    suspend fun getProjects(): AgentApiResult<com.example.agent.model.AgentProjectsListResponse> =
        executeWithPolicy(isIdempotentGet = true) { headers ->
            apiService.getProjects(mode = "projects", headers = headers)
        }

    /**
     * Fetches active conversations belonging to a project
     * (`GET /api/v1/agent/status?mode=project&projectId=<uuid>&limit=50`).
     */
    suspend fun getProjectThreads(
        projectId: String,
        limit: Int = 50,
        beforeUpdatedAt: String? = null,
        beforeId: String? = null
    ): AgentApiResult<com.example.agent.model.AgentThreadsListResponse> {
        val pairedBeforeUpdatedAt = if (!beforeUpdatedAt.isNullOrBlank() && !beforeId.isNullOrBlank()) beforeUpdatedAt else null
        val pairedBeforeId = if (pairedBeforeUpdatedAt != null) beforeId else null
        return executeWithPolicy(isIdempotentGet = true) { headers ->
            apiService.getProjectThreads(
                mode = "project",
                projectId = projectId.trim(),
                limit = limit.coerceIn(1, 100),
                beforeUpdatedAt = pairedBeforeUpdatedAt,
                beforeId = pairedBeforeId,
                headers = headers
            )
        }
    }

    /**
     * Searches active non-incognito conversations by title and visible message text
     * (`GET /api/v1/agent/status?mode=search&q=<text>&limit=50`).
     */
    suspend fun searchThreads(
        query: String,
        limit: Int = 50
    ): AgentApiResult<AgentThreadSearchResponse> =
        executeWithPolicy(isIdempotentGet = true) { headers ->
            apiService.searchThreads(
                mode = "search",
                query = query.trim(),
                limit = limit.coerceIn(1, 100),
                headers = headers
            )
        }

    /**
     * Renames a thread (`POST /api/v1/agent/status` with `{ action: "rename_thread", threadId, title }`).
     */
    suspend fun renameThread(
        threadId: String,
        title: String
    ): AgentApiResult<AgentThreadActionResponse> =
        executeWithPolicy(isIdempotentGet = false) { headers ->
            apiService.postThreadStatusAction(
                request = AgentThreadActionRequest(
                    action = "rename_thread",
                    threadId = threadId.trim(),
                    title = title.trim().take(60)
                ),
                headers = headers
            )
        }

    /**
     * Pins an active thread (`POST /api/v1/agent/status` with `{ action: "pin_thread", threadId }`).
     */
    suspend fun pinThread(
        threadId: String
    ): AgentApiResult<AgentThreadActionResponse> =
        executeWithPolicy(isIdempotentGet = false) { headers ->
            apiService.postThreadStatusAction(
                request = AgentThreadActionRequest(
                    action = "pin_thread",
                    threadId = threadId.trim()
                ),
                headers = headers
            )
        }

    /**
     * Unpins a thread (`POST /api/v1/agent/status` with `{ action: "unpin_thread", threadId }`).
     */
    suspend fun unpinThread(
        threadId: String
    ): AgentApiResult<AgentThreadActionResponse> =
        executeWithPolicy(isIdempotentGet = false) { headers ->
            apiService.postThreadStatusAction(
                request = AgentThreadActionRequest(
                    action = "unpin_thread",
                    threadId = threadId.trim()
                ),
                headers = headers
            )
        }

    /**
     * Archives a single thread (`POST /api/v1/agent/status` with `{ action: "archive_thread", threadId }`).
     */
    suspend fun archiveThread(
        threadId: String
    ): AgentApiResult<AgentThreadActionResponse> =
        executeWithPolicy(isIdempotentGet = false) { headers ->
            apiService.postThreadStatusAction(
                request = AgentThreadActionRequest(
                    action = "archive_thread",
                    threadId = threadId.trim()
                ),
                headers = headers
            )
        }

    /**
     * Archives one or more threads (`archive_thread` for 1 ID, `archive_threads` for a batch up to 100).
     */
    suspend fun archiveThreads(
        threadIds: List<String>
    ): AgentApiResult<AgentThreadActionResponse> {
        val cleanIds = threadIds.map { it.trim() }.filter { it.isNotEmpty() }.distinct().take(100)
        if (cleanIds.size == 1) {
            return archiveThread(cleanIds.first())
        }
        return executeWithPolicy(isIdempotentGet = false) { headers ->
            apiService.postThreadStatusAction(
                request = AgentThreadActionRequest(
                    action = "archive_threads",
                    threadIds = cleanIds
                ),
                headers = headers
            )
        }
    }

    /**
     * Unarchives a single thread (`POST /api/v1/agent/status` with `{ action: "unarchive_thread", threadId }`).
     */
    suspend fun unarchiveThread(
        threadId: String
    ): AgentApiResult<AgentThreadActionResponse> =
        executeWithPolicy(isIdempotentGet = false) { headers ->
            apiService.postThreadStatusAction(
                request = AgentThreadActionRequest(
                    action = "unarchive_thread",
                    threadId = threadId.trim()
                ),
                headers = headers
            )
        }

    /**
     * Unarchives one or more threads (`unarchive_thread` for 1 ID, `unarchive_threads` for a batch up to 100).
     */
    suspend fun unarchiveThreads(
        threadIds: List<String>
    ): AgentApiResult<AgentThreadActionResponse> {
        val cleanIds = threadIds.map { it.trim() }.filter { it.isNotEmpty() }.distinct().take(100)
        if (cleanIds.size == 1) {
            return unarchiveThread(cleanIds.first())
        }
        return executeWithPolicy(isIdempotentGet = false) { headers ->
            apiService.postThreadStatusAction(
                request = AgentThreadActionRequest(
                    action = "unarchive_threads",
                    threadIds = cleanIds
                ),
                headers = headers
            )
        }
    }

    /**
     * Moves or removes one or more threads into/from a project (`move_thread` / `move_threads`).
     * Always serializes `"projectId"` explicitly (including `"projectId": null` when removing from a project).
     */
    suspend fun moveThreads(
        threadIds: List<String>,
        projectId: String?
    ): AgentApiResult<AgentThreadActionResponse> {
        val cleanIds = threadIds.map { it.trim() }.filter { it.isNotEmpty() }.distinct().take(100)
        val cleanProjectId = projectId?.trim()?.takeIf { it.isNotEmpty() }
        val jsonPayload = buildMoveThreadsJsonPayload(threadIds = cleanIds, projectId = cleanProjectId)
        val body = jsonPayload.toRequestBody("application/json; charset=utf-8".toMediaTypeOrNull())
        val rawResult = executeWithPolicy(isIdempotentGet = false) { headers ->
            apiService.postThreadStatusActionRaw(body = body, headers = headers)
        }
        return if (rawResult is AgentApiResult.NetworkError && rawResult.exception is UnsupportedOperationException) {
            executeWithPolicy(isIdempotentGet = false) { headers ->
                val actionName = if (cleanIds.size == 1) "move_thread" else "move_threads"
                apiService.postThreadStatusAction(
                    request = AgentThreadActionRequest(
                        action = actionName,
                        threadId = cleanIds.singleOrNull(),
                        threadIds = if (cleanIds.size > 1) cleanIds else null,
                        projectId = cleanProjectId
                    ),
                    headers = headers
                )
            }
        } else {
            rawResult
        }
    }

    /**
     * Creates a project (`POST /api/v1/agent/status` with `{ action: "create_project", name, threadIds? }`).
     */
    suspend fun createProject(
        name: String,
        threadIds: List<String>? = null
    ): AgentApiResult<AgentThreadActionResponse> {
        val cleanName = name.trim().take(40)
        val cleanIds = threadIds?.map { it.trim() }?.filter { it.isNotEmpty() }?.distinct()?.take(100)
            ?.takeIf { it.isNotEmpty() }
        return executeWithPolicy(isIdempotentGet = false) { headers ->
            apiService.postThreadStatusAction(
                request = AgentThreadActionRequest(
                    action = "create_project",
                    name = cleanName,
                    threadIds = cleanIds
                ),
                headers = headers
            )
        }
    }

    /**
     * Deletes a thread (`POST /api/v1/agent/status` with `{ action: "delete_thread", threadId, confirm: true }`).
     */
    suspend fun deleteThread(
        threadId: String,
        confirm: Boolean = true
    ): AgentApiResult<AgentThreadActionResponse> =
        executeWithPolicy(isIdempotentGet = false) { headers ->
            apiService.postThreadStatusAction(
                request = AgentThreadActionRequest(
                    action = "delete_thread",
                    threadId = threadId.trim(),
                    confirm = confirm
                ),
                headers = headers
            )
        }

    /**
     * Deletes one or more threads (`delete_thread` for 1 ID, `delete_threads` for a batch up to 100).
     */
    suspend fun deleteThreads(
        threadIds: List<String>,
        confirm: Boolean = true
    ): AgentApiResult<AgentThreadActionResponse> {
        val cleanIds = threadIds.map { it.trim() }.filter { it.isNotEmpty() }.distinct().take(100)
        if (cleanIds.size == 1) {
            return deleteThread(cleanIds.first(), confirm = confirm)
        }
        return executeWithPolicy(isIdempotentGet = false) { headers ->
            apiService.postThreadStatusAction(
                request = AgentThreadActionRequest(
                    action = "delete_threads",
                    threadIds = cleanIds,
                    confirm = confirm
                ),
                headers = headers
            )
        }
    }

    /**
     * Lists persisted artifacts (`GET /api/v1/agent/artifacts/list?limit=30`).
     */
    suspend fun listArtifacts(
        limit: Int = 30,
        beforeCreatedAt: String? = null,
        beforeId: String? = null
    ): AgentApiResult<AgentArtifactListResponse> =
        executeWithPolicy(isIdempotentGet = true) { headers ->
            apiService.listArtifacts(
                limit = limit,
                beforeCreatedAt = beforeCreatedAt,
                beforeId = beforeId,
                headers = headers
            )
        }

    /**
     * Requests a backend typed preview for an artifact (`POST /api/v1/agent/artifacts/typed-preview`).
     */
    suspend fun getArtifactTypedPreview(
        request: AgentArtifactTypedPreviewRequest
    ): AgentApiResult<AgentArtifactTypedPreviewResponse> {
        val raw = executeWithPolicy(isIdempotentGet = false) { headers ->
            apiService.getArtifactTypedPreview(request = request, headers = headers)
        }
        return when (raw) {
            is AgentApiResult.Success -> raw.copy(data = raw.data.unwrapped())
            is AgentApiResult.UnauthorizedSessionExpired -> raw
            is AgentApiResult.HttpError -> raw
            is AgentApiResult.NetworkError -> raw
        }
    }

    /**
     * Renames an artifact (`POST /api/v1/agent/artifacts/rename`).
     */
    suspend fun renameArtifact(
        artifactId: String,
        title: String
    ): AgentApiResult<AgentArtifactRenameResponse> =
        executeWithPolicy(isIdempotentGet = false) { headers ->
            apiService.renameArtifact(
                request = AgentArtifactRenameRequest(artifactId = artifactId, title = title.trim()),
                headers = headers
            )
        }

    /**
     * Deletes an artifact from library (`POST /api/v1/agent/artifacts/delete` with `confirm: true`).
     */
    suspend fun deleteArtifact(
        artifactId: String,
        confirm: Boolean = true
    ): AgentApiResult<AgentArtifactDeleteResponse> =
        executeWithPolicy(isIdempotentGet = false) { headers ->
            apiService.deleteArtifact(
                request = AgentArtifactDeleteRequest(artifactId = artifactId, confirm = confirm),
                headers = headers
            )
        }

    // ========================================================================
    // Part B: Multiplexed Library Uploads & Message Actions
    // ========================================================================

    private fun isLikelyUuid(value: String?): Boolean {
        val clean = value?.trim()?.takeIf { it.isNotEmpty() } ?: return false
        return runCatching { java.util.UUID.fromString(clean) }.isSuccess
    }

    private fun logDebugAction(operation: String, fields: String) {
        runCatching {
            android.util.Log.d("DexCalcAgent", "op=$operation $fields")
        }
    }

    /**
     * Reserve or deduplicate an upload via `POST /api/v1/agent/status?resource=uploads`.
     */
    suspend fun reserveLibraryUpload(
        request: AgentLibraryUploadReserveRequest
    ): AgentApiResult<AgentLibraryUploadReserveResponse> {
        val result = executeWithPolicy(isIdempotentGet = false) { headers ->
            apiService.reserveLibraryUpload(resource = "uploads", request = request, headers = headers)
        }
        when (result) {
            is AgentApiResult.Success -> logDebugAction(
                operation = "reserve_upload",
                fields = "method=POST path=/api/v1/agent/status?resource=uploads " +
                    "http=${result.wireDiagnostics.httpCode ?: 200} " +
                    "result=${if (result.data.deduplicated) "deduplicated" else "new"} " +
                    "uploadId=${result.data.effectiveUploadId.ifBlank { "-" }} errorCode=none"
            )
            is AgentApiResult.HttpError -> logDebugAction(
                operation = "reserve_upload",
                fields = "method=POST path=/api/v1/agent/status?resource=uploads " +
                    "http=${result.httpCode} result=failed errorCode=${result.errorCode ?: "HTTP_${result.httpCode}"}"
            )
            is AgentApiResult.UnauthorizedSessionExpired -> logDebugAction(
                operation = "reserve_upload",
                fields = "method=POST path=/api/v1/agent/status?resource=uploads " +
                    "http=${result.httpCode} result=failed errorCode=${result.errorCode}"
            )
            is AgentApiResult.NetworkError -> logDebugAction(
                operation = "reserve_upload",
                fields = "method=POST path=/api/v1/agent/status?resource=uploads " +
                    "http=none result=failed errorCode=${if (result.isTimeout) "NETWORK_TIMEOUT" else "NETWORK_ERROR"}"
            )
        }
        return result
    }

    /**
     * Finalize and verify a library upload via `POST /api/v1/agent/status?resource=upload-complete`.
     */
    suspend fun completeLibraryUpload(
        request: AgentLibraryUploadCompleteRequest
    ): AgentApiResult<AgentLibraryUploadCompleteResponse> {
        val result = executeWithPolicy(isIdempotentGet = false) { headers ->
            apiService.completeLibraryUpload(resource = "upload-complete", request = request, headers = headers)
        }
        when (result) {
            is AgentApiResult.Success -> logDebugAction(
                operation = "complete_upload",
                fields = "method=POST path=/api/v1/agent/status?resource=upload-complete " +
                    "http=${result.wireDiagnostics.httpCode ?: 200} " +
                    "status=${result.data.effectiveStatus} errorCode=none"
            )
            is AgentApiResult.HttpError -> logDebugAction(
                operation = "complete_upload",
                fields = "method=POST path=/api/v1/agent/status?resource=upload-complete " +
                    "http=${result.httpCode} errorCode=${result.errorCode ?: "HTTP_${result.httpCode}"}"
            )
            is AgentApiResult.UnauthorizedSessionExpired -> logDebugAction(
                operation = "complete_upload",
                fields = "method=POST path=/api/v1/agent/status?resource=upload-complete " +
                    "http=${result.httpCode} errorCode=${result.errorCode}"
            )
            is AgentApiResult.NetworkError -> logDebugAction(
                operation = "complete_upload",
                fields = "method=POST path=/api/v1/agent/status?resource=upload-complete " +
                    "http=none errorCode=${if (result.isTimeout) "NETWORK_TIMEOUT" else "NETWORK_ERROR"}"
            )
        }
        return result
    }

    /**
     * List, search, filter, and paginate uploads via `GET /api/v1/agent/status?resource=uploads&kind=all&limit=50`.
     */
    suspend fun listLibraryUploads(
        kind: String? = "all",
        query: String? = null,
        cursor: String? = null,
        limit: Int? = 50
    ): AgentApiResult<AgentLibraryListResponse> {
        val resolvedKind = kind?.trim()?.lowercase()?.takeIf { it.isNotBlank() } ?: "all"
        val resolvedQuery = query?.trim()?.takeIf { it.isNotBlank() }
        val resolvedCursor = cursor?.trim()?.takeIf { it.isNotBlank() }
        val resolvedLimit = limit ?: 50
        val result = executeWithPolicy(isIdempotentGet = true) { headers ->
            apiService.listLibraryUploads(
                resource = "uploads",
                kind = resolvedKind,
                query = resolvedQuery,
                cursor = resolvedCursor,
                limit = resolvedLimit,
                headers = headers
            )
        }
        val queryDesc = buildString {
            append("/api/v1/agent/status?resource=uploads&kind=").append(resolvedKind)
            if (resolvedQuery != null) append("&q=<present>")
            if (resolvedCursor != null) append("&cursor=<present>")
            append("&limit=").append(resolvedLimit)
        }
        when (result) {
            is AgentApiResult.Success -> logDebugAction(
                operation = "list_library",
                fields = "method=GET path=$queryDesc http=${result.wireDiagnostics.httpCode ?: 200} " +
                    "errorCode=none count=${result.data.effectiveItems.size} hasMore=${result.data.hasMore}"
            )
            is AgentApiResult.HttpError -> logDebugAction(
                operation = "list_library",
                fields = "method=GET path=$queryDesc http=${result.httpCode} " +
                    "errorCode=${result.errorCode ?: "HTTP_${result.httpCode}"} count=0"
            )
            is AgentApiResult.UnauthorizedSessionExpired -> logDebugAction(
                operation = "list_library",
                fields = "method=GET path=$queryDesc http=${result.httpCode} " +
                    "errorCode=${result.errorCode} count=0"
            )
            is AgentApiResult.NetworkError -> logDebugAction(
                operation = "list_library",
                fields = "method=GET path=$queryDesc http=none " +
                    "errorCode=${if (result.isTimeout) "NETWORK_TIMEOUT" else "NETWORK_ERROR"} count=0"
            )
        }
        return result
    }

    /**
     * Resolve fresh short-lived signed URLs for a single upload via
     * `GET /api/v1/agent/status?resource=upload&uploadId=...`.
     */
    suspend fun resolveLibraryUpload(
        uploadId: String
    ): AgentApiResult<AgentLibrarySingleUploadResponse> =
        executeWithPolicy(isIdempotentGet = true) { headers ->
            apiService.resolveLibraryUpload(resource = "upload", uploadId = uploadId, headers = headers)
        }

    /**
     * Soft-delete a library upload via `DELETE /api/v1/agent/status?resource=upload&uploadId=...`.
     */
    suspend fun deleteLibraryUpload(
        uploadId: String
    ): AgentApiResult<AgentLibraryDeleteResponse> =
        executeWithPolicy(isIdempotentGet = false) { headers ->
            apiService.deleteLibraryUpload(resource = "upload", uploadId = uploadId, headers = headers)
        }

    /**
     * Persists or clears message feedback via `POST /api/v1/agent/start` with
     * `{ "action": "feedback", "messageId": "...", "rating": "up" | "down" | null }`.
     * Explicit JSON null serialization guarantees `"rating": null` is sent on the wire when clearing.
     */
    suspend fun submitMessageFeedback(
        messageId: String,
        rating: String?,
        reason: String? = null
    ): AgentApiResult<AgentFeedbackResponse> {
        val cleanId = messageId.trim()
        val idPresent = cleanId.isNotEmpty()
        val idIsUuid = isLikelyUuid(cleanId)
        val jsonPayload = buildFeedbackJsonPayload(messageId = cleanId, rating = rating, reason = reason)
        val body = jsonPayload.toRequestBody("application/json; charset=utf-8".toMediaTypeOrNull())
        val result = executeWithPolicy(isIdempotentGet = false) { headers ->
            apiService.submitMessageFeedback(body = body, headers = headers)
        }
        val ratingLabel = rating ?: "null"
        when (result) {
            is AgentApiResult.Success -> logDebugAction(
                operation = "feedback",
                fields = "method=POST path=/api/v1/agent/start messageIdPresent=$idPresent " +
                    "isUuid=$idIsUuid rating=$ratingLabel http=${result.wireDiagnostics.httpCode ?: 200} errorCode=none"
            )
            is AgentApiResult.HttpError -> logDebugAction(
                operation = "feedback",
                fields = "method=POST path=/api/v1/agent/start messageIdPresent=$idPresent " +
                    "isUuid=$idIsUuid rating=$ratingLabel http=${result.httpCode} " +
                    "errorCode=${result.errorCode ?: "HTTP_${result.httpCode}"}"
            )
            is AgentApiResult.UnauthorizedSessionExpired -> logDebugAction(
                operation = "feedback",
                fields = "method=POST path=/api/v1/agent/start messageIdPresent=$idPresent " +
                    "isUuid=$idIsUuid rating=$ratingLabel http=${result.httpCode} errorCode=${result.errorCode}"
            )
            is AgentApiResult.NetworkError -> logDebugAction(
                operation = "feedback",
                fields = "method=POST path=/api/v1/agent/start messageIdPresent=$idPresent " +
                    "isUuid=$idIsUuid rating=$ratingLabel http=none " +
                    "errorCode=${if (result.isTimeout) "NETWORK_TIMEOUT" else "NETWORK_ERROR"}"
            )
        }
        return result
    }

    /**
     * Regenerates an assistant message via `POST /api/v1/agent/start` with
     * `{ "action": "regenerate", "messageId": "..." }`.
     */
    suspend fun regenerateMessage(
        request: AgentRegenerateRequest
    ): AgentApiResult<AgentRun> {
        val cleanId = request.messageId.trim()
        val idPresent = cleanId.isNotEmpty()
        val idIsUuid = isLikelyUuid(cleanId)
        val result = mapNormalizedRun(
            executeWithPolicy(isIdempotentGet = false) { headers ->
                apiService.regenerateMessage(request = request, headers = headers)
            }
        )
        when (result) {
            is AgentApiResult.Success -> logDebugAction(
                operation = "regenerate",
                fields = "method=POST path=/api/v1/agent/start messageIdPresent=$idPresent " +
                    "isUuid=$idIsUuid runId=${result.data.runId.ifBlank { "-" }} " +
                    "status=${result.data.status} http=${result.wireDiagnostics.httpCode ?: 200} errorCode=none"
            )
            is AgentApiResult.HttpError -> logDebugAction(
                operation = "regenerate",
                fields = "method=POST path=/api/v1/agent/start messageIdPresent=$idPresent " +
                    "isUuid=$idIsUuid runId=- status=failed http=${result.httpCode} " +
                    "errorCode=${result.errorCode ?: "HTTP_${result.httpCode}"}"
            )
            is AgentApiResult.UnauthorizedSessionExpired -> logDebugAction(
                operation = "regenerate",
                fields = "method=POST path=/api/v1/agent/start messageIdPresent=$idPresent " +
                    "isUuid=$idIsUuid runId=- status=failed http=${result.httpCode} errorCode=${result.errorCode}"
            )
            is AgentApiResult.NetworkError -> logDebugAction(
                operation = "regenerate",
                fields = "method=POST path=/api/v1/agent/start messageIdPresent=$idPresent " +
                    "isUuid=$idIsUuid runId=- status=failed http=none " +
                    "errorCode=${if (result.isTimeout) "NETWORK_TIMEOUT" else "NETWORK_ERROR"}"
            )
        }
        return result
    }

    /**
     * Step 1 of legacy attachment flow: reserve a signed upload URL (`POST /api/v1/agent/attachments/upload-url`).
     */
    suspend fun reserveAttachmentUploadUrl(
        request: AgentAttachmentUploadUrlRequest
    ): AgentApiResult<AgentAttachmentUploadUrlResponse> =
        executeWithPolicy(isIdempotentGet = false) { headers ->
            apiService.reserveAttachmentUploadUrl(request, headers)
        }

    /**
     * Step 2 of attachment flow: direct raw-byte transfer (`PUT` or backend-specified method) to `<uploadUrl>`.
     * - Sends exact raw file bytes (never multipart, never JSON, never base64, never user Bearer token).
     * - Preserves exact returned headers including `Content-Type` without mutating charset.
     * - Never logs `uploadUrl` (which embeds a one-time upload token).
     */
    suspend fun uploadAttachmentBytesToSignedUrl(
        uploadUrl: String,
        bytes: ByteArray,
        contentType: String,
        headers: Map<String, String> = emptyMap(),
        method: String = "PUT",
        onUploadProgress: ((Float) -> Unit)? = null
    ): AgentApiResult<Unit> {
        if (uploadUrl.isBlank()) {
            logDebugAction(
                operation = "signed_put",
                fields = "http=400 bytes=${bytes.size} mime=$contentType errorCode=INVALID_UPLOAD_URL"
            )
            return AgentApiResult.HttpError(
                httpCode = 400,
                errorCode = "INVALID_UPLOAD_URL",
                errorBody = null,
                message = "Signed upload URL is missing."
            )
        }
        if (bytes.isEmpty()) {
            logDebugAction(
                operation = "signed_put",
                fields = "http=400 bytes=0 mime=$contentType errorCode=ATTACHMENT_EMPTY"
            )
            return AgentApiResult.HttpError(
                httpCode = 400,
                errorCode = "ATTACHMENT_EMPTY",
                errorBody = null,
                message = "Attachment file bytes are empty."
            )
        }
        val normalizedHeaders = LinkedHashMap<String, String>()
        headers.forEach { (k, v) ->
            // Never forward user Bearer Authorization tokens to storage signed URLs unless backend explicitly provided a non-user header
            if (!k.equals("Authorization", ignoreCase = true)) {
                normalizedHeaders[k] = v
            }
        }
        val effectiveContentType = normalizedHeaders.entries
            .firstOrNull { it.key.equals("Content-Type", ignoreCase = true) }
            ?.value
            ?.takeIf { it.isNotBlank() }
            ?: contentType.ifBlank { "application/octet-stream" }
        if (normalizedHeaders.keys.none { it.equals("Content-Type", ignoreCase = true) }) {
            normalizedHeaders["Content-Type"] = effectiveContentType
        }

        signedUrlUploaderOverride?.let { override ->
            onUploadProgress?.invoke(0.5f)
            val overrideRes = override.uploadBytes(uploadUrl, bytes, effectiveContentType, normalizedHeaders)
            if (overrideRes is AgentApiResult.Success) {
                onUploadProgress?.invoke(1f)
            }
            logDebugAction(
                operation = "signed_put",
                fields = "http=${overrideRes.wireDiagnostics.httpCode ?: if (overrideRes is AgentApiResult.Success) 200 else -1} " +
                    "bytes=${bytes.size} mime=$effectiveContentType"
            )
            return overrideRes
        }
        return withContext(Dispatchers.IO) {
            try {
                // Build raw RequestBody with exact Content-Type header (never adds "; charset=utf-8")
                val rawMediaType = effectiveContentType.toMediaTypeOrNull()
                val requestBody = object : okhttp3.RequestBody() {
                    override fun contentType(): okhttp3.MediaType? = rawMediaType
                    override fun contentLength(): Long = bytes.size.toLong()
                    override fun writeTo(sink: okio.BufferedSink) {
                        val total = bytes.size.coerceAtLeast(1)
                        val chunkSize = 8 * 1024
                        var offset = 0
                        while (offset < bytes.size) {
                            val count = minOf(chunkSize, bytes.size - offset)
                            sink.write(bytes, offset, count)
                            offset += count
                            onUploadProgress?.invoke((offset.toFloat() / total.toFloat()).coerceIn(0f, 1f))
                        }
                    }
                }
                val httpMethod = method.trim().uppercase().ifBlank { "PUT" }
                val reqBuilder = Request.Builder()
                    .url(uploadUrl)
                    .method(httpMethod, requestBody)
                normalizedHeaders.forEach { (k, v) ->
                    reqBuilder.header(k, v)
                }
                okHttpClient.newCall(reqBuilder.build()).execute().use { response ->
                    val diag = AgentWireDiagnostics(httpCode = response.code, jwtAttached = false)
                    logDebugAction(
                        operation = "signed_put",
                        fields = "http=${response.code} bytes=${bytes.size} mime=$effectiveContentType"
                    )
                    if (response.isSuccessful) {
                        AgentApiResult.Success(Unit, diag)
                    } else {
                        val errBody = runCatching { response.body?.string()?.take(512) }.getOrNull()
                        val (parsedCode, parsedMsg) = parseBackendError(errBody)
                        val isExpiredUrl = response.code in listOf(400, 401, 403) &&
                            (errBody?.contains("expired", ignoreCase = true) == true ||
                                errBody?.contains("invalid signature", ignoreCase = true) == true ||
                                errBody?.contains("signature", ignoreCase = true) == true ||
                                parsedCode?.contains("EXPIRED", ignoreCase = true) == true)
                        AgentApiResult.HttpError(
                            httpCode = response.code,
                            errorCode = if (isExpiredUrl) "UPLOAD_URL_EXPIRED" else (parsedCode ?: "STORAGE_PUT_HTTP_${response.code}"),
                            errorBody = errBody,
                            message = parsedMsg ?: "Storage upload failed (HTTP ${response.code}).",
                            wireDiagnostics = diag
                        )
                    }
                }
            } catch (e: IOException) {
                val isTimeout = e is java.net.SocketTimeoutException
                logDebugAction(
                    operation = "signed_put",
                    fields = "http=none bytes=${bytes.size} mime=$effectiveContentType " +
                        "errorCode=${if (isTimeout) "NETWORK_TIMEOUT" else "NETWORK_ERROR"}"
                )
                AgentApiResult.NetworkError(
                    exception = e,
                    isTimeout = isTimeout,
                    message = if (isTimeout) {
                        "Timed out while uploading attachment bytes."
                    } else {
                        "Network error while uploading attachment bytes."
                    }
                )
            } catch (e: Exception) {
                logDebugAction(
                    operation = "signed_put",
                    fields = "http=none bytes=${bytes.size} mime=$effectiveContentType errorCode=CLIENT_ERROR"
                )
                AgentApiResult.NetworkError(
                    exception = e,
                    isTimeout = false,
                    message = "Failed to upload attachment bytes."
                )
            }
        }
    }

    /**
     * Step 3 of attachment flow: finalize attachment (`POST /api/v1/agent/attachments/complete`).
     */
    suspend fun completeAttachmentUpload(
        request: AgentAttachmentCompleteRequest
    ): AgentApiResult<AgentAttachmentCompleteResponse> =
        executeWithPolicy(isIdempotentGet = false) { headers ->
            apiService.completeAttachmentUpload(request, headers)
        }

    /**
     * Step 4 / Preview resolution: resolve short-lived signed read URLs (`POST /api/v1/agent/attachments/resolve`).
     */
    suspend fun resolveAttachments(
        request: AgentAttachmentResolveRequest
    ): AgentApiResult<AgentAttachmentResolveResponse> =
        executeWithPolicy(isIdempotentGet = false) { headers ->
            apiService.resolveAttachments(request, headers)
        }

    // ========================================================================
    // V2 Artifact Resolution, Preview & File Retrieval
    // ========================================================================

    /**
     * Resolves or refreshes preview and download URLs for an artifact (`POST /api/v1/agent/artifacts/resolve`).
     */
    suspend fun resolveArtifact(
        request: AgentArtifactResolveRequest
    ): AgentApiResult<AgentArtifactResolveResponse> =
        executeWithPolicy(isIdempotentGet = false) { headers ->
            apiService.resolveArtifact(request, headers)
        }

    /**
     * Resolves a single file's source content or download URL from an artifact (`POST /api/v1/agent/artifacts/resolve-file`).
     */
    suspend fun resolveArtifactFile(
        request: AgentArtifactResolveFileRequest
    ): AgentApiResult<AgentArtifactResolveFileResponse> =
        executeWithPolicy(isIdempotentGet = false) { headers ->
            apiService.resolveArtifactFile(request, headers)
        }

    /**
     * Fetches preview HTML via `GET /api/v1/agent/artifacts/preview?artifactId=<id>&token=<token>`.
     */
    suspend fun getArtifactPreviewHtml(
        artifactId: String,
        token: String? = null
    ): AgentApiResult<String> {
        val res = executeWithPolicy(isIdempotentGet = true) { headers ->
            apiService.getArtifactPreview(artifactId = artifactId, token = token, headers = headers)
        }
        return when (res) {
            is AgentApiResult.Success -> {
                val html = runCatching { res.data.string() }.getOrDefault("")
                AgentApiResult.Success(html, res.wireDiagnostics)
            }
            is AgentApiResult.HttpError -> res
            is AgentApiResult.UnauthorizedSessionExpired -> res
            is AgentApiResult.NetworkError -> res
        }
    }

    /**
     * Fetches raw bytes from a preview or download URL.
     * If the URL points to `/api/v1/agent/artifacts/preview`, delegates to [apiService] when possible
     * so unit test mocks of [AgentApiService] are honored before falling back to OkHttp.
     */
    suspend fun fetchArtifactUrlBytes(
        rawUrl: String
    ): AgentApiResult<ByteArray> {
        val trimmed = rawUrl.trim()
        if (trimmed.isBlank()) {
            return AgentApiResult.HttpError(
                httpCode = 400,
                errorCode = "INVALID_ARTIFACT_URL",
                errorBody = null,
                message = "Artifact URL is blank."
            )
        }

        artifactUrlFetcherOverride?.let { override ->
            return override.fetchBytes(trimmed)
        }

        // Check if this URL targets /api/v1/agent/artifacts/preview?artifactId=...&token=...
        if (trimmed.contains("api/v1/agent/artifacts/preview", ignoreCase = true)) {
            val queryPart = trimmed.substringAfter('?', "")
            val params = queryPart.split('&')
                .mapNotNull { part ->
                    val kv = part.split('=', limit = 2)
                    if (kv.isNotEmpty() && kv[0].isNotBlank()) {
                        java.net.URLDecoder.decode(kv[0], "UTF-8") to
                            java.net.URLDecoder.decode(kv.getOrElse(1) { "" }, "UTF-8")
                    } else null
                }.toMap()
            val artId = params["artifactId"]
            val tok = params["token"]
            if (!artId.isNullOrBlank()) {
                val previewRes = runCatching { getArtifactPreviewHtml(artId, tok) }.getOrNull()
                if (previewRes != null) {
                    return when (previewRes) {
                        is AgentApiResult.Success -> AgentApiResult.Success(
                            previewRes.data.toByteArray(Charsets.UTF_8),
                            previewRes.wireDiagnostics
                        )
                        is AgentApiResult.HttpError -> previewRes
                        is AgentApiResult.UnauthorizedSessionExpired -> previewRes
                        is AgentApiResult.NetworkError -> previewRes
                    }
                }
            }
        }

        val resolvedUrl = if (trimmed.startsWith("http://", ignoreCase = true) ||
            trimmed.startsWith("https://", ignoreCase = true)
        ) {
            trimmed
        } else {
            config.normalizedBaseUrl + trimmed.removePrefix("/")
        }

        return withContext(Dispatchers.IO) {
            try {
                val reqBuilder = Request.Builder().url(resolvedUrl).get()
                val isBackendOrigin = resolvedUrl.startsWith(config.normalizedBaseUrl, ignoreCase = true)
                var jwtAttached = false
                if (isBackendOrigin) {
                    val headers = buildHeaders(forceTokenRefresh = false)
                    jwtAttached = headers.containsKey("Authorization")
                    headers.forEach { (k, v) -> reqBuilder.header(k, v) }
                }
                okHttpClient.newCall(reqBuilder.build()).execute().use { response ->
                    val diag = AgentWireDiagnostics(httpCode = response.code, jwtAttached = jwtAttached)
                    if (response.isSuccessful) {
                        val bytes = response.body?.bytes() ?: ByteArray(0)
                        AgentApiResult.Success(bytes, diag)
                    } else {
                        val errBody = runCatching { response.body?.string() }.getOrNull()
                        val (parsedCode, parsedMsg) = parseBackendError(errBody)
                        AgentApiResult.HttpError(
                            httpCode = response.code,
                            errorCode = parsedCode ?: if (response.code in listOf(401, 403, 404, 410)) "ARTIFACT_URL_EXPIRED" else "ARTIFACT_FETCH_FAILED",
                            errorBody = errBody,
                            message = parsedMsg ?: "Artifact fetch failed with HTTP ${response.code}",
                            wireDiagnostics = diag
                        )
                    }
                }
            } catch (e: IOException) {
                val isTimeout = e is java.net.SocketTimeoutException
                AgentApiResult.NetworkError(
                    exception = e,
                    isTimeout = isTimeout,
                    message = if (isTimeout) "Timed out while downloading artifact." else "Network error while downloading artifact."
                )
            } catch (e: Exception) {
                AgentApiResult.NetworkError(
                    exception = e,
                    isTimeout = false,
                    message = e.message ?: "Failed to download artifact."
                )
            }
        }
    }

    // ========================================================================
    // Account, Profile, Avatar & Memory API (/api/v1/agent/memory)
    // ========================================================================

    /**
     * Executes a GET request against `/api/v1/agent/memory?mode=<mode>` and returns the raw JSON body string.
     */
    suspend fun getAgentMemoryRaw(
        mode: String,
        query: String? = null,
        limit: Int? = null,
        cursor: String? = null,
        refresh: Boolean? = null
    ): AgentApiResult<String> {
        val rawResult = executeWithPolicy(isIdempotentGet = true) { headers ->
            apiService.getAgentMemory(
                mode = mode,
                query = query?.trim()?.takeIf { it.isNotEmpty() },
                limit = limit,
                cursor = cursor?.trim()?.takeIf { it.isNotEmpty() },
                refresh = refresh,
                headers = headers
            )
        }
        return when (rawResult) {
            is AgentApiResult.Success -> {
                val json = runCatching { rawResult.data.string() }.getOrDefault("{}")
                AgentApiResult.Success(json, rawResult.wireDiagnostics)
            }
            is AgentApiResult.HttpError -> rawResult
            is AgentApiResult.UnauthorizedSessionExpired -> rawResult
            is AgentApiResult.NetworkError -> rawResult
        }
    }

    /**
     * Executes a POST request against `/api/v1/agent/memory` with a JSON payload string and returns the raw JSON response string.
     */
    suspend fun postAgentMemoryRaw(
        jsonPayload: String
    ): AgentApiResult<String> {
        val body = jsonPayload.toRequestBody("application/json; charset=utf-8".toMediaTypeOrNull())
        val rawResult = executeWithPolicy(isIdempotentGet = false) { headers ->
            apiService.postAgentMemory(body = body, headers = headers)
        }
        return when (rawResult) {
            is AgentApiResult.Success -> {
                val json = runCatching { rawResult.data.string() }.getOrDefault("{}")
                AgentApiResult.Success(json, rawResult.wireDiagnostics)
            }
            is AgentApiResult.HttpError -> rawResult
            is AgentApiResult.UnauthorizedSessionExpired -> rawResult
            is AgentApiResult.NetworkError -> rawResult
        }
    }

    /**
     * Uploads raw avatar image bytes directly to Supabase Storage using a signed upload token/URL
     * (`PUT {supabaseUrl}/storage/v1/object/upload/sign/{bucket}/{path}?token={token}`).
     */
    suspend fun uploadToSignedUrl(
        bucket: String = "avatars",
        path: String,
        token: String,
        signedUrl: String? = null,
        contentType: String = "image/jpeg",
        data: ByteArray
    ): AgentApiResult<Unit> {
        val cleanSigned = signedUrl?.trim()?.takeIf { it.isNotEmpty() }
        val supabaseBase = config.supabaseUrl.trim().trimEnd('/')
        val resolvedUrl = when {
            cleanSigned != null && (cleanSigned.startsWith("http://", ignoreCase = true) || cleanSigned.startsWith("https://", ignoreCase = true)) ->
                cleanSigned
            cleanSigned != null && supabaseBase.isNotEmpty() ->
                "$supabaseBase/${cleanSigned.trimStart('/')}"
            path.isNotBlank() && token.isNotBlank() && supabaseBase.isNotEmpty() -> {
                val cleanBucket = bucket.trim().trim('/').ifEmpty { "avatars" }
                val cleanPath = path.trim().trimStart('/')
                val encodedToken = runCatching { java.net.URLEncoder.encode(token.trim(), "UTF-8") }.getOrDefault(token.trim())
                "$supabaseBase/storage/v1/object/upload/sign/$cleanBucket/$cleanPath?token=$encodedToken"
            }
            else -> ""
        }
        return uploadAttachmentBytesToSignedUrl(
            uploadUrl = resolvedUrl,
            bytes = data,
            contentType = contentType,
            headers = mapOf(
                "Content-Type" to contentType,
                "x-upsert" to "true"
            ),
            method = "PUT"
        )
    }

    private fun mapNormalizedRun(result: AgentApiResult<AgentRun>): AgentApiResult<AgentRun> {
        return when (result) {
            is AgentApiResult.Success -> result.copy(data = result.data.normalized())
            is AgentApiResult.UnauthorizedSessionExpired -> result
            is AgentApiResult.HttpError -> result
            is AgentApiResult.NetworkError -> result
        }
    }

    /**
     * Deserializes a JSON string into a normalized [AgentRun] using the client's Moshi instance.
     */
    fun parseAgentRunJson(json: String): AgentRun? {
        return moshi.adapter(AgentRun::class.java).fromJson(json)?.normalized()
    }

    /**
     * Deserializes a JSON string into an [com.example.agent.model.AgentStructuredResponse] using the client's Moshi instance.
     */
    fun parseStructuredResponseJson(json: String): com.example.agent.model.AgentStructuredResponse? {
        return moshi.adapter(com.example.agent.model.AgentStructuredResponse::class.java).fromJson(json)
    }

    /**
     * Serializes an [AgentRun] to JSON for state persistence across process recreation.
     */
    fun toJson(run: AgentRun): String {
        return moshi.adapter(AgentRun::class.java).toJson(run.normalized())
    }

    fun toHistoryJson(history: com.example.agent.model.AgentConversationHistoryList): String {
        return moshi.adapter(com.example.agent.model.AgentConversationHistoryList::class.java).toJson(history)
    }

    fun parseHistoryJson(json: String): com.example.agent.model.AgentConversationHistoryList? {
        return moshi.adapter(com.example.agent.model.AgentConversationHistoryList::class.java).fromJson(json)
    }

    fun toStructuredResponseJson(response: com.example.agent.model.AgentStructuredResponse): String {
        return moshi.adapter(com.example.agent.model.AgentStructuredResponse::class.java).toJson(response)
    }

    fun toAttachmentsJson(attachments: List<com.example.agent.model.AgentAttachment>): String {
        val type = Types.newParameterizedType(List::class.java, com.example.agent.model.AgentAttachment::class.java)
        return moshi.adapter<List<com.example.agent.model.AgentAttachment>>(type)
            .toJson(attachments.map { it.sanitizedForWireContext() })
    }

    fun parseAttachmentsJson(json: String): List<com.example.agent.model.AgentAttachment> {
        val type = Types.newParameterizedType(List::class.java, com.example.agent.model.AgentAttachment::class.java)
        return moshi.adapter<List<com.example.agent.model.AgentAttachment>>(type).fromJson(json).orEmpty()
    }

    fun toStringListJson(items: List<String>): String {
        val type = Types.newParameterizedType(List::class.java, String::class.java)
        return moshi.adapter<List<String>>(type).toJson(items)
    }

    fun parseStringListJson(json: String): List<String> {
        val type = Types.newParameterizedType(List::class.java, String::class.java)
        return moshi.adapter<List<String>>(type).fromJson(json).orEmpty()
    }

    fun toPendingSubmissionJson(submission: com.example.agent.model.AgentPendingSubmission): String {
        return moshi.adapter(com.example.agent.model.AgentPendingSubmission::class.java).toJson(submission)
    }

    fun parsePendingSubmissionJson(json: String): com.example.agent.model.AgentPendingSubmission? {
        return moshi.adapter(com.example.agent.model.AgentPendingSubmission::class.java).fromJson(json)
    }

    /**
     * Extracts optional `runId` / `activeRunId` and `threadId` / `conversationId` fields from
     * an HTTP error JSON body (e.g., `409 RUN_IN_PROGRESS`) so the coordinator can reconcile or
     * poll the active run instead of creating a duplicate submission.
     */
    fun extractRunAndThreadFromErrorBody(errorBody: String?): Pair<String?, String?> {
        if (errorBody.isNullOrBlank()) return null to null
        val mapType = Types.newParameterizedType(Map::class.java, String::class.java, Any::class.java)
        val rawMap = runCatching {
            moshi.adapter<Map<String, Any?>>(mapType).fromJson(errorBody)
        }.getOrNull() ?: return null to null

        val nestedError = rawMap["error"] as? Map<*, *>
        val nestedDetails = (nestedError?.get("details") as? Map<*, *>) ?: (rawMap["details"] as? Map<*, *>)

        fun pickString(vararg keys: String): String? {
            for (source in listOf(rawMap, nestedError, nestedDetails)) {
                if (source == null) continue
                for (k in keys) {
                    val v = (source[k] as? String)?.trim()?.takeIf { it.isNotEmpty() }
                    if (v != null) return v
                }
            }
            return null
        }

        val runId = pickString("activeRunId", "runId")
        val threadId = pickString("threadId", "conversationId")
        return runId to threadId
    }

    private fun parseBackendError(errorBody: String?): Pair<String?, String?> {
        if (errorBody.isNullOrBlank()) return null to null
        val envelope = runCatching {
            moshi.adapter(AgentBackendErrorEnvelope::class.java).fromJson(errorBody)
        }.getOrNull()
        val envCode = envelope?.error?.code?.takeIf { it.isNotBlank() }
        val envMsg = envelope?.error?.message?.takeIf { it.isNotBlank() }
        if (envCode != null || envMsg != null) {
            return envCode to envMsg
        }
        val mapType = Types.newParameterizedType(Map::class.java, String::class.java, Any::class.java)
        val rawMap = runCatching {
            moshi.adapter<Map<String, Any?>>(mapType).fromJson(errorBody)
        }.getOrNull() ?: return null to null

        val rawError = rawMap["error"]
        val nestedMap = rawError as? Map<*, *>
        val code = (nestedMap?.get("code") as? String)?.takeIf { it.isNotBlank() }
            ?: (rawMap["code"] as? String)?.takeIf { it.isNotBlank() }
            ?: (rawMap["errorCode"] as? String)?.takeIf { it.isNotBlank() }
        val msg = (nestedMap?.get("message") as? String)?.takeIf { it.isNotBlank() }
            ?: (rawError as? String)?.takeIf { it.isNotBlank() }
            ?: (rawMap["message"] as? String)?.takeIf { it.isNotBlank() }
            ?: (rawMap["errorMessage"] as? String)?.takeIf { it.isNotBlank() }
        return code to msg
    }

    private suspend fun buildHeaders(forceTokenRefresh: Boolean = false): Map<String, String> {
        val headers = mutableMapOf(
            "Accept" to "application/json",
            "X-DexCalc-Client-Platform" to "android",
            "X-DexCalc-App-Version" to config.appVersionName
        )
        val bearer = if (forceTokenRefresh) {
            tokenProvider.refreshSessionToken()
        } else {
            tokenProvider.getValidBearerToken()
        }
        if (!bearer.isNullOrBlank()) {
            AgentConfig.assertValidUserAccessToken(bearer, config.supabaseAnonPublicKey)
            headers["Authorization"] = "Bearer $bearer"
        }
        return headers
    }

    private suspend fun <T> executeWithPolicy(
        isIdempotentGet: Boolean,
        block: suspend (headers: Map<String, String>) -> Response<T>
    ): AgentApiResult<T> {
        val maxAttempts = if (isIdempotentGet) (config.maxIdempotentGetRetries + 1).coerceAtLeast(1) else 1
        var attempt = 0
        var lastJwtAttached = false

        while (attempt < maxAttempts) {
            attempt++
            try {
                val headers = buildHeaders(forceTokenRefresh = false)
                lastJwtAttached = headers.containsKey("Authorization")
                var response = block(headers)

                // Handle HTTP 401 with a single automatic token refresh attempt
                if (response.code() == 401) {
                    val refreshedHeaders = buildHeaders(forceTokenRefresh = true)
                    if (refreshedHeaders.containsKey("Authorization")) {
                        lastJwtAttached = true
                        response = block(refreshedHeaders)
                    }
                    if (response.code() == 401) {
                        val errBody = runCatching { response.errorBody()?.string() }.getOrNull()
                        val (parsedCode, parsedMsg) = parseBackendError(errBody)
                        val effectiveMsg = parsedMsg ?: "A valid sign-in session is required."
                        tokenProvider.markSessionExpired(effectiveMsg)
                        return AgentApiResult.UnauthorizedSessionExpired(
                            httpCode = 401,
                            errorCode = parsedCode ?: "AUTH_REQUIRED",
                            message = effectiveMsg,
                            wireDiagnostics = AgentWireDiagnostics(
                                httpCode = 401,
                                jwtAttached = lastJwtAttached
                            )
                        )
                    }
                }

                val wireDiag = AgentWireDiagnostics(
                    httpCode = response.code(),
                    jwtAttached = lastJwtAttached
                )

                if (response.isSuccessful) {
                    val body = response.body()
                    if (body != null) {
                        return AgentApiResult.Success(body, wireDiag)
                    } else {
                        return AgentApiResult.HttpError(
                            httpCode = response.code(),
                            errorCode = "EMPTY_BODY",
                            errorBody = null,
                            message = "Empty response body for HTTP ${response.code()}",
                            wireDiagnostics = wireDiag
                        )
                    }
                } else {
                    val errBody = runCatching { response.errorBody()?.string() }.getOrNull()
                    val (parsedCode, parsedMsg) = parseBackendError(errBody)
                    return AgentApiResult.HttpError(
                        httpCode = response.code(),
                        errorCode = parsedCode,
                        errorBody = errBody,
                        message = parsedMsg ?: "Backend error (HTTP ${response.code()})",
                        wireDiagnostics = wireDiag
                    )
                }
            } catch (e: SecurityException) {
                throw e
            } catch (e: JsonDataException) {
                return AgentApiResult.HttpError(
                    httpCode = 200,
                    errorCode = "RESPONSE_PARSE_ERROR",
                    errorBody = null,
                    message = "Unexpected response format from DexCalc AI (${e.message ?: "parse error"}).",
                    wireDiagnostics = AgentWireDiagnostics(httpCode = 200, jwtAttached = lastJwtAttached)
                )
            } catch (e: JsonEncodingException) {
                return AgentApiResult.HttpError(
                    httpCode = 200,
                    errorCode = "RESPONSE_PARSE_ERROR",
                    errorBody = null,
                    message = "Malformed response received from DexCalc AI.",
                    wireDiagnostics = AgentWireDiagnostics(httpCode = 200, jwtAttached = lastJwtAttached)
                )
            } catch (e: IOException) {
                val isTimeout = e is java.net.SocketTimeoutException
                if (attempt < maxAttempts && isIdempotentGet) {
                    delay(200L * attempt)
                    continue
                }
                return AgentApiResult.NetworkError(
                    exception = e,
                    isTimeout = isTimeout,
                    message = if (isTimeout) {
                        "Request timed out while contacting DexCalc Agent backend."
                    } else {
                        "Network unavailable or unable to reach DexCalc Agent backend."
                    },
                    wireDiagnostics = AgentWireDiagnostics(httpCode = null, jwtAttached = lastJwtAttached)
                )
            } catch (e: Exception) {
                return AgentApiResult.NetworkError(
                    exception = e,
                    isTimeout = false,
                    message = e.message ?: "Unexpected client error",
                    wireDiagnostics = AgentWireDiagnostics(httpCode = null, jwtAttached = lastJwtAttached)
                )
            }
        }

        return AgentApiResult.NetworkError(
            exception = IOException("Exhausted retry attempts"),
            isTimeout = false,
            message = "Unable to reach DexCalc Agent backend after $maxAttempts attempts.",
            wireDiagnostics = AgentWireDiagnostics(httpCode = null, jwtAttached = lastJwtAttached)
        )
    }

    companion object {
        private val sharedMoshi: Moshi by lazy {
            Moshi.Builder()
                .add(NullSafeWireDefaultsFactory())
                .addLast(KotlinJsonAdapterFactory())
                .build()
        }

        /**
         * Parses a v1.0 [AgentStructuredResponse] JSON string using the null-safe Moshi adapter.
         */
        fun parseStructuredResponseJson(json: String): com.example.agent.model.AgentStructuredResponse? {
            return sharedMoshi.adapter(com.example.agent.model.AgentStructuredResponse::class.java).fromJson(json)
        }

        /**
         * Computes a 64-character lowercase hexadecimal SHA-256 digest of [bytes].
         */
        fun computeSha256Hex(bytes: ByteArray): String {
            val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
            val sb = StringBuilder(digest.size * 2)
            for (b in digest) {
                sb.append(String.format("%02x", b))
            }
            return sb.toString()
        }

        /**
         * Builds the exact feedback JSON payload, always emitting `"rating": null` when clearing feedback.
         */
        fun buildFeedbackJsonPayload(
            messageId: String,
            rating: String?,
            reason: String? = null
        ): String {
            val buffer = okio.Buffer()
            val writer = JsonWriter.of(buffer)
            writer.serializeNulls = true
            writer.beginObject()
            writer.name("action").value("feedback")
            writer.name("messageId").value(messageId)
            writer.name("rating")
            if (rating.isNullOrBlank()) {
                writer.nullValue()
            } else {
                writer.value(rating)
            }
            if (!reason.isNullOrBlank()) {
                writer.name("reason").value(reason)
            }
            writer.endObject()
            writer.flush()
            return buffer.readUtf8()
        }

        /**
         * Builds the exact move_thread / move_threads JSON payload, always emitting `"projectId": null`
         * when removing a thread from a project (`projectId == null`).
         */
        fun buildMoveThreadsJsonPayload(
            threadIds: List<String>,
            projectId: String?
        ): String {
            val cleanIds = threadIds.map { it.trim() }.filter { it.isNotEmpty() }.distinct().take(100)
            val isSingle = cleanIds.size == 1
            val buffer = okio.Buffer()
            val writer = JsonWriter.of(buffer)
            writer.serializeNulls = true
            writer.beginObject()
            writer.name("action").value(if (isSingle) "move_thread" else "move_threads")
            if (isSingle) {
                writer.name("threadId").value(cleanIds.first())
            } else {
                writer.name("threadIds")
                writer.beginArray()
                cleanIds.forEach { writer.value(it) }
                writer.endArray()
            }
            writer.name("projectId")
            val cleanProj = projectId?.trim()?.takeIf { it.isNotEmpty() }
            if (cleanProj == null) {
                writer.nullValue()
            } else {
                writer.value(cleanProj)
            }
            writer.endObject()
            writer.flush()
            return buffer.readUtf8()
        }

        /**
         * Converts backend/storage/network error messages into plain language so internal
         * Supabase, Postgres, SQL, or storage bucket details never leak to users.
         */
        fun sanitizeUserFacingErrorMessage(raw: String?, fallback: String): String {
            val trimmed = raw?.trim().orEmpty()
            if (trimmed.isEmpty()) return fallback
            val lower = trimmed.lowercase(java.util.Locale.US)
            val leaksInternalDetail = lower.contains("supabase") ||
                lower.contains("postgres") ||
                lower.contains("postgrest") ||
                lower.contains("pgrst") ||
                lower.contains("sql") ||
                lower.contains("relation \"") ||
                lower.contains("bucket") ||
                lower.contains("storageapi") ||
                lower.contains("jwt") ||
                lower.contains("stack") ||
                lower.contains("exception") ||
                lower.contains("http://") ||
                lower.contains("https://") ||
                trimmed.length > 140
            return if (leaksInternalDetail) fallback else trimmed
        }
    }
}
