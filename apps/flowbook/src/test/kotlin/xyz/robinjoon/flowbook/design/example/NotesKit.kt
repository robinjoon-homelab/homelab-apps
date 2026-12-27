package xyz.robinjoon.flowbook.design.example

import xyz.robinjoon.flowbook.design.domain.Input
import xyz.robinjoon.flowbook.design.domain.InputType
import xyz.robinjoon.flowbook.design.domain.InputValue
import xyz.robinjoon.flowbook.design.domain.PartId
import xyz.robinjoon.flowbook.design.domain.PartSpec
import xyz.robinjoon.flowbook.design.domain.Role
import xyz.robinjoon.flowbook.design.domain.Slot
import xyz.robinjoon.flowbook.design.domain.kit.KitChange
import xyz.robinjoon.flowbook.design.domain.kit.Part
import xyz.robinjoon.flowbook.design.domain.kit.PartState
import xyz.robinjoon.flowbook.design.domain.kit.Token
import xyz.robinjoon.flowbook.design.domain.kit.TokenKind
import xyz.robinjoon.flowbook.design.domain.kit.Usage

/** 메모 앱 예시가 쓰는 디자인 시스템. */
object NotesKit {
    private val text = Input("text", InputType.Text, required = true)
    private val label = Input("label", InputType.Text, required = true)
    private val tone = Input("tone", InputType.Choice(listOf("plain", "primary", "danger")), default = InputValue.Text("plain"))
    private val actions = Slot("actions", setOf(Role.ACTION))
    private val anything = Role.entries.toSet()

    private val tokens =
        listOf(
            Token("ink", TokenKind.COLOR, "#1f2328", "본문과 제목 글자"),
            Token("danger", TokenKind.COLOR, "#c62828", "되돌릴 수 없는 동작"),
            Token("body", TokenKind.TEXT, "16px/24px", "본문"),
            Token("gap", TokenKind.SPACE, "16px", "부품 사이"),
            Token("round", TokenKind.RADIUS, "8px", "버튼과 입력칸"),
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
            part(PartSpec(PartId("button"), Role.ACTION, listOf(label, tone, Input("busy", InputType.Flag))), "누르면 일이 일어날 때"),
        )

    val changes: List<KitChange> = tokens.map(KitChange::PutToken) + parts.map(KitChange::PutPart)

    private fun part(
        spec: PartSpec,
        whenToUse: String,
    ) = Part(spec, spec.id.value, Usage(whenToUse, "더 알맞은 역할의 부품이 있을 때"), PartState.entries.toSet())
}
