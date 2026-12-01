package com.example.agent

import com.example.agent.model.AgentDiagramEdge
import com.example.agent.model.AgentDiagramNode
import com.example.agent.ui.agentTableColumnWidths
import com.example.agent.ui.computeDiagramLayers
import com.example.agent.ui.diagramAccentFor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AgentRenderUiLogicTest {
    private fun node(id: String, category: String? = null, status: String? = null) =
        AgentDiagramNode(id = id, text = id, category = category, status = status)

    private fun edge(from: String, to: String, label: String? = null, relation: String? = null) =
        AgentDiagramEdge(from = from, to = to, label = label, relation = relation)

    @Test
    fun linearFlowBecomesOneNodePerLayer() {
        val layers = computeDiagramLayers(
            listOf(node("a"), node("b"), node("c")),
            listOf(edge("a", "b"), edge("b", "c"))
        )
        assertEquals(listOf(listOf("a"), listOf("b"), listOf("c")), layers.map { l -> l.map { it.id } })
    }

    @Test
    fun branchesShareALayer() {
        val layers = computeDiagramLayers(
            listOf(node("start"), node("yes"), node("no"), node("end")),
            listOf(edge("start", "yes", "Approved"), edge("start", "no", "Declined"), edge("yes", "end"), edge("no", "end"))
        )
        assertEquals(listOf("yes", "no"), layers[1].map { it.id })
        assertEquals("end", layers.last().single().id)
    }

    @Test
    fun feedbackEdgesDoNotBreakTheOrder() {
        val layers = computeDiagramLayers(
            listOf(node("a"), node("b")),
            listOf(edge("a", "b"), edge("b", "a", relation = "feedback"))
        )
        assertEquals(listOf(listOf("a"), listOf("b")), layers.map { l -> l.map { it.id } })
    }

    @Test
    fun cyclesStillPlaceEveryNodeOnce() {
        val layers = computeDiagramLayers(
            listOf(node("a"), node("b"), node("c")),
            listOf(edge("a", "b"), edge("b", "c"), edge("c", "b"))
        )
        assertEquals(3, layers.sumOf { it.size })
    }

    @Test
    fun decisionAndFailedNodesGetDistinctColours() {
        assertNotEquals(diagramAccentFor(node("x", category = "decision"), 0), diagramAccentFor(node("x", category = "process"), 0))
        assertNotEquals(diagramAccentFor(node("x", status = "failed"), 0), diagramAccentFor(node("x"), 0))
    }

    @Test
    fun tableColumnsAreClampedAndConsistent() {
        val widths = agentTableColumnWidths(
            headers = listOf("Id", "Description"),
            rows = listOf(listOf("1", "A very long description that keeps going well beyond the usual width of a cell")),
            colCount = 2
        )
        assertEquals(2, widths.size)
        assertTrue(widths[0].value >= 88f)
        assertTrue(widths[1].value <= 220f)
    }
}
