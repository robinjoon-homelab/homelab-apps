package xyz.robinjoon.flowbook.design.mcp

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import tools.jackson.databind.JsonNode
import xyz.robinjoon.flowbook.application.model.CallerPermission
import xyz.robinjoon.flowbook.design.application.model.Requester
import xyz.robinjoon.flowbook.design.application.model.ThreadAction
import xyz.robinjoon.flowbook.design.application.model.ThreadRow
import xyz.robinjoon.flowbook.design.application.port.input.DiscussUseCase
import xyz.robinjoon.flowbook.design.domain.flow.FlowId
import xyz.robinjoon.flowbook.design.domain.flow.graph.NodeId
import xyz.robinjoon.flowbook.design.domain.flow.screen.ElementId
import xyz.robinjoon.flowbook.design.domain.thread.TargetState
import xyz.robinjoon.flowbook.design.domain.thread.ThreadId
import xyz.robinjoon.flowbook.design.domain.thread.ThreadStatus
import xyz.robinjoon.flowbook.support.McpClient
import xyz.robinjoon.flowbook.support.McpTest
import java.util.UUID

/** 사람이 남긴 댓글을 에이전트가 읽고 고치고 답한다. 사람의 댓글은 웹에서 온다. */
class McpCommentTest : McpTest() {
    @Autowired
    private lateinit var discussing: DiscussUseCase

    private val person = Requester("owner", null, commenter = true, editor = true, spaces = null)

    @Test
    fun `열린 스레드를 자리와 지금 모습과 함께 읽고 답한 버전을 잇는다`() {
        val flow = flow(space(), screen("a", SCREEN_A), screen("b", SCREEN_B))
        val thread = ask(flow, "b", "go", "이 버튼은 '완료'가 맞습니다")
        assertThat(agent.ask(flow, "q" to "status").path("open_threads").intValue()).isEqualTo(1)

        agent.ok(
            "write",
            "flow" to flow,
            "base" to 1,
            "opId" to opId(),
            "answering" to thread,
            "ops" to listOf(mapOf("set" to "b/go", "inputs" to mapOf("label" to "완료"))),
        )
        val seen = list(flow)
        val last =
            seen
                .path("threads")
                .path(0)
                .path("last")
                .asString()
        val reply = arrayOf("action" to "reply", "thread" to thread, "text" to "바꿨습니다", "answered" to true)
        val replied = agent.ok("comment", *reply, "last" to last, "opId" to opId())

        assertThat(seen)
            .isEqualTo(
                json(
                    """{"threads":[{"id":"$thread","status":"open","at":"b/go","version":1,"target":"changed",
                    "now":"<button el=\"go\" go=\"done\">완료</button>",
                    "comments":[{"person":"owner","text":"이 버튼은 '완료'가 맞습니다"}],"last":"$last","answered_by":[2]}],"total":1}""",
                ),
            )
        assertThat(replied).isEqualTo(json("""{"status":"answered"}"""))
        assertThat(list(flow).path("total").intValue()).isZero()
        assertThat(agent.ask(flow, "q" to "status").has("open_threads")).isFalse()
        val answered = list(flow, "status" to "answered").path("threads").path(0)
        assertThat(answered.path("comments").path(1)).isEqualTo(json("""{"agent":"test-agent","text":"바꿨습니다"}"""))
    }

    @Test
    fun `해결한 스레드에는 에이전트가 말을 더하지 못하고 사람이 말을 더하면 다시 열린다`() {
        val flow = flow(space())
        val thread = ask(flow, "a", null, "첫 화면이 비어 있습니다")
        discussing.discuss(person, ThreadAction.Resolve(ThreadId(UUID.fromString(thread))))

        for (action in listOf(arrayOf("action" to "reply", "text" to "답"), arrayOf("action" to "answered", "last" to last(flow, thread)))) {
            assertThat(agent.call("comment", *action, "thread" to thread, "opId" to opId())).isEqualTo(json("""{"error":"resolved"}"""))
        }
        assertThat(
            agent.call("comment", "action" to "resolve", "thread" to thread, "opId" to opId()).path("at").asString(),
        ).isEqualTo("action")
        discussing.discuss(person, ThreadAction.Reply(ThreadId(UUID.fromString(thread)), "다시 봐 주세요"))
        assertThat(
            list(flow)
                .path("threads")
                .path(0)
                .path("now")
                .asString(),
        ).isEqualTo("a")
    }

