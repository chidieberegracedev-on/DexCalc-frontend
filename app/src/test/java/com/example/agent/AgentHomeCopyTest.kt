package com.example.agent

import com.example.agent.ui.AgentDayPart
import com.example.agent.ui.AgentHomeCopy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AgentHomeCopyTest {

    @Test
    fun hoursMapToTheRightPartOfTheDay() {
        assertEquals(AgentDayPart.NIGHT, AgentHomeCopy.dayPartFor(0))
        assertEquals(AgentDayPart.NIGHT, AgentHomeCopy.dayPartFor(4))
        assertEquals(AgentDayPart.MORNING, AgentHomeCopy.dayPartFor(5))
        assertEquals(AgentDayPart.MORNING, AgentHomeCopy.dayPartFor(11))
        assertEquals(AgentDayPart.AFTERNOON, AgentHomeCopy.dayPartFor(12))
        assertEquals(AgentDayPart.AFTERNOON, AgentHomeCopy.dayPartFor(16))
        assertEquals(AgentDayPart.EVENING, AgentHomeCopy.dayPartFor(17))
        assertEquals(AgentDayPart.EVENING, AgentHomeCopy.dayPartFor(21))
        assertEquals(AgentDayPart.NIGHT, AgentHomeCopy.dayPartFor(22))
        assertEquals(AgentDayPart.NIGHT, AgentHomeCopy.dayPartFor(23))
    }

    @Test
    fun greetingUsesTheFirstNameAndTheTimeOfDay() {
        val morning = AgentHomeCopy.greeting(8, "Chidiebere", 0).first
        assertTrue(morning, morning == "Morning, Chidiebere" || morning == "Good morning, Chidiebere")
        val evening = AgentHomeCopy.greeting(19, "Chidiebere", 1).first
        assertTrue(evening, evening.endsWith(", Chidiebere") && evening.contains("vening"))
        val night = AgentHomeCopy.greeting(23, "Chidiebere", 0).first
        assertTrue(night, night.endsWith(", Chidiebere?"))
    }

    @Test
    fun greetingWorksWithoutAName() {
        for (hour in listOf(2, 8, 14, 20)) {
            val title = AgentHomeCopy.greeting(hour, null, 5).first
            assertFalse(title, title.contains(","))
            assertTrue(title.isNotBlank())
        }
        assertFalse(AgentHomeCopy.greeting(9, "   ", 0).first.contains(","))
    }

    @Test
    fun theLineChangesFromOneVisitToTheNextAndNeverRepeatsBackToBack() {
        var previous = ""
        repeat(30) { i ->
            val line = AgentHomeCopy.greeting(9, "Ada", i * 3).second
            assertNotEquals("the same line appeared twice in a row", previous, line)
            previous = line
        }
        val distinct = (0 until 40).map { AgentHomeCopy.greeting(15, "Ada", it * 3).second }.toSet()
        assertTrue("expected variety, got ${distinct.size}", distinct.size >= 5)
    }

    @Test
    fun firstNamePrefersThePreferredNameThenTheSignUpName() {
        assertEquals("Chidi", AgentHomeCopy.firstName("Chidi", "Chidiebere Grace"))
        assertEquals("Chidiebere", AgentHomeCopy.firstName("", "Chidiebere Grace"))
        assertEquals("Chidiebere", AgentHomeCopy.firstName(null, "Chidiebere"))
        assertNull(AgentHomeCopy.firstName("", ""))
        assertNull("an email is never used as a name", AgentHomeCopy.firstName(null, "chidi@example.com"))
    }

    @Test
    fun everyHomeCardHasAnActionAndTheOriginalThreePromptsAreKept() {
        val cards = AgentHomeCopy.cards
        assertTrue(cards.size >= 5)
        assertEquals(cards.size, cards.map { it.testTag }.toSet().size)
        assertTrue(cards.all { it.title.isNotBlank() && it.description.isNotBlank() && it.action.isNotBlank() && it.prompt.length > 20 })
        assertEquals("Break down a financial document or invoice into key figures, tax, and due dates.", cards.first { it.id == "document" }.prompt)
        assertTrue(cards.any { it.testTag == "agent_suggestion_project_savings" })
        assertTrue(cards.any { it.testTag == "agent_suggestion_savings_goal" })
    }
}
