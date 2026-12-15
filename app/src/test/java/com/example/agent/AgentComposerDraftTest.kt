package com.example.agent

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.agent.auth.AgentAuthSessionState
import com.example.agent.auth.ConfigurableAgentSessionTokenProvider
import com.example.agent.config.AgentConfig
import com.example.agent.model.AgentAttachment
import com.example.agent.model.AgentAttachmentUploadStatus
import com.example.agent.network.AgentApiClient
import com.example.agent.repository.AgentRepository
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AgentComposerDraftTest {

    private fun repository(): AgentRepository {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val tokens = ConfigurableAgentSessionTokenProvider(
            initialState = AgentAuthSessionState.AuthenticatedUser(
                userId = "user_draft",
                email = "draft@dexcalc.app",
                accessToken = "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9.user.sig",
                refreshToken = "refresh",
                expiresAtEpochMillis = System.currentTimeMillis() + 3_600_000L
            )
        )
        return AgentRepository(AgentApiClient(AgentConfig(), tokens, BaseFakeAgentApiService()), context)
    }

    @Test
    fun textAndFinishedAttachmentsSurviveARestart() {
        val first = repository()
        val photo = AgentAttachment(id = "att_1", name = "receipt.jpg", mimeType = "image/jpeg", kind = "photo")
        first.saveComposerDraft("thread-1", "Please check this receipt", listOf(photo))

        // A brand-new repository instance stands in for the app process being killed and restarted.
        val restored = repository().loadComposerDraft("thread-1")
        assertNotNull(restored)
        assertEquals("Please check this receipt", restored!!.text)
        assertEquals(listOf("receipt.jpg"), restored.attachments.map { it.name })
        assertEquals(AgentAttachmentUploadStatus.READY.wireValue, restored.attachments.single().uploadStatus)
    }

    @Test
    fun anUploadThatWasRunningComesBackAsRetryableNotStuck() {
        val repo = repository()
        val uploading = AgentAttachment(
            id = "att_2", name = "scan.pdf",
            uploadStatus = AgentAttachmentUploadStatus.UPLOADING.wireValue, uploadProgress = 0.6f
        )
        repo.saveComposerDraft("thread-2", "", listOf(uploading))
        val restored = repository().loadComposerDraft("thread-2")!!
        assertEquals(AgentAttachmentUploadStatus.FAILED.wireValue, restored.attachments.single().uploadStatus)
        assertEquals(0f, restored.attachments.single().uploadProgress, 0f)
    }

    @Test
    fun draftsAreKeptPerChatAndTheNewChatDraftIsSeparate() {
        val repo = repository()
        repo.saveComposerDraft(null, "unsent new chat", emptyList())
        repo.saveComposerDraft("thread-a", "draft A", emptyList())
        repo.saveComposerDraft("thread-b", "draft B", emptyList())
        assertEquals("unsent new chat", repo.loadComposerDraft(null)!!.text)
        assertEquals("draft A", repo.loadComposerDraft("thread-a")!!.text)
        assertEquals("draft B", repo.loadComposerDraft("thread-b")!!.text)
    }

    @Test
    fun emptyingTheBoxOrSendingClearsTheSavedDraft() {
        val repo = repository()
        repo.saveComposerDraft("thread-3", "hello", emptyList())
        repo.saveComposerDraft("thread-3", "   ", emptyList())
        assertNull(repo.loadComposerDraft("thread-3"))
        repo.saveComposerDraft("thread-3", "again", emptyList())
        repo.clearComposerDraft("thread-3")
        assertNull(repo.loadComposerDraft("thread-3"))
    }
}
