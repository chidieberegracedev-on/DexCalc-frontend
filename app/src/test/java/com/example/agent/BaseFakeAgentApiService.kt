package com.example.agent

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
import com.example.agent.model.AgentRegenerateRequest
import com.example.agent.model.AgentRun
import com.example.agent.model.AgentSkillsResponse
import com.example.agent.model.AgentStartRequest
import com.example.agent.model.AgentThreadActionRequest
import com.example.agent.model.AgentThreadActionResponse
import com.example.agent.model.AgentThreadSearchResponse
import com.example.agent.model.AgentThreadStatusResponse
import com.example.agent.model.AgentThreadsListResponse
import com.example.agent.network.AgentApiService
import okhttp3.RequestBody
import okhttp3.ResponseBody
import retrofit2.Response

/**
 * Test-only base stub for [AgentApiService] so production `AgentApiService` remains a pure abstract
 * Retrofit interface with zero default method bodies.
 */
open class BaseFakeAgentApiService : AgentApiService {
    override suspend fun getHealth(headers: Map<String, String>): Response<AgentHealthResponse> =
        throw UnsupportedOperationException("getHealth not stubbed in test")

    override suspend fun getSkills(headers: Map<String, String>): Response<AgentSkillsResponse> =
        throw UnsupportedOperationException("getSkills not stubbed in test")

    override suspend fun startRun(request: AgentStartRequest, headers: Map<String, String>): Response<AgentRun> =
        throw UnsupportedOperationException("startRun not stubbed in test")

    override suspend fun submitMessageFeedback(
        body: RequestBody,
        headers: Map<String, String>
    ): Response<AgentFeedbackResponse> =
        throw UnsupportedOperationException("submitMessageFeedback not stubbed in test")

    override suspend fun regenerateMessage(
        request: AgentRegenerateRequest,
        headers: Map<String, String>
    ): Response<AgentRun> =
        throw UnsupportedOperationException("regenerateMessage not stubbed in test")

    override suspend fun continueRun(
        request: AgentContinueRequest,
        headers: Map<String, String>
    ): Response<AgentRun> =
        throw UnsupportedOperationException("continueRun not stubbed in test")

    override suspend fun approveAction(
        request: AgentApproveRequest,
        headers: Map<String, String>
    ): Response<AgentRun> =
        throw UnsupportedOperationException("approveAction not stubbed in test")

    override suspend fun cancelRun(
        request: AgentCancelRequest,
        headers: Map<String, String>
    ): Response<AgentRun> =
        throw UnsupportedOperationException("cancelRun not stubbed in test")

    override suspend fun getRunStatus(runId: String, headers: Map<String, String>): Response<AgentRun> =
        throw UnsupportedOperationException("getRunStatus not stubbed in test")

    override suspend fun getThreadHistoryStatus(
        threadId: String,
        limit: Int,
        beforeCreatedAt: String?,
        beforeId: String?,
        headers: Map<String, String>
    ): Response<AgentThreadStatusResponse> =
        throw UnsupportedOperationException("getThreadHistoryStatus not stubbed in test")

    override suspend fun getAccountThreads(
        threads: Int,
        limit: Int,
        beforeUpdatedAt: String?,
        beforeId: String?,
        headers: Map<String, String>
    ): Response<AgentThreadsListResponse> =
        throw UnsupportedOperationException("getAccountThreads not stubbed in test")

    override suspend fun reserveLibraryUpload(
        resource: String,
        request: AgentLibraryUploadReserveRequest,
        headers: Map<String, String>
    ): Response<AgentLibraryUploadReserveResponse> =
        throw UnsupportedOperationException("reserveLibraryUpload not stubbed in test")

    override suspend fun completeLibraryUpload(
        resource: String,
        request: AgentLibraryUploadCompleteRequest,
        headers: Map<String, String>
    ): Response<AgentLibraryUploadCompleteResponse> =
        throw UnsupportedOperationException("completeLibraryUpload not stubbed in test")

    override suspend fun listLibraryUploads(
        resource: String,
        kind: String?,
        query: String?,
        cursor: String?,
        limit: Int?,
        headers: Map<String, String>
    ): Response<AgentLibraryListResponse> =
        throw UnsupportedOperationException("listLibraryUploads not stubbed in test")

    override suspend fun resolveLibraryUpload(
        resource: String,
        uploadId: String,
        headers: Map<String, String>
    ): Response<AgentLibrarySingleUploadResponse> =
        throw UnsupportedOperationException("resolveLibraryUpload not stubbed in test")

    override suspend fun deleteLibraryUpload(
        resource: String,
        uploadId: String,
        headers: Map<String, String>
    ): Response<AgentLibraryDeleteResponse> =
        throw UnsupportedOperationException("deleteLibraryUpload not stubbed in test")

    override suspend fun reserveAttachmentUploadUrl(
        request: AgentAttachmentUploadUrlRequest,
        headers: Map<String, String>
    ): Response<AgentAttachmentUploadUrlResponse> =
        throw UnsupportedOperationException("reserveAttachmentUploadUrl not stubbed in test")

