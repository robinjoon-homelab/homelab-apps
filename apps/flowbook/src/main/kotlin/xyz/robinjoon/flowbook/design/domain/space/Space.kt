package xyz.robinjoon.flowbook.design.domain.space

import xyz.robinjoon.flowbook.design.domain.InvalidValueException
import xyz.robinjoon.flowbook.design.domain.SpaceId
import xyz.robinjoon.flowbook.design.domain.isWellFormedId
import xyz.robinjoon.flowbook.design.domain.snapshot
import xyz.robinjoon.flowbook.domain.AggregateRoot

/** 디자인 시스템 하나와 흐름들을 묶는 곳. 에이전트는 저장소의 Git 원격 주소로 자기 스페이스를 찾는다. */
@AggregateRoot
class Space private constructor(
    val id: SpaceId,
    val name: String,
    val slug: String,
    val remotes: List<GitRemote>,
) {
    init {
        if (name.isBlank() || name.length > MAX_NAME) throw InvalidValueException("name")
        if (!isWellFormedId(slug) || slug.length > MAX_SLUG) throw InvalidValueException("slug")
    }

    fun rename(name: String): Space = Space(id, name.trim(), slug, remotes)

    fun link(remote: GitRemote): Space = Space(id, name, slug, (remotes + remote).distinct().snapshot())

    companion object {
        private const val MAX_NAME = 100
        private const val MAX_SLUG = 50

        fun create(
            id: SpaceId,
            name: String,
            slug: String,
        ): Space = Space(id, name.trim(), slug, emptyList())

        fun restore(
            id: SpaceId,
            name: String,
            slug: String,
            remotes: List<GitRemote>,
        ): Space = Space(id, name, slug, remotes.snapshot())
    }
}
