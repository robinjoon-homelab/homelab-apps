package xyz.robinjoon.flowbook.design.domain

sealed interface InputValue {
    data class Text(
        val value: String,
    ) : InputValue

    data class Flag(
        val on: Boolean,
    ) : InputValue

    data class Image(
        val asset: String,
    ) : InputValue
}

sealed interface InputType {
    data object Text : InputType

    data object Flag : InputType

    data class Choice(
        val options: List<String>,
    ) : InputType

    data object Image : InputType

    fun accepts(value: InputValue): Boolean =
        when (this) {
            Text -> value is InputValue.Text
            Flag -> value is InputValue.Flag
            is Choice -> value is InputValue.Text && value.value in options
            Image -> value is InputValue.Image
        }

    /** 형식이 틀렸을 때 돌려줄 값. 선택지는 고를 수 있는 값을 모두 알려 준다. */
    fun expected(): List<String> =
        when (this) {
            Text -> listOf("TEXT")
            Flag -> listOf("FLAG")
            is Choice -> options
            Image -> listOf("IMAGE")
        }
}

/** 기본값이 있으면 [required]여도 화면에서 생략할 수 있다. */
data class Input(
    val name: String,
    val type: InputType,
    val required: Boolean = false,
    val default: InputValue? = null,
) {
    val mustBeGiven: Boolean get() = required && default == null
}
