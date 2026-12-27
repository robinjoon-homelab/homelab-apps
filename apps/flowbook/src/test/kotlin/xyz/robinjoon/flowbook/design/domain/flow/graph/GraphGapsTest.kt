package xyz.robinjoon.flowbook.design.domain.flow.graph

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import org.junit.jupiter.params.provider.ValueSource
import xyz.robinjoon.flowbook.design.domain.Finding
import xyz.robinjoon.flowbook.design.domain.accepted
import xyz.robinjoon.flowbook.design.domain.flow.FlowChange
import xyz.robinjoon.flowbook.design.domain.flow.go
import xyz.robinjoon.flowbook.design.domain.flow.newFlow
import xyz.robinjoon.flowbook.design.domain.flow.node
import xyz.robinjoon.flowbook.design.domain.flow.screen

class GraphGapsTest {
    private val end = node("end", NodeKind.End)

    @Test
    fun `시작에서 끝까지 이어진 흐름에는 빈틈이 없다`() {
        assertThat(gaps(start("a"), node("a", screen, go("done", "end")), end)).isEmpty()
    }

    @Test
    fun `시작과 끝이 없으면 그 두 가지만 알린다`() {
        assertThat(gaps(node("a", screen), node("b", screen))).containsExactly(Finding(GapRule.START_MISSING), Finding(GapRule.END_MISSING))
    }

    @Test
    fun `시작에서 갈 수 없는 노드를 알린다`() {
        val island = node("island", screen, go("leave", "end"))

        assertThat(gaps(start("end"), island, end)).containsExactly(gap(GapRule.UNREACHABLE, "island"))
    }

    @Test
    fun `막다른 노드와 빠져나올 수 없는 반복은 끝까지 갈 수 없다`() {
        val entry = node("a", screen, go("done", "end"), go("dead", "dead-end"), go("trap", "loop-1"))
        val loop = arrayOf(node("loop-1", screen, go("on", "loop-2")), node("loop-2", screen, go("back", "loop-1")))

        assertThat(gaps(start("a"), entry, node("dead-end", screen), *loop, end))
            .containsExactly(
                gap(GapRule.NO_WAY_TO_END, "dead-end"),
                Finding(GapRule.NO_WAY_TO_END, listOf("loop-1"), listOf("1")),
            )
    }

    @Test
    fun `이동 하나가 빠지면 끊긴 자리만 알리고 나머지는 수로 센다`() {
        fun chain(missing: Int?) =
            (1..40).map {
                node(
                    "s$it",
                    screen,
                    *(
                        if (it ==
                            missing
                        ) {
                            arrayOf()
                        } else {
                            arrayOf(go("t$it", if (it == 40) "end" else "s${it + 1}"))
                        }
                    ),
                )
            }

        assertThat(gaps(start("s1"), *chain(null).toTypedArray(), end)).isEmpty()
        assertThat(gaps(start("s1"), *chain(17).toTypedArray(), end))
            .containsExactly(
                Finding(GapRule.UNREACHABLE, listOf("s18"), listOf("23")),
                Finding(GapRule.NO_WAY_TO_END, listOf("s17"), listOf("17")),
            )
    }

    @Test
    fun `끊긴 자리는 노드를 적은 순서와 상관없이 다른 끊긴 노드가 이어 주지 않는 곳이다`() {
        val tail = node("tail", screen, go("t", "end"))
        val middle = node("middle", screen, go("m", "tail"))
        val head = node("head", screen, go("h", "middle"))

        assertThat(gaps(start("end"), tail, middle, head, end)).containsExactly(Finding(GapRule.UNREACHABLE, listOf("head"), listOf("2")))
    }

    @Test
    fun `나갈 길이 하나라도 있는 반복은 빈틈이 아니다`() {
        val loop = arrayOf(node("a", screen, go("on", "b")), node("b", screen, go("back", "a"), go("done", "end")))

        assertThat(gaps(start("a"), *loop, end)).isEmpty()
    }

    @Test
    fun `도착 노드가 없는 이동은 길로 치지 않고 따로 알린다`() {
        val lost = node("a", screen, go("lost", "nowhere"))

        assertThat(gaps(start("a"), lost, end))
            .containsExactly(
                gap(GapRule.UNREACHABLE, "end"),
                Finding(GapRule.NO_WAY_TO_END, listOf("a"), listOf("1")),
                Finding(GapRule.TARGET_MISSING, listOf("a", "lost"), listOf("nowhere")),
            )
    }

