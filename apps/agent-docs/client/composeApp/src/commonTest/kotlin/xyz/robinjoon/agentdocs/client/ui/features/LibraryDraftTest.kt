package xyz.robinjoon.agentdocs.client.ui.features

import kotlinx.coroutines.test.runTest
import xyz.robinjoon.agentdocs.client.*
import xyz.robinjoon.agentdocs.client.ui.*
import kotlin.test.*

class LibraryDraftTest {
    private val draft = LibraryState("a", "초안", "작성 중")
    private val done = LibraryState("b", "완료", "발행")
    private val initial = LibraryDefinition("life", "출판", 1, false, "a", listOf(draft, done))

    @Test
    fun scopeAndPermissions() = runTest {
        val store = FakeSessionStore("editor").store
        store.restoreSession()
        val app = AppState(store, this)
        val context = LibraryContext(app, ClientSpace("demo", "예시", "edit"))
        assertTrue(context.canEdit(false, "space"))
        assertFalse(context.canEdit(false, "global"))
        assertFalse(context.canEdit(true, "space"))
        assertFalse(context.copy(space = context.space.copy(permission = "read")).canEdit(false, "space"))
    }

    @Test
    fun duplicateIsSavableBeforeAdditionalEdits() {
        val form = DefinitionDraft(initial.duplicate())
        assertTrue(form.valid)
        assertFalse(DefinitionDraft(initial).valid)
        assertFalse(DefinitionDraft(LibraryDefinition()).valid)
    }

    @Test
    fun removalKeepsUnsavedNameAndMeaning() {
        val form = DefinitionDraft(initial)
        form.draft = form.draft.copy(name = "새 출판")
        form.update(done.copy(meaning = "확인 후 발행"))
        form.removed("a", "b", initial.without("a", "b").copy(version = 2))
        assertEquals(2L, form.base.version)
        assertEquals("새 출판", form.draft.name)
        assertEquals("확인 후 발행", form.draft.start?.meaning)
        assertEquals("b", form.selected)
        assertTrue(form.valid)
    }

    @Test
    fun conflictKeepsLocalInputAndBlocksSave() {
        val form = DefinitionDraft(initial)
        form.draft = form.draft.copy(name = "로컬")
        form.removed("b", null, initial.without("b", null).copy(version = 2, name = "다른 변경"))
        assertEquals("다른 변경", form.latest?.name)
        assertEquals("로컬", form.draft.name)
        assertFalse(form.valid)
        assertTrue(form.conflict)
    }

    @Test
    fun orderAndStartAreIndependent() {
        val form = DefinitionDraft(initial)
        form.move(0, 1)
        assertEquals("a", form.draft.startStateId)
        assertEquals(listOf(done, draft), form.draft.states)
        form.add()
        assertFalse(form.valid)
        form.update(requireNotNull(form.active).copy(name = "검토", meaning = "확인 중"))
        assertTrue(form.valid)
    }

    @Test
    fun lifecycleRoutes() {
        fun parse(query: String) = DefinitionView.parse(routeForWebPath("/s/demo/lifecycles?$query") as Route.Feature)
        assertEquals(DefinitionView("board", "life", "article"), parse("view=board&definition=life&card=article"))
        assertEquals(DefinitionView("detail", "life", "a"), parse("view=detail&definition=life&state=a"))
        assertEquals(DefinitionView("new", "", ""), parse("view=new"))
    }
}
