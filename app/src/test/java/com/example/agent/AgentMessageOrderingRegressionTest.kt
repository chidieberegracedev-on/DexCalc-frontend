package com.example.agent

import com.example.agent.model.AgentMessage
import com.example.agent.repository.AgentRepository
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Regression: the third message used to jump above the second reply because an optimistic local
 * message guessed a `seq` (max + 1) that collided with the server's real `seq` for the still-arriving
 * assistant reply, and the user-first tie-break then sorted the newer question first.
 */
class AgentMessageOrderingRegressionTest {

    private fun server(id: String, role: String, seq: Long, createdAt: Long) = AgentMessage(
        id = id, serverMessageId = id, role = role, content = id, createdAt = createdAt, seq = seq, status = "completed"
    )

    @Test
    fun localPendingMessageWithCollidingSeqSortsAfterConfirmedReply() {
        // Server: u1=1, a1=2, u2=3, a2=4. Device has not seen tool rows or a2's final seq yet.
        val existing = listOf(
            server("u1", "user", 1, 1_000),
            server("a1", "assistant", 2, 2_000),
            server("u2", "user", 3, 3_000),
            // Optimistic third question guessed seq 4 (max + 1) -> collides with a2's real seq.
            AgentMessage(id = "msg_user_local3", clientMessageId = "c3", role = "user", content = "q3",
                createdAt = 5_000, seq = 4L, status = "sending")
        )
        val incoming = listOf(server("a2", "assistant", 4, 4_000))

        val ids = AgentRepository.mergeAndSortThreadMessages(existing, incoming).map { it.content }
        assertEquals(listOf("u1", "a1", "u2", "a2", "q3"), ids)
    }

    @Test
    fun confirmedMessagesIgnoreTimestampsAndFollowSeq() {
        val merged = AgentRepository.mergeAndSortThreadMessages(
            emptyList(),
            listOf(server("a1", "assistant", 2, 1_000), server("u1", "user", 1, 9_000))
        )
        assertEquals(listOf("u1", "a1"), merged.map { it.content })
    }

    @Test
    fun twoPendingLocalMessagesKeepSendOrder() {
        val merged = AgentRepository.mergeAndSortThreadMessages(
            listOf(
                AgentMessage(id = "msg_user_b", clientMessageId = "cb", role = "user", content = "second", createdAt = 2_000, seq = 3L),
                AgentMessage(id = "msg_user_a", clientMessageId = "ca", role = "user", content = "first", createdAt = 1_000, seq = 3L)
            ),
            emptyList()
        )
        assertEquals(listOf("first", "second"), merged.map { it.content })
    }
}