    @Test
    fun `판단에는 갈래가 둘 이상 있고 그 가운데 나머지가 있어야 한다`() {
        val otherwise = go("otherwise", "end").copy(branch = Branch(Outcome.OTHERWISE))

        assertThat(gaps(start("d"), node("d", NodeKind.Decision, go("yes", "end"), otherwise), end)).isEmpty()
        assertThat(gaps(start("d"), node("d", NodeKind.Decision, otherwise), end)).containsExactly(gap(GapRule.TOO_FEW_BRANCHES, "d"))
        assertThat(gaps(start("d"), node("d", NodeKind.Decision, go("yes", "end"), go("no", "end")), end))
            .containsExactly(gap(GapRule.OTHERWISE_MISSING, "d"))
    }

    @Test
    fun `처리에는 성공과 실패가 있어야 하고 실패만 이유를 적고 건너뛸 수 있다`() {
        val success = go("saved", "end").copy(branch = Branch(Outcome.SUCCESS))
        val failure = go("failed", "end").copy(branch = Branch(Outcome.FAILURE))

        assertThat(gaps(start("p"), node("p", NodeKind.Process, success, failure), end)).isEmpty()
        val bare = node("p", NodeKind.Process, go("next", "end"))
        assertThat(gaps(start("p"), bare, end)).containsExactly(gap(GapRule.SUCCESS_MISSING, "p"), gap(GapRule.FAILURE_MISSING, "p"))
        val skipped = bare.copy(skips = mapOf(GapRule.SUCCESS_MISSING to "이유", GapRule.FAILURE_MISSING to "기기 안에서만 계산한다"))
        assertThat(gaps(start("p"), skipped, end)).containsExactly(gap(GapRule.SUCCESS_MISSING, "p"))
    }

    @ParameterizedTest
    @EnumSource(value = GapRule::class, names = ["UNREACHABLE", "NO_WAY_TO_END", "TARGET_MISSING", "USER_TRANSITION_WITHOUT_SCREEN"])
    fun `길에 관한 빈틈은 이유를 적어도 건너뛸 수 없다`(rule: GapRule) {
        val island = node("island", NodeKind.External, go("lost", "nowhere", Trigger.USER)).copy(skips = mapOf(rule to "이유"))

        assertThat(gaps(start("end"), island, end).map { it.rule }).contains(rule)
    }

    @ParameterizedTest
    @EnumSource(ScreenContent::class)
    fun `화면의 내용마다 있어야 하는 상태가 다르다`(content: ScreenContent) {
        val required =
            when (content) {
                ScreenContent.LIST -> listOf(StateKind.LOADING, StateKind.EMPTY, StateKind.FAILED)
                ScreenContent.DETAIL -> listOf(StateKind.LOADING, StateKind.FAILED)
                ScreenContent.FORM -> listOf(StateKind.INPUT_ERROR, StateKind.SUBMITTING, StateKind.SUBMIT_FAILED)
                ScreenContent.NONE -> emptyList()
            }

        assertThat(gapsWithStates(content, emptyList()).map { it.rule.name }).isEqualTo(required.map { "${it.name}_STATE_MISSING" })
        assertThat(gapsWithStates(content, required)).isEmpty()
        required.forEach { left ->
            assertThat(gapsWithStates(content, required - left).map { it.rule.name }).containsExactly("${left.name}_STATE_MISSING")
        }
    }

    @Test
    fun `상태는 하나씩 이유를 적고 건너뛰며 빈 이유는 인정하지 않는다`() {
        val list = node("a", NodeKind.Screen(ScreenContent.LIST), go("done", "end"))
        val reasons = mapOf(GapRule.EMPTY_STATE_MISSING to "기본 항목이 늘 하나 있다", GapRule.LOADING_STATE_MISSING to " ")

        assertThat(gaps(start("a"), list.copy(skips = reasons), end))
            .containsExactly(gap(GapRule.LOADING_STATE_MISSING, "a"), gap(GapRule.FAILED_STATE_MISSING, "a"))
    }

    @Test
    fun `다른 화면의 상태는 이 화면의 상태로 치지 않는다`() {
        val detail = node("a", NodeKind.Screen(ScreenContent.DETAIL), go("next", "b"), go("wait", "b-loading"), go("fail", "b-failed"))
        val states =
            listOf(StateKind.LOADING, StateKind.FAILED)
                .map { node("b-${it.name.lowercase()}", NodeKind.State(NodeId("b"), it), go("from-${it.name.lowercase()}", "b")) }

        assertThat(gaps(start("a"), detail, node("b", screen, go("done", "end")), *states.toTypedArray(), end))
            .containsExactly(gap(GapRule.LOADING_STATE_MISSING, "a"), gap(GapRule.FAILED_STATE_MISSING, "a"))
    }

