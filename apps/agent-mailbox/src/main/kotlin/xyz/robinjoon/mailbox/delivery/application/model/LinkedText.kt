package xyz.robinjoon.mailbox.delivery.application.model

/** 본문의 웹 링크만 살리고 멘션을 포함한 나머지 Slack 제어 문법은 글자로 남긴다. */
class LinkedText(
    private val source: String,
) {
    fun slack() =
        render { url, label ->
            when (label) {
                null -> escape(url)
                else -> "<${escape(url)}|${escape(label)}>"
            }
        }

    // 받는 쪽의 엔티티 해석에 주소가 좌우되지 않도록 엔티티로 읽힐 &만 이스케이프한다.
    fun markdown() =
        render { url, label ->
            val target = url.replace(entity, "&amp;")
            when (label) {
                null -> target
                else -> "[${escape(label)}](${target.replace("(", "%28").replace(")", "%29")})"
            }
        }

    private fun render(link: (String, String?) -> String): String {
        val result = StringBuilder()
        var end = 0
        for (match in links.findAll(source)) {
            result.append(escape(source.substring(end, match.range.first)))
            result.append(render(match, link))
            end = match.range.last + 1
        }
        return result.append(escape(source.substring(end))).toString()
    }

    private fun render(
        match: MatchResult,
        link: (String, String?) -> String,
    ): String {
        val (tagged, tagLabel, label, target, bare) = match.destructured
        val url = tagged + target
        return if (bare.isEmpty()) link(url, (tagLabel + label).ifEmpty { url }) else link(bare, null)
    }

    private fun escape(text: String) = text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")

    private companion object {
        const val TAGGED = """<(https?://[^\s<>|]++)(?:\|([^<>\n]++))?>"""
        const val MARKDOWN = """\[((?:[^\[\]\n]++|\[[^\[\]\n]*+])++)]\((https?://(?:[^\s<>|()]++|\([^\s<>|()]*+\))++)\)"""
        const val BARE = """(https?://[^\s<>|]++)"""
        val links = Regex("$TAGGED|$MARKDOWN|$BARE")
        val entity = Regex("&(?=#?[A-Za-z0-9]+;)")
    }
}
