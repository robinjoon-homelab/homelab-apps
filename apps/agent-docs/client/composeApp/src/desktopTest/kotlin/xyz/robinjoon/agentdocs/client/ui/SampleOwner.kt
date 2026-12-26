package xyz.robinjoon.agentdocs.client.ui

import agent_docs_client.composeapp.generated.resources.Res
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import xyz.robinjoon.agentdocs.client.ClientBlockDiff
import xyz.robinjoon.agentdocs.client.ClientDiff
import xyz.robinjoon.agentdocs.client.ClientNotification
import xyz.robinjoon.agentdocs.client.ClientRevision
import xyz.robinjoon.agentdocs.client.ClientStore
import xyz.robinjoon.agentdocs.client.FlowDocument
import xyz.robinjoon.agentdocs.client.editor.flow.FlowScope
import xyz.robinjoon.agentdocs.client.editor.flow.addElement
import xyz.robinjoon.agentdocs.client.editor.flow.design
import xyz.robinjoon.agentdocs.client.editor.flow.flowFrames
import xyz.robinjoon.agentdocs.client.editor.flow.flowId
import xyz.robinjoon.agentdocs.client.editor.flow.newFlow
import xyz.robinjoon.agentdocs.client.ui.features.FlowSession

/**
 * A signed-in owner with made-up flow documents, so the shell draws what the web shows a logged-in owner. Calls only
 * a server can answer fail quietly; nothing reaches a network, the keychain or the user's session file.
 */
class SampleOwner(
    private val base: ClientStore = FakeSessionStore(saved = "sample-owner").apply {
        ownerAccount = true
        documents = listOf(summary("guides", "샘플 흐름"), summary("guides/login", "로그인 흐름"), summary("plans/search", "검색 흐름"))
    }.store,
) : ClientStore by base {
    override suspend fun recent() = base.documents("team")
    override suspend fun favorites() = base.documents("team").take(1)
    override suspend fun revisions(id: String, actor: String?, from: String?, to: String?) =
        listOf(2L to "화면 이름 변경", 1L to "문서 생성").map { (revision, summary) ->
            ClientRevision(revision, "sample-editor", summary, "2026-12-19T00:00:00Z", source = "web")
        }
    override suspend fun open(id: String) = snapshot(id, 2)
    override suspend fun snapshot(id: String, revision: Long) = document(listOf(screenBlock("a", "로그인 $revision")), revision)
    override suspend fun diff(id: String, from: Long, to: Long?) = ClientDiff(from, to ?: 2, "-로그인 1\n+로그인 2",
        listOf(ClientBlockDiff("a", "modified", screenBlock("a", "로그인 1"), screenBlock("a", "로그인 2"))))

    // Made-up notifications so the inbox draws its rows; no person or document here exists.
    override suspend fun inbox(unreadOnly: Boolean): List<ClientNotification> = listOf(
        ClientNotification(
            "n1", "d1", "t1", "team", "샘플 흐름", "sample-reviewer", "@sample-owner 이 화면의 기준을 확인해 주세요.",
            "2026-12-20T00:00:00Z", read = false, kind = "mention", actorLogin = "sample-reviewer",
        ),
        ClientNotification(
            "n2", "d2", "t2", "team", "", "Claude", "검토 의견을 반영해 화면을 고쳤습니다.",
            "2026-12-19T00:00:00Z", read = false, kind = "reply", actorAgent = "Claude", actorLogin = "sample-owner",
        ),
        ClientNotification(
            "n3", "d3", null, "team", "검색 흐름", "sample-editor", "담당 문서에 남긴 새 댓글입니다.",
            "2026-12-01T00:00:00Z", read = true, kind = "assigned_comment", actorLogin = "sample-editor",
        ),
    ).filter { !unreadOnly || !it.read }
}

/** An open flow document with one button, as the flow screen shows it once the server answered. */
internal fun sampleFlow(state: AppState, scope: CoroutineScope): FlowSession {
    fun resource(name: String) = runBlocking { Json.parseToJsonElement(Res.readBytes("files/$name.json").decodeToString()).jsonObject }
    val first = newFlow("phone", "M")
    val screen = FlowScope(first.last().design.flowId)
    val (blocks, _) = screen.addElement(first, "wa-button", JsonObject(emptyMap()), flowFrames.getValue("phone"), 40)
    val document = FlowDocument("d1", "team", "guides", "샘플 흐름", "edit", 1, blocks, "in_review", revision = 1, tags = listOf("샘플"))
    return FlowSession(state, document, resource("FlowWireTemplates"), scope, false, catalogs = resource("FlowTokens"))
}
