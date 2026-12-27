package xyz.robinjoon.flowbook.design.example

import xyz.robinjoon.flowbook.design.domain.Input
import xyz.robinjoon.flowbook.design.domain.InputType
import xyz.robinjoon.flowbook.design.domain.InputValue
import xyz.robinjoon.flowbook.design.domain.PartId
import xyz.robinjoon.flowbook.design.domain.PartSpec
import xyz.robinjoon.flowbook.design.domain.PartState
import xyz.robinjoon.flowbook.design.domain.Role
import xyz.robinjoon.flowbook.design.domain.Slot
import xyz.robinjoon.flowbook.design.domain.kit.KitChange
import xyz.robinjoon.flowbook.design.domain.kit.Part
import xyz.robinjoon.flowbook.design.domain.kit.Token
import xyz.robinjoon.flowbook.design.domain.kit.TokenKind
import xyz.robinjoon.flowbook.design.domain.kit.Usage

/** 메모 앱 예시가 쓰는 디자인 시스템. 밝은 화면과 어두운 화면을 모두 그릴 수 있다. */
object NotesKit {
    private val text = Input("text", InputType.Text, required = true)
    private val label = Input("label", InputType.Text, required = true)
    private val tone = Input("tone", InputType.Choice(listOf("plain", "primary", "danger")), default = InputValue.Text("plain"))
    private val actions = Slot("actions", setOf(Role.ACTION))
    private val anything = Role.entries.toSet()

    private val tokens =
        listOf(
            Token("ink", TokenKind.COLOR, "light-dark(#1f2328, #e6e8eb)", "본문과 제목 글자"),
            Token("muted", TokenKind.COLOR, "light-dark(#59636e, #9aa4af)", "덜 중요한 글자"),
            Token("surface", TokenKind.COLOR, "light-dark(#ffffff, #15181c)", "화면 바탕"),
            Token("raised", TokenKind.COLOR, "light-dark(#f6f8fa, #1d2126)", "바탕 위에 올린 면"),
            Token("line", TokenKind.COLOR, "light-dark(#d1d9e0, #3a414a)", "구분선과 테두리"),
            Token("accent", TokenKind.COLOR, "light-dark(#0b57d0, #a8c7fa)", "가장 중요한 동작"),
            Token("on-accent", TokenKind.COLOR, "light-dark(#ffffff, #062e6f)", "강조색 위의 글자"),
            Token("danger", TokenKind.COLOR, "light-dark(#b3261e, #f2b8b5)", "되돌릴 수 없는 동작과 오류"),
            Token("on-danger", TokenKind.COLOR, "light-dark(#ffffff, #601410)", "위험색 위의 글자"),
            Token("heading", TokenKind.TEXT, "600 20px/28px system-ui, sans-serif", "화면 제목"),
            Token("body", TokenKind.TEXT, "400 16px/24px system-ui, sans-serif", "본문"),
            Token("small", TokenKind.TEXT, "500 14px/20px system-ui, sans-serif", "버튼과 입력칸 이름"),
            Token("gap", TokenKind.SPACE, "16px", "부품 사이"),
            Token("tight", TokenKind.SPACE, "8px", "부품 안"),
            Token("round", TokenKind.RADIUS, "8px", "버튼과 입력칸"),
            Token("float", TokenKind.SHADOW, "0 8px 24px rgb(0 0 0 / 20%)", "화면 위에 뜬 면"),
        )

    private val parts =
        listOf(
            part(PartSpec(PartId("page"), Role.LAYOUT, slots = listOf(Slot("content", anything))), "화면 전체를 위에서 아래로 쌓을 때"),
            part(PartSpec(PartId("title"), Role.HEADING, listOf(text)), "화면 이름을 보일 때"),
            part(PartSpec(PartId("paragraph"), Role.BODY, listOf(text)), "설명을 보일 때"),
            part(PartSpec(PartId("note-list"), Role.LIST, slots = listOf(Slot("rows", setOf(Role.GROUP)))), "메모를 줄로 늘어놓을 때"),
            part(PartSpec(PartId("note-row"), Role.GROUP, listOf(text), listOf(actions)), "메모 하나를 보일 때"),
            part(PartSpec(PartId("editor"), Role.FORM, slots = listOf(Slot("fields", setOf(Role.INPUT)), actions)), "값을 받아 저장할 때"),
            part(PartSpec(PartId("text-field"), Role.INPUT, listOf(label, Input("error", InputType.Text))), "한 줄 글자를 받을 때"),
            part(PartSpec(PartId("dialog"), Role.DIALOG, listOf(text), listOf(actions)), "하던 일을 멈추고 확인받을 때"),
            part(PartSpec(PartId("notice"), Role.ALERT, listOf(text)), "결과나 진행을 알릴 때"),
            part(PartSpec(PartId("button"), Role.ACTION, listOf(label, tone)), "누르면 일이 일어날 때"),
        )

    // 모양이 그리는 상태만 갖췄다고 적는다.
    private val states get() =
        mapOf(
            "note-row" to setOf(PartState.SELECTED, PartState.DISABLED),
            "text-field" to setOf(PartState.ERROR, PartState.DISABLED),
            "notice" to setOf(PartState.ERROR),
            "button" to setOf(PartState.BUSY, PartState.DISABLED),
        )

    val changes: List<KitChange> = tokens.map(KitChange::PutToken) + parts.map(KitChange::PutPart)

    private fun part(
        spec: PartSpec,
        whenToUse: String,
    ) = Part(
        spec = spec.copy(states = states[spec.id.value].orEmpty()),
        name = spec.id.value,
        usage = Usage(whenToUse, "더 알맞은 역할의 부품이 있을 때"),
        look = NotesLooks.of(spec.id),
    )
}
