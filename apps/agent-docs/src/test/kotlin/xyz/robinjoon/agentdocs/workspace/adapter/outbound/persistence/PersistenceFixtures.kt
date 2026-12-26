package xyz.robinjoon.agentdocs.workspace.adapter.outbound.persistence

import xyz.robinjoon.agentdocs.workspace.domain.Actor
import xyz.robinjoon.agentdocs.workspace.domain.AgentIdentity
import xyz.robinjoon.agentdocs.workspace.domain.SpaceId
import xyz.robinjoon.agentdocs.workspace.domain.document.Block
import xyz.robinjoon.agentdocs.workspace.domain.document.BlockId
import xyz.robinjoon.agentdocs.workspace.domain.document.ChangeSource
import xyz.robinjoon.agentdocs.workspace.domain.document.Document
import xyz.robinjoon.agentdocs.workspace.domain.document.DocumentHeader
import xyz.robinjoon.agentdocs.workspace.domain.document.DocumentId
import xyz.robinjoon.agentdocs.workspace.domain.document.DocumentPath
import xyz.robinjoon.agentdocs.workspace.domain.document.DocumentProperties
import xyz.robinjoon.agentdocs.workspace.domain.document.FlowDesignBlock
import xyz.robinjoon.agentdocs.workspace.domain.document.history.ChangeOrigin
import xyz.robinjoon.agentdocs.workspace.domain.document.history.Revision
import xyz.robinjoon.agentdocs.workspace.domain.document.history.RevisionChange
import xyz.robinjoon.agentdocs.workspace.domain.space.Space
import xyz.robinjoon.agentdocs.workspace.domain.space.SpaceProfile
import xyz.robinjoon.agentdocs.workspace.domain.space.SpaceSlug
import java.time.Instant
import java.util.UUID

// Values for persistence adapter tests. Times have microsecond precision, which both databases keep exactly.
object PersistenceFixtures {
    val at: Instant = Instant.parse("2026-10-18T09:00:00.123456Z")
    val person = Actor.human(UUID.fromString("11111111-1111-4111-8111-111111111111"), "robin")
    val agent = Actor.agent(person.userId, "robin", AgentIdentity(UUID.fromString("22222222-2222-4222-8222-222222222222"), "Claude Code"))

    fun space(slug: String): Space = Space.create(SpaceId(UUID.randomUUID()), SpaceSlug(slug), SpaceProfile.of(slug, "", emptyList()), at)

    // 모든 화면 흐름 문서의 첫 블록이다.
    val settings = FlowDesignBlock.parse(BlockId("config"), """{"kind":"settings","id":"config","modelVersion":4,"nextScreen":100}""")

    // 이름이 text인 화면이다. 모델 ID와 화면 기호는 블록 ID를 따른다.
    fun screen(
        id: String,
        text: String,
    ): FlowDesignBlock = FlowDesignBlock.parse(BlockId(id), """{"kind":"screen","id":"$id","code":"M-$id","name":"$text","frame":"note"}""")

    fun flow(vararg screens: Block): List<Block> = listOf(settings) + screens

    // 설정 블록 뒤에 이 화면들이 있는 문서다.
    fun document(
        space: SpaceId,
        path: String,
        screens: List<Block> = listOf(screen("page01", "Page")),
    ): Document =
        Document.create(
            DocumentId(UUID.randomUUID()),
            DocumentHeader(space, DocumentPath(path), "Title of $path", DocumentProperties.initial),
            listOf(settings) + screens,
            at,
        )

    fun revisionOf(
        document: Document,
        actor: Actor = person,
        changed: List<BlockId> = document.blocks.map { it.id },
    ): Revision =
        Revision.of(document, RevisionChange.of(ChangeOrigin(actor, ChangeSource.WEB), "블록 수정", changed, document.lifecycle.updatedAt))
}