    override suspend fun completeAttachmentUpload(
        request: AgentAttachmentCompleteRequest,
        headers: Map<String, String>
    ): Response<AgentAttachmentCompleteResponse> =
        throw UnsupportedOperationException("completeAttachmentUpload not stubbed in test")

    override suspend fun resolveAttachments(
        request: AgentAttachmentResolveRequest,
        headers: Map<String, String>
    ): Response<AgentAttachmentResolveResponse> =
        throw UnsupportedOperationException("resolveAttachments not stubbed in test")

    override suspend fun resolveArtifact(
        request: AgentArtifactResolveRequest,
        headers: Map<String, String>
    ): Response<AgentArtifactResolveResponse> =
        throw UnsupportedOperationException("resolveArtifact not stubbed in test")

    override suspend fun getArtifactPreview(
        artifactId: String,
        token: String?,
        headers: Map<String, String>
    ): Response<ResponseBody> =
        throw UnsupportedOperationException("getArtifactPreview not stubbed in test")

    override suspend fun resolveArtifactFile(
        request: AgentArtifactResolveFileRequest,
        headers: Map<String, String>
    ): Response<AgentArtifactResolveFileResponse> =
        throw UnsupportedOperationException("resolveArtifactFile not stubbed in test")

    override suspend fun getThreadMessagesV12(
        mode: String,
        threadId: String,
        afterSeq: Long?,
        limit: Int,
        beforeCreatedAt: String?,
        beforeId: String?,
        headers: Map<String, String>
    ): Response<AgentThreadStatusResponse> =
        throw UnsupportedOperationException("getThreadMessagesV12 not stubbed in test")

    override suspend fun getThreadsV12(
        mode: String,
        limit: Int,
        beforeUpdatedAt: String?,
        beforeId: String?,
        headers: Map<String, String>
    ): Response<AgentThreadsListResponse> =
        throw UnsupportedOperationException("getThreadsV12 not stubbed in test")

    override suspend fun getArchivedThreads(
        mode: String,
        limit: Int,
        beforeUpdatedAt: String?,
        beforeId: String?,
        headers: Map<String, String>
    ): Response<AgentThreadsListResponse> =
        throw UnsupportedOperationException("getArchivedThreads not stubbed in test")

    override suspend fun getProjects(
        mode: String,
        headers: Map<String, String>
    ): Response<com.example.agent.model.AgentProjectsListResponse> =
        throw UnsupportedOperationException("getProjects not stubbed in test")

    override suspend fun getProjectThreads(
        mode: String,
        projectId: String,
        limit: Int,
        beforeUpdatedAt: String?,
        beforeId: String?,
        headers: Map<String, String>
    ): Response<AgentThreadsListResponse> =
        throw UnsupportedOperationException("getProjectThreads not stubbed in test")

    override suspend fun searchThreads(
        mode: String,
        query: String,
        limit: Int,
        headers: Map<String, String>
    ): Response<AgentThreadSearchResponse> =
        throw UnsupportedOperationException("searchThreads not stubbed in test")

    override suspend fun postThreadStatusAction(
        request: AgentThreadActionRequest,
        headers: Map<String, String>
    ): Response<AgentThreadActionResponse> =
        throw UnsupportedOperationException("postThreadStatusAction not stubbed in test")

    override suspend fun postThreadStatusActionRaw(
        body: RequestBody,
        headers: Map<String, String>
    ): Response<AgentThreadActionResponse> =
        throw UnsupportedOperationException("postThreadStatusActionRaw not stubbed in test")

    override suspend fun listArtifacts(
        limit: Int,
        beforeCreatedAt: String?,
        beforeId: String?,
        headers: Map<String, String>
    ): Response<AgentArtifactListResponse> =
        throw UnsupportedOperationException("listArtifacts not stubbed in test")

    override suspend fun getArtifactTypedPreview(
        request: AgentArtifactTypedPreviewRequest,
        headers: Map<String, String>
    ): Response<AgentArtifactTypedPreviewResponse> =
        throw UnsupportedOperationException("getArtifactTypedPreview not stubbed in test")

    override suspend fun renameArtifact(
        request: AgentArtifactRenameRequest,
        headers: Map<String, String>
    ): Response<AgentArtifactRenameResponse> =
        throw UnsupportedOperationException("renameArtifact not stubbed in test")

    override suspend fun deleteArtifact(
        request: AgentArtifactDeleteRequest,
        headers: Map<String, String>
    ): Response<AgentArtifactDeleteResponse> =
        throw UnsupportedOperationException("deleteArtifact not stubbed in test")

    override suspend fun getAgentMemory(
        mode: String,
        query: String?,
        limit: Int?,
        cursor: String?,
        refresh: Boolean?,
        headers: Map<String, String>
    ): Response<ResponseBody> =
        throw UnsupportedOperationException("getAgentMemory not stubbed in test")

    override suspend fun postAgentMemory(
        body: RequestBody,
        headers: Map<String, String>
    ): Response<ResponseBody> =
        throw UnsupportedOperationException("postAgentMemory not stubbed in test")
}
