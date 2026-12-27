package xyz.robinjoon.flowbook.design.adapter.outbound.look

import tools.jackson.databind.JsonNode

/**
 * 서버가 뜻을 아는 허용 목록의 이름.
 *
 * 목록에 새로 생긴 규칙을 모르고 지나치면 막아야 할 것을 받는다. 모르는 이름이 있으면 시작하지 않는다.
 */
internal object AllowedLookKeys {
    private val known =
        mapOf(
            "" to setOf("maxBytes", "tags", "attributes", "css", "tokenValues"),
            "/maxBytes" to setOf("html", "css"),
            "/tags" to setOf("html", "svg"),
            // boolean은 입력값이 비었을 때 속성을 붙일지 정한다. 그릴 때만 쓰므로 저장할 때 볼 것이 없다.
            "/attributes" to
                setOf(
                    "common",
                    "commonPrefixes",
                    "html",
                    "boolean",
                    "svg",
                    "svgColor",
                    "byTag",
                    "refusedOnHost",
                    "refusedOnHostPattern",
                    "refusedOnHostPrefixes",
                    "typeValues",
                ),
            "/css" to setOf("selectors", "properties", "refusedOnBareHost", "colorKeywords", "lineKeywords", "functions", "units"),
            "/css/selectors" to
                setOf(
                    "pseudoClasses",
                    "nthPseudoClasses",
                    "selectorPseudoClasses",
                    "pseudoElements",
                    "slotted",
                    "attributeOperators",
                    "combinators",
                ),
            "/css/properties" to PropertyKind.entries.map { it.name.lowercase() }.toSet(),
            "/tokenValues" to setOf("functions"),
        )

    fun requireKnown(json: JsonNode) {
        val unknown = known.flatMap { (path, names) -> (json.at(path).propertyNames() - names).map { "$path/$it" } }
        check(unknown.isEmpty()) { "look/allowed.json has rules this server does not check: $unknown" }
    }
}
