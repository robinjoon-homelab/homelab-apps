package xyz.robinjoon.flowbook.design.domain

sealed interface InputValue {
    /** 값은 있지만 사용자에게 보이는 것이 없다. */
    val blank: Boolean

    data class Text(
        val value: String,
    ) : InputValue {
        override val blank: Boolean get() = !value.hasVisibleText()
    }

    data class Flag(
        val on: Boolean,
    ) : InputValue {
        override val blank: Boolean get() = !on
    }

    data class Image(
        val asset: String,
    ) : InputValue {
        override val blank: Boolean get() = !asset.hasVisibleText()
    }
}

sealed interface InputType {
    /** 채운 값이 그대로 화면에 나오는 형식. 참·거짓과 선택지는 모양만 바꾼다. */
    val visible: Boolean get() = this == Text || this == Image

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
    /** 필수인데 글자나 이미지가 비어 있어도 빠진 것이다. */
    fun missingIn(given: InputValue?): Boolean = required && (given ?: default).let { it == null || (type.visible && it.blank) }
}
