package xyz.robinjoon.flowbook.design.mcp

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import tools.jackson.databind.JsonNode
import xyz.robinjoon.flowbook.access.flow.json
import xyz.robinjoon.flowbook.design.adapter.outbound.persistence.text
import xyz.robinjoon.flowbook.design.domain.flow.node
import xyz.robinjoon.flowbook.design.domain.flow.screen
import xyz.robinjoon.flowbook.design.domain.flow.screen.at
import xyz.robinjoon.flowbook.support.McpClient
import xyz.robinjoon.flowbook.support.McpTest
import java.time.Instant
import java.util.UUID

class McpReadTest : McpTest() {
    @Test
    fun `여러 질문에 순서대로 답하고 없는 대상은 그 질문에만 없다고 답한다`() {
        val flow = flow(space(), screen("a", SCREEN_A))

        val read =
            agent.ok(
                "read",
                "flow" to flow,
                "ask" to
                    listOf(
                        mapOf("q" to "rows", "node" to "a"),
                        mapOf("q" to "grammar", "topic" to "state"),
                        mapOf("q" to "screen", "node" to "ghost"),
                        mapOf("q" to "screen", "node" to "b"),
                        mapOf("q" to "status"),
                    ),
            )

        assertThat(read.path("version").intValue()).isEqualTo(1)
        val answers = read.path("answers")
        assertThat(answers.path(0))
            .isEqualTo(json("""{"rows":[["root","stack"],["title","label","첫 화면"],["go","button","다음","next"]]}"""))
        assertThat(answers.path(1).path("grammar").asString()).startsWith("# state")
        assertThat(answers.path(2)).isEqualTo(json("""{"error":"not_found","at":"node"}"""))
        assertThat(answers.path(3)).isEqualTo(json("""{"error":"not_found","at":"body"}"""))
        assertThat(answers.path(4))
            .isEqualTo(json("""{"stage":"screens","kit":1,"frame":"desktop","left":[{"rule":"BODY_MISSING","at":"b"}],"total":1}"""))
    }

    @Test
    fun `이미 가진 버전이면 바뀌지 않았다고만 답하고 아니면 바뀐 대상을 알려 준다`() {
        val flow = flow(space())
        val ask = "ask" to listOf(mapOf("q" to "changes"))

        assertThat(agent.text("read", mapOf("flow" to flow, "since" to 1, ask))).isEqualTo("""{"version":1,"unchanged":true}""")
        write(
            flow,
            1,
            screen("a", SCREEN_A),
            mapOf("frame" to "phone"),
            node("c", "external", "c-back" to "a"),
            node(
                "a",
                "screen",
                "next" to "b",
                "out" to "c",
            ),
        )

        assertThat(agent.ok("read", "flow" to flow, "since" to 1, ask))
            .isEqualTo(json("""{"version":2,"answers":[{"nodes":["a","c"],"bodies":["a"],"frame":true}]}"""))
        assertThat(agent.ok("read", "flow" to flow, ask).path("answers")).isEqualTo(json("""[{"error":"not_found","at":"since"}]"""))
    }

    @Test
    fun `버전 기록은 새것부터 20개까지 누가 왜 고쳤는지 준다`() {
        val flow = flow(space())
        val frames = listOf("phone", "tablet")
        for (base in 1..21) {
            agent.ok(
                "write",
                "flow" to flow,
                "base" to base,
                "opId" to opId(),
                "ops" to listOf(mapOf("frame" to frames[base % 2])),
                "summary" to "이유 $base",
            )
        }

        val versions = agent.ask(flow, "q" to "versions").path("versions")

        assertThat(versions.values().map { it.path("version").intValue() }).isEqualTo((22 downTo 3).toList())
        assertThat(versions.path(0).path("summary").asString()).isEqualTo("이유 21")
        assertThat(versions.path(0).path("by").asString()).isEqualTo("owner")
        assertThat(versions.path(0).path("client").asString()).isEqualTo("test-agent")
        assertThat(Instant.parse(versions.path(0).path("at").asString())).isBefore(Instant.now())
    }

    @Test
    fun `답에 쓰이지 않을 값은 버리지 않고 거절한다`() {
        val space = space()
        val ask = "ask" to listOf(mapOf("q" to "status"))

        assertThat(agent.call("read", "flow" to flow(space), "space" to space, ask).path("at").asString()).isEqualTo("space")
        assertThat(agent.call("read", "since" to 1, "ask" to listOf(mapOf("q" to "grammar", "topic" to "node"))).path("at").asString())
            .isEqualTo("since")
    }

    @Test
    fun `노드를 주면 바로 이어진 노드만 준다`() {
        val flow = flow(space())

        val around = agent.ask(flow, "q" to "graph", "node" to "a").path("nodes")

        assertThat(around.values().map { it.path("id").asString() }).containsExactly("start", "a", "b")
        assertThat(around.path(1)).isEqualTo(json("""{"id":"a","kind":"screen","name":"a","purpose":"","go":[{"id":"next","to":"b"}]}"""))
    }

