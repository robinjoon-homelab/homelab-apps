package xyz.robinjoon.agentdocs.client

import java.io.File
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import org.junit.Assume.assumeTrue
import xyz.robinjoon.agentdocs.client.editor.EditorBlock

class LibraryLoopbackTest {
    private val slug = "library"

    @Test
    fun templatesAndLifecycleUseTheSpringRoutes() {
        val jar = System.getenv("AGENT_DOCS_TEST_JAR")
        assumeTrue("테스트용 서버 JAR을 지정하지 않았습니다.", !jar.isNullOrBlank())
        LoopbackServer(File(requireNotNull(jar))).use { server ->
            server.start()
            val store = Store(server.clientDirectory, vault = MemorySessionVault(), testOrigin = server.origin)
            try {
                runBlocking {
                    val login = store.startLogin(server.origin, "http://127.0.0.1:52401/oauth/callback")
                    store.completeLogin(login, server.callback(login, "fixture"))
                    store.createSpace("서재", slug, "")
                    val template = templates(store)
                    val definition = definitions(store)
                    val article = createArticle(store, template, definition)
                    val revised = reviseDefinition(store, definition, article)
                    val activity = store.activity(slug)
                    assertTrue(activity.isNotEmpty())
                    moveAndRemove(store, revised, article)
                    reconnect(store, article, revised.id)
                    assertEquals(activity, store.activity(slug))
                    assertEquals(article, store.open(article.id))
                    restrictedMember(server, store, article)
                    store.logout()
                }
            } finally {
                store.close()
            }
        }
    }

    private suspend fun restrictedMember(server: LoopbackServer, owner: ClientStore, document: ClientDocument) {
        val space = owner.adminSpace(slug)
        val grant = owner.inviteAdminMember(space.id, "uninvited", "editor")
        val member = Store(server.clientDirectory, vault = MemorySessionVault(), testOrigin = server.origin)
        try {
            val login = member.startLogin(server.origin, "http://127.0.0.1:52402/oauth/callback")
            member.completeLogin(login, server.callback(login, "uninvited"))
            val shared = member.libraryTemplates(slug).single { !it.builtIn && it.scope == "global" }
            val original = member.libraryTemplate(slug, shared.id)
            assertFailsWith<IllegalStateException> {
                member.saveLibraryTemplate(slug, original.copy(name = "다른 이름"), LibraryOperation())
            }
            val draft = original.copy(id = "", version = 0, scope = "space", name = "개인 사본")
            assertEquals("space", member.saveLibraryTemplate(slug, draft, LibraryOperation()).scope)
            assertEquals(original, owner.libraryTemplate(slug, shared.id))
            globalRemoval(owner, member)
            owner.changeAdminMember(grant.id, "commenter")
            val link = assertNotNull(member.libraryLink(slug, document.id))
            val board = member.libraryBoard(slug, link.definitionId)
            assertEquals(false, board.cards.single().editable)
            assertFailsWith<IllegalStateException> {
                member.saveLibraryTemplate(slug, draft, LibraryOperation())
            }
            assertEquals(document.id, board.cards.single().id)
        } finally {
            member.close()
        }
    }

    private suspend fun globalRemoval(owner: ClientStore, editor: ClientStore) {
        val other = owner.createSpace("두 번째 서재", "other", "").slug
        val global = owner.libraryTemplates(other).single { !it.builtIn && it.scope == "global" }
        assertTrue(owner.libraryTemplates(other).none { it.scope == "space" })
        val builtIn = owner.libraryDefinitions(slug).first { it.builtIn }
        val draft = builtIn.duplicate().copy(scope = "global")
        val saved = owner.saveLibraryDefinition(slug, draft, LibraryOperation())
        val document = LibraryCreation("", "", null, global, saved)
        val localId = editor.createLibraryDocument(slug, document, LibraryOperation())
        val otherId = owner.createLibraryDocument(other, document, LibraryOperation())
        assertEquals(localId, owner.libraryBoard(slug, saved.id).cards.single().id)
        assertEquals(otherId, owner.libraryBoard(other, saved.id).cards.single().id)
        val request = LibraryRemoval(slug, saved, saved.startStateId)
        val denied = assertFailsWith<IllegalStateException> { editor.libraryImpact(request) }
        assertEquals("접근 권한이 없습니다.", denied.message)
        val preview = owner.libraryImpact(request)
        assertEquals(2, preview.affectedCount)
        val destination = assertNotNull(preview.destinations).first().id
        owner.removeLibraryState(request, preview, destination, LibraryOperation())
        assertEquals(destination, editor.libraryLink(slug, localId)?.stateId)
        assertEquals(destination, owner.libraryLink(other, otherId)?.stateId)
    }

