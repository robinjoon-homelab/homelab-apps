package xyz.robinjoon.flowbook.design.adapter.inbound.web.mcp

import xyz.robinjoon.flowbook.design.application.model.Markup

/** [MarkupParser]가 같은 결과로 다시 읽는 글을 줄바꿈 없이 만든다. */
internal fun List<Markup>.toText(): String = buildString { this@toText.forEach { write(it) } }

private fun StringBuilder.write(markup: Markup) {
    append('<').append(markup.tag)
    for ((name, value) in markup.attributes) {
        append(' ').append(name)
        if (value != null) append("=\"").append(value.escaped().replace("\"", "&quot;")).append('"')
    }
    if (markup.children.isEmpty() && markup.text.isEmpty()) {
        append("/>")
        return
    }
    append('>').append(markup.text.escaped())
    markup.children.forEach { write(it) }
    append("</").append(markup.tag).append('>')
}

private fun String.escaped(): String = replace("&", "&amp;").replace("<", "&lt;")
