package xyz.robinjoon.agentdocs.client

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlin.time.Clock
import kotlin.uuid.Uuid

@Serializable
internal class LocalWorkspace(
    val format: Int,
    private val spaces: MutableList<ClientSpace>,
    private val records: MutableMap<String, MutableList<ClientDocument>>,
    private val trash: MutableMap<String, String> = mutableMapOf(),
    private val discussions: MutableMap<String, MutableList<ClientThread>> = mutableMapOf(),
    private val viewed: MutableList<String> = mutableListOf(),
    private val stars: MutableList<String> = mutableListOf(),
    private val descriptions: MutableMap<String, String> = mutableMapOf(),
) : ClientWorkspace {
    override suspend fun home() = spaces.map { space ->
        val live = records.values.map { it.last() }.filter { it.summary.space == space.slug && it.id !in trash }
        space.copy(
            description = descriptions[space.slug].orEmpty(),
            documentCount = live.size,
            lastActivityAt = live.maxOfOrNull { it.updatedAt },
        )
    }

    override suspend fun createSpace(name: String, slug: String, description: String): ClientSpace {
        require(slug.matches(Regex("[a-z0-9]([a-z0-9-]{0,48}[a-z0-9])?"))) { "스페이스 주소를 확인하세요." }
        require(spaces.none { it.slug == slug }) { "사용 중인 스페이스 주소입니다." }
        require(name.isNotBlank() && name.length <= 100 && description.length <= 500) { "이름과 설명을 확인하세요." }
        descriptions[slug] = description
        return ClientSpace(slug, name, "owner").also { spaces.add(it) }
    }

    override suspend fun documents(space: String, trashed: Boolean): List<ClientSummary> =
        records.values.map {
            val doc = it.last()
            doc.summary.copy(
                status = doc.status, tags = doc.tags, assignee = doc.assignee,
                revision = doc.revision, version = doc.version, updatedBy = doc.updatedBy,
            )
        }
            .filter { it.space == space && (it.id in trash) == trashed }
            .map { it.copy(updatedAt = trash[it.id] ?: it.updatedAt) }
            .sortedByDescending { it.updatedAt }

    override suspend fun open(id: String): ClientDocument {
        check(id !in trash) { "휴지통에 있는 문서입니다." }
        return records[id]?.lastOrNull() ?: error("문서를 찾을 수 없습니다.")
    }

    override suspend fun create(space: String, path: String, title: String): ClientDocument {
        require(spaces.any { it.slug == space }) { "스페이스가 없습니다." }
        val summary = ClientSummary(newId(), space, path, title, updatedAt = now())
        validate(summary)
        ensureParents(summary, false)
        val document = ClientDocument(summary, 1, 1, "owner", emptyList(), updatedAt = summary.updatedAt, updatedBy = AUTHOR)
        records[document.id] = mutableListOf(document)
        return document
    }

    private fun validate(summary: ClientSummary) {
        val segments = summary.path.split('/')
        require(summary.path.length <= 300 && segments.size <= 10 && segments.all { it.matches(SEGMENT) }) {
            "문서 경로를 확인하세요."
        }
        require(summary.title.isNotBlank() && summary.title.trim() == summary.title &&
            summary.title.length <= 200 && '\n' !in summary.title) { "제목은 한 줄, 1~200자로 입력하세요." }
        val taken = records.values.map { it.last().summary }.any {
            it.id != summary.id && it.id !in trash && it.space == summary.space && it.path == summary.path
        }
        require(!taken) { "같은 경로에 다른 문서가 있습니다." }
    }

    override suspend fun save(document: ClientDocument): ClientDocument {
        val previous = open(document.id)
        if (previous.version != document.version) throw ClientConflict()
        require(previous.canEdit && previous.summary.space == document.summary.space) { "편집 권한과 스페이스를 확인하세요." }
        require(document.status in listOf("draft", "in_review", "confirmed", "archived")) { "문서 상태를 확인하세요." }
        val summary = previous.summary.copy(path = document.summary.path, title = document.title)
        validate(summary)
        if (summary.path != previous.summary.path) moveChildren(previous.summary, summary)
        val tags = document.tags.map(String::trim).distinct()
        require(tags.size <= 20 && tags.all { it.matches(TAG) }) { "태그는 각각 1~40자, 최대 20개까지 입력하세요." }
        val draft = previous.copy(summary = summary, blocks = document.blocks, status = document.status, tags = tags, assignee = document.assignee)
        if (draft == previous) return previous
        return append(draft)
    }

    private fun append(draft: ClientDocument): ClientDocument {
        val previous = records.getValue(draft.id).last()
        val time = now()
        val saved = draft.copy(
            version = previous.version + 1,
            revision = previous.revision + 1,
            summary = draft.summary.copy(updatedAt = time),
            updatedAt = time,
            updatedBy = AUTHOR,
        )
        records.getValue(saved.id).add(saved)
        return saved
    }

    override suspend fun finalizeDocument(document: ClientDocument) = Unit

    private fun children(root: ClientSummary) = records.values.map { it.last() }.filter {
        it.summary.space == root.space && it.summary.path.startsWith(root.path + "/")
    }

    private suspend fun ensureParents(summary: ClientSummary, restore: Boolean) {
        val parents = generateSequence(summary.path) { it.substringBeforeLast('/', "").ifEmpty { null } }.drop(1)
        for (path in parents.toList().asReversed()) {
            val candidates = records.values.map { it.last() }.filter { it.summary.space == summary.space && it.summary.path == path }
            if (candidates.any { it.id !in trash }) continue
            val existing = candidates.maxByOrNull { trash.getValue(it.id) }
            if (restore && existing != null) revive(existing) else create(summary.space, path, path.substringAfterLast('/'))
        }
    }

    private suspend fun moveChildren(from: ClientSummary, to: ClientSummary) {
        require(!to.path.startsWith(from.path + "/")) { "자기 하위 경로로 이동할 수 없습니다." }
        ensureParents(to, false)
        for (item in children(from).filterNot { it.id in trash }) {
            val target = item.summary.copy(path = to.path + item.summary.path.removePrefix(from.path))
            validate(target)
            append(item.copy(summary = target))
        }
    }

    override suspend fun trash(id: String) {
        val root = open(id)
        val deleted = now()
        for (item in children(root.summary).filterNot { it.id in trash } + root) {
            trash[item.id] = deleted
            append(item)
        }
    }

    override suspend fun untrash(id: String) {
        val deleted = trash[id] ?: error("휴지통에서 찾을 수 없습니다.")
        val root = records.getValue(id).last()
        ensureParents(root.summary, true)
        for (item in children(root.summary).filter { trash[it.id] == deleted } + root) revive(item)
    }

    private fun revive(document: ClientDocument) {
        validate(document.summary)
        trash.remove(document.id)
        append(document)
    }

    override suspend fun destroy(id: String) {
        require(id in trash) { "휴지통의 문서만 영구 삭제할 수 있습니다." }
        val root = records.getValue(id).last()
        for (item in children(root.summary).filter { it.id in trash } + root) {
            trash.remove(item.id)
            records.remove(item.id)
            discussions.remove(item.id)
            viewed.remove(item.id)
            stars.remove(item.id)
        }
    }

    override suspend fun history(id: String): List<ClientRevision> {
        open(id)
        return records.getValue(id).asReversed().map { ClientRevision(it.revision, it.updatedBy, it.title, it.updatedAt) }
    }

    override suspend fun snapshot(id: String, revision: Long): ClientDocument {
        open(id)
        return records.getValue(id).find { it.revision == revision }?.copy(permission = "read") ?: error("이력이 없습니다.")
    }

    override suspend fun restore(document: ClientDocument, revision: Long): ClientDocument {
        val current = open(document.id)
        if (current.version != document.version) throw ClientConflict()
        val snapshot = snapshot(document.id, revision)
        return append(current.copy(
            summary = current.summary.copy(title = snapshot.title),
            blocks = snapshot.blocks,
            tags = snapshot.tags,
            assignee = snapshot.assignee,
            status = snapshot.status,
        ))
    }

    override suspend fun recent() = navigation(viewed)
    override suspend fun favorites() = navigation(stars)
    override suspend fun isFavorite(id: String) = id !in trash && id in stars

    private fun navigation(ids: List<String>) = ids.filterNot { it in trash }.map { records.getValue(it).last().summary }

    override suspend fun recordView(id: String) {
        open(id)
        viewed.remove(id)
        viewed.add(0, id)
    }

    override suspend fun favorite(id: String, enabled: Boolean) {
        open(id)
        stars.remove(id)
        if (enabled) stars.add(0, id)
    }

    override suspend fun threads(id: String): List<ClientThread> {
        open(id)
        return discussions[id].orEmpty()
    }

    override suspend fun comment(id: String, body: String, blockId: String?) {
        val document = open(id)
        val quote = blockId?.let { target ->
            document.blocks.find { it.id == target }?.payload()?.searchText()?.take(200) ?: error("저장된 블록을 선택하세요.")
        }
        val thread = ClientThread(
            newId(), listOf(comment(body)), "open", blockId, quote, id,
            anchor = ClientAnchor(if (blockId == null) "document" else "block", blockId, quote),
        )
        discussions.getOrPut(id) { mutableListOf() }.add(thread)
    }

    private fun comment(body: String): ClientComment {
        return ClientComment(AUTHOR, commentText(body), newId(), now())
    }

    private fun commentText(body: String): String {
        require(body.trim().length in 1..10_000) { "댓글은 1~10,000자로 입력하세요." }
        return body.trim()
    }

    private fun update(matches: (ClientThread) -> Boolean, change: (ClientThread) -> ClientThread) {
        for ((id, threads) in discussions) {
            if (id in trash) continue
            val index = threads.indexOfFirst(matches)
            if (index < 0) continue
            threads[index] = change(threads[index])
            return
        }
        error("댓글을 찾을 수 없습니다.")
    }

    override suspend fun reply(threadId: String, body: String) =
        update({ it.id == threadId }) { it.copy(comments = it.comments + comment(body), status = "open") }

    override suspend fun resolve(threadId: String, resolved: Boolean) =
        update({ it.id == threadId }) { it.copy(status = if (resolved) "resolved" else "open") }

    override suspend fun editComment(commentId: String, body: String) {
        changeComment(commentId, commentText(body))
    }

    override suspend fun deleteComment(commentId: String) = changeComment(commentId, "")

    private fun changeComment(id: String, body: String) =
        update({ thread -> thread.comments.any { it.id == id && it.body.isNotEmpty() } }) { thread ->
            thread.copy(comments = thread.comments.map { if (it.id == id) it.copy(body = body, deleted = body.isEmpty(), editedAt = now()) else it })
        }

    override suspend fun search(query: String, space: String?): List<ClientSummary> {
        if (query.isBlank()) return emptyList()
        return records.values.map { it.last() }
            .filter { it.id !in trash && (space == null || space == it.summary.space) }
            .flatMap { hits(it, query.trim()) }
    }

    private fun hits(document: ClientDocument, query: String): List<ClientSummary> = buildList {
        val summary = document.summary
        if (summary.title.contains(query, true) || summary.path.contains(query, true)) add(summary)
        for (block in document.blocks) {
            val snippet = block.payload().searchText()
            if (snippet.contains(query, true)) add(summary.copy(kind = "block", blockId = block.id, snippet = snippet))
        }
        for (thread in discussions[document.id].orEmpty()) {
            val found = thread.comments.find { it.body.contains(query, true) } ?: continue
            add(summary.copy(kind = "comment", blockId = thread.blockId, threadId = thread.id, snippet = found.body))
        }
    }

    override suspend fun inbox(unreadOnly: Boolean) = emptyList<ClientNotification>()
    override suspend fun markRead(id: String) = Unit
    override suspend fun markAllRead() = Unit

    companion object {
        private val SEGMENT = Regex("""[\p{L}\p{N}._-]{1,80}""")
        private val TAG = Regex("""[^\s,\[\]"]{1,40}""")
        private const val AUTHOR = "나"
        private fun newId() = Uuid.random().toString()
        private fun now() = Clock.System.now().toString()

        suspend fun sample(): LocalWorkspace {
            val local = LocalWorkspace(1, mutableListOf(ClientSpace("local", "내 문서", "owner")), mutableMapOf())
            val welcome = local.create("local", "시작하기", "Agent Docs 시작하기")
            val text = buildJsonObject {
                put("id", "welcome001")
                put("type", "paragraph")
                put("text", "이 문서는 이 기기에만 저장됩니다. 문장을 고치거나 새 문서를 만들어 보세요.")
            }
            local.save(welcome.copy(blocks = listOf(text.editorBlock())))
            return local
        }
    }
}

private fun JsonElement.searchText(): String = when (this) {
    is JsonPrimitive -> if (isString) content else ""
    is JsonArray -> joinToString(" ") { it.searchText() }
    is JsonObject -> filterKeys { it !in setOf("id", "type", "hash", "assetId") }.values.joinToString(" ") { it.searchText() }
}