    @ParameterizedTest
    @EnumSource(value = Opening::class, names = ["SHEET", "POPUP"])
    fun `시트나 팝업으로 여는 화면에는 닫기가 있거나 이유가 있어야 한다`(opening: Opening) {
        val base = node("a", screen, go("ask", "b").copy(opening = opening), go("done", "end"))
        val closing = node("b", screen, go("close", "a", Trigger.USER).copy(opening = Opening.CLOSE))
        val open = node("b", screen, go("done-b", "end"))

        assertThat(gaps(start("a"), base, closing, end)).isEmpty()
        assertThat(gaps(start("a"), base, open, end)).containsExactly(gap(GapRule.CLOSE_MISSING, "b"))
        assertThat(gaps(start("a"), base, open.copy(skips = mapOf(GapRule.CLOSE_MISSING to "약관에 반드시 답해야 한다")), end)).isEmpty()
    }

    @Test
    fun `팝업의 상태로 바로 들어가도 닫기를 요구하고 페이지로 열면 요구하지 않는다`() {
        val popup = go("ask", "b-state").copy(opening = Opening.POPUP)
        val state = node("b-state", NodeKind.State(NodeId("b"), StateKind.OTHER), go("ready", "b"))
        val target = node("b", screen, go("done", "end"))

        assertThat(gaps(start("a"), node("a", screen, popup), state, target, end)).containsExactly(gap(GapRule.CLOSE_MISSING, "b"))
        assertThat(gaps(start("a"), node("a", screen, popup.copy(opening = Opening.PAGE)), state, target, end)).isEmpty()
    }

    @Test
    fun `팝업 안에서 바뀐 화면은 팝업이 아니라서 닫기를 요구하지 않는다`() {
        val base = node("a", screen, go("ask", "b").copy(opening = Opening.POPUP), go("done", "end"))
        val close = go("close", "a").copy(trigger = Trigger.USER, opening = Opening.CLOSE)
        val popup = node("b", screen, close, go("next", "c").copy(opening = Opening.IN_PLACE))
        val next = node("c", screen, go("next-done", "end"))

        assertThat(gaps(start("a"), base, popup, next, end)).isEmpty()
    }

    @Test
    fun `사용자가 닫을 수 없는 팝업은 닫기가 없는 것과 같다`() {
        val closing = node("b", screen, go("close", "a").copy(opening = Opening.CLOSE))
        val base = node("a", screen, go("ask", "b").copy(opening = Opening.POPUP), go("done", "end"))

        assertThat(gaps(start("a"), base, closing, end)).containsExactly(gap(GapRule.CLOSE_MISSING, "b"))
    }

    @Test
    fun `팝업으로 여는 이동이 판단을 거치면 판단 뒤의 화면에 닫기를 요구한다`() {
        val otherwise = Branch(Outcome.OTHERWISE)
        val base = node("a", screen, go("ask", "d1").copy(opening = Opening.POPUP), go("done", "end"))
        val first = node("d1", NodeKind.Decision, go("allowed", "d2"), go("denied", "a").copy(branch = otherwise))
        val second = node("d2", NodeKind.Decision, go("new", "b"), go("again", "c").copy(branch = otherwise))
        val opened = arrayOf(node("b", screen, go("b-done", "end")), node("c", screen, go("c-done", "end")))

        assertThat(gaps(start("a"), base, first, second, *opened, end))
            .containsExactly(gap(GapRule.CLOSE_MISSING, "b"), gap(GapRule.CLOSE_MISSING, "c"))
    }

    @Test
    fun `판단에 나머지가 둘이면 어느 쪽으로 갈지 알 수 없다`() {
        val otherwise = Branch(Outcome.OTHERWISE)

        fun decision(vararg more: Transition) = node("d", NodeKind.Decision, go("x", "end").copy(branch = otherwise), *more)
        val second = go("y", "end").copy(branch = otherwise)

        assertThat(gaps(start("d"), decision(second, go("z", "end")), end)).containsExactly(gap(GapRule.OTHERWISE_REPEATED, "d"))
        assertThat(gaps(start("d"), decision(second), end))
            .containsExactly(gap(GapRule.TOO_FEW_BRANCHES, "d"), gap(GapRule.OTHERWISE_REPEATED, "d"))
    }

    @ParameterizedTest
    @ValueSource(strings = ["\u200B", "\u3164", "\u00A0\u2060"])
    fun `보이지 않는 문자만 적은 이유는 인정하지 않는다`(reason: String) {
        val list = node("a", NodeKind.Screen(ScreenContent.DETAIL), go("done", "end"))
        val skips = mapOf(GapRule.LOADING_STATE_MISSING to reason, GapRule.FAILED_STATE_MISSING to "오프라인 앱이다")

        assertThat(gaps(start("a"), list.copy(skips = skips), end)).containsExactly(gap(GapRule.LOADING_STATE_MISSING, "a"))
    }

