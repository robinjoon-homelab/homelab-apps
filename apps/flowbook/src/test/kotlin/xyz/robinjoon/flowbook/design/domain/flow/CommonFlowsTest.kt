package xyz.robinjoon.flowbook.design.domain.flow

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import xyz.robinjoon.flowbook.design.domain.accepted
import xyz.robinjoon.flowbook.design.domain.flow.graph.Branch
import xyz.robinjoon.flowbook.design.domain.flow.graph.GapRule
import xyz.robinjoon.flowbook.design.domain.flow.graph.Node
import xyz.robinjoon.flowbook.design.domain.flow.graph.NodeId
import xyz.robinjoon.flowbook.design.domain.flow.graph.NodeKind
import xyz.robinjoon.flowbook.design.domain.flow.graph.Opening
import xyz.robinjoon.flowbook.design.domain.flow.graph.Outcome
import xyz.robinjoon.flowbook.design.domain.flow.graph.ScreenContent
import xyz.robinjoon.flowbook.design.domain.flow.graph.StateKind
import xyz.robinjoon.flowbook.design.domain.flow.graph.Transition
import xyz.robinjoon.flowbook.design.domain.flow.graph.Trigger
import xyz.robinjoon.flowbook.design.domain.flow.screen.Body
import xyz.robinjoon.flowbook.design.domain.flow.screen.Edit
import xyz.robinjoon.flowbook.design.domain.flow.screen.ElementId
import xyz.robinjoon.flowbook.design.domain.flow.screen.Position
import xyz.robinjoon.flowbook.design.domain.flow.screen.ScreenBody
import xyz.robinjoon.flowbook.design.domain.flow.screen.StateBody

/** 상태가 화면에 이미 있는 버튼을 그대로 쓰는 흔한 흐름을, 이동을 되풀이해 적지 않고도 설계하고 완성할 수 있어야 한다. */
class CommonFlowsTest {
    private val list = NodeKind.Screen(ScreenContent.LIST)
    private val detail = NodeKind.Screen(ScreenContent.DETAIL)
    private val form = NodeKind.Screen(ScreenContent.FORM)
    private val end = node("end", NodeKind.End)

    @Test
    fun `로그인`() {
        assertCompletes(
            node("start", NodeKind.Start, go("open", "login")),
            node("login", form, tap("submit", "login-busy"), tap("sign-up", "end")),
            state("login-invalid", "login", StateKind.INPUT_ERROR),
            state("login-busy", "login", StateKind.SUBMITTING, go("send", "auth")),
            state("login-failed", "login", StateKind.SUBMIT_FAILED),
            node(
                "auth",
                NodeKind.Process,
                go("ok", "end").on(Outcome.SUCCESS),
                go("wrong", "login-invalid").on(Outcome.DENIED),
                go("down", "login-failed").on(Outcome.FAILURE),
            ),
            end,
        )
    }

    @Test
    fun `목록과 상세`() {
        assertCompletes(
            node("start", NodeKind.Start, go("open", "orders-loading")),
            node("orders", list, tap("pick", "order-loading"), tap("new-order", "end"), tap("quit", "end")),
            state(
                "orders-loading",
                "orders",
                StateKind.LOADING,
                go("listed", "orders").on(Outcome.SUCCESS),
                go("none", "orders-empty").on(Outcome.NONE),
                go("list-failed", "orders-failed").on(Outcome.FAILURE),
            ),
            state("orders-empty", "orders", StateKind.EMPTY),
            state("orders-failed", "orders", StateKind.FAILED, tap("reload", "orders-loading")),
            node("order", detail, tap("back", "orders")),
            state(
                "order-loading",
                "order",
                StateKind.LOADING,
                go("loaded", "order").on(Outcome.SUCCESS),
                go("load-failed", "order-failed").on(Outcome.FAILURE),
            ),
            state("order-failed", "order", StateKind.FAILED),
            end,
        )
    }

