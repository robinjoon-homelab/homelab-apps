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
import xyz.robinjoon.flowbook.design.domain.PartState
import xyz.robinjoon.flowbook.design.domain.Role
import xyz.robinjoon.flowbook.design.domain.Slot
import xyz.robinjoon.flowbook.design.domain.accepted
import xyz.robinjoon.flowbook.design.domain.flow.catalog
import xyz.robinjoon.flowbook.design.domain.flow.screen.look
import xyz.robinjoon.flowbook.design.domain.flow.space
import xyz.robinjoon.flowbook.design.domain.rejected

class KitTest {
    private val tokens = listOf(TokenKind.COLOR, TokenKind.TEXT, TokenKind.SPACE, TokenKind.RADIUS).map(::token)
    private val stack = part("stack", Role.LAYOUT)
    private val ready = kit(tokens, listOf(stack))

    @Test
    fun `발행할 때마다 번호가 1부터 늘고 이전에 발행한 값은 변하지 않는다`() {
        val first = ready.publish { emptyList() }.accepted()
        val changes = listOf(part("stack", Role.LAYOUT, name = "세로 배치"), part("title", Role.HEADING)).map(KitChange::PutPart)
        val second =
            first.kit
                .edit(changes)
                .accepted()
                .publish { emptyList() }
                .accepted()

        assertThat(listOf(first, second).map { it.release.version }).containsExactly(1, 2)
        assertThat(second.kit.released).isEqualTo(2)
        assertThat(first.release).isEqualTo(Release(1, ready.draft))
        assertThat(first.release.catalog(space).parts).containsExactly(stack.spec)
        assertThat(
            second.release
                .catalog(space)
                .parts
                .map { it.id.value },
        ).containsExactly("stack", "title")
    }

    @Test
    fun `초안 번호는 고칠 때만 늘고 발행할 때는 그대로다`() {
        val published = ready.publish { emptyList() }.accepted().kit

        assertThat(ready.revision).isEqualTo(1)
        assertThat(published.revision).isEqualTo(1)
        assertThat(published.edit(listOf(KitChange.RemovePart(PartId("stack")))).accepted().revision).isEqualTo(2)
    }

    @Test
    fun `아무것도 없는 초안은 빠진 조건을 모두 돌려준다`() {
        assertThat(Kit.start(space).publish { emptyList() }.rejected())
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
        assertThat(
            ready
                .publish { emptyList() }
                .accepted()
                .release.version,
        ).isEqualTo(1)
        tokens.forEach { left ->
            assertThat(kit(tokens - left, listOf(stack)).publish { emptyList() }.rejected())
                .containsExactly(Finding(KitRule.TOKEN_MISSING, values = listOf(left.kind.name)))
        }
    }

    @Test
    fun `배치 부품이 없으면 발행하지 못한다`() {
        assertThat(kit(tokens, listOf(part("title", Role.HEADING))).publish { emptyList() }.rejected())
            .containsExactly(Finding(KitRule.LAYOUT_PART_MISSING))
    }

    @Test
    fun `토큰의 쓰임새와 부품을 쓰는 경우와 쓰지 않는 경우는 비울 수 없다`() {
        val shadow = token(TokenKind.SHADOW).copy(usage = " ")
        val vague = part("title", Role.HEADING).copy(usage = Usage("", " "))

        assertThat(kit(tokens + shadow, listOf(stack, vague)).publish { emptyList() }.rejected())
            .containsExactly(
                Finding(KitRule.TOKEN_USAGE_MISSING, listOf("shadow")),
                Finding(KitRule.WHEN_TO_USE_MISSING, listOf("title")),
                Finding(KitRule.WHEN_NOT_TO_USE_MISSING, listOf("title")),
            )
    }

