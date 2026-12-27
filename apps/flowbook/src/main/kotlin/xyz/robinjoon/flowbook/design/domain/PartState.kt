package xyz.robinjoon.flowbook.design.domain

enum class PartState {
    DEFAULT,
    DISABLED,
    ERROR,
    BUSY,
    SELECTED,
    ;

    /** 비활성이거나 처리 중이면 보여도 눌리지 않는다. */
    val pressable: Boolean get() = this != DISABLED && this != BUSY
}
