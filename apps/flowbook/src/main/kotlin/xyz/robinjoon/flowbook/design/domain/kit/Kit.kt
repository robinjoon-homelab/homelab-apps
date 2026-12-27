package xyz.robinjoon.flowbook.design.domain.kit

import xyz.robinjoon.flowbook.design.domain.Entries
import xyz.robinjoon.flowbook.design.domain.SpaceId
import xyz.robinjoon.flowbook.design.domain.Verdict
import xyz.robinjoon.flowbook.domain.AggregateRoot

/** 스페이스마다 하나뿐이라 스페이스 ID로 구별한다. [revision]은 초안을 고칠 때마다, [released]는 발행할 때마다 늘어난다. */
@AggregateRoot
class Kit private constructor(
    val space: SpaceId,
    val draft: KitDesign,
    val revision: Int,
    val released: Int,
) {
    /** 발행하려면 채워야 하는 조건. */
    val unpublishable get() = draft.unpublishable()

    fun change(changes: List<KitChange>): Verdict<Kit> {
        val tokens = Entries(draft.tokens.associateBy { it.name })
        val parts = Entries(draft.parts.associateBy { it.id })
        for (change in changes) {
            when (change) {
                is KitChange.PutToken -> tokens.put(change.token.name, change.token)
                is KitChange.RemoveToken -> tokens.remove(change.name)
                is KitChange.PutPart -> parts.put(change.part.id, change.part)
                is KitChange.RemovePart -> parts.remove(change.id)
            }
        }
        val next = KitDesign(tokens.current.values.toList(), parts.current.values.toList()).detached()
        val findings = tokens.findings + parts.findings + next.errors()
        return if (findings.isEmpty()) Verdict.Accepted(Kit(space, next, revision + 1, released)) else Verdict.Rejected(findings)
    }

    /** 초안은 다음 수정의 출발점으로 남는다. */
    fun publish(): Verdict<Publication> {
        val missing = unpublishable
        if (missing.isNotEmpty()) return Verdict.Rejected(missing)
        val version = released + 1
        return Verdict.Accepted(Publication(Kit(space, draft, revision, version), Release(version, draft)))
    }

    companion object {
        fun start(space: SpaceId): Kit = Kit(space, KitDesign(), 0, 0)

        /** 규칙이 바뀌어도 저장한 초안은 읽고 고칠 수 있어야 하므로 부품과 토큰을 구별할 수 있는지만 본다. */
        fun restore(
            space: SpaceId,
            draft: KitDesign,
            revision: Int,
            released: Int,
        ): Kit {
            require(revision >= 0 && released >= 0) { "Stored kit has a negative version." }
            require(draft.tokens.distinctBy { it.name }.size == draft.tokens.size) { "Stored kit repeats a token." }
            require(draft.parts.distinctBy { it.id }.size == draft.parts.size) { "Stored kit repeats a part." }
            return Kit(space, draft.detached(), revision, released)
        }
    }
}
