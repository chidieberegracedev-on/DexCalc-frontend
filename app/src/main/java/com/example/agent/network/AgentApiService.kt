package com.example.agent.network

import com.example.agent.config.AgentConfig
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
import com.example.agent.model.AgentProjectsListResponse
import com.example.agent.model.AgentRegenerateRequest
import com.example.agent.model.AgentRun
import com.example.agent.model.AgentSkillsResponse
import com.example.agent.model.AgentStartRequest
import com.example.agent.model.AgentThreadActionRequest
import com.example.agent.model.AgentThreadActionResponse
import com.example.agent.model.AgentThreadSearchResponse
import okhttp3.RequestBody
import okhttp3.ResponseBody
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.HeaderMap
import retrofit2.http.POST
import retrofit2.http.Query

/**
 * Retrofit contract for the DexCalc AI Agent backend (Vercel Node.js 22 + TypeScript, dub1).
 * Documented in `DEXCALC_ANDROID_BACKEND_CONTRACT_V1.md` and Part B multiplexed upload/library/action routes.
 */
interface AgentApiService {

    @GET(AgentConfig.ENDPOINT_HEALTH)
    suspend fun getHealth(
        @HeaderMap headers: Map<String, String> = emptyMap()
    ): Response<AgentHealthResponse>

    @GET(AgentConfig.ENDPOINT_SKILLS)
    suspend fun getSkills(
        @HeaderMap headers: Map<String, String> = emptyMap()
    ): Response<AgentSkillsResponse>

    @POST(AgentConfig.ENDPOINT_START)
    suspend fun startRun(
        @Body request: AgentStartRequest,
        @HeaderMap headers: Map<String, String> = emptyMap()
    ): Response<AgentRun>

    @POST(AgentConfig.ENDPOINT_START)
    suspend fun submitMessageFeedback(
        @Body body: RequestBody,
        @HeaderMap headers: Map<String, String> = emptyMap()
    ): Response<AgentFeedbackResponse>

    @POST(AgentConfig.ENDPOINT_START)
    suspend fun regenerateMessage(
        @Body request: AgentRegenerateRequest,
        @HeaderMap headers: Map<String, String> = emptyMap()
    ): Response<AgentRun>

    @POST(AgentConfig.ENDPOINT_CONTINUE)
    suspend fun continueRun(
        @Body request: AgentContinueRequest,
        @HeaderMap headers: Map<String, String> = emptyMap()
    ): Response<AgentRun>

    @POST(AgentConfig.ENDPOINT_APPROVE)
    suspend fun approveAction(
        @Body request: AgentApproveRequest,
        @HeaderMap headers: Map<String, String> = emptyMap()
    ): Response<AgentRun>

    @POST(AgentConfig.ENDPOINT_CANCEL)
    suspend fun cancelRun(
        @Body request: AgentCancelRequest,
        @HeaderMap headers: Map<String, String> = emptyMap()
    ): Response<AgentRun>

    @GET(AgentConfig.ENDPOINT_STATUS)
    suspend fun getRunStatus(
        @Query("runId") runId: String,
        @HeaderMap headers: Map<String, String> = emptyMap()
    ): Response<AgentRun>

    @GET(AgentConfig.ENDPOINT_STATUS)
    suspend fun getThreadHistoryStatus(
        @Query("threadId") threadId: String,
        @Query("limit") limit: Int = 50,
        @Query("beforeCreatedAt") beforeCreatedAt: String? = null,
        @Query("beforeId") beforeId: String? = null,
        @HeaderMap headers: Map<String, String> = emptyMap()
    ): Response<com.example.agent.model.AgentThreadStatusResponse>

    @GET(AgentConfig.ENDPOINT_STATUS)
    suspend fun getAccountThreads(
        @Query("threads") threads: Int = 1,
        @Query("limit") limit: Int = 50,
        @Query("beforeUpdatedAt") beforeUpdatedAt: String? = null,
        @Query("beforeId") beforeId: String? = null,
        @HeaderMap headers: Map<String, String> = emptyMap()
    ): Response<com.example.agent.model.AgentThreadsListResponse>

    // ========================================================================
    // Multiplexed Upload & Library Routes on /api/v1/agent/status?resource=...
    // ========================================================================

    @POST(AgentConfig.ENDPOINT_STATUS)
    suspend fun reserveLibraryUpload(
        @Query("resource") resource: String = "uploads",
        @Body request: AgentLibraryUploadReserveRequest,
        @HeaderMap headers: Map<String, String> = emptyMap()
    ): Response<AgentLibraryUploadReserveResponse>

