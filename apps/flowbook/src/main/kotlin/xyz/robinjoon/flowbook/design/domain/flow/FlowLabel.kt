package xyz.robinjoon.flowbook.design.domain.flow

import xyz.robinjoon.flowbook.design.domain.InvalidValueException
import xyz.robinjoon.flowbook.design.domain.MAX_NAME
import xyz.robinjoon.flowbook.design.domain.hasVisibleText
import xyz.robinjoon.flowbook.design.domain.isWellFormedId

/** 사람이 읽는 제목과, 스페이스 안에서 흐름을 가리키는 `notes/main` 같은 경로. */
@ConsistentCopyVisibility
data class FlowLabel private constructor(
    val title: String,
    val path: String,
) {
    // 규칙이 바뀌어 하나가 어긋난 이름도 나머지 하나는 고칠 수 있게 바꾸는 값만 검사한다.
    fun titled(title: String): FlowLabel = copy(title = checkedTitle(title))

    fun moved(path: String): FlowLabel = copy(path = checkedPath(path))

    companion object {
        private const val MAX_PATH = 200

        operator fun invoke(
            title: String,
            path: String,
        ): FlowLabel = FlowLabel(checkedTitle(title), checkedPath(path))

        /** 저장한 이름은 지금 규칙에 맞지 않아도 읽는다. 읽지 못하면 고칠 수도 없다. */
        fun stored(
            title: String,
            path: String,
        ): FlowLabel = FlowLabel(title, path)

        private fun checkedTitle(title: String): String =
            title.takeIf { it.hasVisibleText() && it.length <= MAX_NAME } ?: throw InvalidValueException("title")

        private fun checkedPath(path: String): String =
            path.takeIf { it.length <= MAX_PATH && it.split('/').all(::isWellFormedId) } ?: throw InvalidValueException("path")
    }
}
