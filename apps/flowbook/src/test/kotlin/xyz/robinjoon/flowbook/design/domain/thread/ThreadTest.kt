package xyz.robinjoon.flowbook.design.domain.thread

import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test
import xyz.robinjoon.flowbook.design.domain.InvalidValueException
import xyz.robinjoon.flowbook.design.domain.flow.FlowId
import xyz.robinjoon.flowbook.design.domain.flow.graph.NodeId
import java.time.Instant
import java.util.UUID

class ThreadTest {
    private val person = Author("human:owner", "owner", null)
    private val agent = Author("agent:1", "owner", "Claude Code")
    private val other = Author("agent:2", "owner", "Claude Code")
    private val asked = thread(person)
    private val later = Instant.EPOCH.plusSeconds(60)

    @Test
    fun `에이전트가 답해도 답변함으로 바꾸기 전에는 열려 있다`() {
        val replied = done(asked.reply(comment(agent, "고쳤습니다")))

        assertThat(replied.status).isEqualTo(ThreadStatus.OPEN)
        assertThat(done(replied.answered(replied.comments[0].id, later)).status).isEqualTo(ThreadStatus.ANSWERED)
    }

    @Test
    fun `사람이 말을 더하면 답변함이나 해결이어도 다시 열린다`() {
        for (closed in listOf(asked.answered(asked.comments[0].id, later), asked.resolve(person, later))) {
            assertThat(done(done(closed).reply(comment(person, "아직입니다"))).status).isEqualTo(ThreadStatus.OPEN)
        }
    }

    @Test
    fun `에이전트는 사람이 연 스레드를 해결할 수 없고 해결한 스레드를 건드릴 수 없다`() {
        val resolved = done(asked.resolve(person, later))

        assertThat(asked.resolve(agent, later)).isNull()
        assertThat(thread(agent).resolve(agent, later)?.status).isEqualTo(ThreadStatus.RESOLVED)
        assertThat(resolved.reply(comment(agent, "덧붙입니다"))).isNull()
        assertThat(resolved.answered(resolved.comments[0].id, later)).isNull()
        assertThat(resolved.reopen(later).status).isEqualTo(ThreadStatus.OPEN)
    }

    @Test
    fun `읽은 뒤에 사람이 말을 더했으면 답변함으로 바꾸지 않고 그 말을 알려 준다`() {
        val read = asked.comments[0].id
        val grown = done(asked.reply(comment(person, "하나 더 있습니다")))
        val replied = done(grown.reply(comment(agent, "고쳤습니다")))

        assertThat(done(replied.answered(read, later)).status).isEqualTo(ThreadStatus.OPEN)
        assertThat(replied.unreadAfter(read)?.map { it.body }).containsExactly("하나 더 있습니다")
        assertThat(done(replied.answered(grown.comments[1].id, later)).status).isEqualTo(ThreadStatus.ANSWERED)
        assertThat(replied.unreadAfter(CommentId(UUID.randomUUID()))).isNull()
    }

    @Test
    fun `자기 댓글만 고치고 지운다`() {
        val replied = done(asked.reply(comment(agent, "답")))
        val (question, answer) = replied.comments

        assertThat(replied.edit(question.id, agent, "바꿈", later)).isNull()
        assertThat(replied.edit(answer.id, other, "바꿈", later)).isNull()
        assertThat(replied.remove(question.id, agent, later)).isNull()
        assertThat(replied.edit(CommentId(UUID.randomUUID()), agent, "바꿈", later)).isNull()
        val edited = done(replied.edit(answer.id, agent, "고친 답", later))
        assertThat(edited.comments.map { it.body to it.editedAt }).containsExactly("질문" to null, "고친 답" to later)
        assertThat(edited.changedAt).isEqualTo(later)
        assertThat(done(edited.remove(question.id, person, later)).comments.map { it.body }).containsExactly("고친 답")
        assertThat(done(asked.remove(asked.comments.single().id, person, later)).comments).isEmpty()
    }

    @Test
    fun `보이는 글이 없거나 5000자를 넘는 댓글은 받지 않는다`() {
        for (body in listOf("", " ", "\u200B", "가".repeat(5_001))) {
            assertThatThrownBy { comment(person, body) }.isInstanceOf(InvalidValueException::class.java)
            assertThatThrownBy {
                asked.edit(
                    asked.comments.single().id,
                    person,
                    body,
                    later,
                )
            }.isInstanceOf(InvalidValueException::class.java)
        }
        assertThat(comment(person, "가".repeat(5_000)).body).hasSize(5_000)
    }

    @Test
    fun `답한 버전은 한 번씩만 남긴다`() {
        assertThat(
            asked
                .answeredWith(4)
                .answeredWith(5)
                .answeredWith(4)
                .answers,
        ).containsExactly(4, 5)
    }

    private fun thread(by: Author) =
        Thread.start(ThreadId(UUID.randomUUID()), FlowId(UUID.randomUUID()), Anchor(3, NodeId("s1")), comment(by, "질문"))

    private fun comment(
        by: Author,
        body: String,
    ) = Comment.write(CommentId(UUID.randomUUID()), by, body, Instant.EPOCH)

    private fun done(thread: Thread?): Thread = requireNotNull(thread)
}
