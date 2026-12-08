package com.example.agent

import com.example.agent.coordinator.AgentActivityFormatter
import com.example.agent.model.AgentEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AgentActivityDetailTest {

    private val routeEvent = AgentEvent(
        id = "e1", type = "route_selected", route = "chat",
        detail = "This is a conversation or writing request, so I'll answer directly in my own words."
    )

    @Test
    fun completedStepsCarryTheServerExplanation() {
        val steps = AgentActivityFormatter.buildCompletedSteps(listOf(routeEvent))
        assertEquals(1, steps.size)
        val (title, detail) = AgentActivityFormatter.splitStep(steps.first())
        assertEquals("Selected approach", title)
        assertEquals(routeEvent.detail, detail)
    }

    @Test
    fun stepsWithoutDetailStayPlainStrings() {
        val steps = AgentActivityFormatter.buildCompletedSteps(listOf(routeEvent.copy(detail = null)))
        assertEquals(listOf("Selected approach"), steps)
        assertNull(AgentActivityFormatter.splitStep(steps.first()).second)
    }

    @Test
    fun providerMetadataNeverLeaksIntoTheDetail() {
        val leaky = routeEvent.copy(detail = "model gpt-6-luna returned resp_abc123")
        assertNull(AgentActivityFormatter.formatActiveDetail(listOf(leaky)))
    }

    @Test
    fun liveDetailFollowsTheNewestVisibleStep() {
        val second = AgentEvent(id = "e2", type = "build_file_started", fileName = "index.html", detail = "Writing index.html.")
        assertEquals("Writing index.html.", AgentActivityFormatter.formatActiveDetail(listOf(routeEvent, second)))
    }
}
