package xyz.robinjoon.flowbook.design.web

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import tools.jackson.databind.JsonNode
import xyz.robinjoon.flowbook.access.flow.Browser
import xyz.robinjoon.flowbook.design.domain.flow.node
import xyz.robinjoon.flowbook.support.McpClient
import java.time.Instant
import java.util.UUID

/** 웹 계약의 답을 실제 로그인과 저장소로 확인한다. */
class BrowseTest : WebTest() {
    @Test
    fun `스페이스 목록은 흐름과 답을 기다리는 스레드를 센다`() {
        val space = space()
        val flows = List(3) { flow(space, screen("a", SCREEN_A)) }
        agent.ok("manage", "action" to "trash", "flow" to flows[2])
        val threads = listOf(flows[0], flows[0], flows[1]).map { ask(it) }
        agent.ok("comment", "action" to "answered", "thread" to threads[2], "last" to last(flows[1], threads[2]), "opId" to opId())
        check(change("POST", "/api/threads/${threads[1]}/resolve").statusCode() == 200)

        val card = page("/api/spaces").values().single { it.path("slug").asString() == space }

        assertThat(card.path("id").asString()).isNotBlank()
        assertThat(
            card.without("id"),
        ).isEqualTo(json("""{"slug":"$space","name":"시험","flows":2,"release":1,"openThreads":1,"answeredThreads":1}"""))
    }

    @Test
    fun `스페이스는 휴지통에 없는 흐름을 고친 사람과 함께 경로 순서로 보여 준다`() {
        val space = space()
        agent.ok("manage", "action" to "link_remote", "space" to space, "remote" to "git@github.com:me/$space.git")
        val flow = flow(space, screen("a", SCREEN_A))
        write(flow, 1, screen("b", SCREEN_B))
        ask(flow)

        val found = page("/api/spaces/$space")

        assertThat(found.path("remotes")).isEqualTo(json("""["github.com/me/$space"]"""))
        assertThat(found.has("draftChanged")).isFalse()
        val row = found.path("flows").path(0)
        assertThat(Instant.parse(row.path("updatedAt").asString())).isBefore(Instant.now())
        assertThat(row.without("path", "updatedAt")).isEqualTo(
            json(
                """{"id":"$flow","title":"시험","stage":"COMPLETE","version":2,"updatedBy":{"login":"owner","client":"test-agent"},
                "openThreads":1,"answeredThreads":0}""",
            ),
        )
        agent.ok("write", "kit" to space, "base" to 1, "opId" to opId(), "ops" to listOf(mapOf("drop" to mapOf("part" to "card"))))
        assertThat(page("/api/spaces/$space").path("draftChanged").booleanValue()).isTrue()
        assertThat(owner.get("/api/spaces/no-such-space").statusCode()).isEqualTo(404)
    }

    @Test
    fun `디자인 시스템은 고른 발행본이나 초안을 모양까지 준다`() {
        val space = space()
        val token = mapOf("name" to "color", "kind" to "color", "value" to "light-dark(#111, #eee)", "usage" to "글자")
        agent.ok("write", "kit" to space, "base" to 1, "opId" to opId(), "ops" to listOf(mapOf("token" to token), mapOf("publish" to true)))
        agent.ok("write", "kit" to space, "base" to 2, "opId" to opId(), "ops" to listOf(mapOf("drop" to mapOf("part" to "card"))))

        val latest = page("/api/spaces/$space/kit")
        val first = page("/api/spaces/$space/kit?version=1")
        val draft = page("/api/spaces/$space/kit?version=draft")

        assertThat(listOf(latest, first, draft).map { it.path("version").asString() }).containsExactly("2", "1", "draft")
        assertThat(latest.path("releases").values().map { it.path("version").intValue() }).containsExactly(2, 1)
        assertThat(latest.path("releases").path(0).path("by")).isEqualTo(json("""{"login":"owner","client":"test-agent"}"""))
        assertThat(latest.path("tokens").path(0))
            .isEqualTo(json("""{"name":"color","kind":"COLOR","value":"light-dark(#111, #eee)","usage":"글자"}"""))
        assertThat(
            first
                .path("tokens")
                .path(0)
                .path("value")
                .asString(),
        ).isEqualTo("#1f2328")
        assertThat(listOf(latest, draft).map { it.path("parts").size() }).containsExactly(5, 4)
        val button = latest.path("parts").values().single { it.path("id").asString() == "button" }
        val css = button.path("look").path("css")
        assertThat(css.asString()).contains(""":host([state="busy"]) button""")
        assertThat(button).isEqualTo(
            json(
                """{"id":"button","name":"button","role":"ACTION","whenToUse":"쓸 때","whenNotToUse":"쓰지 않을 때","states":["DISABLED","BUSY"],
                "inputs":[{"name":"label","type":"TEXT","required":true},
                {"name":"tone","type":"CHOICE","options":["plain","danger"],"default":"plain"},{"name":"wide","type":"FLAG"}],
                "look":{"html":"<button type=\"button\">{{label}}</button>","css":$css}}""",
            ),
        )
        for (version in listOf("9", "0")) assertThat(owner.get("/api/spaces/$space/kit?version=$version").statusCode()).isEqualTo(404)
        assertThat(owner.get("/api/spaces/$space/kit?version=x").statusCode()).isEqualTo(400)
    }

