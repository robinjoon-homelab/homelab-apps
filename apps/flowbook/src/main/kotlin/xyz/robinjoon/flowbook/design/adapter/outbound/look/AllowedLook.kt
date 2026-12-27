package xyz.robinjoon.flowbook.design.adapter.outbound.look

import tools.jackson.databind.JsonNode
import tools.jackson.databind.json.JsonMapper

/** 웹과 함께 쓰는 허용 목록. 원본은 `look/allowed.json` 하나이고 어느 쪽도 사본을 만들지 않는다. */
internal class AllowedLook(
    json: JsonNode,
) {
    init {
        AllowedLookKeys.requireKnown(json)
    }

    val maxHtmlBytes = json.at("/maxBytes/html").intValue()
    val maxCssBytes = json.at("/maxBytes/css").intValue()
    val htmlTags = json.texts("/tags/html")
    val svgTags = json.texts("/tags/svg")

    private val commonAttributes = json.texts("/attributes/common")
    private val commonPrefixes = json.texts("/attributes/commonPrefixes")
    private val htmlAttributes = json.texts("/attributes/html")
    private val svgAttributes = json.texts("/attributes/svg").map { it.lowercase() }.toSet()
    private val attributesByTag = json.at("/attributes/byTag").properties().associate { (tag, names) -> tag to names.texts() }
    val svgColorAttributes = json.texts("/attributes/svgColor")
    val typeValues = json.texts("/attributes/typeValues")
    private val refusedOnHost = json.texts("/attributes/refusedOnHost")
    private val refusedOnHostPattern = Regex(json.at("/attributes/refusedOnHostPattern").stringValue())
    private val refusedOnHostPrefixes = json.texts("/attributes/refusedOnHostPrefixes")

    val pseudoClasses = json.texts("/css/selectors/pseudoClasses")
    val nthPseudoClasses = json.texts("/css/selectors/nthPseudoClasses")
    val pseudoElements = json.texts("/css/selectors/pseudoElements")
    val attributeOperators = json.texts("/css/selectors/attributeOperators")
    val combinators = json.texts("/css/selectors/combinators")

    private val properties =
        PropertyKind.entries
            .filter { it != PropertyKind.KEYWORD }
            .flatMap { kind -> json.texts("/css/properties/${kind.name.lowercase()}").map { it to kind } }
            .toMap()
    private val keywords = json.at("/css/properties/keyword").properties().associate { (name, words) -> name to words.texts() }
    private val refusedOnBareHost = json.at("/css/refusedOnBareHost").properties().associate { (name, values) -> name to values.texts() }
    val colorKeywords = json.texts("/css/colorKeywords")
    val lineKeywords = json.texts("/css/lineKeywords")
    val functions = json.texts("/css/functions")
    val units = json.texts("/css/units")
    val tokenFunctions = json.texts("/tokenValues/functions")

    fun allowsAttribute(
        tag: String,
        svg: Boolean,
        name: String,
    ): Boolean =
        name in commonAttributes || commonPrefixes.any { name.startsWith(it) && name.length > it.length } ||
            name in (if (svg) svgAttributes + svgColorAttributes else htmlAttributes) ||
            name in attributesByTag[tag].orEmpty()

    /** 선택지와 참·거짓 입력값은 이름 그대로 호스트 속성이 된다. `onclick` 같은 이름이면 값이 코드로 실행된다. */
    fun allowsOnHost(input: String): Boolean =
        input.first() in 'a'..'z' && input !in refusedOnHost && !refusedOnHostPattern.matches(input) &&
            refusedOnHostPrefixes.none(input::startsWith)

    /** 조건 없는 `:host`에 적으면 부품이 늘 보이지 않는 값. 보이지 않는 부품으로 예외 비율을 낮추지 못하게 한다. */
    fun hidesHost(
        property: String,
        value: String,
    ): Boolean = refusedOnBareHost[property].orEmpty().any { CssValue.same(value, it) }

    fun kindOf(property: String): PropertyKind? = if (property in keywords) PropertyKind.KEYWORD else properties[property]

    fun keywordsOf(property: String): Set<String> = keywords[property].orEmpty()

    companion object {
        fun load(): AllowedLook {
            val source = checkNotNull(AllowedLook::class.java.getResourceAsStream("/look/allowed.json")) { "look/allowed.json is missing." }
            return AllowedLook(source.use(JsonMapper.shared()::readTree))
        }

        private fun JsonNode.texts(path: String): Set<String> =
            at(path).also { check(it.isArray) { "look/allowed.json has no $path." } }.texts()

        private fun JsonNode.texts(): Set<String> = values().map { it.stringValue() }.toSet()
    }
}

/** 속성마다 받을 수 있는 값의 종류. 허용 목록의 묶음 이름과 같다. */
internal enum class PropertyKind {
    ANY,
    KEYWORD,
    FONT,
    COLOR,
    LINE,
    SHADOW,
    STRING,
}
