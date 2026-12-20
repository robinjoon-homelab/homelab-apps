package xyz.robinjoon.agentdocs.client.editor.media

import kotlin.io.encoding.Base64

internal class HtmlBox(val tag: String, val attributes: Map<String, String> = emptyMap(), val text: String = "") {
    val children = mutableListOf<HtmlBox>()
    var css: Map<String, String> = emptyMap()
}

private val attributes = Regex("""(?:^|\s)([\w-]{1,40})\s*=\s*(?:"([^"]*)"|'([^']*)'|([^\s>]+))""")
private val hidden = setOf("script", "iframe", "object", "template", "svg", "noscript", "title", "canvas", "textarea")
private val empty = setOf("img","br","input","hr","meta","link","base","area","source","embed","wbr","col")
private val containers = setOf("html","body","main","section","header","footer","nav","article","aside",
    "div","span","a","button","p","ul","ol","li","table","thead","tbody","tr","td","th","strong","em","b","i",
    "u","h1","h2","h3","h4","h5","h6","pre","code","small","label","figure","figcaption","form","blockquote")
private val inherited = setOf("font-size","font-weight","color","text-align","font-family","line-height","font-style","text-decoration")

private fun String.entities() = replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"")
    .replace("&nbsp;", " ").replace("&#39;", "'").replace("&amp;", "&")

private fun declarations(raw: String): Map<String,String> = buildMap {
    for (pair in raw.split(';')) {
        if (':' !in pair) continue
        val value = pair.substringAfter(':').trim().lowercase().removeSuffix("!important").trim()
        if (value.length <= 128 && "url(" !in value && "expression(" !in value) {
            put(pair.substringBefore(':').trim().lowercase(),value)
        }
    }
}

private data class StyleRule(val selector: String, val style: Map<String,String>) {
    val priority = when (selector.firstOrNull()) { '#' -> 3; '.' -> 2; '*' -> 0; else -> 1 }
    fun matches(node: HtmlBox) = when (priority) {
        3 -> node.attributes["id"] == selector.drop(1)
        2 -> selector.drop(1) in node.attributes["class"].orEmpty().split(' ')
        1 -> node.tag == selector
        else -> true
    }
}

private fun HtmlBox.resolve(rules: List<StyleRule>, parent: Map<String,String>) {
    css = buildMap {
        putAll(parent.filterKeys { it in inherited })
        when (tag) {
            "strong","b","th" -> put("font-weight","bold")
            "em","i" -> put("font-style","italic")
            "code","pre" -> put("font-family","monospace")
            "u" -> put("text-decoration","underline")
            "a" -> { put("color","#1565c0"); put("text-decoration","underline") }
            "button","input" -> { put("background","#eeeeee"); put("padding","6px 12px"); put("border-radius","4px") }
            "h1","h2","h3","h4","h5","h6" -> {
                put("font-size", listOf("32","24","19","16","14","12")[tag.last().digitToInt()-1] + "px")
                put("font-weight","bold")
                put("margin","10px 0")
            }
            "p" -> put("margin","8px 0")
            "tr" -> put("display","flex")
            "td","th" -> put("padding","5px")
        }
        for (key in listOf("width","height")) attributes[key]?.toIntOrNull()?.let { put(key,"${it}px") }
        for (rule in rules) if (rule.matches(this@resolve)) putAll(rule.style)
        putAll(declarations(attributes["style"].orEmpty().take(4096)))
    }
    children.forEach { it.resolve(rules,css) }
}

