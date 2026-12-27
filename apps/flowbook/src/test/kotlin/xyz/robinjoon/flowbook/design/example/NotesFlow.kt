package xyz.robinjoon.flowbook.design.example

import xyz.robinjoon.flowbook.design.domain.InputValue
import xyz.robinjoon.flowbook.design.domain.PartId
import xyz.robinjoon.flowbook.design.domain.PartState
import xyz.robinjoon.flowbook.design.domain.Role
import xyz.robinjoon.flowbook.design.domain.flow.FlowChange
import xyz.robinjoon.flowbook.design.domain.flow.graph.Branch
import xyz.robinjoon.flowbook.design.domain.flow.graph.Description
import xyz.robinjoon.flowbook.design.domain.flow.graph.Node
import xyz.robinjoon.flowbook.design.domain.flow.graph.NodeId
import xyz.robinjoon.flowbook.design.domain.flow.graph.NodeKind
import xyz.robinjoon.flowbook.design.domain.flow.graph.Opening
import xyz.robinjoon.flowbook.design.domain.flow.graph.Outcome
import xyz.robinjoon.flowbook.design.domain.flow.graph.ScreenContent
import xyz.robinjoon.flowbook.design.domain.flow.graph.StateKind
import xyz.robinjoon.flowbook.design.domain.flow.graph.Transition
import xyz.robinjoon.flowbook.design.domain.flow.graph.TransitionId
import xyz.robinjoon.flowbook.design.domain.flow.graph.Trigger
import xyz.robinjoon.flowbook.design.domain.flow.screen.Connection
import xyz.robinjoon.flowbook.design.domain.flow.screen.Display
import xyz.robinjoon.flowbook.design.domain.flow.screen.Edit
import xyz.robinjoon.flowbook.design.domain.flow.screen.Element
import xyz.robinjoon.flowbook.design.domain.flow.screen.ElementId
import xyz.robinjoon.flowbook.design.domain.flow.screen.PartUse
import xyz.robinjoon.flowbook.design.domain.flow.screen.Position
import xyz.robinjoon.flowbook.design.domain.flow.screen.ScreenBody
import xyz.robinjoon.flowbook.design.domain.flow.screen.StateBody

/** 메모 목록, 만들기 양식, 저장 처리, 삭제 확인 팝업이 있는 작은 앱. 규칙을 모두 지킨 완성된 흐름이다. */
object NotesFlow {
    private val list = NodeId("notes")
    private val editor = NodeId("editor")

    private val listNodes =
        listOf(
            node(
                "notes",
                NodeKind.Screen(ScreenContent.LIST),
                "적어 둔 메모를 훑고 고른다",
                tap("write", "editor", "새 메모"),
                tap("ask-delete", "delete-confirm", "삭제").copy(opening = Opening.POPUP),
                tap("leave", "end", "닫기").copy(opening = Opening.CLOSE),
            ).copy(needs = setOf(Role.LIST, Role.ACTION)),
            node(
                "notes-loading",
                NodeKind.State(list, StateKind.LOADING),
                "메모를 가져오는 동안 기다리게 한다",
                system("loaded", "notes", Outcome.SUCCESS),
                system("nothing", "notes-empty", Outcome.NONE),
                system("load-failed", "notes-failed", Outcome.FAILURE),
            ),
            node("notes-empty", NodeKind.State(list, StateKind.EMPTY), "첫 메모를 쓰게 한다", tap("write-first", "editor", "첫 메모 쓰기")),
            node("notes-failed", NodeKind.State(list, StateKind.FAILED), "다시 불러오게 한다", tap("reload", "notes-loading", "다시 불러오기")),
        )

    private val editorNodes =
        listOf(
            node(
                "editor",
                NodeKind.Screen(ScreenContent.FORM),
                "제목을 적어 메모를 만든다",
                tap("submit", "editor-saving", "저장").copy(opening = Opening.IN_PLACE),
                tap("discard", "notes", "취소"),
            ).copy(needs = setOf(Role.FORM, Role.INPUT)),
            node("editor-invalid", NodeKind.State(editor, StateKind.INPUT_ERROR), "빠진 제목을 알린다", tap("resubmit", "editor-saving", "다시 저장")),
            node("editor-saving", NodeKind.State(editor, StateKind.SUBMITTING), "두 번 저장하지 않게 막는다", system("send", "save", Outcome.NEXT)),
            node(
                "editor-failed",
                NodeKind.State(editor, StateKind.SUBMIT_FAILED),
                "적은 내용을 지키고 알린다",
                tap("retry", "editor-saving", "다시 시도"),
            ),
            node(
                "save",
                NodeKind.Process,
                "메모를 저장한다",
                system("saved", "notes", Outcome.SUCCESS),
                system("title-missing", "editor-invalid", Outcome.DENIED),
                system("save-failed", "editor-failed", Outcome.FAILURE),
            ),
        )

    private val deleteNodes =
        listOf(
            node(
                "delete-confirm",
                NodeKind.Screen(ScreenContent.NONE),
                "되돌릴 수 없음을 알리고 확인받는다",
                tap("confirm", "delete", "삭제"),
                tap("keep", "notes", "취소").copy(opening = Opening.CLOSE),
            ).copy(needs = setOf(Role.DIALOG)),
            node(
                "delete",
                NodeKind.Process,
                "메모를 지운다",
                system("deleted", "notes", Outcome.SUCCESS),
                system("delete-failed", "notes-failed", Outcome.FAILURE),
            ),
        )