    @POST(AgentConfig.ENDPOINT_STATUS)
    suspend fun completeLibraryUpload(
        @Query("resource") resource: String = "upload-complete",
        @Body request: AgentLibraryUploadCompleteRequest,
        @HeaderMap headers: Map<String, String> = emptyMap()
    ): Response<AgentLibraryUploadCompleteResponse>

    @GET(AgentConfig.ENDPOINT_STATUS)
    suspend fun listLibraryUploads(
        @Query("resource") resource: String = "uploads",
        @Query("kind") kind: String? = null,
        @Query("q") query: String? = null,
        @Query("cursor") cursor: String? = null,
        @Query("limit") limit: Int? = null,
        @HeaderMap headers: Map<String, String> = emptyMap()
    ): Response<AgentLibraryListResponse>

    @GET(AgentConfig.ENDPOINT_STATUS)
    suspend fun resolveLibraryUpload(
        @Query("resource") resource: String = "upload",
        @Query("uploadId") uploadId: String,
        @HeaderMap headers: Map<String, String> = emptyMap()
    ): Response<AgentLibrarySingleUploadResponse>

    @DELETE(AgentConfig.ENDPOINT_STATUS)
    suspend fun deleteLibraryUpload(
        @Query("resource") resource: String = "upload",
        @Query("uploadId") uploadId: String,
        @HeaderMap headers: Map<String, String> = emptyMap()
    ): Response<AgentLibraryDeleteResponse>

    // Legacy attachment routes preserved for backward compatibility
    @POST(AgentConfig.ENDPOINT_ATTACHMENTS_UPLOAD_URL)
    suspend fun reserveAttachmentUploadUrl(
        @Body request: AgentAttachmentUploadUrlRequest,
        @HeaderMap headers: Map<String, String> = emptyMap()
    ): Response<AgentAttachmentUploadUrlResponse>

    @POST(AgentConfig.ENDPOINT_ATTACHMENTS_COMPLETE)
    suspend fun completeAttachmentUpload(
        @Body request: AgentAttachmentCompleteRequest,
        @HeaderMap headers: Map<String, String> = emptyMap()
    ): Response<AgentAttachmentCompleteResponse>

    @POST(AgentConfig.ENDPOINT_ATTACHMENTS_RESOLVE)
    suspend fun resolveAttachments(
        @Body request: AgentAttachmentResolveRequest,
        @HeaderMap headers: Map<String, String> = emptyMap()
    ): Response<AgentAttachmentResolveResponse>

    @POST(AgentConfig.ENDPOINT_ARTIFACTS_RESOLVE)
    suspend fun resolveArtifact(
        @Body request: AgentArtifactResolveRequest,
        @HeaderMap headers: Map<String, String> = emptyMap()
    ): Response<AgentArtifactResolveResponse>

    @GET(AgentConfig.ENDPOINT_ARTIFACTS_PREVIEW)
    suspend fun getArtifactPreview(
        @Query("artifactId") artifactId: String,
        @Query("token") token: String? = null,
        @HeaderMap headers: Map<String, String> = emptyMap()
    ): Response<ResponseBody>

    @POST(AgentConfig.ENDPOINT_ARTIFACTS_RESOLVE_FILE)
    suspend fun resolveArtifactFile(
        @Body request: AgentArtifactResolveFileRequest,
        @HeaderMap headers: Map<String, String> = emptyMap()
    ): Response<AgentArtifactResolveFileResponse>

    // ========================================================================
    // DexCalc AI Chat Spec v1.2 — Thread Sync, Search, Actions & Artifact Viewer Routes
    // ========================================================================

    @GET(AgentConfig.ENDPOINT_STATUS)
    suspend fun getThreadMessagesV12(
        @Query("mode") mode: String = "messages",
        @Query("threadId") threadId: String,
        @Query("afterSeq") afterSeq: Long? = null,
        @Query("limit") limit: Int = 100,
        @Query("beforeCreatedAt") beforeCreatedAt: String? = null,
        @Query("beforeId") beforeId: String? = null,
        @HeaderMap headers: Map<String, String> = emptyMap()
    ): Response<com.example.agent.model.AgentThreadStatusResponse>

    @GET(AgentConfig.ENDPOINT_STATUS)
    suspend fun getThreadsV12(
        @Query("mode") mode: String = "threads",
        @Query("limit") limit: Int = 50,
        @Query("beforeUpdatedAt") beforeUpdatedAt: String? = null,
        @Query("beforeId") beforeId: String? = null,
        @HeaderMap headers: Map<String, String> = emptyMap()
    ): Response<com.example.agent.model.AgentThreadsListResponse>

