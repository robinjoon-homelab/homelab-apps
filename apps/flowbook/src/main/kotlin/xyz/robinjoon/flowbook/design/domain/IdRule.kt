package xyz.robinjoon.flowbook.design.domain

enum class IdRule : Rule {
    INVALID_ID,
    DUPLICATE_ID,
    UNKNOWN_ID,
}

private val wellFormed = Regex("[a-z0-9-]{1,$MAX_NAME}")

internal fun isWellFormedId(id: String): Boolean = wellFormed.matches(id)

/** ID 형식 오류도 다른 거절과 함께 돌려주려고 ID 타입의 생성자 대신 여기서 검사한다. */
internal fun invalidIds(targets: List<List<String>>): List<Finding> =
    targets.filterNot { isWellFormedId(it.last()) }.map { Finding(IdRule.INVALID_ID, it) }

/** 마지막 ID가 같으면 바깥 ID가 달라도 중복이다. 두 번째부터 돌려준다. */
internal fun duplicateIds(targets: List<List<String>>): List<Finding> {
    val seen = mutableSetOf<String>()
    return targets.filterNot { seen.add(it.last()) }.map { Finding(IdRule.DUPLICATE_ID, it) }
}
