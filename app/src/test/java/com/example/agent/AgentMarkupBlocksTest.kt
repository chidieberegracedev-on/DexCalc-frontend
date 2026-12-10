package com.example.agent

import com.example.agent.model.AgentHtmlCardData
import com.example.agent.ui.buildCardDocument
import com.example.agent.ui.buildSvgDocument
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AgentMarkupBlocksTest {
    @Test
    fun svgDocumentIsLockedDownAndThemed() {
        val doc = buildSvgDocument("<svg viewBox=\"0 0 10 10\"><circle r=\"3\"/></svg>")
        assertTrue(doc.contains("Content-Security-Policy"))
        assertTrue(doc.contains("default-src 'none'"))
        assertTrue(doc.contains("--accent:"))
        assertTrue(doc.contains("<svg viewBox"))
        assertFalse(doc.contains("<script", ignoreCase = true))
    }

    @Test
    fun cardDocumentAllowsOnlyHttpsAndInlineImages() {
        val doc = buildCardDocument(AgentHtmlCardData(html = "<p>Hi</p>", css = ".a{color:var(--fg)}", heightDp = 200))
        assertTrue(doc.contains("img-src https: data:"))
        assertTrue(doc.contains("form-action 'none'"))
        assertTrue(doc.contains(".a{color:var(--fg)}"))
        assertTrue(doc.contains("<p>Hi</p>"))
    }
}
