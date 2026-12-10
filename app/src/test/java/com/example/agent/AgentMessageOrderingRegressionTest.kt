package com.example.agent

import com.example.agent.model.AgentMessage
import com.example.agent.repository.AgentRepository
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * A reply must stay attached to the question of its own run:
 *  - an optimistic question whose guessed `seq` collides with a real one must not jump above an answer,
 *  - a finished reply without a server ID must not drift below the next (already confirmed) question.
 */
class AgentMessageOrderingRegressionTest {

    private fun server(id: String, role: String, seq: Long, run: String, createdAt: Long) = AgentMessage(
        id = id, serverMessageId = id, role = role, content = id, createdAt = createdAt, seq = seq,
        runId = run, status = "completed"
    )

    private fun order(messages: List<AgentMessage>) =
        AgentRepository.orderThreadMessagesByTurn(messages).map { it.content }

    @Test
    fun optimisticQuestionWithCollidingSeqSortsAfterTheStillArrivingReply() {
        val ordered = AgentRepository.mergeAndSortThreadMessages(
            listOf(
                server("u1", "user", 1, "r1", 1_000),
                server("a1", "assistant", 2, "r1", 2_000),
                server("u2", "user", 3, "r2", 3_000),
                AgentMessage(id = "msg_user_local3", clientMessageId = "c3", role = "user", content = "q3",
                    createdAt = 5_000, seq = 4L, status = "sending")
            ),
            listOf(server("a2", "assistant", 4, "r2", 4_000))
        ).map { it.content }
        assertEquals(listOf("u1", "a1", "u2", "a2", "q3"), ordered)
    }

    @Test
    fun finishedReplyWithoutServerIdStaysUnderItsOwnQuestionWhileTheNextRunIsActive() {
        val oldReply = AgentMessage(
            id = "msg_assistant_r1", role = "assistant", content = "old reply", createdAt = 9_000,
            seq = 2L, runId = "r1", status = "completed"
        )
        val ordered = order(listOf(
            server("u2", "user", 3, "r2", 3_000),                      // new question, already confirmed
            server("a2", "assistant", 4, "r2", 3_100).copy(status = "running"),
            oldReply,
            server("u1", "user", 1, "r1", 1_000)
        ))
        assertEquals(listOf("u1", "old reply", "u2", "a2"), ordered)
    }

    @Test
    fun confirmedMessagesIgnoreTimestampsAndFollowSeq() {
        assertEquals(
            listOf("u1", "a1"),
            order(listOf(server("a1", "assistant", 2, "r1", 1_000), server("u1", "user", 1, "r1", 9_000)))
        )
    }

    @Test
    fun twoPendingLocalQuestionsKeepSendOrder() {
        val ordered = order(listOf(
            AgentMessage(id = "msg_user_b", clientMessageId = "cb", role = "user", content = "second", createdAt = 2_000, seq = 5L),
            AgentMessage(id = "msg_user_a", clientMessageId = "ca", role = "user", content = "first", createdAt = 1_000, seq = 4L)
        ))
        assertEquals(listOf("first", "second"), ordered)
    }

    @Test
    fun aReplyAlwaysFollowsItsQuestionEvenWithEqualSeq() {
        val ordered = order(listOf(
            server("a1", "assistant", 5, "r1", 1_000),
            server("u1", "user", 5, "r1", 1_000)
        ))
        assertEquals(listOf("u1", "a1"), ordered)
    }
}