    @ParameterizedTest
    @EnumSource(StateKind::class)
    fun `기다리는 상태만 스스로 빠져나와야 하고 다른 상태는 주인 화면의 이동을 쓸 수 있다`(kind: StateKind) {
        val state = node("a-state", NodeKind.State(NodeId("a"), kind))
        val owner = node("a", screen, go("done", "end"), go("turn", "a-state"))
        val waiting = kind == StateKind.LOADING || kind == StateKind.SUBMITTING

        val expected = if (waiting) listOf(gap(GapRule.NO_WAY_TO_END, "a-state")) else emptyList()
        assertThat(gaps(start("a"), owner, state, end)).isEqualTo(expected)
    }

    @Test
    fun `상태에서 주인 화면의 이동으로 가는 노드도 갈 수 있는 노드다`() {
        val state = node("a-state", NodeKind.State(NodeId("a"), StateKind.EMPTY))

        assertThat(gaps(start("a-state"), state, node("a", screen, go("next", "b")), node("b", screen, go("done", "end")), end))
            .containsExactly(gap(GapRule.UNREACHABLE, "a"))
    }

    @Test
    fun `사용자가 일으키는 이동은 화면과 상태에서만 나갈 수 있다`() {
        val user = Trigger.USER
        val state = node("a-state", NodeKind.State(NodeId("a"), StateKind.OTHER), go("back", "a", user))
        val drawn = arrayOf(node("a", screen, go("done", "end", user), go("wait", "a-state", user)), state)
        assertThat(gaps(start("a"), *drawn, end)).isEmpty()

        for (kind in listOf(NodeKind.Start, NodeKind.Decision, NodeKind.Process, NodeKind.External)) {
            assertThat(gaps(node("x", kind, go("tap", "a", user)), *drawn, end))
                .contains(Finding(GapRule.USER_TRANSITION_WITHOUT_SCREEN, listOf("x", "tap")))
        }
    }

    @Test
    fun `만 개가 한 줄로 이어진 흐름도 스택을 넘치지 않고 검사한다`() {
        val chain = (1..LARGE).map { node("n$it", screen, go("t$it", if (it == LARGE) "end" else "n${it + 1}")) }

        assertThat(onSmallStack { bigGaps(listOf(start("n1")) + chain + end) }).isEmpty()
    }

    @Test
    fun `만 개가 도는 반복도 스택을 넘치지 않고 빠져나올 수 없는 자리 하나로 알린다`() {
        val ring = (1..LARGE).map { node("n$it", screen, go("t$it", "n${it % LARGE + 1}")) }

        val found = onSmallStack { bigGaps(listOf(start("n1")) + ring + end) }

        assertThat(found)
            .containsExactly(gap(GapRule.UNREACHABLE, "end"), Finding(GapRule.NO_WAY_TO_END, listOf("n1"), listOf("$LARGE")))
    }

    private fun gapsWithStates(
        content: ScreenContent,
        kinds: List<StateKind>,
    ): List<Finding> {
        val names = kinds.associateWith { "a-${it.name.lowercase().replace('_', '-')}" }
        val enter = names.values.map { go("to-$it", it) }
        val states = names.map { (kind, name) -> node(name, NodeKind.State(NodeId("a"), kind), go("from-$name", "a")) }
        return gaps(start("a"), node("a", NodeKind.Screen(content), go("done", "end"), *enter.toTypedArray()), *states.toTypedArray(), end)
    }

    private fun start(to: String) = node("start", NodeKind.Start, go("open", to))

    private fun gaps(vararg nodes: Node): List<Finding> =
        newFlow()
            .change(nodes.map(FlowChange::PutNode))
            .accepted()
            .graph
            .gaps()

    // 저장할 수 있는 노드 수보다 많아서 흐름에 넣지 않고 바로 본다.
    private fun bigGaps(nodes: List<Node>): List<Finding> = Graph(nodes.associateBy { it.id }).gaps()

    private fun gap(
        rule: GapRule,
        node: String,
    ) = Finding(rule, listOf(node))

    // 기본 스택은 재귀로도 버틸 만큼 커서 작은 스택에서 돌려야 재귀를 잡아낸다.
    private fun <T : Any> onSmallStack(work: () -> T): T {
        val results = mutableListOf<Result<T>>()
        Thread(null, { results += runCatching(work) }, "small-stack", 256 * 1024L).apply { start() }.join()
        return results.single().getOrThrow()
    }

    private companion object {
        const val LARGE = 10_000
    }
}