    @Test
    fun `값이 빈 토큰과 이름 없는 부품과 고를 것이 없는 선택은 발행하지 못한다`() {
        val blank = token(TokenKind.SHADOW).copy(value = "\u200B")
        val pick = Input("size", InputType.Choice(emptyList()))
        val unnamed = part("badge", Role.BODY, name = " ").copy(spec = PartSpec(PartId("badge"), Role.BODY, listOf(pick)))

        assertThat(kit(tokens + blank, listOf(stack, unnamed)).publish { emptyList() }.rejected())
            .containsExactly(
                Finding(KitRule.TOKEN_VALUE_MISSING, listOf("shadow")),
                Finding(KitRule.PART_NAME_MISSING, listOf("badge")),
                Finding(KitRule.OPTIONS_MISSING, listOf("badge", "size")),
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

        assertThat(
            kit(tokens, listOf(stack, part("part", role, states = required)))
                .publish { emptyList() }
                .accepted()
                .release.version,
        ).isEqualTo(1)
        required.forEach { left ->
            assertThat(kit(tokens, listOf(stack, part("part", role, states = required - left))).publish { emptyList() }.rejected())
                .containsExactly(Finding(KitRule.PART_STATE_MISSING, listOf("part"), listOf(left.name)))
        }
    }

    @Test
    fun `한 번에 같은 이름을 두 번 넣거나 없는 이름을 지우면 어느 변경도 적용하지 않는다`() {
        val changes =
            listOf(
                KitChange.PutToken(token(TokenKind.TEXT)),
                KitChange.PutToken(token(TokenKind.TEXT)),
                KitChange.RemoveToken("shadow"),
                KitChange.PutPart(part("title", Role.HEADING)),
                KitChange.PutPart(part("title", Role.BODY)),
                KitChange.RemovePart(PartId("ghost")),
            )

        assertThat(ready.edit(changes).rejected())
            .containsExactly(
                Finding(IdRule.DUPLICATE_ID, listOf("text")),
                Finding(IdRule.UNKNOWN_ID, listOf("shadow")),
                Finding(IdRule.DUPLICATE_ID, listOf("title")),
                Finding(IdRule.UNKNOWN_ID, listOf("ghost")),
            )
        assertThat(ready.draft).isEqualTo(KitDesign(tokens, listOf(stack)))
    }

    @Test
    fun `화면을 적는 문법이 쓰는 이름은 부품과 입력값에 쓸 수 없다`() {
        val reserved = listOf("el", "go", "stay", "state", "repeat", "hidden")
        val card =
            part("card", Role.GROUP).copy(
                spec =
                    PartSpec(
                        PartId("card"),
                        Role.GROUP,
                        (reserved + "label").map {
                            Input(it, InputType.Text)
                        },
                    ),
            )

        assertThat(ready.edit(listOf(KitChange.PutPart(card))).rejected())
            .containsExactlyElementsOf(reserved.map { Finding(KitRule.RESERVED_NAME, listOf("card", it)) })
        assertThat(ready.edit(listOf("exception", "slot").map { KitChange.PutPart(part(it, Role.BODY)) }).rejected())
            .containsExactly(Finding(KitRule.RESERVED_NAME, listOf("exception")), Finding(KitRule.RESERVED_NAME, listOf("slot")))
    }

    @Test
    fun `부품 ID 형식과 부품 안에서 겹친 이름을 초안에서 거절한다`() {
        val text = Input("text", InputType.Text)
        val slot = Slot("content", setOf(Role.BODY))
        val broken = PartSpec(PartId("Card"), Role.GROUP, listOf(text, text), listOf(slot, slot, Slot(" ", emptySet())))

        assertThat(ready.edit(listOf(KitChange.PutPart(part("card", Role.GROUP).copy(spec = broken)))).rejected())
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
                .edit(listOf(KitChange.PutPart(badge)))
                .accepted()
                .draft.parts,
        ).hasSize(2)
        val wrong = badge.copy(spec = spec.copy(inputs = listOf(tone.copy(default = InputValue.Text("loud")))))
        assertThat(ready.edit(listOf(KitChange.PutPart(wrong))).rejected())
            .containsExactly(Finding(KitRule.DEFAULT_MISMATCH, listOf("badge", "tone"), listOf("plain", "danger")))
    }

    @Test
    fun `모양이 없는 부품은 초안에만 둘 수 있고 다시 적지 않으면 있던 모양이 남는다`() {
        val bare = stack.copy(look = null)
        val changed = ready.edit(listOf(KitChange.PutPart(bare.copy(name = "세로 배치")))).accepted()

        assertThat(
            changed.draft.parts
                .single()
                .look,
        ).isEqualTo(stack.look)
        val added = ready.edit(listOf(KitChange.PutPart(part("title", Role.HEADING).copy(look = null)))).accepted()
        assertThat(added.publish { emptyList() }.rejected()).containsExactly(Finding(LookRule.LOOK_MISSING, listOf("title")))
    }