    @Test
    fun `모르는 것을 물어보는 스레드를 열고 다시 보내면 하나만 남는다`() {
        val flow = flow(space(), screen("a", SCREEN_A))
        val question = arrayOf("action" to "open", "flow" to flow, "at" to "a/title", "text" to "제목을 그대로 둘까요?", "opId" to opId())

        val opened = agent.ok("comment", *question)

        assertThat(agent.ok("comment", *question)).isEqualTo(opened)
        assertThat(list(flow).path("threads").values().map { it.path("id").asString() }).containsExactly(opened.path("thread").asString())
        for ((at, missing) in listOf("ghost" to "node", "a/ghost" to "el")) {
            assertThat(agent.call("comment", "action" to "open", "flow" to flow, "at" to at, "text" to "?", "opId" to opId()))
                .isEqualTo(json("""{"error":"not_found","at":"$missing"}"""))
        }
        assertThat(agent.call("comment", "action" to "open", "flow" to flow, "version" to 7, "text" to "?", "opId" to opId()))
            .isEqualTo(json("""{"error":"not_found","at":"version"}"""))
    }

    @Test
    fun `댓글 권한은 흐름을 고치지 못하고 읽기 권한은 댓글도 쓰지 못한다`() {
        val flow = flow(space())
        val thread = ask(flow, "a", null, "질문")
        val commenter = McpClient(port, CallerPermission.COMMENT)
        val reader = McpClient(port, CallerPermission.READ)
        val reply = arrayOf("action" to "reply", "thread" to thread, "text" to "답")

        assertThat(commenter.call("comment", *reply, "opId" to opId())).isEqualTo(json("""{"status":"open"}"""))
        assertThat(commenter.call("write", "flow" to flow, "base" to 1, "opId" to opId(), "ops" to listOf(mapOf("frame" to "phone"))))
            .isEqualTo(json("""{"error":"forbidden"}"""))
        assertThat(reader.call("comment", *reply, "opId" to opId())).isEqualTo(json("""{"error":"forbidden"}"""))
        assertThat(reader.ok("comment", "action" to "list", "flow" to flow).path("total").intValue()).isEqualTo(1)
    }

    @Test
    fun `볼 수 없는 스페이스의 스레드는 없는 것과 똑같이 답한다`() {
        val flow = flow(space())
        val thread = ask(flow, "a", null, "질문")
        val stranger = McpClient(port, spaces = setOf(UUID.randomUUID()))
        val other = flow(space())
        val op = "ops" to listOf(mapOf("frame" to "phone"))

        for (id in listOf(thread, UUID.randomUUID().toString())) {
            assertThat(stranger.call("comment", "action" to "reply", "thread" to id, "text" to "답", "opId" to opId()))
                .isEqualTo(json("""{"error":"not_found","at":"thread"}"""))
            assertThat(agent.call("write", "flow" to other, "base" to 1, "opId" to opId(), "answering" to id, op))
                .isEqualTo(json("""{"error":"not_found","at":"answering"}"""))
        }
        assertThat(stranger.call("comment", "action" to "list", "flow" to flow)).isEqualTo(json("""{"error":"not_found","at":"flow"}"""))
        assertThat(version(other)).isEqualTo(1)
    }

    @Test
    fun `목록을 읽은 뒤에 사람이 더한 말이 있으면 답은 저장하고 열어 둔 채 그 말을 돌려준다`() {
        val flow = flow(space())
        val thread = ask(flow, "a", null, "첫 질문")
        val read = last(flow, thread)
        say(thread, "하나 더 있습니다")
        val reply = arrayOf("action" to "reply", "thread" to thread, "text" to "고쳤습니다", "answered" to true, "opId" to opId())

        val replied = agent.ok("comment", *reply, "last" to read)

        assertThat(replied.path("status").asString()).isEqualTo("open")
        assertThat(replied.path("new")).isEqualTo(json("""[{"person":"owner","text":"하나 더 있습니다"}]"""))
        assertThat(agent.ok("comment", *reply, "last" to read)).isEqualTo(replied)
        assertThat(texts(list(flow).path("threads").path(0))).containsExactly("첫 질문", "하나 더 있습니다", "고쳤습니다")
        val marked = agent.ok("comment", "action" to "answered", "thread" to thread, "last" to read, "opId" to opId())
        assertThat(marked.path("status").asString()).isEqualTo("open")
        val seen = replied.path("last").asString()
        assertThat(agent.ok("comment", "action" to "answered", "thread" to thread, "last" to seen, "opId" to opId()))
            .isEqualTo(json("""{"status":"answered"}"""))
    }

