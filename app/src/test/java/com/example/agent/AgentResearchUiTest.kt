package com.example.agent

import com.example.agent.coordinator.AgentActivityFormatter
import com.example.agent.model.AgentCitationData
import com.example.agent.model.AgentCitationSource
import com.example.agent.model.AgentEvent
import com.example.agent.model.AgentMediaListData
import com.example.agent.model.AgentMediaListItem
import com.example.agent.model.AgentMessage
import com.example.agent.model.AgentStructuredResponse
import com.example.agent.model.AgentUiBlock
import com.example.agent.ui.AgentBlockRendererRegistry
import com.example.agent.ui.ResolvedAgentUiBlock
import com.example.agent.ui.buildStandaloneSvg
import com.example.agent.ui.collectReplySources
import com.example.agent.ui.svgFileName
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AgentResearchUiTest {

    private fun reply(vararg blocks: AgentUiBlock) =
        AgentMessage(id = "m1", structuredResponse = AgentStructuredResponse(blocks = blocks.toList()))

    private fun cite(vararg sources: AgentCitationSource) =
        AgentUiBlock(id = "c${sources.size}", type = "citation", citation = AgentCitationData(text = "", sources = sources.toList()))

    @Test
    fun sourcesAreDeduplicatedHttpsOnlyAndNeverInvented() {
        val message = reply(
            cite(
                AgentCitationSource(id = "1", title = "Docs", url = "https://docs.example.com/a", domain = "docs.example.com"),
                AgentCitationSource(id = "2", title = "Docs again", url = "https://www.docs.example.com/a/#top"),
                AgentCitationSource(id = "3", title = "Insecure", url = "http://insecure.example.com/x", domain = "insecure.example.com"),
                AgentCitationSource(id = "4", title = "No link", url = null, domain = "nolink.example.com"),
                AgentCitationSource(id = "5", title = "", url = "https://news.example.org/story", domain = "www.news.example.org")
            ),
            cite(AgentCitationSource(id = "6", title = "Second block", url = "https://youtube.com/watch?v=abc", domain = "youtube.com"))
        )
        val sources = collectReplySources(message)
        assertEquals(listOf("Docs", "news.example.org", "Second block"), sources.map { it.title })
        assertEquals(listOf("docs.example.com", "news.example.org", "youtube.com"), sources.map { it.domain })
    }

    @Test
    fun aReplyWithoutResearchShowsNoSources() {
        assertTrue(collectReplySources(reply(AgentUiBlock(id = "p", type = "paragraph"))).isEmpty())
        assertTrue(collectReplySources(AgentMessage(id = "x", content = "hi")).isEmpty())
    }

    @Test
    fun mediaListResolvesAndEmptyListsAreDropped() {
        val ok = AgentUiBlock(
            id = "ml", type = "media_list",
            mediaList = AgentMediaListData(
                layout = "thumbnails",
                items = listOf(AgentMediaListItem(id = "1", title = "Lungs", text = "Damage builds up.", imageUrl = "https://img.example.com/l.jpg"))
            )
        )
        assertTrue(AgentBlockRendererRegistry.resolve(ok) is ResolvedAgentUiBlock.MediaList)
        val empty = ok.copy(mediaList = AgentMediaListData(items = emptyList()))
        assertFalse(AgentBlockRendererRegistry.resolve(empty) is ResolvedAgentUiBlock.MediaList)
    }

    @Test
    fun downloadedSvgIsStandaloneWithResolvedColoursAndSize() {
        val svg = """<svg viewBox="0 0 200 100"><rect fill="var(--card)" stroke="var(--border)"/><circle fill="var(--accent, #0f0)"/><text fill="currentColor">Hi</text></svg>"""
        val out = buildStandaloneSvg(svg)
        assertTrue(out.startsWith("<?xml"))
        assertTrue(out.contains("xmlns=\"http://www.w3.org/2000/svg\""))
        assertTrue(out.contains("width=\"200\"") && out.contains("height=\"100\""))
        assertFalse("theme variables must not leak into the file", out.contains("var(--"))
        assertTrue(out.contains("<text fill=\"currentColor\">Hi</text>"))
        assertTrue(out.trimEnd().endsWith("</svg>"))
    }

    @Test
    fun svgFileNamesAreReadable() {
        assertEquals("compound-growth-over-10-years.svg", svgFileName("Compound growth over 10 years!"))
        assertEquals("dexcalc-illustration.svg", svgFileName(null))
        assertEquals("dexcalc-illustration.svg", svgFileName("???"))
    }

    @Test
    fun failedToolStepsAreMarkedAndKeepTheirDetail() {
        val started = AgentEvent(id = "e1", type = "server_tool_started", toolRequestId = "t1", title = "Reading a web page")
        val failed = AgentEvent(
            id = "e2", type = "server_tool_completed", toolRequestId = "t1", title = "A page could not be read",
            detail = "example.com/report could not be opened.", errorCode = "WEB_PAGE_BLOCKED"
        )
        val ok = AgentEvent(
            id = "e3", type = "server_tool_completed", toolRequestId = "t2", title = "Searched the web",
            detail = "“naira rate today” - 8 results"
        )
        val steps = AgentActivityFormatter.buildCompletedSteps(listOf(started, failed, ok))
        assertEquals(2, steps.size)
        assertTrue(AgentActivityFormatter.isFailedStep(steps[0]))
        assertFalse(AgentActivityFormatter.isFailedStep(steps[1]))
        assertEquals("A page could not be read", AgentActivityFormatter.splitStep(steps[0]).first)
        assertEquals("example.com/report could not be opened.", AgentActivityFormatter.splitStep(steps[0]).second)
        assertEquals("Searched the web", AgentActivityFormatter.splitStep(steps[1]).first)
    }
}