    @Test
    fun `모양 검사가 거절하면 초안을 바꾸지 않는다`() {
        val refused = Finding(LookRule.TAG_NOT_ALLOWED, listOf("stack", "html"), listOf("1", "1", "script"))
        val inspected = mutableListOf<KitDesign>()

        val verdict =
            ready.change(listOf(KitChange.PutPart(stack.copy(name = "x")))) {
                inspected += it
                listOf(refused)
            }

        assertThat(verdict.rejected()).containsExactly(refused)
        assertThat(
            inspected
                .single()
                .parts
                .single()
                .name,
        ).isEqualTo("x")
    }

    @Test
    fun `넘겨준 목록을 나중에 바꿔도 초안과 발행한 버전은 변하지 않는다`() {
        val options = mutableListOf("plain")
        val inputs = mutableListOf(Input("tone", InputType.Choice(options)))
        val accepts = mutableSetOf(Role.ACTION)
        val states = mutableSetOf(PartState.DEFAULT)
        val spec = PartSpec(PartId("card"), Role.GROUP, inputs, listOf(Slot("actions", accepts)), states)
        val card = part("card", Role.GROUP).copy(spec = spec)
        val (kit, release) =
            ready
                .edit(listOf(KitChange.PutPart(card)))
                .accepted()
                .publish { emptyList() }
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
                setOf(PartState.DEFAULT),
            )
        assertThat(kit.draft.parts.last()).isEqualTo(card.copy(spec = kept))
        assertThat(release.catalog(space).part(PartId("card"))).isEqualTo(kept)
        assertThat(kit.draft.parts).isUnmodifiable()
        assertThat(release.catalog(space).parts).isUnmodifiable()
    }

    @Test
    fun `선언했지만 모양에 드러나지 않는 것이 있으면 발행하지 않는다`() {
        val unseen = Finding(LookRule.LOOK_STATE_UNSEEN, listOf("stack"), listOf("BUSY"))

        assertThat(ready.publish { listOf(unseen) }.rejected()).containsExactly(unseen)
        assertThat(ready.unpublishable { listOf(unseen) }).containsExactly(unseen)
    }

    @Test
    fun `바뀐 것이 없으면 새 버전을 발행하지 않고 마지막 버전을 준다`() {
        val published = ready.publish { emptyList() }.accepted()

        val again = published.kit.publish { emptyList() }.accepted()
        val rewritten = published.kit.change(ready.draft.parts.map(KitChange::PutPart)) { emptyList() }.accepted()

        assertThat(again).isEqualTo(Publication(published.kit, published.release))
        assertThat(rewritten.revision).isEqualTo(published.kit.revision)
        assertThat(rewritten.draftChanged).isFalse()
        assertThat(ready.draftChanged).isTrue()
    }

    @Test
    fun `저장한 디자인 시스템을 복원해 이어서 발행한다`() {
        val published = ready.publish { emptyList() }.accepted().kit

        val restored = Kit.restore(KitSnapshot(space, published.draft, published.revision, published.released, 0))

        assertThat(restored.publish { emptyList() }.accepted().release).isEqualTo(Release(2, ready.draft))
    }

    @Test
    fun `지금 규칙을 어긴 초안도 복원해 고칠 수 있고 부품을 구별할 수 없는 초안만 거절한다`() {
        val old = part("Old Card", Role.GROUP)

        val restored = Kit.restore(KitSnapshot(space, KitDesign(tokens, listOf(stack, old)), 3, 0, 0))

        assertThat(
            restored
                .edit(listOf(KitChange.RemovePart(old.id)))
                .accepted()
                .draft.parts,
        ).containsExactly(stack)
        assertThatThrownBy { Kit.restore(KitSnapshot(space, KitDesign(parts = listOf(stack, stack)), 1, 0, 0)) }
            .isInstanceOf(IllegalArgumentException::class.java)
    }

    // 모양의 검사는 어댑터가 맡으므로 도메인 규칙만 볼 때는 모두 통과시킨다.
    private fun Kit.edit(changes: List<KitChange>) = change(changes) { emptyList() }

    private fun kit(
        tokens: List<Token>,
        parts: List<Part>,
    ): Kit = Kit.start(space).edit(tokens.map(KitChange::PutToken) + parts.map(KitChange::PutPart)).accepted()

    private fun token(kind: TokenKind) = Token(kind.name.lowercase(), kind, "1", "테스트")

    private fun part(
        id: String,
        role: Role,
        name: String = id,
        states: Set<PartState> = emptySet(),
    ) = Part(PartSpec(PartId(id), role, states = states), name, Usage("테스트할 때", "운영할 때"), PartLook("<p></p>", ""))
}
