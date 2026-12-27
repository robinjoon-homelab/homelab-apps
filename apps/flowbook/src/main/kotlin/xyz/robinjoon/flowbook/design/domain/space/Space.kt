package xyz.robinjoon.flowbook.design.domain.space

import xyz.robinjoon.flowbook.design.domain.InvalidValueException
import xyz.robinjoon.flowbook.design.domain.MAX_NAME
import xyz.robinjoon.flowbook.design.domain.SpaceId
import xyz.robinjoon.flowbook.design.domain.hasVisibleText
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
    fun rename(name: String): Space = Space(id, checkedName(name), slug, remotes)

    fun link(remote: GitRemote): Space = Space(id, name, slug, (remotes + remote).distinct().snapshot())

    companion object {
        private const val MAX_SLUG = 50

        fun create(
            id: SpaceId,
            name: String,
            slug: String,
        ): Space = Space(id, checkedName(name), checkedSlug(slug), emptyList())

        /** 저장한 이름은 지금 규칙에 맞지 않아도 읽는다. */
        fun restore(
            id: SpaceId,
            name: String,
            slug: String,
            remotes: List<GitRemote>,
        ): Space = Space(id, name, slug, remotes.snapshot())

        private fun checkedName(name: String): String =
            name.trim().takeIf { it.hasVisibleText() && it.length <= MAX_NAME } ?: throw InvalidValueException("name")

        private fun checkedSlug(slug: String): String =
            slug.takeIf { isWellFormedId(it) && it.length <= MAX_SLUG } ?: throw InvalidValueException("slug")
    }
}
