package xyz.robinjoon.flowbook.design.mcp

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import tools.jackson.databind.DeserializationFeature
import tools.jackson.databind.JsonNode
import tools.jackson.databind.json.JsonMapper
import xyz.robinjoon.flowbook.design.adapter.inbound.web.mcp.FlowOpJson
import xyz.robinjoon.flowbook.design.adapter.inbound.web.mcp.Grammar
import xyz.robinjoon.flowbook.design.adapter.inbound.web.mcp.JsonInput
import xyz.robinjoon.flowbook.design.adapter.inbound.web.mcp.KitJson
import xyz.robinjoon.flowbook.design.application.model.KitOp
import xyz.robinjoon.flowbook.design.application.model.MarkupRule
import xyz.robinjoon.flowbook.design.domain.IdRule
import xyz.robinjoon.flowbook.design.domain.LimitRule
import xyz.robinjoon.flowbook.design.domain.PartState
import xyz.robinjoon.flowbook.design.domain.Role
import xyz.robinjoon.flowbook.design.domain.Rule
import xyz.robinjoon.flowbook.design.domain.asset.AssetRule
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
import xyz.robinjoon.flowbook.design.domain.kit.KitChange
import xyz.robinjoon.flowbook.design.domain.kit.KitRule
import xyz.robinjoon.flowbook.design.domain.kit.LookRule
import xyz.robinjoon.flowbook.design.domain.kit.TokenKind

/** 에이전트는 문법만 보고 도구를 쓴다. 코드에 더한 규칙과 값이 문법에서 빠지지 않게 한다. */
class GrammarTest {
    @Test
    fun `응답에 나올 수 있는 모든 규칙의 뜻이 있다`() {
        val rules: List<Rule> =
            IdRule.entries + StructureRule.entries + GapRule.entries + StageRule.entries + ScreenRule.entries + KitRule.entries +
                MarkupRule.entries + LookRule.entries + LimitRule.entries + AssetRule.entries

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
    fun `예시로 적은 연산을 그대로 보낼 수 있다`() {
        val flow = listOf("node", "screen", "state").flatMap(::examples).filter(::isFlowOp)
        val kit = examples("kit").filter { it.propertyNames().first() in setOf("token", "part", "drop", "publish") }

        assertThat(FlowOpJson.ops(flow.map(::JsonInput)).map { it::class.simpleName }.distinct())
            .containsExactlyInAnyOrder(
                "PutNode",
                "Drop",
                "UseKit",
                "UseFrame",
                "DrawScreen",
                "EditScreen",
                "SetElement",
                "Erase",
                "DrawState",
            )
        assertThat(kit.map { KitJson.op(JsonInput(it)) }).hasSize(5)
    }

    @ParameterizedTest
    @ValueSource(strings = ["\"any\"", "[\"any\"]"])
    fun `모든 부품을 받는 자리는 글자로 적어도 목록에 담아 적어도 된다`(accepts: String) {
        val part = """{"part":{"id":"page","role":"layout","slots":[{"name":"content","accepts":$accepts}]}}"""
        val change = KitJson.op(JsonInput(JsonMapper.shared().readTree(part))) as KitOp.Change

        assertThat(
            (change.change as KitChange.PutPart)
                .part.spec.slots
                .single()
                .accepts,
        ).isEqualTo(Role.entries.toSet())
    }

    // 글 사이에 적은 JSON을 여는 중괄호부터 하나씩 읽는다. 안쪽 객체는 바깥 예시에 이미 들어 있다.
    private fun examples(topic: String): List<JsonNode> {
        val text = Grammar.topic(topic).orEmpty()
        val reader = JsonMapper.builder().disable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS).build()
        val starts = Regex("""(?<=^|[\s,.])\{"(?!RULE)""", RegexOption.MULTILINE).findAll(text).map { it.range.first }
        return starts
            .filter {
                text.substring(0, it).lines().last().count { char ->
                    char == '['
                } == 0
            }.map { reader.readTree(text.substring(it)) }
            .toList()
    }

    // 상태의 changes에 적는 set은 요소만 적고, 쓰기 연산 set은 노드까지 적는다.
    private fun isFlowOp(example: JsonNode): Boolean =
        when (val kind = example.propertyNames().first()) {
            "set" -> '/' in example.path(kind).asString()
            else -> kind in setOf("node", "drop", "use_kit", "frame", "screen", "edit", "state", "erase")
        }

    @ParameterizedTest
    @ValueSource(strings = ["node", "screen", "exception", "state", "kit", "look", "comment"])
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
