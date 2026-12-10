package com.example.agent

import com.example.agent.ui.formatArtifactAge
import com.example.agent.ui.formatArtifactSize
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AgentArtifactsPanelFormattersTest {
    @Test
    fun sizesAreHumanReadable() {
        assertNull(formatArtifactSize(null))
        assertNull(formatArtifactSize(0))
        assertEquals("512 B", formatArtifactSize(512))
        assertEquals("8.0 KB", formatArtifactSize(8 * 1024L))
        assertEquals("2.5 MB", formatArtifactSize((2.5 * 1024 * 1024).toLong()))
    }

    @Test
    fun agesAreRelative() {
        val now = 1_000_000_000_000L
        assertNull(formatArtifactAge(0L, now))
        assertEquals("Just now", formatArtifactAge(now - 20_000, now))
        assertEquals("5m ago", formatArtifactAge(now - 5 * 60_000L, now))
        assertEquals("3h ago", formatArtifactAge(now - 3 * 3_600_000L, now))
        assertEquals("2d ago", formatArtifactAge(now - 2 * 86_400_000L, now))
        assertEquals("2w ago", formatArtifactAge(now - 15 * 86_400_000L, now))
    }
}
