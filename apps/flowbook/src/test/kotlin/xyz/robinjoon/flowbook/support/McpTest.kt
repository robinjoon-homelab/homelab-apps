package xyz.robinjoon.flowbook.support

import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.web.server.LocalServerPort
import org.springframework.context.annotation.Import
import tools.jackson.databind.JsonNode
import java.util.UUID
import java.util.concurrent.Callable
import java.util.concurrent.Executors

/** 앱을 실제 포트와 PostgreSQL로 띄우고 `/mcp`를 부르는 테스트의 바탕. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(PostgresConfig::class, McpTestServer::class)
abstract class McpTest {
    @LocalServerPort
    protected var port: Int = 0

    @Autowired
    protected lateinit var statements: StatementCounter

    protected val agent by lazy { McpClient(port) }

    /** 새 스페이스를 만들고 [ops]로 디자인 시스템을 발행한 뒤 slug를 준다. */
    protected fun space(ops: List<Map<String, Any?>> = smallKit): String {
        val slug = "s-${UUID.randomUUID()}"
        agent.ok("manage", "action" to "create_space", "name" to "시험", "slug" to slug)
        agent.ok("write", "kit" to slug, "base" to 0, "opId" to opId(), "ops" to ops)
        return slug
    }

    /** 화면 a, b가 이어진, 설계를 마친 흐름을 만들고 ID를 준다. */
    protected fun flow(
        space: String,
        vararg more: Map<String, Any?>,
    ): String =
        agent
            .ok(
                "write",
                "space" to space,
                "path" to "p-${UUID.randomUUID()}",
                "title" to "시험",
                "opId" to opId(),
                "ops" to graphWith(more.toList()),
            ).path("id")
            .asString()

    // 같은 ID의 노드를 [more]에 적으면 그것을 쓴다. 한 요청에 같은 노드를 두 번 보내면 거절된다.
    private fun graphWith(more: List<Map<String, Any?>>): List<Map<String, Any?>> {
        val replaced = more.mapNotNull(::nodeId).toSet()
        return graph.filter { nodeId(it) == null || nodeId(it) !in replaced } + more
    }

    private fun nodeId(op: Map<String, Any?>) = (op["node"] as? Map<*, *>)?.get("id")

    protected fun opId() = UUID.randomUUID().toString()

    protected fun write(
        flow: String,
        base: Int,
        vararg ops: Map<String, Any?>,
    ): JsonNode = agent.call("write", "flow" to flow, "base" to base, "opId" to opId(), "ops" to ops.toList())

    protected fun together(actions: List<() -> JsonNode>): List<JsonNode> =
        Executors.newFixedThreadPool(actions.size).use { pool -> pool.invokeAll(actions.map { Callable(it) }).map { it.get() } }

    /** 에이전트가 목록에서 읽은 마지막 댓글. */
    protected fun last(
        flow: String,
        thread: String,
    ): String =
        agent
            .ok("comment", "action" to "list", "flow" to flow, "thread" to thread)
            .path("threads")
            .path(0)
            .path("last")
            .asString()

    protected fun json(text: String): JsonNode = McpClient.json.readTree(text)

    protected fun version(flow: String): Int =
        agent.ok("read", "flow" to flow, "ask" to listOf(mapOf("q" to "status"))).path("version").intValue()

    protected fun screen(
        node: String,
        body: String,
    ) = mapOf("screen" to node, "body" to body)

    companion object {
        private fun input(
            name: String,
            vararg more: Pair<String, Any>,
        ) = mapOf("name" to name, "type" to "text") + more

        private fun part(
            id: String,
            role: String,
            vararg more: Pair<String, Any>,
        ) = mapOf(
            "part" to mapOf("id" to id, "role" to role, "name" to id, "use" to "쓸 때", "avoid" to "쓰지 않을 때", "look" to look(id)) + more,
        )

        private val values = mapOf("color" to "#1f2328", "text" to "16px/24px system-ui", "space" to "8px", "radius" to "4px")

        private val shapes =
            mapOf(
                "stack" to """<div><slot name="content"></slot></div>""",
                "label" to "<p>{{text}}</p>",
                "chart" to "<figure>{{title}}</figure>",
                "button" to """<button type="button">{{label}}</button>""",
                "card" to """<div><slot name="body"></slot><slot name="actions"></slot></div>""",
            )

        private const val BUTTON_CSS =
            """:host([tone="danger"]) button { color: var(--color) } :host([wide]) { width: 100% } """ +
                """:host([state="disabled"]) button, :host([state="busy"]) button { opacity: .5 }"""

        private fun look(id: String) =
            mapOf("html" to shapes.getValue(id), "css" to if (id == "button") BUTTON_CSS else ":host { color: var(--color) }")

        val smallKit: List<Map<String, Any?>> =
            listOf("color", "text", "space", "radius")
                .map { mapOf("token" to mapOf("name" to it, "kind" to it, "value" to values.getValue(it), "usage" to "시험")) } +
                listOf(
                    part("stack", "layout", "slots" to listOf(mapOf("name" to "content", "accepts" to "any"))),
                    part("label", "body", "inputs" to listOf(input("text"))),
                    part("chart", "chart", "inputs" to listOf(input("title"))),
                    part(
                        "button",
                        "action",
                        "inputs" to
                            listOf(
                                input("label", "required" to true),
                                mapOf("name" to "tone", "type" to "choice", "options" to listOf("plain", "danger"), "default" to "plain"),
                                mapOf("name" to "wide", "type" to "flag"),
                            ),
                        "states" to listOf("disabled", "busy"),
                    ),
                    part(
                        "card",
                        "group",
                        "slots" to
                            listOf(
                                mapOf("name" to "body", "accepts" to listOf("body")),
                                mapOf(
                                    "name" to "actions",
                                    "accepts" to listOf("action"),
                                ),
                            ),
                    ),
                    mapOf("publish" to true),
                )

        fun node(
            id: String,
            kind: String,
            vararg go: Pair<String, String>,
        ) = mapOf(
            "node" to
                mapOf(
                    "id" to id,
                    "kind" to kind,
                    "name" to id,
                    "go" to
                        go.map { (transition, to) ->
                            mapOf("id" to transition, "to" to to)
                        },
                ),
        )

        val graph: List<Map<String, Any?>> =
            listOf(
                mapOf("use_kit" to "latest"),
                node("start", "start", "open" to "a"),
                node("a", "screen", "next" to "b"),
                node("b", "screen", "done" to "end"),
                node("end", "end"),
            )

        const val SCREEN_A = """<stack el="root"><label el="title">첫 화면</label><button el="go" go="next">다음</button></stack>"""
        const val SCREEN_B = """<label el="title">둘째 화면</label><button el="go" go="done">끝</button>"""
    }
}
