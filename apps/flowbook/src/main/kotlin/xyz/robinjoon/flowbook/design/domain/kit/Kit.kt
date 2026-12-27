package xyz.robinjoon.flowbook.design.domain.kit

import xyz.robinjoon.flowbook.design.domain.Entries
import xyz.robinjoon.flowbook.design.domain.Finding
import xyz.robinjoon.flowbook.design.domain.SpaceId
import xyz.robinjoon.flowbook.design.domain.Verdict
import xyz.robinjoon.flowbook.domain.AggregateRoot

/** 저장한 디자인 시스템을 되살릴 때 쓰는 값. */
data class KitSnapshot(
    val space: SpaceId,
    val draft: KitDesign,
    val revision: Int,
    val released: Int,
    val releasedRevision: Int,
)

/**
 * 스페이스마다 하나뿐이라 스페이스 ID로 구별한다. [revision]은 초안이 바뀔 때마다, [released]는 발행할 때마다 늘어난다.
 * [releasedRevision]은 마지막에 발행한 초안의 번호다.
 */
@AggregateRoot
class Kit private constructor(
    val space: SpaceId,
    val draft: KitDesign,
    val revision: Int,
    val released: Int,
    val releasedRevision: Int,
) {
    /** 마지막 발행 뒤에 초안이 바뀌었는지. */
    val draftChanged: Boolean get() = revision != releasedRevision

    /** 발행하려면 채워야 하는 조건. [unseen]은 선언했지만 모양에 드러나지 않는 것을 찾는다. */
    fun unpublishable(unseen: (KitDesign) -> List<Finding>): List<Finding> = draft.unpublishable() + unseen(draft)

    /** [inspectLooks]는 바뀐 초안의 모양과 토큰 값을 허용 목록으로 검사한다. HTML과 CSS를 해석하는 일은 도메인 밖에서 한다. */
    fun change(
        changes: List<KitChange>,
        inspectLooks: (KitDesign) -> List<Finding>,
    ): Verdict<Kit> {
        val tokens = Entries(draft.tokens.associateBy { it.name })
        val parts = Entries(draft.parts.associateBy { it.id })
        for (change in changes) {
            when (change) {
                is KitChange.PutToken -> tokens.put(change.token.name, change.token)
                is KitChange.RemoveToken -> tokens.remove(change.name)
                is KitChange.PutPart -> parts.put(change.part.id, change.part.copy(look = change.part.look ?: parts[change.part.id]?.look))
                is KitChange.RemovePart -> parts.remove(change.id)
            }
        }
        val next = KitDesign(tokens.current.values.toList(), parts.current.values.toList()).detached()
        val findings = (tokens.findings + parts.findings + next.errors()).ifEmpty { inspectLooks(next) }
        return when {
            findings.isNotEmpty() -> Verdict.Rejected(findings)
            next == draft -> Verdict.Accepted(this)
            else -> Verdict.Accepted(Kit(space, next, revision + 1, released, releasedRevision))
        }
    }

    /** 초안은 다음 수정의 출발점으로 남는다. 마지막 발행 뒤에 바뀐 것이 없으면 같은 내용의 버전을 또 만들지 않는다. */
    fun publish(unseen: (KitDesign) -> List<Finding>): Verdict<Publication> {
        if (released > 0 && !draftChanged) return Verdict.Accepted(Publication(this, Release(released, draft)))
        val missing = unpublishable(unseen)
        if (missing.isNotEmpty()) return Verdict.Rejected(missing)
        val version = released + 1
        return Verdict.Accepted(Publication(Kit(space, draft, revision, version, revision), Release(version, draft)))
    }

    companion object {
        fun start(space: SpaceId): Kit = Kit(space, KitDesign(), 0, 0, 0)

        /** 규칙이 바뀌어도 저장한 초안은 읽고 고칠 수 있어야 하므로 부품과 토큰을 구별할 수 있는지만 본다. */
        fun restore(stored: KitSnapshot): Kit {
            val draft = stored.draft
            require(minOf(stored.revision, stored.released, stored.releasedRevision) >= 0) { "Stored kit has a negative version." }
            require(draft.tokens.distinctBy { it.name }.size == draft.tokens.size) { "Stored kit repeats a token." }
            require(draft.parts.distinctBy { it.id }.size == draft.parts.size) { "Stored kit repeats a part." }
            return Kit(stored.space, draft.detached(), stored.revision, stored.released, stored.releasedRevision)
        }
    }
}
