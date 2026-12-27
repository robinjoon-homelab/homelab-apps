package xyz.robinjoon.flowbook.access.domain

/** 뒤의 권한은 앞의 권한을 포함한다. */
enum class Permission {
    READ,
    COMMENT,
    EDIT,
    ;

    /** OAuth scope와 화면 양식에서 쓰는 이름이다. */
    val wire: String get() = name.lowercase()

    companion object {
        fun of(wire: String): Permission? = entries.firstOrNull { it.wire == wire }
    }
}
