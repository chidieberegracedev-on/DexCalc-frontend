package com.example.agent

import com.example.agent.repository.AgentRepository
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AgentAttachmentFormatsTest {
    @Test
    fun codeAndDataFilesAreSentAsPlainText() {
        for (name in listOf("data.json", "index.html", "App.kt", "script.py", "styles.css", "config.yaml", "build.gradle")) {
            assertEquals(name, "text/plain", AgentRepository.resolveAttachmentContentType(name, "application/octet-stream"))
        }
    }

    @Test
    fun existingDocumentTypesAreUnchanged() {
        assertEquals("text/markdown", AgentRepository.resolveAttachmentContentType("README.md", "text/plain"))
        assertEquals(
            "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
            AgentRepository.resolveAttachmentContentType("Report.docx", null)
        )
        assertEquals("application/pdf", AgentRepository.resolveAttachmentContentType("a.pdf", "application/pdf"))
    }

    @Test
    fun trulyUnsupportedFilesAreStillRejected() {
        assertNull(AgentRepository.resolveAttachmentContentType("movie.mp4", "video/mp4"))
        assertNull(AgentRepository.resolveAttachmentContentType("archive.zip", "application/zip"))
    }
}
