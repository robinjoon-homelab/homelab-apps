package xyz.robinjoon.mailbox

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.springframework.test.web.servlet.ResultHandler
import org.springframework.web.servlet.HandlerMapping
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping
import java.io.File

private val requests = Regex("""include::\{snippets}/([\w-]+)/http-request\.adoc\[\]""")
private val sections by lazy {
    File("src/docs/asciidoc/index.adoc")
        .readText()
        .split(Regex("(?m)^=== "))
        .drop(1)
        .associateBy { it.substringBefore(" · ") }
}

internal fun verifyDocumentation(routes: RequestMappingHandlerMapping) {
    val api =
        routes.handlerMethods.keys
            .flatMap { mapping ->
                val paths = mapping.patternValues.filter { it.startsWith("/v1") && it != "/v1/docs/index.html" }
                val methods = mapping.methodsCondition.methods
                if (paths.isNotEmpty()) assertTrue(methods.isNotEmpty(), paths.toString())
                paths.flatMap { path -> methods.map { method -> "$method $path" } }
            }.toSet()
    assertEquals(api + "GET /actuator/health", sections.keys)
    for ((route, section) in sections) {
        val examples = requests.findAll(section).map { it.groupValues[1] }.toList()
        assertTrue(examples.isNotEmpty(), route)
        examples.forEach { assertTrue(section.contains("include::{snippets}/$it/http-response.adoc[]"), route) }
    }
}

// 실제로 호출한 경로가 문서 제목과 다르면 다른 API의 예시를 재사용한 것이다.
internal fun documentedExample(
    name: String,
    delegate: ResultHandler,
) = ResultHandler { result ->
    val request = result.request
    val path = request.getAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE)
    val route = "${request.method} $path"
    assertTrue(sections.getValue(route).contains("include::{snippets}/$name/http-request.adoc[]"), "$route ($name)")
    delegate.handle(result)
}
