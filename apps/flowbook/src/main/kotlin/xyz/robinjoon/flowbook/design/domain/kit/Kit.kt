package xyz.robinjoon.flowbook.design.domain.kit

import xyz.robinjoon.flowbook.design.domain.Entries
import xyz.robinjoon.flowbook.design.domain.PartCatalog
import xyz.robinjoon.flowbook.design.domain.SpaceId
import xyz.robinjoon.flowbook.design.domain.Verdict
import xyz.robinjoon.flowbook.design.domain.snapshot
import xyz.robinjoon.flowbook.domain.AggregateRoot

data class Release(
    val version: Int,
    val design: KitDesign,
)

/** 스페이스마다 하나뿐이라 스페이스 ID로 구별한다. */
@AggregateRoot
class Kit private constructor(
    val space: SpaceId,
    val draft: KitDesign,
    val releases: List<Release>,
) {
    fun change(changes: List<KitChange>): Verdict<Kit> {
        val tokens = Entries(draft.tokens.associateBy { it.name })
        val parts = Entries(draft.parts.associateBy { it.id })
        for (change in changes) {
            when (change) {
                is KitChange.AddToken -> tokens.add(change.token.name, change.token)
                is KitChange.ReplaceToken -> tokens.replace(change.token.name, change.token)
                is KitChange.RemoveToken -> tokens.remove(change.name)
                is KitChange.AddPart -> parts.add(change.part.id, change.part)
                is KitChange.ReplacePart -> parts.replace(change.part.id, change.part)
                is KitChange.RemovePart -> parts.remove(change.id)
            }
        }
        val next = KitDesign(tokens.current.values.toList(), parts.current.values.toList()).detached()
        val findings = tokens.findings + parts.findings + next.errors()
        return if (findings.isEmpty()) Verdict.Accepted(Kit(space, next, releases)) else Verdict.Rejected(findings)
    }

    /** 초안은 다음 수정의 출발점으로 남는다. */
    fun publish(): Verdict<Kit> {
        val missing = draft.unpublishable()
        if (missing.isNotEmpty()) return Verdict.Rejected(missing)
        return Verdict.Accepted(Kit(space, draft, (releases + Release(releases.size + 1, draft)).snapshot()))
    }

    fun release(version: Int): Release? = releases.getOrNull(version - 1)

    /** 흐름이 [Kit]을 참조하지 않고 화면을 검사할 수 있게 발행한 버전 하나를 옮긴다. */
    fun catalog(version: Int): PartCatalog? =
        release(version)?.let {
            PartCatalog(
                space,
                version,
                it.design.parts
                    .map(Part::spec)
                    .snapshot(),
            )
        }

    companion object {
        fun start(space: SpaceId): Kit = Kit(space, KitDesign(), emptyList())

        /** 발행 조건은 다시 보지 않는다. 조건이 나중에 늘어도 이미 발행한 버전은 계속 읽을 수 있어야 한다. */
        fun restore(
            space: SpaceId,
            draft: KitDesign,
            releases: List<Release>,
        ): Kit {
            require(releases.map { it.version } == (1..releases.size).toList()) { "Release versions must count up from 1." }
            require((releases.map { it.design } + draft).all { it.errors().isEmpty() }) { "Stored kit has invalid or duplicate IDs." }
            return Kit(space, draft.detached(), releases.map { it.copy(design = it.design.detached()) }.snapshot())
        }
    }
}