    private val entryNodes =
        listOf(
            node("start", NodeKind.Start, "앱을 연다", system("open", "signed-in", Outcome.NEXT)),
            node(
                "signed-in",
                NodeKind.Decision,
                "로그인했는지 본다",
                system("yes", "notes-loading", Outcome.SUCCESS),
                system("no", "sign-in", Outcome.OTHERWISE),
            ),
            node(
                "sign-in",
                NodeKind.External,
                "계정 서비스에서 로그인한다",
                system("returned", "signed-in", Outcome.NEXT).copy(trigger = Trigger.EXTERNAL),
            ),
            node("end", NodeKind.End, "앱을 닫는다"),
        )

    val nodes: List<Node> = entryNodes + listNodes + editorNodes + deleteNodes

    private val listBodies =
        mapOf(
            "notes" to
                page(
                    use("heading", "title", "text" to "메모"),
                    button("write-button", "새 메모", "write"),
                    use("list", "note-list").with(
                        "rows",
                        use(
                            "row",
                            "note-row",
                            "text" to "장보기",
                        ).with("actions", button("delete-button", "삭제", "ask-delete")).copy(display = Display(repeated = true)),
                    ),
                    button("leave-button", "닫기", "leave"),
                ),
            "notes-loading" to StateBody(listOf(hide("list"), hide("write-button"), after("heading", notice("불러오는 중")))),
            "notes-empty" to
                StateBody(
                    listOf(swap("list", notice("아직 메모가 없습니다")), swap("write-button", button("first-button", "첫 메모 쓰기", "write-first"))),
                ),
            "notes-failed" to
                StateBody(listOf(swap("list", notice("불러오지 못했습니다")), after("message", button("reload-button", "다시 불러오기", "reload")))),
        )

    private val editorBodies =
        mapOf(
            "editor" to
                page(
                    use("heading", "title", "text" to "새 메모"),
                    use("form", "editor")
                        .with(
                            "fields",
                            use("title-field", "text-field", "label" to "제목").copy(connection = Connection(reasonForNone = "글자만 받는다")),
                        ).with("actions", button("save-button", "저장", "submit"), button("discard-button", "취소", "discard")),
                ),
            "editor-invalid" to
                StateBody(
                    listOf(
                        Edit.Change(ElementId("title-field"), texts("error" to "제목을 적어 주세요"), PartState.ERROR),
                        swap("save-button", button("resubmit-button", "저장", "resubmit")),
                    ),
                ),
            "editor-saving" to
                StateBody(
                    listOf(Edit.Change(ElementId("save-button"), emptyMap(), PartState.BUSY), hide("discard-button")),
                ),
            "editor-failed" to
                StateBody(listOf(after("heading", notice("저장하지 못했습니다")), swap("save-button", button("retry-button", "다시 시도", "retry")))),
            "delete-confirm" to
                ScreenBody(
                    listOf(
                        use("dialog", "dialog", "text" to "메모를 지울까요? 되돌릴 수 없습니다.")
                            .with("actions", button("confirm-button", "삭제", "confirm"), button("keep-button", "취소", "keep")),
                    ),
                ),
        )

    val bodies: List<FlowChange.DrawBody> = (listBodies + editorBodies).map { (node, body) -> FlowChange.DrawBody(NodeId(node), body) }

    private fun node(
        id: String,
        kind: NodeKind,
        purpose: String,
        vararg transitions: Transition,
    ) = Node(NodeId(id), kind, Description(id, purpose), transitions = transitions.toList())

    private fun tap(
        id: String,
        to: String,
        label: String,
    ) = Transition(TransitionId(id), NodeId(to), Trigger.USER, label)

    private fun system(
        id: String,
        to: String,
        outcome: Outcome,
    ) = Transition(TransitionId(id), NodeId(to), Trigger.SYSTEM, id, Branch(outcome))

    private fun page(vararg content: Element) = ScreenBody(listOf(use("page", "page").with("content", *content)))

    private fun use(
        id: String,
        part: String,
        vararg inputs: Pair<String, String>,
    ) = PartUse(ElementId(id), PartId(part), texts(*inputs))

    private fun texts(vararg inputs: Pair<String, String>) = inputs.associate { (name, value) -> name to InputValue.Text(value) }

    private fun button(
        id: String,
        label: String,
        transition: String,
    ) = use(id, "button", "label" to label).copy(connection = Connection(listOf(TransitionId(transition))))

    private fun notice(text: String) = use("message", "notice", "text" to text)

    private fun PartUse.with(
        slot: String,
        vararg children: Element,
    ) = copy(slots = slots + (slot to children.toList()))

    private fun hide(target: String) = Edit.Hide(ElementId(target))

    private fun swap(
        target: String,
        element: Element,
    ) = Edit.Replace(ElementId(target), listOf(element))

    private fun after(
        target: String,
        element: Element,
    ) = Edit.Insert(ElementId(target), Position.After, listOf(element))
}
