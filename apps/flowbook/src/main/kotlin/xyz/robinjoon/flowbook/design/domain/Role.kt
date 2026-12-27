package xyz.robinjoon.flowbook.design.domain

enum class Role(
    val interactive: Boolean = false,
) {
    ACTION(interactive = true),
    LINK(interactive = true),
    INPUT(interactive = true),
    CHOICE(interactive = true),
    NAVIGATION(interactive = true),
    HEADING,
    BODY,
    MEDIA,
    LIST,
    TABLE,
    FORM,
    DIALOG,
    ALERT,
    CHART,
    GROUP,
    LAYOUT,
}
