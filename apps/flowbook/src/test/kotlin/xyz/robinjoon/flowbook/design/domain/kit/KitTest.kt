package xyz.robinjoon.flowbook.design.domain.kit

import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import xyz.robinjoon.flowbook.design.domain.Finding
import xyz.robinjoon.flowbook.design.domain.IdRule
import xyz.robinjoon.flowbook.design.domain.Input
import xyz.robinjoon.flowbook.design.domain.InputType
import xyz.robinjoon.flowbook.design.domain.InputValue
import xyz.robinjoon.flowbook.design.domain.PartId
import xyz.robinjoon.flowbook.design.domain.PartSpec
import xyz.robinjoon.flowbook.design.domain.Role
import xyz.robinjoon.flowbook.design.domain.Slot
import xyz.robinjoon.flowbook.design.domain.accepted
import xyz.robinjoon.flowbook.design.domain.flow.space
import xyz.robinjoon.flowbook.design.domain.rejected

class KitTest {
    private val tokens = listOf(TokenKind.COLOR, TokenKind.TEXT, TokenKind.SPACE, TokenKind.RADIUS).map(::token)
    private val stack = part("stack", Role.LAYOUT)
    private val ready = kit(tokens, listOf(stack))

    @Test
    fun `발행할 때마다 번호가 1부터 늘고 이전 버전은 그대로 읽힌다`() {
        val first = ready.publish().accepted()
        val second =
            first
                .change(
                    listOf(
                        KitChange.ReplacePart(part("stack", Role.LAYOUT, name = "세로 배치")),
                        KitChange.AddPart(part("title", Role.HEADING)),
                    ),
                ).accepted()
                .publish()
                .accepted()

        assertThat(second.releases.map { it.version }).containsExactly(1, 2)
        assertThat(second.release(1)).isEqualTo(Release(1, ready.draft))
        assertThat(second.catalog(1)?.parts).containsExactly(stack.spec)
        assertThat(second.catalog(2)?.parts?.map { it.id.value }).containsExactly("stack", "title")
        assertThat(second.release(0)).isNull()
        assertThat(second.release(3)).isNull()
    }

    @Test
    fun `아무것도 없는 초안은 빠진 조건을 모두 돌려준다`() {
        assertThat(Kit.start(space).publish().rejected())
            .containsExactly(
                Finding(KitRule.TOKEN_MISSING, values = listOf("COLOR")),
                Finding(KitRule.TOKEN_MISSING, values = listOf("TEXT")),
                Finding(KitRule.TOKEN_MISSING, values = listOf("SPACE")),
                Finding(KitRule.TOKEN_MISSING, values = listOf("RADIUS")),
                Finding(KitRule.PART_MISSING),
                Finding(KitRule.LAYOUT_PART_MISSING),
            )
    }

    @Test
    fun `그림자 토큰은 없어도 되지만 나머지 종류는 하나라도 빠지면 발행하지 못한다`() {
        assertThat(ready.publish().accepted().releases).hasSize(1)
        tokens.forEach { left ->
            assertThat(kit(tokens - left, listOf(stack)).publish().rejected())
                .containsExactly(Finding(KitRule.TOKEN_MISSING, values = listOf(left.kind.name)))
        }
    }

    @Test
    fun `배치 부품이 없으면 발행하지 못한다`() {
        assertThat(kit(tokens, listOf(part("title", Role.HEADING))).publish().rejected())
            .containsExactly(Finding(KitRule.LAYOUT_PART_MISSING))
    }

    @Test
    fun `토큰의 쓰임새와 부품을 쓰는 경우와 쓰지 않는 경우는 비울 수 없다`() {
        val shadow = token(TokenKind.SHADOW).copy(usage = " ")
        val vague = part("title", Role.HEADING).copy(usage = Usage("", " "))

        assertThat(kit(tokens + shadow, listOf(stack, vague)).publish().rejected())
            .containsExactly(
                Finding(KitRule.TOKEN_USAGE_MISSING, listOf("shadow")),
                Finding(KitRule.WHEN_TO_USE_MISSING, listOf("title")),
                Finding(KitRule.WHEN_NOT_TO_USE_MISSING, listOf("title")),
            )
    }

    @ParameterizedTest
    @EnumSource(Role::class)
    fun `조작하는 부품은 역할에 맞는 상태를 갖춰야 발행된다`(role: Role) {
        val required =
            when (role) {
                Role.ACTION -> setOf(PartState.DISABLED, PartState.BUSY)
                Role.INPUT -> setOf(PartState.DISABLED, PartState.ERROR)
                Role.CHOICE -> setOf(PartState.DISABLED)
                else -> emptySet()
            }

        assertThat(kit(tokens, listOf(stack, part("part", role, states = required))).publish().accepted().releases).hasSize(1)
        required.forEach { left ->
            assertThat(kit(tokens, listOf(stack, part("part", role, states = required - left))).publish().rejected())
                .containsExactly(Finding(KitRule.PART_STATE_MISSING, listOf("part"), listOf(left.name)))
        }
    }

