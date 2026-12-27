package xyz.robinjoon.flowbook.design.domain

data class Slot(
    val name: String,
    val accepts: Set<Role>,
)

/** 부품이 화면에서 무엇을 받는지 정한 계약. 디자인 시스템이 정하고 흐름이 이 계약으로 화면을 검사한다. */
data class PartSpec(
    val id: PartId,
    val role: Role,
    val inputs: List<Input> = emptyList(),
    val slots: List<Slot> = emptyList(),
    val states: Set<PartState> = emptySet(),
) {
    /** 기본 상태는 갖췄다고 적지 않아도 모든 부품에 있다. */
    fun supports(state: PartState): Boolean = state == PartState.DEFAULT || state in states

    fun input(name: String): Input? = inputs.firstOrNull { it.name == name }

    fun slot(name: String): Slot? = slots.firstOrNull { it.name == name }

    /** 호출자가 나중에 원본 목록을 바꿔도 발행한 계약이 변하지 않게 안쪽 목록까지 복사한다. */
    fun detached(): PartSpec =
        copy(
            inputs = inputs.map { it.copy(type = it.type.detached()) }.snapshot(),
            slots = slots.map { it.copy(accepts = it.accepts.snapshot()) }.snapshot(),
            states = states.snapshot(),
        )

    private fun InputType.detached(): InputType = if (this is InputType.Choice) copy(options = options.snapshot()) else this
}

/** 발행한 디자인 시스템 버전 하나를 흐름이 읽을 수 있게 옮긴 값. 발행한 버전은 바뀌지 않으므로 이 값도 낡지 않는다. */
data class PartCatalog(
    val space: SpaceId,
    val version: Int,
    val parts: List<PartSpec>,
) {
    private val byId = parts.associateBy { it.id }

    fun part(id: PartId): PartSpec? = byId[id]

    fun has(role: Role): Boolean = parts.any { it.role == role }

    fun detached(): PartCatalog = copy(parts = parts.map { it.detached() }.snapshot())
}