    @Test
    fun `두 단계 양식`() {
        val local = "서버에 보내지 않는다"
        val skips = mapOf(GapRule.SUBMITTING_STATE_MISSING to local, GapRule.SUBMIT_FAILED_STATE_MISSING to local)
        assertCompletes(
            node("start", NodeKind.Start, go("open", "step1")),
            node("step1", form, tap("next1", "check1"), tap("cancel1", "end")).copy(skips = skips),
            node("check1", NodeKind.Decision, go("valid1", "step2"), go("invalid1", "step1-invalid").on(Outcome.OTHERWISE)),
            state("step1-invalid", "step1", StateKind.INPUT_ERROR),
            node("step2", form, tap("next2", "step2-busy"), tap("prev2", "step1")),
            state("step2-invalid", "step2", StateKind.INPUT_ERROR),
            state("step2-busy", "step2", StateKind.SUBMITTING, go("send2", "save")),
            state("step2-failed", "step2", StateKind.SUBMIT_FAILED),
            node(
                "save",
                NodeKind.Process,
                go("ok2", "end").on(Outcome.SUCCESS),
                go("bad2", "step2-invalid").on(Outcome.DENIED),
                go("fail2", "step2-failed").on(Outcome.FAILURE),
            ),
            end,
        )
    }

    @Test
    fun `삭제 확인 팝업`() {
        assertCompletes(
            node("start", NodeKind.Start, go("open", "item")),
            node("item", screen, tap("ask", "confirm").copy(opening = Opening.POPUP), tap("quit", "end")),
            node("confirm", screen, tap("yes", "confirm-busy"), tap("no", "item").copy(opening = Opening.CLOSE)),
            state("confirm-busy", "confirm", StateKind.SUBMITTING, go("send", "remove")),
            state("confirm-failed", "confirm", StateKind.SUBMIT_FAILED),
            node("remove", NodeKind.Process, go("ok", "end").on(Outcome.SUCCESS), go("bad", "confirm-failed").on(Outcome.FAILURE)),
            end,
        )
    }

    @Test
    fun `권한 없음과 오프라인`() {
        assertCompletes(
            node("start", NodeKind.Start, go("open", "allowed")),
            node("allowed", NodeKind.Decision, go("yes", "home").on(Outcome.SUCCESS), go("no", "denied").on(Outcome.OTHERWISE)),
            node("denied", screen, tap("ask-access", "end")),
            node("home", screen, tap("quit", "end"), go("lost", "home-offline")),
            state("home-offline", "home", StateKind.OTHER, go("online", "home")),
            end,
        )
    }

    private fun assertCompletes(vararg nodes: Node) {
        val flow = newFlow().change(listOf(FlowChange.UseKit(catalog)) + nodes.map(FlowChange::PutNode)).accepted()

        assertThat(flow.gaps).isEmpty()
        assertThat(flow.stage).isEqualTo(Stage.SCREENS)
        val complete = flow.draw(*nodes.filter { it.kind.drawable }.map { it.id.value to plainBody(it) }.toTypedArray()).accepted()
        assertThat(complete.remaining).isEmpty()
        assertThat(complete.stage).isEqualTo(Stage.COMPLETE)
    }

    // 화면에는 제목과 이동마다 버튼 하나, 상태에는 알리는 글과 자기 버튼만 둔다.
    private fun plainBody(node: Node): Body {
        val buttons = node.transitions.filter { it.trigger == Trigger.USER }.map { button("${it.id}-button", it.id.value) }
        val content = listOf(label("${node.id}-text")) + buttons
        val owner = (node.kind as? NodeKind.State)?.screen ?: return ScreenBody(content)
        return StateBody(listOf(Edit.Insert(ElementId("$owner-text"), Position.After, content)))
    }

    private fun state(
        id: String,
        screen: String,
        kind: StateKind,
        vararg transitions: Transition,
    ) = node(id, NodeKind.State(NodeId(screen), kind), *transitions)

    private fun tap(
        id: String,
        to: String,
    ) = go(id, to, Trigger.USER)

    private fun Transition.on(outcome: Outcome) = copy(branch = Branch(outcome))
}