// 입력을 브라우저에 넘기지 않는다. 속성은 표시할 값만 보관하고 네트워크 경로와 이벤트 처리기는 사용하지 않는다.
internal fun parseMediaHtml(source: String): HtmlBox {
    val root = HtmlBox("root")
    val stack = mutableListOf(root)
    val rules = mutableListOf<StyleRule>()
    var cursor = 0
    var count = 0
    var inHead = false
    while (cursor < source.length && count++ < 3000) {
        val start = source.indexOf('<',cursor).let { if (it < 0) source.length else it }
        if (!inHead && cursor < start) {
            val body = source.substring(cursor,start).take(65536).entities()
            val text = if (stack.last().tag == "pre") body else body.trim().replace(Regex("\\s+")," ")
            if (text.isNotEmpty()) stack.last().children.add(HtmlBox("#text",text = text))
        }
        if (start == source.length) break
        if (source.startsWith("<!--",start)) {
            val end = source.indexOf("-->",start+4)
            if (end == -1) break
            cursor = end+3
            continue
        }
        val end = source.indexOf('>',start)
        if (end < 0) break
        val raw = source.substring(start+1,end).trim()
        cursor = end+1
        val closing = raw.startsWith('/')
        val tag = raw.removePrefix("/").takeWhile { it.isLetterOrDigit() }.lowercase()
        if (tag == "head") inHead = !closing
        if (tag == "body") inHead = false
        if (closing) {
            val index = stack.indexOfLast { it.tag == tag }
            if (index > 0) stack.subList(index,stack.size).clear()
            continue
        }
        if (tag in hidden || tag == "style") {
            if (raw.endsWith('/')) continue
            val next = source.indexOf("</$tag",cursor,ignoreCase = true)
            if (next < 0) break
            if (tag == "style" && rules.size < 256) {
                val style = source.substring(cursor,minOf(cursor+65536,next))
                for (rule in style.split('}')) {
                    if ('{' !in rule) continue
                    val props = declarations(rule.substringAfter('{'))
                    for (selector in rule.substringBefore('{').split(',')) {
                        if (rules.size < 256 && selector.length < 128) rules.add(StyleRule(selector.trim(),props))
                    }
                }
            }
            cursor = source.indexOf('>',next).let { if (it < 0) source.length else it+1 }
            continue
        }
        if (inHead || (tag !in containers && tag !in empty) || stack.size >= 32) continue
        if (tag in empty && tag !in setOf("img","input","hr","br")) continue
        val attrs = buildMap {
            val limit = if (tag == "img") 3_000_000 else 8192
            for (match in attributes.findAll(raw.take(limit))) {
                val key = match.groupValues[1].lowercase()
                val value = match.groupValues.drop(2).firstOrNull { it.isNotEmpty() } ?: continue
                if (key == "src" && tag == "img" && value.startsWith("data:image/")) put(key,value)
                if (key in setOf("id","class","style","alt","width","height","placeholder")) put(key,value.take(4096).entities())
            }
        }
        val node = HtmlBox(tag,attrs)
        stack.last().children.add(node)
        if (tag !in empty && !raw.endsWith('/')) stack.add(node)
    }
    root.resolve(rules.sortedBy { it.priority }, emptyMap())
    return root
}

internal fun inlinePicture(uri: String): ByteArray? {
    if (uri.length > 3_000_000) return null
    val kind = uri.substringBefore(',').removePrefix("data:image/").removeSuffix(";base64")
    if (kind !in setOf("png","jpeg","gif","webp") || !uri.startsWith("data:image/$kind;base64,")) return null
    val bytes = runCatching { Base64.Default.decode(uri.substringAfter(',')) }.getOrNull() ?: return null
    // SVG와 HTML을 래스터 형식으로 위장해도 이미지 디코더에 전달하지 않는다.
    val magic = when (kind) {
        "png" -> byteArrayOf(-119,80,78,71,13,10,26,10)
        "jpeg" -> byteArrayOf(-1,-40,-1)
        "gif" -> "GIF8".encodeToByteArray()
        else -> "RIFF".encodeToByteArray()
    }
    if (bytes.size < 12 || !bytes.copyOfRange(0,magic.size).contentEquals(magic)) return null
    if (kind == "webp" && bytes.decodeToString(8,12) != "WEBP") return null
    return bytes
}
