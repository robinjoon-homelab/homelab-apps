package xyz.robinjoon.agentdocs.client

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.*
import io.ktor.client.request.HttpRequestData
import io.ktor.http.*
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.*
import kotlin.test.*

class LibraryTest {
    private val template = """{"id":"tpl","name":"회의록","builtIn":false,"scope":"space","version":4}"""
    private val body = """{"type":"paragraph","id":"abcd","text":"회의 안건"}"""
    private val full = template.dropLast(1) + ""","blocks":[$body]}"""
    private val states = """[{"id":"a","name":"초안","meaning":"작성 중"},{"id":"b","name":"발행","meaning":"완료"}]"""
    private val definition = """{"id":"life","name":"출판","version":2,"builtIn":false,"startStateId":"a","states":$states}"""
    private val path = "/api/spaces/demo"
    private val links = "/api/documents/doc/lifecycle"

    private suspend fun withStore(
        response: MockRequestHandler,
        verify: suspend ClientStore.() -> Unit,
    ) {
        val engine = MockEngine { request ->
            if (request.url.encodedPath == "/api/me") {
                respond("""{"login":"sample","owner":false}""", headers = headersOf("Set-Cookie", "XSRF-TOKEN=mock"))
            } else response(request)
        }
        val vault = MemorySessionVault(SavedSession("https://docs.example", "sample").encode())
        val store = Store("unused", HttpClient(engine), vault)
        try {
            assertEquals(SessionRestore.RESTORED, store.restoreSession())
            store.verify()
        } finally {
            store.close()
        }
    }

    private suspend fun HttpRequestData.json() = Json.parseToJsonElement(body.toByteArray().decodeToString()).jsonObject

    @Test
    fun versionedTemplateAndCopy() = runTest {
        withStore({ req ->
            when (req.method to req.url.fullPath) {
                HttpMethod.Get to "$path/templates" -> respond("[$template]")
                HttpMethod.Get to "$path/templates/tpl?version=4" -> respond(full)
                HttpMethod.Put to "$path/templates" -> {
                    val input = req.json()
                    val original = input.value("id") == "tpl"
                    val valid = input.value("baseVersion") == (if (original) "4" else null) &&
                        input["blocks"] == Json.parseToJsonElement("[$body]") && input.required("opId").isNotBlank()
                    if (valid) respond(if (original) full else full.replace("tpl", "copy"))
                    else respond("", HttpStatusCode.BadRequest)
                }
                else -> respond("", HttpStatusCode.NotFound)
            }
        }) {
            val item = libraryTemplates("demo").single()
            val loaded = libraryTemplate("demo", item.id, item.version)
            assertEquals("회의 안건", loaded.blocks.single().payload().value("text"))
            assertEquals(loaded, saveLibraryTemplate("demo", loaded, LibraryOperation()))
            val copy = loaded.copy(id = "", name = "회의록 사본")
            assertEquals("copy", saveLibraryTemplate("demo", copy, LibraryOperation()).id)
            assertFailsWith<IllegalArgumentException> {
                saveLibraryTemplate("demo", loaded.copy(builtIn = true), LibraryOperation())
            }
        }
    }

    @Test
    fun documentSelectionAndRetry() = runTest {
        val keys = mutableSetOf<String>()
        withStore({ req ->
            val input = req.json()
            keys.add(input.required("opId"))
            val valid = req.method == HttpMethod.Post && req.url.fullPath == "$path/documents" &&
                input["template"] == Json.parseToJsonElement("""{"id":"tpl","version":4}""") &&
                input["lifecycle"] == Json.parseToJsonElement("""{"definitionId":"life","version":2}""") &&
                input.value("parentPath") == "guides" && "path" !in input && "blocks" !in input
            if (valid) respond("""{"id":"doc"}""") else respond("", HttpStatusCode.Conflict)
        }) {
            val item = LibraryTemplate("tpl", "회의록", 4, false)
            val life = LibraryDefinition(id = "life", version = 2)
            val draft = LibraryCreation("", "", "guides/", item, life)
            val op = LibraryOperation()
            assertEquals("doc", createLibraryDocument("demo", draft, op))
            assertEquals("doc", createLibraryDocument("demo", draft, op))
            assertEquals(1, keys.size)
            assertFailsWith<ClientConflict> { createLibraryDocument("demo", draft.copy(template = item.copy(version = 3)), op) }
            assertEquals(2, keys.size)
            assertFailsWith<IllegalArgumentException> { draft.copy(path = "invalid path").payload() }
            assertFailsWith<IllegalArgumentException> { draft.copy(path = "good").payload() }
            val flow = draft.copy(path = " / guides /day", title = "새 화면", flow = LibraryFlow("desktop", "M")).payload()
            assertEquals("guides/day", flow.required("path"))
            assertFalse("lifecycle" in flow || "template" in flow || "parentPath" in flow)
            assertEquals("M-01", flow.getValue("blocks").jsonArray.last().jsonObject.getValue("design").jsonObject.required("code"))
        }
    }