    @Test
    fun `흐름은 상태까지 그린 본문과 센 수를 준다`() {
        val space = space()
        val off = mapOf("id" to "a-off", "kind" to "state", "of" to "a", "state" to "other", "name" to "꺼짐", "purpose" to "알린다")
        val turnedOff =
            listOf(
                mapOf("set" to "go", "state" to "busy"),
                mapOf(
                    "after" to "title",
                    "body" to """<label el="note" repeat>쉬는 중</label>""",
                ),
            )
        val flow =
            flow(
                space,
                node("start", "start", "open" to "a", "wake" to "a-off"),
                mapOf("node" to off),
                screen(
                    "a",
                    """<stack el="root"><label el="title">첫 화면</label><button el="go" go="next" wide tone="danger">다음</button></stack>""",
                ),
                mapOf("state" to "a-off", "changes" to turnedOff),
                mapOf("frame" to "phone"),
            )

        val found = page("/api/flows/$flow")

        assertThat(found.without("path", "nodes", "bodies", "remaining")).isEqualTo(
            json(
                """{"id":"$flow","space":{"slug":"$space","name":"시험"},"title":"시험","version":1,"latest":1,"stage":"SCREENS",
                "release":1,"frame":"PHONE"}""",
            ),
        )
        assertThat(found.path("remaining").values().map { "${it.path("rule").asString()} ${it.path("at")}" })
            .contains("""BODY_MISSING ["b"]""")
        val nodes = found.path("nodes").values().associateBy { it.path("id").asString() }
        assertThat(nodes["a"]).isEqualTo(
            json(
                """{"id":"a","kind":"SCREEN","content":"NONE","name":"a",
                "go":[{"id":"next","to":"b","by":"USER","on":"NEXT","open":"PAGE"}]}""",
            ),
        )
        assertThat(nodes["a-off"])
            .isEqualTo(json("""{"id":"a-off","kind":"STATE","screen":"a","state":"OTHER","name":"꺼짐","purpose":"알린다"}"""))
        assertThat(
            nodes["start"]
                ?.path("go")
                ?.path(0)
                ?.path("by")
                ?.asString(),
        ).isEqualTo("SYSTEM")
        assertThat(found.path("bodies").path("a-off")).isEqualTo(
            json(
                """{"elements":[{"el":"root","part":"stack","slots":{"content":[
                {"el":"title","part":"label","inputs":{"text":"첫 화면"}},
                {"el":"note","part":"label","inputs":{"text":"쉬는 중"},"repeat":true},
                {"el":"go","part":"button","state":"BUSY","inputs":{"wide":true,"tone":"danger","label":"다음"},"go":["next"]}]}}],
                "parts":3,"pieces":0}""",
            ),
        )
    }

    @Test
    fun `직접 그린 조각과 이미지는 계약의 모양으로 나간다`() {
        val space = space()
        val sign = """<exception el="art" reason="서명" tried="chart" hidden><vector d="M0 0L9 9"/><text>이름</text></exception>"""
        val flow = flow(space, screen("a", """$sign<button el="go" go="next">다음</button>"""))

        assertThat(
            page("/api/flows/$flow")
                .path("bodies")
                .path("a")
                .path("elements")
                .path(0),
        ).isEqualTo(
            json(
                """{"el":"art","exception":{"reason":"서명","tried":["chart"],
                "pieces":[{"kind":"VECTOR","content":"M0 0L9 9"},{"kind":"TEXT","content":"이름"}]},"hidden":true}""",
            ),
        )
    }

    @Test
    fun `예전 버전은 그때의 내용과 그때 쓰던 디자인 시스템으로 보여 준다`() {
        val space = space()
        val flow = flow(space, screen("a", """<label el="title">옛 제목</label><button el="go" go="next">다음</button>"""))
        val label = smallKit.mapNotNull { it["part"] as? Map<*, *> }.single { it["id"] == "label" }
        val renamed = label.mapNotNull { (key, value) -> value?.let { key to it } }.toMap() + ("role" to "heading")
        agent.ok(
            "write",
            "kit" to space,
            "base" to 1,
            "opId" to opId(),
            "ops" to listOf(mapOf("part" to renamed), mapOf("publish" to true)),
        )
        write(flow, 1, mapOf("use_kit" to "latest"), mapOf("set" to "a/title", "inputs" to mapOf("text" to "새 제목")))

        val (old, now) = listOf("?version=1", "").map { page("/api/flows/$flow$it") }

        assertThat(listOf(old, now).map { it.path("version").intValue() to it.path("latest").intValue() }).containsExactly(1 to 2, 2 to 2)
        assertThat(listOf(old, now).map { it.path("release").intValue() }).containsExactly(1, 2)
        assertThat(
            listOf(old, now).map {
                it
                    .path("bodies")
                    .path("a")
                    .path("elements")
                    .path(0)
                    .path("inputs")
                    .path("text")
                    .asString()
            },
        ).containsExactly("옛 제목", "새 제목")
        assertThat(owner.get("/api/flows/$flow?version=3").statusCode()).isEqualTo(404)
    }