    @Test
    fun `어디까지 읽었는지 밝히지 않으면 답변함으로 바꾸지 않는다`() {
        val flow = flow(space())
        val thread = ask(flow, "a", null, "질문")
        val missing = json("""{"error":"invalid","at":"last","values":["last from list"]}""")

        assertThat(agent.call("comment", "action" to "answered", "thread" to thread, "opId" to opId())).isEqualTo(missing)
        assertThat(agent.call("comment", "action" to "reply", "thread" to thread, "text" to "답", "answered" to true, "opId" to opId()))
            .isEqualTo(missing)
        val unknown =
            arrayOf(
                "action" to "reply",
                "thread" to thread,
                "text" to "답",
                "answered" to true,
                "last" to UUID.randomUUID().toString(),
            )
        assertThat(agent.call("comment", *unknown, "opId" to opId())).isEqualTo(json("""{"error":"not_found","at":"last"}"""))
        assertThat(texts(list(flow).path("threads").path(0))).containsExactly("질문")
    }

    @Test
    fun `긴 스레드가 많아도 목록을 8000바이트에서 자르고 이어서 모두 준다`() {
        val flow = flow(space(), screen("a", SCREEN_A))
        val threads = (1..12).map { ask(flow, "a", "title", "$it ${"가".repeat(900)}") }
        repeat(3) { round -> say(threads[0], "덧붙임 $round ${"나".repeat(900)}") }

        val found = mutableListOf<String>()
        var cursor: String? = null
        do {
            val page = agent.text("comment", mapOf("action" to "list", "flow" to flow) + listOfNotNull(cursor?.let { "cursor" to it }))
            assertThat(page.toByteArray().size).isLessThanOrEqualTo(8_000)
            val answer = json(page)
            assertThat(answer.path("total").intValue()).isGreaterThan(0)
            found += answer.path("threads").values().map { it.path("id").asString() }
            // 받은 것에 답하면 목록에서 빠지지만 이어 읽는 자리는 잃지 않는다.
            for (id in answer.path("threads").values().map { it.path("id").asString() }) {
                agent.ok("comment", "action" to "answered", "thread" to id, "last" to newest(flow, id), "opId" to opId())
            }
            cursor = answer.path("next").asString("").ifEmpty { null }
        } while (cursor != null)

        assertThat(found).isEqualTo(threads)
        val first = list(flow, "status" to "answered").path("threads").path(0)
        assertThat(first.path("earlier").intValue()).isGreaterThan(0)
        assertThat(first.path("cut").booleanValue()).isTrue()
    }

    @Test
    fun `스레드 하나는 한 쪽보다 긴 댓글까지 나눠서 모두 준다`() {
        val flow = flow(space())
        val bodies = listOf("가".repeat(5_000), "짧은 말", "😀".repeat(2_400), "\"따옴표\"와\n줄바꿈 ".repeat(200))
        val thread = ask(flow, null, null, bodies[0])
        bodies.drop(1).forEach { say(thread, it) }

        val received = StringBuilder()
        var cursor: String? = null
        var pages = 0
        do {
            val request = mapOf("action" to "list", "flow" to flow, "thread" to thread) + listOfNotNull(cursor?.let { "cursor" to it })
            val page = agent.text("comment", request)
            assertThat(page.toByteArray().size).isLessThanOrEqualTo(8_000)
            texts(json(page).path("threads").path(0)).forEach(received::append)
            cursor = json(page).path("next").asString("").ifEmpty { null }
            pages++
        } while (cursor != null)

        assertThat(received.toString()).isEqualTo(bodies.joinToString(""))
        assertThat(pages).isGreaterThan(2)
        for (wrong in listOf("x", "$thread:0", "")) {
            val answer = agent.call("comment", "action" to "list", "flow" to flow, "thread" to thread, "cursor" to wrong)
            assertThat(answer.path("at").asString()).isEqualTo("cursor")
        }
    }