    @Test
    fun definitionsAndRemoval() = runTest {
        val removal = "$path/lifecycles/life/states/a/removal"
        withStore({ req ->
            when (req.method to req.url.fullPath) {
                HttpMethod.Get to "$path/lifecycles?attachable=true" -> respond("[$definition]")
                HttpMethod.Put to "$path/lifecycles" -> {
                    if (req.json().value("baseVersion") == "2") respond(definition) else respond("", HttpStatusCode.Conflict)
                }
                HttpMethod.Get to "$removal?version=2" -> respond("""{"affectedCount":3,"impactToken":"confirmed"}""")
                HttpMethod.Post to removal -> {
                    val input = req.json()
                    val valid = input.value("destinationId") == "b" && input.value("impactToken") == "confirmed" &&
                        input.value("expectedAffectedCount") == "3" && input.value("version") == "2"
                    if (valid) respond("""{"definition":${definition.replace("\"version\":2", "\"version\":3")}}""")
                    else respond("", HttpStatusCode.Conflict)
                }
                else -> respond("", HttpStatusCode.NotFound)
            }
        }) {
            val base = libraryDefinitions("demo", true).single()
            val copy = base.duplicate()
            assertTrue(copy.id.isEmpty())
            assertEquals("초안", copy.start?.name)
            assertNotEquals(base.startStateId, copy.startStateId)
            assertEquals(base, saveLibraryDefinition("demo", base, LibraryOperation()))
            assertFailsWith<ClientConflict> { saveLibraryDefinition("demo", base.copy(version = 1), LibraryOperation()) }
            val request = LibraryRemoval("demo", base, "a")
            val impact = libraryImpact(request)
            assertEquals(3, impact.affectedCount)
            val op = LibraryOperation()
            assertFailsWith<IllegalArgumentException> { removeLibraryState(request, impact, null, op) }
            assertFailsWith<ClientConflict> { removeLibraryState(request, impact.copy(impactToken = "old"), "b", op) }
            assertEquals(3L, removeLibraryState(request, impact, "b", op).version)
        }
    }

    @Test
    fun attachMoveAndConflict() = runTest {
        val card = """{"id":"doc","title":"원고","stateId":"a","version":5,"editable":true}"""
        withStore({ req ->
            when (req.method to req.url.fullPath) {
                HttpMethod.Get to "$path/lifecycles/life/board" -> respond("""{"definition":$definition,"cards":[$card]}""")
                HttpMethod.Get to links -> respond("""{"definitionId":"life","version":5,"stateId":"a"}""")
                HttpMethod.Get to "$path/lifecycles/life" -> respond(definition)
                HttpMethod.Put to links -> {
                    val input = req.json()
                    if (input.value("documentVersion") == "8" && input.value("expectedVersion") == "5" &&
                        input.value("definitionVersion") == "2" && input.value("stateId") == "b") respond("", HttpStatusCode.NoContent)
                    else respond("", HttpStatusCode.Conflict)
                }
                HttpMethod.Post to "$links/move" -> {
                    val input = req.json()
                    if (input.value("expectedStateId") == "a" && input.value("version") == "5" &&
                        input.value("destinationId") == "b" && input.value("definitionVersion") == "2") respond("", HttpStatusCode.NoContent)
                    else respond("", HttpStatusCode.Conflict)
                }
                else -> respond("", HttpStatusCode.Forbidden)
            }
        }) {
            val board = libraryBoard("demo", "life")
            val current = libraryLink("demo", "doc")
            assertEquals(board.definition, current?.definition)
            val target = LibraryTarget(board.definition, "b")
            val doc = ClientDocument(ClientSummary("doc", "demo", "page", "원고"), 8, 1, "edit", emptyList())
            attachLibrary(doc, current, target, LibraryOperation())
            assertFailsWith<ClientConflict> { attachLibrary(doc.copy(version = 7), current, target, LibraryOperation()) }
            val article = board.cards.single()
            moveLibrary(article, target, LibraryOperation())
            assertFailsWith<ClientConflict> { moveLibrary(article.copy(version = 1), target, LibraryOperation()) }
            assertFailsWith<IllegalArgumentException> { moveLibrary(article.copy(editable = false), target, LibraryOperation()) }
            assertFailsWith<IllegalStateException> { libraryBoard("demo", "private") }
        }
    }
}
