package xyz.robinjoon.flowbook.design.adapter.inbound.web.mcp

/** 도구 설명에 담지 않은 작성 문법. 에이전트가 필요한 주제만 읽는다. */
internal object Grammar {
    val topics = listOf("node", "screen", "exception", "state", "kit", "look", "comment")
    private val texts = topics.associateWith(::load)
    val all: String = texts.values.joinToString("\n\n")

    fun topic(name: String): String? = texts[name]

    private fun load(topic: String): String =
        checkNotNull(Grammar::class.java.getResource("/grammar/$topic.md")) { "Grammar topic $topic is missing." }.readText().trim()
}
