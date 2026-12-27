package xyz.robinjoon.flowbook.design.web

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import tools.jackson.databind.JsonNode
import xyz.robinjoon.flowbook.access.flow.json

/** 사람이 웹에서 댓글을 달고 고치고 끝낸다. */
class ThreadApiTest : WebTest() {
    @Test
    fun `댓글을 달고 답을 보고 해결한다`() {
        val flow = flow(space(), screen("a", SCREEN_A))
        val opened = sent("POST", "/api/flows/$flow/threads", """{"node":"a","el":"title","body":"제목이 길어요","version":1}""")
        val thread = opened.path("id").asString()
        val reply = arrayOf("action" to "reply", "thread" to thread, "text" to "줄였습니다", "answered" to true, "last" to last(flow, thread))
        agent.ok("comment", *reply, "opId" to opId())

        val answered = page("/api/flows/$flow/threads").path(0)
        val replied = sent("POST", "/api/threads/$thread/comments", """{"body":"아직 길어요"}""")
        val resolved = sent("POST", "/api/threads/$thread/resolve")

        assertThat(opened.path("anchor")).isEqualTo(json("""{"version":1,"node":"a","el":"title"}"""))
        assertThat(
            listOf(opened, answered, replied, resolved, sent("POST", "/api/threads/$thread/reopen")).map { it.path("status").asString() },
        ).containsExactly("OPEN", "ANSWERED", "OPEN", "RESOLVED", "OPEN")
        assertThat(opened.path("target").asString()).isEqualTo("SAME")
        assertThat(replied.path("comments").values().map { it.path("by").toString() to it.path("body").asString() })
            .containsExactly(
                """{"login":"robinjoon"}""" to "제목이 길어요",
                """{"login":"owner","client":"test-agent"}""" to "줄였습니다",
                """{"login":"robinjoon"}""" to "아직 길어요",
            )
    }

    @Test
    fun `자기 댓글만 고치고 지우며 마지막 댓글을 지우면 스레드가 없어진다`() {
        val flow = flow(space())
        val opened = sent("POST", "/api/flows/$flow/threads", """{"body":"처음"}""")
        val thread = opened.path("id").asString()
        val mine =
            opened
                .path("comments")
                .path(0)
                .path("id")
                .asString()
        agent.ok("comment", "action" to "reply", "thread" to thread, "text" to "답", "opId" to opId())
        val answer =
            page("/api/flows/$flow/threads")
                .path(0)
                .path("comments")
                .path(1)
                .path("id")
                .asString()

        for ((method, body) in listOf("PATCH" to """{"body":"바꿈"}""", "DELETE" to "")) {
            assertThat(change(method, "/api/comments/$answer", body).statusCode()).isEqualTo(403)
        }
        val edited = sent("PATCH", "/api/comments/$mine", """{"body":"고침"}""").path("comments").path(0)
        assertThat(edited.path("body").asString()).isEqualTo("고침")
        assertThat(edited.has("editedAt")).isTrue()
        assertThat(sent("DELETE", "/api/comments/$mine").path("comments").size()).isEqualTo(1)

        val alone = sent("POST", "/api/flows/$flow/threads", """{"body":"혼자"}""")
        val gone = sent("DELETE", "/api/comments/${alone.path("comments").path(0).path("id").asString()}")
        assertThat(gone.path("comments")).isEqualTo(json("[]"))
        assertThat(page("/api/flows/$flow/threads").values().map { it.path("id").asString() }).containsExactly(thread)
        assertThat(change("POST", "/api/threads/${alone.path("id").asString()}/reopen").statusCode()).isEqualTo(404)
    }

