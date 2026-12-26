package xyz.robinjoon.agentdocs.workspace.application.service

import org.springframework.transaction.annotation.Transactional
import xyz.robinjoon.agentdocs.workspace.application.model.DocumentRef
import xyz.robinjoon.agentdocs.workspace.application.model.InvalidRequestException
import xyz.robinjoon.agentdocs.workspace.application.model.OrdinaryDocument
import xyz.robinjoon.agentdocs.workspace.application.model.SearchHit
import xyz.robinjoon.agentdocs.workspace.application.model.SearchHitKind
import xyz.robinjoon.agentdocs.workspace.application.model.SearchRange
import xyz.robinjoon.agentdocs.workspace.application.port.input.SearchUseCase
import xyz.robinjoon.agentdocs.workspace.application.port.input.SpaceNotFoundException
import xyz.robinjoon.agentdocs.workspace.application.port.output.DocumentRepository
import xyz.robinjoon.agentdocs.workspace.application.port.output.OrdinaryDocumentCatalog
import xyz.robinjoon.agentdocs.workspace.application.port.output.SearchCatalog
import xyz.robinjoon.agentdocs.workspace.application.port.output.SpaceRepository
import xyz.robinjoon.agentdocs.workspace.domain.Access
import xyz.robinjoon.agentdocs.workspace.domain.document.Document
import xyz.robinjoon.agentdocs.workspace.domain.document.DocumentHeader
import xyz.robinjoon.agentdocs.workspace.domain.document.DocumentId
import xyz.robinjoon.agentdocs.workspace.domain.document.markdown.OrdinaryMarkdown
import xyz.robinjoon.agentdocs.workspace.domain.space.Space
import xyz.robinjoon.agentdocs.workspace.domain.space.SpaceSlug