    @Test
    fun `겹치거나 없는 이름을 바꾸면 어느 변경도 적용하지 않는다`() {
        val changes =
            listOf(
                KitChange.RemoveToken("color"),
                KitChange.AddToken(token(TokenKind.TEXT)),
                KitChange.ReplaceToken(token(TokenKind.SHADOW)),
                KitChange.AddPart(stack),
                KitChange.RemovePart(PartId("ghost")),
            )

        assertThat(ready.change(changes).rejected())
            .containsExactly(
                Finding(IdRule.DUPLICATE_ID, listOf("text")),
                Finding(IdRule.UNKNOWN_ID, listOf("shadow")),
                Finding(IdRule.DUPLICATE_ID, listOf("stack")),
                Finding(IdRule.UNKNOWN_ID, listOf("ghost")),
            )
        assertThat(ready.draft).isEqualTo(KitDesign(tokens, listOf(stack)))
    }

    @Test
    fun `부품 ID 형식과 부품 안에서 겹친 이름을 초안에서 거절한다`() {
        val text = Input("text", InputType.Text)
        val slot = Slot("content", setOf(Role.BODY))
        val broken = PartSpec(PartId("Card"), Role.GROUP, listOf(text, text), listOf(slot, slot, Slot(" ", emptySet())))

        assertThat(ready.change(listOf(KitChange.AddPart(part("card", Role.GROUP).copy(spec = broken)))).rejected())
            .containsExactly(
                Finding(IdRule.INVALID_ID, listOf("Card")),
                Finding(IdRule.INVALID_ID, listOf("Card", " ")),
                Finding(IdRule.DUPLICATE_ID, listOf("Card", "text")),
                Finding(IdRule.DUPLICATE_ID, listOf("Card", "content")),
            )
    }

    @Test
    fun `기본값도 입력값의 형식에 맞아야 한다`() {
        val tone = Input("tone", InputType.Choice(listOf("plain", "danger")), default = InputValue.Text("plain"))
        val spec = PartSpec(PartId("badge"), Role.BODY, listOf(tone))
        val badge = part("badge", Role.BODY).copy(spec = spec)

        assertThat(
            ready
                .change(listOf(KitChange.AddPart(badge)))
                .accepted()
                .draft.parts,
        ).hasSize(2)
        val wrong = badge.copy(spec = spec.copy(inputs = listOf(tone.copy(default = InputValue.Text("loud")))))
        assertThat(ready.change(listOf(KitChange.AddPart(wrong))).rejected())
            .containsExactly(Finding(KitRule.DEFAULT_MISMATCH, listOf("badge", "tone"), listOf("plain", "danger")))
    }

    @Test
    fun `넘겨준 목록을 나중에 바꿔도 초안과 발행한 버전은 변하지 않는다`() {
        val options = mutableListOf("plain")
        val inputs = mutableListOf(Input("tone", InputType.Choice(options)))
        val accepts = mutableSetOf(Role.ACTION)
        val states = mutableSetOf(PartState.DEFAULT)
        val spec = PartSpec(PartId("card"), Role.GROUP, inputs, listOf(Slot("actions", accepts)))
        val card = part("card", Role.GROUP).copy(spec = spec, states = states)
        val kit =
            ready
                .change(listOf(KitChange.AddPart(card)))
                .accepted()
                .publish()
                .accepted()

        options += "danger"
        inputs.clear()
        accepts += Role.LAYOUT
        states.clear()

        val kept =
            PartSpec(
                PartId("card"),
                Role.GROUP,
                listOf(Input("tone", InputType.Choice(listOf("plain")))),
                listOf(Slot("actions", setOf(Role.ACTION))),
            )
        assertThat(kit.draft.parts.last()).isEqualTo(card.copy(spec = kept, states = setOf(PartState.DEFAULT)))
        assertThat(kit.catalog(1)?.part(PartId("card"))).isEqualTo(kept)
        assertThat(kit.releases).isUnmodifiable()
        assertThat(kit.draft.parts).isUnmodifiable()
        assertThat(kit.catalog(1)?.parts).isUnmodifiable()
    }

    @Test
    fun `저장한 디자인 시스템을 복원해 이어서 발행한다`() {
        val published = ready.publish().accepted()

        val restored = Kit.restore(space, published.draft, published.releases)

        assertThat(
            restored
                .publish()
                .accepted()
                .releases
                .map { it.version },
        ).containsExactly(1, 2)
    }

    @Test
    fun `발행 조건이 달라져도 이미 발행한 버전은 복원하고 번호나 ID가 깨진 것은 거절한다`() {
        val old = Release(1, KitDesign(parts = listOf(stack)))

        assertThat(Kit.restore(space, KitDesign(), listOf(old)).catalog(1)?.parts).hasSize(1)
        assertThatThrownBy {
            Kit.restore(
                space,
                KitDesign(),
                listOf(old.copy(version = 2)),
            )
        }.isInstanceOf(IllegalArgumentException::class.java)
        assertThatThrownBy { Kit.restore(space, KitDesign(parts = listOf(stack, stack)), listOf(old)) }
            .isInstanceOf(IllegalArgumentException::class.java)
    }

    private fun kit(
        tokens: List<Token>,
        parts: List<Part>,
    ): Kit = Kit.start(space).change(tokens.map(KitChange::AddToken) + parts.map(KitChange::AddPart)).accepted()

    private fun token(kind: TokenKind) = Token(kind.name.lowercase(), kind, "1", "테스트")

    private fun part(
        id: String,
        role: Role,
        name: String = id,
        states: Set<PartState> = emptySet(),
    ) = Part(PartSpec(PartId(id), role), name, Usage("테스트할 때", "운영할 때"), states)
}