    @Test
    fun `스레드가 바뀌지 않았으면 읽지 않고 304로 답한다`() {
        val flow = flow(space(), screen("a", SCREEN_A))
        val path = "/api/flows/$flow/threads"
        val thread = sent("POST", path, """{"node":"a","body":"질문"}""").path("id").asString()

        fun tag() =
            owner
                .get(path)
                .headers()
                .firstValue("ETag")
                .orElseThrow()

        fun status(tag: String) = owner.get(path, "If-None-Match" to tag).statusCode()
        val first = tag()
        val signIn = statements.during { owner.get("/api/me") }
        assertThat(statements.during { assertThat(status(first)).isEqualTo(304) } - signIn).isEqualTo(1)
        // 표시, 흐름, 스레드와 댓글.
        assertThat(statements.during { owner.get(path) } - signIn).isEqualTo(3)

        val comment =
            sent("POST", "/api/threads/$thread/comments", """{"body":"덧붙임"}""")
                .path("comments")
                .path(1)
                .path("id")
                .asString()
        assertThat(status(first)).isEqualTo(200)
        for (change in listOf(
            { sent("PATCH", "/api/comments/$comment", """{"body":"고침"}""") },
            { sent("DELETE", "/api/comments/$comment") },
        )) {
            val before = tag()
            change()
            assertThat(status(before)).isEqualTo(200)
        }
        // 흐름이 바뀌면 대상이 달라졌을 수 있다.
        val before = tag()
        write(flow, 1, mapOf("set" to "a/title", "inputs" to mapOf("text" to "바꿈")))
        assertThat(status(before)).isEqualTo(200)
        assertThat(page(path).path(0).path("target").asString()).isEqualTo("CHANGED")
    }

    @Test
    fun `답변함을 모든 흐름에서 모아 본다`() {
        val space = space()
        val flow = flow(space)
        val thread = sent("POST", "/api/flows/$flow/threads", """{"node":"b","body":"확인해 주세요"}""").path("id").asString()
        agent.ok("comment", "action" to "answered", "thread" to thread, "last" to last(flow, thread), "opId" to opId())
        val signIn = statements.during { owner.get("/api/me") }

        assertThat(statements.during { page("/api/threads?status=ANSWERED") } - signIn).isEqualTo(1)
        val row = page("/api/threads?status=ANSWERED").path(0)
        assertThat(row.path("thread").path("id").asString()).isEqualTo(thread)
        assertThat(row.path("thread").path("target").asString()).isEqualTo("SAME")
        assertThat(row.path("flow")).isEqualTo(json("""{"id":"$flow","title":"시험"}"""))
        assertThat(row.path("space")).isEqualTo(json("""{"slug":"$space","name":"시험"}"""))
        assertThat(page("/api/threads").size()).isLessThanOrEqualTo(20)
        assertThat(owner.get("/api/threads?status=answered-ish").statusCode()).isEqualTo(400)
    }

    @Test
    fun `쓸 수 없는 댓글과 없는 자리는 저장하지 않는다`() {
        val flow = flow(space(), screen("a", SCREEN_A))
        val path = "/api/flows/$flow/threads"
        val bodies =
            mapOf(
                """{"body":" "}""" to 400,
                "{}" to 400,
                """{"body":"NUL \u0000"}""" to 400,
                """{"body":"${"가".repeat(5_001)}"}""" to 400,
                "[" to 400,
                """{"body":"x","el":"title"}""" to 400,
                """{"body":"x","node":"ghost"}""" to 404,
                """{"body":"x","node":"a","el":"ghost"}""" to 404,
                """{"body":"x","version":9}""" to 404,
            )

        for ((body, status) in bodies) assertThat(change("POST", path, body).statusCode()).describedAs(body.take(40)).isEqualTo(status)
        assertThat(page(path).size()).isZero()
        assertThat(owner.json(path, """{"body":"CSRF 토큰이 없다"}""").statusCode()).isEqualTo(403)
        agent.ok("manage", "action" to "trash", "flow" to flow)
        assertThat(change("POST", path, """{"body":"늦음"}""").statusCode()).isEqualTo(409)
    }

    private fun sent(
        method: String,
        path: String,
        body: String = "",
    ): JsonNode {
        val response = change(method, path, body)
        check(response.statusCode() == 200) { "${response.statusCode()}: ${response.body()}" }
        return json(response.body())
    }
}