    @Test
    fun `같은 스레드에 동시에 답해도 모두 남는다`() {
        val flow = flow(space())
        val thread = ask(flow, "a", null, "질문")

        together(List(6) { { agent.ok("comment", "action" to "reply", "thread" to thread, "text" to "답 $it", "opId" to opId()) } })

        assertThat(
            list(flow, "thread" to thread)
                .path("threads")
                .path(0)
                .path("comments")
                .size(),
        ).isEqualTo(7)
    }

    @Test
    fun `목록이 보내는 문장 수는 스레드와 댓글 수와 상관없이 정해져 있다`() {
        val flow = flow(space(), screen("a", SCREEN_A))
        repeat(3) { round ->
            ask(flow, "a", "title", "질문 $round")
            write(flow, round + 1, mapOf("set" to "a/title", "inputs" to mapOf("text" to "제목 $round")))
        }

        // 흐름, 스레드와 댓글, 댓글을 단 버전들.
        assertThat(statements.during { list(flow) }).isEqualTo(3)
    }

    @Test
    fun `답변함에 있는 스레드를 여러 흐름에서 최신순으로 한 번에 읽는다`() {
        val (first, second, trashed) = List(3) { flow(space(), screen("a", SCREEN_A)) }
        val threads = listOf(first, second, trashed).map { ask(it, "a", "title", "질문") }
        ask(first, "a", "go", "아직 열려 있다")
        for ((flow, thread) in listOf(first, second, trashed).zip(threads)) {
            agent.ok(
                "comment",
                "action" to "reply",
                "thread" to thread,
                "text" to "답",
                "answered" to true,
                "last" to last(flow, thread),
                "opId" to opId(),
            )
        }
        write(first, 1, mapOf("set" to "a/title", "inputs" to mapOf("text" to "바꿈")))
        agent.ok("manage", "action" to "trash", "flow" to trashed)

        val rows = mutableListOf<ThreadRow>()
        assertThat(statements.during { rows += discussing.latest(person, ThreadStatus.ANSWERED, 20) }).isEqualTo(1)

        val mine =
            rows.filter {
                it.thread.thread.id
                    .toString() in threads
            }
        assertThat(mine.map { it.flow.toString() to it.thread.target })
            .containsExactly(second to TargetState.SAME, first to TargetState.CHANGED)
        assertThat(mine.map { it.title }).containsOnly("시험")
        assertThat(
            mine
                .first()
                .thread.thread.comments
                .map { it.body },
        ).containsExactly("질문", "답")
        assertThat(
            discussing
                .latest(person, ThreadStatus.ANSWERED, 1)
                .single()
                .flow
                .toString(),
        ).isEqualTo(second)
        assertThat(
            discussing.latest(person.copy(spaces = setOf(mine.last().space.id)), null, 20).map { it.flow.toString() },
        ).containsOnly(first)
    }

    private fun ask(
        flow: String,
        node: String?,
        element: String?,
        body: String,
    ): String {
        val anchor = ThreadAction.Open(FlowId(UUID.fromString(flow)), null, node?.let(::NodeId), element?.let(::ElementId), body)
        return discussing
            .discuss(person, anchor)
            .thread.id
            .toString()
    }

    private fun say(
        thread: String,
        body: String,
    ) = discussing.discuss(person, ThreadAction.Reply(ThreadId(UUID.fromString(thread)), body))

    // 여러 쪽으로 나뉜 스레드의 마지막 댓글까지 읽는다.
    private fun newest(
        flow: String,
        thread: String,
    ): String {
        val seen = discussing.list(person, FlowId(UUID.fromString(flow))).single { it.thread.id.toString() == thread }
        return seen.thread.comments
            .last()
            .id
            .toString()
    }

    private fun texts(thread: JsonNode): List<String> = thread.path("comments").values().map { it.path("text").asString() }

    private fun list(
        flow: String,
        vararg filter: Pair<String, Any?>,
    ): JsonNode = agent.ok("comment", "action" to "list", "flow" to flow, *filter)
}
