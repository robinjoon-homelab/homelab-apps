package xyz.robinjoon.flowbook.design.domain

/** 규칙 이름은 저장과 도구 응답에 그대로 나가는 계약이다. 규칙마다 열거형을 두고 이 인터페이스로 묶는다. */
interface Rule {
    val name: String
}

/**
 * 거절, 경고, 빈틈 하나.
 *
 * [target]은 바깥에서 안쪽 순서로 적은 ID다. 흐름 전체에 해당하면 비어 있다.
 * [values]에는 그 규칙을 고치는 데 필요한 값만 넣고 사람이 읽을 문장은 넣지 않는다.
 */
data class Finding(
    val rule: Rule,
    val target: List<String> = emptyList(),
    val values: List<String> = emptyList(),
)