// 단순 부분 문자열 검색이다. 한국어는 단순한 색인으로 단어 경계를 제대로 나누기 어려우므로, 지금은 텍스트의 어느
// 부분이든 맞으면 찾는 것이 의도한 동작이다.
@Transactional(readOnly = true)
class SearchService(
    private val catalog: SearchCatalog,
    private val documents: DocumentRepository,
    private val ordinary: OrdinaryDocumentCatalog,
    private val spaces: SpaceRepository,
) : SearchUseCase {
    override fun search(
        access: Access,
        term: String,
        range: SearchRange,
    ): List<SearchHit> {
        val needle = termOf(term)
        val scope = scopeOf(access, range.space, range.allSpaces).associateBy { it.id }
        if (scope.isEmpty()) return emptyList()
        val found = catalog.documents(scope.keys, needle, LIMIT, range.ordinary)
        val flows = documents.findByIds(found).associateBy { it.id }
        val readable = if (range.ordinary) ordinary.findAll(found - flows.keys).associateBy { it.head.id } else emptyMap()
        val documentHits =
            found.flatMap { id ->
                flows[id]?.let { hitsIn(it, scope.getValue(it.spaceId), needle) }
                    ?: readable[id]?.let { hitsIn(it, scope.getValue(it.head.spaceId), needle) }.orEmpty()
            }
        val comments = catalog.comments(scope.keys, needle, LIMIT)
        val commented = documents.findHeads(comments.map { it.documentId }.distinct()).associateBy { it.id }
        val commentHits =
            comments.mapNotNull { match ->
                val document = commented[match.documentId] ?: return@mapNotNull null
                val home = scope[document.spaceId] ?: return@mapNotNull null
                val ref = refOf(document.id, document.header)
                SearchHit(SearchHitKind.COMMENT, home, ref, null, match.threadId, snippet(match.body, needle))
            }
        return (documentHits + commentHits).take(LIMIT)
    }

    override fun titles(
        access: Access,
        term: String,
    ): List<Pair<Space, DocumentRef>> {
        val scope = visibleSpaces(access).associateBy { it.id }
        if (scope.isEmpty()) return emptyList()
        return documents.findHeads(catalog.titles(scope.keys, termOf(term), TITLE_LIMIT)).mapNotNull { document ->
            scope[document.spaceId]?.let { it to refOf(document.id, document.header) }
        }
    }

    private fun hitsIn(
        document: Document,
        space: Space,
        needle: String,
    ): List<SearchHit> {
        val ref = refOf(document.id, document.header)
        val blocks =
            document.blocks
                .filter { it.plainText().contains(needle, ignoreCase = true) }
                .take(BLOCKS_PER_DOCUMENT)
                .map { SearchHit(SearchHitKind.BLOCK, space, ref, it.id, null, snippet(it.plainText(), needle)) }
        return listOfNotNull(titleHit(ref, space, needle)) + blocks
    }

    // 일반 문서의 본문은 블록으로 나누지 않으므로 맞은 곳 하나만 보여 준다. 서식을 건너 이어진 글은 검색용 글에서만 맞는다.
    private fun hitsIn(
        document: OrdinaryDocument,
        space: Space,
        needle: String,
    ): List<SearchHit> {
        val ref = refOf(document.head.id, document.head.header)
        val title = titleHit(ref, space, needle)
        val body = OrdinaryMarkdown.withoutAnnotations(document.body)
        val matched = body.takeIf { it.contains(needle, ignoreCase = true) } ?: document.searchText.takeIf { title == null }
        return listOfNotNull(title, matched?.let { SearchHit(SearchHitKind.BLOCK, space, ref, null, null, snippet(it, needle)) })
    }

    private fun titleHit(
        document: DocumentRef,
        space: Space,
        needle: String,
    ): SearchHit? =
        document.title.takeIf { it.contains(needle, ignoreCase = true) }?.let {
            SearchHit(SearchHitKind.TITLE, space, document, null, null, it)
        }

    private fun scopeOf(
        access: Access,
        slug: SpaceSlug?,
        allSpaces: Boolean,
    ): List<Space> {
        if (slug != null) {
            if (allSpaces) {
                throw InvalidRequestException(
                    "space and allSpaces=true cannot be combined",
                    "Choose a space or set allSpaces=true",
                )
            }
            return listOf(spaces.findBySlug(slug)?.takeIf { access.sees(it.id) } ?: throw SpaceNotFoundException(slug))
        }
        val visible = visibleSpaces(access)
        if (!allSpaces && visible.size > 1) {
            throw InvalidRequestException(
                "Several spaces are available",
                "Specify space or set allSpaces=true to search all accessible spaces",
            )
        }
        return visible
    }

    private fun visibleSpaces(access: Access): List<Space> = spaces.findAll().filter { access.sees(it.id) }

    private fun termOf(term: String): String {
        val needle = term.trim()
        if (needle.length !in 1..MAX_TERM) throw InvalidRequestException("search for 1 to $MAX_TERM characters")
        return needle
    }

    // 처음 맞은 곳 앞뒤로 최대 40자씩을 한 줄로 보여 준다.
    private fun snippet(
        text: String,
        needle: String,
    ): String {
        val flat = text.replace(Regex("\\s+"), " ")
        val at = flat.indexOf(needle, ignoreCase = true).coerceAtLeast(0)
        val start = (at - SNIPPET_CONTEXT).coerceAtLeast(0)
        val end = (at + needle.length + SNIPPET_CONTEXT).coerceAtMost(flat.length)
        return (if (start > 0) "…" else "") + flat.substring(start, end) + (if (end < flat.length) "…" else "")
    }

    private fun refOf(
        id: DocumentId,
        header: DocumentHeader,
    ): DocumentRef = DocumentRef(id, header.path, header.title, header.type)

    private companion object {
        const val LIMIT = 50
        const val TITLE_LIMIT = 20
        const val BLOCKS_PER_DOCUMENT = 3
        const val MAX_TERM = 100
        const val SNIPPET_CONTEXT = 40
    }
}