    private fun body(text: String): List<EditorBlock> {
        val blocks = """
            [
              {"id":"head01","type":"heading","level":2,"text":"제목"},
              {"id":"para01","type":"paragraph","text":"$text"},
              {"id":"tabl01","type":"table","columns":[{"id":"col01","align":"left"},{"id":"col02","align":"none"}],
               "rows":[{"id":"row01","cells":["좌","우"]},{"id":"row02","cells":["값",""]}]},
              {"id":"item01","type":"listItem","style":"bullet","depth":0,"text":"목록","checked":false}
            ]
        """.trimIndent()
        return Json.parseToJsonElement(blocks).jsonArray.map { it.jsonObject.editorBlock() }
    }

    private suspend fun templates(store: ClientStore): LibraryTemplate {
        val builtIn = store.libraryTemplates(slug).first { it.builtIn }
        assertEquals("global", builtIn.scope)
        assertTrue(store.libraryTemplate(slug, builtIn.id, builtIn.version).blocks.isNotEmpty())
        val draft = LibraryTemplate("", "서평", 0, false, "global", body("원문"))
        val original = store.saveLibraryTemplate(slug, draft, LibraryOperation())
        val revised = store.saveLibraryTemplate(slug, original.copy(blocks = body("수정")), LibraryOperation())
        assertEquals(original.version + 1, revised.version)
        assertFailsWith<ClientConflict> { store.libraryTemplate(slug, original.id, original.version) }
        assertFailsWith<ClientConflict> { store.saveLibraryTemplate(slug, original, LibraryOperation()) }
        val copy = revised.copy(id = "", version = 0, name = "독서 기록", scope = "space")
        val saved = store.saveLibraryTemplate(slug, copy, LibraryOperation())
        assertNotEquals(revised.id, saved.id)
        assertEquals(revised, store.libraryTemplate(slug, original.id))
        assertEquals(saved, store.libraryTemplate(slug, saved.id, saved.version))
        assertEquals("space", store.libraryTemplates(slug).single { it.id == saved.id }.scope)
        return saved
    }

    private suspend fun definitions(store: ClientStore): LibraryDefinition {
        val builtIn = store.libraryDefinitions(slug).first { it.builtIn }
        val copied = store.saveLibraryDefinition(slug, builtIn.duplicate(), LibraryOperation())
        assertNotEquals(builtIn.id, copied.id)
        assertTrue(store.libraryBoard(slug, copied.id).cards.isEmpty())
        val states = listOf("작성", "검토", "완료").map { LibraryState(UUID.randomUUID().toString(), it, "$it 단계") }
        val draft = LibraryDefinition(name = "출판", states = states, startStateId = states.first().id)
        val result = store.saveLibraryDefinition(slug, draft, LibraryOperation())
        assertEquals("작성", result.start?.name)
        assertEquals(result, store.libraryDefinitions(slug, true).single { it.id == result.id })
        return result
    }

