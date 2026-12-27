package xyz.robinjoon.flowbook.design.mcp

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import xyz.robinjoon.flowbook.design.adapter.inbound.web.mcp.Grammar
import xyz.robinjoon.flowbook.design.adapter.inbound.web.mcp.JsonInput
import xyz.robinjoon.flowbook.design.adapter.inbound.web.mcp.KitJson
import xyz.robinjoon.flowbook.design.adapter.inbound.web.mcp.MarkupParser
import xyz.robinjoon.flowbook.design.adapter.inbound.web.mcp.NodeJson
import xyz.robinjoon.flowbook.design.application.model.MarkupRule
import xyz.robinjoon.flowbook.design.domain.IdRule
import xyz.robinjoon.flowbook.design.domain.PartState
import xyz.robinjoon.flowbook.design.domain.Role
import xyz.robinjoon.flowbook.design.domain.Rule
import xyz.robinjoon.flowbook.design.domain.flow.StageRule
import xyz.robinjoon.flowbook.design.domain.flow.graph.Frame
import xyz.robinjoon.flowbook.design.domain.flow.graph.GapRule
import xyz.robinjoon.flowbook.design.domain.flow.graph.Opening
import xyz.robinjoon.flowbook.design.domain.flow.graph.Outcome
import xyz.robinjoon.flowbook.design.domain.flow.graph.ScreenContent
import xyz.robinjoon.flowbook.design.domain.flow.graph.StateKind
import xyz.robinjoon.flowbook.design.domain.flow.graph.StructureRule
import xyz.robinjoon.flowbook.design.domain.flow.graph.Trigger
import xyz.robinjoon.flowbook.design.domain.flow.screen.ScreenRule
import xyz.robinjoon.flowbook.design.domain.kit.KitRule
import xyz.robinjoon.flowbook.design.domain.kit.LookRule
import xyz.robinjoon.flowbook.design.domain.kit.TokenKind
import xyz.robinjoon.flowbook.support.McpClient

/** 에이전트는 문법만 보고 도구를 쓴다. 코드에 더한 규칙과 값이 문법에서 빠지지 않게 한다. */
class GrammarTest {
    @Test
    fun `응답에 나올 수 있는 모든 규칙의 뜻이 있다`() {
        val rules: List<Rule> =
            IdRule.entries + StructureRule.entries + GapRule.entries + StageRule.entries + ScreenRule.entries + KitRule.entries +
                MarkupRule.entries + LookRule.entries

        assertThat(rules.map { it.name }.filterNot { Regex("\\b$it\\b").containsMatchIn(Grammar.all) }).isEmpty()
    }

    @Test
    fun `적을 수 있는 모든 값이 있다`() {
        val node = StateKind.entries + ScreenContent.entries + Trigger.entries + Outcome.entries + Opening.entries + Frame.entries
        val kit = Role.entries + TokenKind.entries + PartState.entries.filter { it != PartState.DEFAULT }

        for ((topic, values) in listOf("node" to node, "kit" to kit)) {
            val text = Grammar.topic(topic).orEmpty()
            assertThat(
                values.map { it.name.lowercase() }.filterNot { Regex("\\b$it\\b").containsMatchIn(text) },
            ).describedAs(topic).isEmpty()
        }
    }

    @Test
    fun `예시로 적은 노드와 부품과 화면을 그대로 읽을 수 있다`() {
        val node =
            Grammar
                .topic("node")
                .orEmpty()
                .substringAfter("# node\n")
                .substringBefore("\nids:")
        val part =
            Grammar
                .topic("kit")
                .orEmpty()
                .lines()
                .filter { it.startsWith("{\"token\"") }
                .map { it.substringBefore("   kind:") }
        val screen = McpClient.json.readTree(Grammar.topic("screen").orEmpty().lines()[1])

        assertThat(NodeJson.read(JsonInput(McpClient.json.readTree(node))).transitions).hasSize(2)
        assertThat(part.map { KitJson.op(JsonInput(McpClient.json.readTree(it))) }).hasSize(1)
        assertThat(MarkupParser.parse(screen.path("body").asString())).hasSize(1)
    }

    @ParameterizedTest
    @ValueSource(strings = ["node", "screen", "state", "kit", "look"])
    fun `주제 하나는 4000바이트를 넘지 않는다`(topic: String) {
        assertThat(
            Grammar
                .topic(topic)
                .orEmpty()
                .toByteArray()
                .size,
        ).isBetween(500, 4_000)
    }
}