    @GET(AgentConfig.ENDPOINT_STATUS)
    suspend fun getArchivedThreads(
        @Query("mode") mode: String = "archived",
        @Query("limit") limit: Int = 50,
        @Query("beforeUpdatedAt") beforeUpdatedAt: String? = null,
        @Query("beforeId") beforeId: String? = null,
        @HeaderMap headers: Map<String, String> = emptyMap()
    ): Response<com.example.agent.model.AgentThreadsListResponse>

    @GET(AgentConfig.ENDPOINT_STATUS)
    suspend fun getProjects(
        @Query("mode") mode: String = "projects",
        @HeaderMap headers: Map<String, String> = emptyMap()
    ): Response<AgentProjectsListResponse>

    @GET(AgentConfig.ENDPOINT_STATUS)
    suspend fun getProjectThreads(
        @Query("mode") mode: String = "project",
        @Query("projectId") projectId: String,
        @Query("limit") limit: Int = 50,
        @Query("beforeUpdatedAt") beforeUpdatedAt: String? = null,
        @Query("beforeId") beforeId: String? = null,
        @HeaderMap headers: Map<String, String> = emptyMap()
    ): Response<com.example.agent.model.AgentThreadsListResponse>

    @GET(AgentConfig.ENDPOINT_STATUS)
    suspend fun searchThreads(
        @Query("mode") mode: String = "search",
        @Query("q") query: String,
        @Query("limit") limit: Int = 50,
        @HeaderMap headers: Map<String, String> = emptyMap()
    ): Response<AgentThreadSearchResponse>

    @POST(AgentConfig.ENDPOINT_STATUS)
    suspend fun postThreadStatusAction(
        @Body request: AgentThreadActionRequest,
        @HeaderMap headers: Map<String, String> = emptyMap()
    ): Response<AgentThreadActionResponse>

    @POST(AgentConfig.ENDPOINT_STATUS)
    suspend fun postThreadStatusActionRaw(
        @Body body: RequestBody,
        @HeaderMap headers: Map<String, String> = emptyMap()
    ): Response<AgentThreadActionResponse>

    @GET(AgentConfig.ENDPOINT_ARTIFACTS_LIST)
    suspend fun listArtifacts(
        @Query("limit") limit: Int = 30,
        @Query("beforeCreatedAt") beforeCreatedAt: String? = null,
        @Query("beforeId") beforeId: String? = null,
        @HeaderMap headers: Map<String, String> = emptyMap()
    ): Response<AgentArtifactListResponse>

    @POST(AgentConfig.ENDPOINT_ARTIFACTS_TYPED_PREVIEW)
    suspend fun getArtifactTypedPreview(
        @Body request: AgentArtifactTypedPreviewRequest,
        @HeaderMap headers: Map<String, String> = emptyMap()
    ): Response<AgentArtifactTypedPreviewResponse>

    @POST(AgentConfig.ENDPOINT_ARTIFACTS_RENAME)
    suspend fun renameArtifact(
        @Body request: AgentArtifactRenameRequest,
        @HeaderMap headers: Map<String, String> = emptyMap()
    ): Response<AgentArtifactRenameResponse>

    @POST(AgentConfig.ENDPOINT_ARTIFACTS_DELETE)
    suspend fun deleteArtifact(
        @Body request: AgentArtifactDeleteRequest,
        @HeaderMap headers: Map<String, String> = emptyMap()
    ): Response<AgentArtifactDeleteResponse>

    // ========================================================================
    // DexCalc Account, Profile, Avatar & Memory API (/api/v1/agent/memory)
    // ========================================================================

    @GET(AgentConfig.ENDPOINT_MEMORY)
    suspend fun getAgentMemory(
        @Query("mode") mode: String,
        @Query("q") query: String? = null,
        @Query("limit") limit: Int? = null,
        @Query("cursor") cursor: String? = null,
        @Query("refresh") refresh: Boolean? = null,
        @HeaderMap headers: Map<String, String> = emptyMap()
    ): Response<ResponseBody> {
        throw UnsupportedOperationException("getAgentMemory not implemented in fake")
    }

    @POST(AgentConfig.ENDPOINT_MEMORY)
    suspend fun postAgentMemory(
        @Body body: RequestBody,
        @HeaderMap headers: Map<String, String> = emptyMap()
    ): Response<ResponseBody> {
        throw UnsupportedOperationException("postAgentMemory not implemented in fake")
    }
}
