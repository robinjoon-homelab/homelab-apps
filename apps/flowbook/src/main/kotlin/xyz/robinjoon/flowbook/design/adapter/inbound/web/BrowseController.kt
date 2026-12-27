package xyz.robinjoon.flowbook.design.adapter.inbound.web

import org.springframework.util.DigestUtils
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController
import org.springframework.web.context.request.WebRequest
import xyz.robinjoon.flowbook.application.model.CallerPrincipal
import xyz.robinjoon.flowbook.design.application.model.KitChoice
import xyz.robinjoon.flowbook.design.application.port.input.BrowseUseCase
import xyz.robinjoon.flowbook.design.domain.InvalidValueException
import xyz.robinjoon.flowbook.design.domain.flow.FlowId
import java.util.UUID

/** 사람이 보는 화면의 자료. 흐름과 디자인 시스템을 고치는 요청은 두지 않는다. 고치는 일은 에이전트가 MCP로 한다. */
@RestController
class BrowseController(
    private val browse: BrowseUseCase,
) {
    // 규칙이 바뀐 서버가 뜨면 같은 버전도 남은 일이 달라질 수 있다.
    private val instance = UUID.randomUUID()

    @GetMapping("/api/spaces")
    fun spaces(principal: CallerPrincipal): List<Map<String, Any>> = browse.spaces(principal.requester()).map(PageJson::space)

    @GetMapping("/api/spaces/{slug}")
    fun space(
        principal: CallerPrincipal,
        @PathVariable slug: String,
    ): Map<String, Any> = PageJson.space(browse.space(principal.requester(), slug))

    @GetMapping("/api/spaces/{slug}/kit")
    fun kit(
        principal: CallerPrincipal,
        @PathVariable slug: String,
        @RequestParam version: String?,
    ): Map<String, Any> = PageJson.kit(browse.kit(principal.requester(), slug, choice(version)))

    private fun choice(version: String?): KitChoice =
        when (version) {
            null -> KitChoice.Usual
            "draft" -> KitChoice.Draft
            else -> KitChoice.Released(version.toIntOrNull() ?: throw InvalidValueException("version"))
        }

    /** 바뀌지 않았으면 본문을 읽지 않고 304로 답한다. 표시를 먼저 읽어야 그사이에 바뀐 것을 놓치지 않는다. */
    @GetMapping("/api/flows/{id}")
    fun flow(
        principal: CallerPrincipal,
        @PathVariable id: UUID,
        @RequestParam version: Int?,
        request: WebRequest,
    ): Map<String, Any>? {
        val requester = principal.requester()
        val mark = browse.mark(requester, FlowId(id))
        if (request.checkNotModified(etag(instance, mark.version, version, mark.label, mark.space))) return null
        return FlowJson.write(browse.flow(requester, FlowId(id), version))
    }

    @GetMapping("/api/flows/{id}/versions")
    fun versions(
        principal: CallerPrincipal,
        @PathVariable id: UUID,
    ): List<Map<String, Any>> = browse.versions(principal.requester(), FlowId(id)).map(PageJson::version)
}

internal fun etag(vararg parts: Any?): String = "\"${DigestUtils.md5DigestAsHex(parts.joinToString("\n").toByteArray())}\""
