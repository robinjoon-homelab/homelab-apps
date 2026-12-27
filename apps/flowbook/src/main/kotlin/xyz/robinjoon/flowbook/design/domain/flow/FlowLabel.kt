package xyz.robinjoon.flowbook.design.domain.flow

import xyz.robinjoon.flowbook.design.domain.InvalidValueException
import xyz.robinjoon.flowbook.design.domain.isWellFormedId

/** 사람이 읽는 제목과, 스페이스 안에서 흐름을 가리키는 `notes/main` 같은 경로. */
data class FlowLabel(
    val title: String,
    val path: String,
) {
    init {
        if (title.isBlank() || title.length > MAX_LENGTH) throw InvalidValueException("title")
        if (path.length > MAX_LENGTH || !path.split('/').all(::isWellFormedId)) throw InvalidValueException("path")
    }

    private companion object {
        const val MAX_LENGTH = 200
    }
}