    @Test
    fun `글자와 부품과 역할과 이동으로 요소를 찾는다`() {
        val flow = flow(space(), screen("a", SCREEN_A), screen("b", SCREEN_B))

        fun search(vararg filter: Pair<String, Any?>) = agent.ask(flow, "q" to "search", *filter)

        assertThat(search("text" to "화면")).isEqualTo(json("""{"at":["a/title","b/title"],"total":2}"""))
        assertThat(search("role" to "action", "text" to "끝").path("at")).isEqualTo(json("""["b/go"]"""))
        assertThat(search("part" to "button").path("total").intValue()).isEqualTo(2)
        assertThat(search("go" to "next").path("at")).isEqualTo(json("""["a/go"]"""))
        assertThat(search("text" to "없는 글자")).isEqualTo(json("""{"at":[],"total":0}"""))
    }

    @Test
    fun `상태에서는 화면과 달라진 요소만 찾는다`() {
        val failed = mapOf("id" to "b-failed", "name" to "실패", "kind" to "state", "of" to "b", "state" to "failed")
        val lost = mapOf("id" to "lost", "to" to "b-failed", "by" to "system")
        val second = mapOf("id" to "b", "name" to "b", "kind" to "screen", "go" to listOf(mapOf("id" to "done", "to" to "end"), lost))
        val note = mapOf("after" to "title", "body" to "<label>실패했습니다</label>")
        val drawn = mapOf("state" to "b-failed", "changes" to listOf(note))
        val flow = flow(space(), screen("a", SCREEN_A))
        write(flow, 1, mapOf("node" to failed), mapOf("node" to second), screen("b", SCREEN_B), drawn)

        assertThat(
            agent.ask(flow, "q" to "search", "part" to "label").path("at"),
        ).isEqualTo(json("""["a/title","b/title","b-failed/label"]"""))
        assertThat(agent.ask(flow, "q" to "status").path("stage").asString()).isEqualTo("complete")
    }

    @Test
    fun `부품 목록은 짧게 주고 고른 것만 자세히 준다`() {
        val space = space()
        val flow = flow(space)

        val brief = agent.ask(flow, "q" to "kit")
        assertThat(brief.path("parts").path(3)).isEqualTo(json("""["button","action","button"]"""))
        assertThat(brief.path("tokens").path(0)).isEqualTo(json("""["color","color"]"""))
        val full = agent.ask(flow, "q" to "kit", "ids" to listOf("button", "color"))
        assertThat(full.path("parts").path(0).path("states")).isEqualTo(json("""["disabled","busy"]"""))
        assertThat(
            full
                .path("tokens")
                .path(0)
                .path("value")
                .asString(),
        ).isEqualTo("#1f2328")
        assertThat(full.path("parts").path(0).has("look")).isFalse()
        val look = agent.ask(flow, "q" to "kit", "ids" to listOf("button"), "look" to true).at("/parts/0/look")
        val written = smallKit.mapNotNull { it["part"] as? Map<*, *> }.single { it["id"] == "button" }["look"]
        assertThat(look).isEqualTo(McpClient.json.valueToTree(written))
        val draft = agent.ok("read", "space" to space, "ask" to listOf(mapOf("q" to "kit", "version" to "draft"), mapOf("q" to "status")))
        assertThat(
            draft
                .path("answers")
                .path(0)
                .path("kit")
                .asString(),
        ).isEqualTo("draft")
        assertThat(draft.path("answers").path(1)).isEqualTo(json("""{"released":1,"total":0}"""))
        assertThat(agent.ask(flow, "q" to "kit", "version" to 7)).isEqualTo(json("""{"error":"not_found","at":"version"}"""))
    }

    @Test
    fun `문법은 흐름을 정하지 않아도 읽을 수 있고 다른 질문에는 대상이 필요하다`() {
        val grammar = agent.ok("read", "ask" to listOf(mapOf("q" to "grammar")))

        assertThat(
            grammar
                .path("answers")
                .path(0)
                .path("grammar")
                .asString(),
        ).contains("# node", "# screen", "# state", "# kit", "# look")
        assertThat(agent.call("read", "ask" to listOf(mapOf("q" to "status"))).path("at").asString()).isEqualTo("flow")
        assertThat(agent.call("read", "ask" to List(9) { mapOf("q" to "grammar") }).path("at").asString()).isEqualTo("ask")
        assertThat(agent.call("read", "ask" to emptyList<Any>()).path("at").asString()).isEqualTo("ask")
    }

    @Test
    fun `원격 주소와 글자로 스페이스와 흐름을 찾고 나눠서 이어 읽는다`() {
        val space = space()
        val remote = "https://github.com/find/${UUID.randomUUID()}"
        agent.ok("manage", "action" to "link_remote", "space" to space, "remote" to "$remote.git")
        repeat(51) { flow(space) }

        val first = agent.ok("find", "remote" to remote)
        assertThat(first.path("spaces").values().map { it.path("slug").asString() }).containsExactly(space)
        assertThat(first.path("flows").size()).isEqualTo(50)
        val rest = agent.ok("find", "remote" to remote, "cursor" to first.path("next").asString())
        assertThat(rest.path("flows").size()).isEqualTo(1)
        assertThat(rest.has("next")).isFalse()
        val path =
            rest
                .path("flows")
                .path(0)
                .path("path")
                .asString()
        assertThat(agent.ok("find", "space" to space, "text" to path.uppercase()).path("flows").size()).isEqualTo(1)
        assertThat(agent.ok("find", "space" to space, "text" to "%").path("flows").size()).isZero()
    }
}