    @Test
    fun `버전 기록은 최신순으로 고친 사람과 이유를 준다`() {
        val flow = flow(space())
        val ops = listOf(mapOf("frame" to "phone"))
        agent.ok("write", "flow" to flow, "base" to 1, "opId" to opId(), "ops" to ops, "summary" to "휴대폰 크기로")

        val versions = page("/api/flows/$flow/versions")

        assertThat(versions.values().map { it.without("at") }).containsExactly(
            json("""{"version":2,"summary":"휴대폰 크기로","by":{"login":"owner","client":"test-agent"}}"""),
            json("""{"version":1,"by":{"login":"owner","client":"test-agent"}}"""),
        )
    }

    @Test
    fun `바뀌지 않은 흐름은 본문을 읽지 않고 304로 답한다`() {
        val space = space()
        val flow = flow(space, screen("a", SCREEN_A))
        val path = "/api/flows/$flow"
        val tag = tag(path)
        // 로그인을 확인하는 문장 수를 뺀다.
        val signIn = statements.during { owner.get("/api/me") }

        assertThat(statements.during { assertThat(status(path, tag)).isEqualTo(304) } - signIn).isEqualTo(1)
        // 표시, 흐름, 스페이스.
        assertThat(statements.during { owner.get(path) } - signIn).isEqualTo(3)
        assertThat(statements.during { owner.get("$path?version=1") } - signIn).isEqualTo(3)
        ask(flow)
        assertThat(status(path, tag)).isEqualTo(304)
        for (change in listOf(
            arrayOf("action" to "rename", "flow" to flow, "name" to "새 제목"),
            arrayOf(
                "action" to "rename",
                "space" to space,
                "name" to "새 곳",
            ),
        )) {
            val before = tag(path)
            agent.ok("manage", *change)
            assertThat(status(path, before)).isEqualTo(200)
        }
        val before = tag(path)
        write(flow, 1, mapOf("frame" to "phone"))
        assertThat(status(path, before)).isEqualTo(200)
        assertThat(status("$path?version=1", tag(path))).isEqualTo(200)
        // 표시, 흐름, 고른 버전, 스페이스.
        assertThat(statements.during { owner.get("$path?version=1") } - signIn).isEqualTo(4)
    }

    @Test
    fun `목록이 보내는 문장 수는 자료의 양과 상관없이 정해져 있다`() {
        val space = space()
        repeat(3) { ask(flow(space, screen("a", SCREEN_A))) }
        val signIn = statements.during { owner.get("/api/me") }

        assertThat(statements.during { page("/api/spaces") } - signIn).isEqualTo(3)
        assertThat(statements.during { page("/api/spaces/$space") } - signIn).isEqualTo(3)
        page("/api/spaces/$space/kit")
        // 스페이스와 발행본 목록. 발행본 자체는 기억해 둔 것을 쓴다.
        assertThat(statements.during { page("/api/spaces/$space/kit") } - signIn).isEqualTo(2)
    }

    @Test
    fun `볼 수 없는 것은 모두 404고 로그인하지 않으면 401이다`() {
        val trashed = flow(space())
        agent.ok("manage", "action" to "trash", "flow" to trashed)

        for (id in listOf(trashed, UUID.randomUUID().toString(), "not-an-id")) {
            for (path in listOf("/api/flows/$id", "/api/flows/$id/versions", "/api/flows/$id/threads")) {
                assertThat(owner.get(path).statusCode()).describedAs(path).isEqualTo(404)
            }
        }
        for (path in listOf("/api/spaces", "/api/spaces/x", "/api/spaces/x/kit", "/api/flows/$trashed", "/api/threads")) {
            assertThat(Browser(port).get(path).statusCode()).describedAs(path).isEqualTo(401)
        }
    }

    @Test
    fun `흐름과 디자인 시스템을 고치는 요청은 없다`() {
        val space = space()
        val flow = flow(space)

        for (path in listOf(
            "/api/spaces",
            "/api/spaces/$space",
            "/api/spaces/$space/kit",
            "/api/flows/$flow",
            "/api/flows/$flow/versions",
        )) {
            for (method in listOf("POST", "PUT", "PATCH", "DELETE")) {
                assertThat(change(method, path, "{}").statusCode()).describedAs("$method $path").isEqualTo(405)
            }
        }
    }

    private fun ask(flow: String): String =
        json(change("POST", "/api/flows/$flow/threads", """{"body":"질문"}""").body()).path("id").asString().also { check(it.isNotEmpty()) }

    private fun tag(path: String): String =
        owner
            .get(path)
            .headers()
            .firstValue("ETag")
            .orElseThrow()

    private fun status(
        path: String,
        tag: String,
    ): Int = owner.get(path, "If-None-Match" to tag).statusCode()

    private fun JsonNode.without(vararg names: String): JsonNode =
        McpClient.json.createObjectNode().also { copy ->
            for ((name, value) in properties()) if (name !in names) copy.set(name, value)
        }
}