    private suspend fun createArticle(store: ClientStore, template: LibraryTemplate, definition: LibraryDefinition): ClientDocument {
        val draft = LibraryCreation("", "", "books", template, definition)
        val operation = LibraryOperation()
        val id = store.createLibraryDocument(slug, draft, operation)
        assertEquals(id, store.createLibraryDocument(slug, draft, operation))
        val article = store.open(id)
        assertEquals("새 독서 기록", article.title)
        assertEquals("books/새-독서-기록", article.summary.path)
        assertEquals(listOf("heading", "paragraph", "table", "listItem"), article.blocks.map { it.type })
        assertEquals("수정", article.blocks[1].payload().required("text"))
        val cells = article.blocks[2].payload().getValue("rows").jsonArray.last().jsonObject.getValue("cells")
        assertEquals(Json.parseToJsonElement("""["값",""]"""), cells)
        assertNotEquals(template.blocks.first().id, article.blocks.first().id)
        assertEquals(definition.startStateId, store.libraryLink(slug, id)?.stateId)
        val second = store.createLibraryDocument(slug, draft.copy(lifecycle = null), LibraryOperation())
        assertEquals("${article.summary.path}-2", store.open(second).summary.path)
        assertNull(store.libraryLink(slug, second))
        store.saveLibraryTemplate(slug, template.copy(blocks = body("다음 판본")), LibraryOperation())
        assertFailsWith<ClientConflict> { store.createLibraryDocument(slug, draft, LibraryOperation()) }
        assertEquals(setOf(id, second), store.documents(slug).filter { it.path.startsWith("books/") }.map { it.id }.toSet())
        assertEquals(id, store.libraryBoard(slug, definition.id).cards.single().id)
        return article
    }

    private suspend fun reviseDefinition(store: ClientStore, base: LibraryDefinition, article: ClientDocument): LibraryDefinition {
        val (start, review, end) = base.states
        val states = listOf(start.copy(name = "초안", meaning = "작성 중"), end, review)
        val updated = store.saveLibraryDefinition(slug, base.copy(states = states, startStateId = review.id), LibraryOperation())
        assertEquals(states, store.libraryDefinition(slug, base.id).states)
        assertEquals(start.id, store.libraryLink(slug, article.id)?.stateId)
        assertFailsWith<ClientConflict> { store.saveLibraryDefinition(slug, base, LibraryOperation()) }
        val blank = LibraryCreation("", "", null, null, updated)
        val id = store.createLibraryDocument(slug, blank, LibraryOperation())
        assertEquals("제목 없는 문서", store.open(id).title)
        assertEquals(review.id, store.libraryLink(slug, id)?.stateId)
        return updated
    }

    private suspend fun moveAndRemove(store: ClientStore, base: LibraryDefinition, article: ClientDocument) {
        val request = LibraryRemoval(slug, base, base.startStateId)
        val before = store.libraryImpact(request)
        assertEquals(1, before.affectedCount)
        val card = store.libraryBoard(slug, base.id).cards.single { it.id == article.id }
        val target = LibraryTarget(base, base.startStateId)
        store.moveLibrary(card, target, LibraryOperation())
        assertFailsWith<ClientConflict> { store.moveLibrary(card, target, LibraryOperation()) }
        val destination = base.states[1].id
        assertFailsWith<ClientConflict> { store.removeLibraryState(request, before, destination, LibraryOperation()) }
        assertEquals(base, store.libraryDefinition(slug, base.id))
        val impact = store.libraryImpact(request)
        assertEquals(2, impact.affectedCount)
        assertTrue(impact.impactToken.isNotEmpty())
        val operation = LibraryOperation()
        val saved = store.removeLibraryState(request, impact, destination, operation)
        assertEquals(saved, store.removeLibraryState(request, impact, destination, operation))
        val board = store.libraryBoard(slug, base.id)
        assertEquals(saved, board.definition)
        assertEquals(destination, saved.startStateId)
        assertEquals(2, saved.states.size)
        assertEquals(2, board.cards.size)
        assertTrue(board.cards.all { it.stateId == destination })
    }

    private suspend fun reconnect(store: ClientStore, article: ClientDocument, previous: String) {
        val link = assertNotNull(store.libraryLink(slug, article.id))
        val definition = store.libraryDefinitions(slug, true).first { it.id != previous && !it.builtIn }
        val state = definition.states.last { it.id != definition.startStateId }
        store.attachLibrary(article, link, LibraryTarget(definition, state.id), LibraryOperation())
        assertEquals(state.id, store.libraryLink(slug, article.id)?.stateId)
        assertEquals(article.id, store.libraryBoard(slug, definition.id).cards.single().id)
        assertEquals(1, store.libraryBoard(slug, previous).cards.size)
    }
}
