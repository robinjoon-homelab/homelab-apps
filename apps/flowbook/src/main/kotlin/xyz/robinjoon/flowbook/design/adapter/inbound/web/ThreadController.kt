package xyz.robinjoon.flowbook.design.adapter.inbound.web

import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PatchMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController
import org.springframework.web.context.request.WebRequest
import xyz.robinjoon.flowbook.application.model.CallerPrincipal
import xyz.robinjoon.flowbook.design.adapter.inbound.web.mcp.thread
import xyz.robinjoon.flowbook.design.application.model.ThreadAction
import xyz.robinjoon.flowbook.design.application.port.input.BrowseUseCase
import xyz.robinjoon.flowbook.design.application.port.input.DiscussUseCase
import xyz.robinjoon.flowbook.design.domain.flow.FlowId
import xyz.robinjoon.flowbook.design.domain.flow.graph.NodeId
import xyz.robinjoon.flowbook.design.domain.flow.screen.ElementId
import xyz.robinjoon.flowbook.design.domain.thread.CommentId
import xyz.robinjoon.flowbook.design.domain.thread.ThreadId
import xyz.robinjoon.flowbook.design.domain.thread.ThreadStatus
import java.util.UUID

/** 사람이 남기는 댓글. */
@RestController
class ThreadController(
    private val browse: BrowseUseCase,
    private val discussing: DiscussUseCase,
) {
    private val instance = UUID.randomUUID()

    @GetMapping("/api/flows/{id}/threads")
    fun list(
        principal: CallerPrincipal,
        @PathVariable id: UUID,
        request: WebRequest,
    ): List<Map<String, Any>>? {
        val requester = principal.requester()
        val mark = browse.mark(requester, FlowId(id))
        if (request.checkNotModified(etag(instance, mark.version, mark.discussion))) return null
        return discussing.list(requester, FlowId(id)).map(PageJson::thread)
    }

    @GetMapping("/api/threads")
    fun latest(
        principal: CallerPrincipal,
        @RequestParam status: ThreadStatus?,
    ): List<Map<String, Any>> = discussing.latest(principal.requester(), status, MAX_LATEST).map(PageJson::thread)

    @PostMapping("/api/flows/{id}/threads")
    fun open(
        principal: CallerPrincipal,
        @PathVariable id: UUID,
        @RequestBody request: OpenThreadRequest,
    ): Map<String, Any> =
        discuss(
            principal,
            ThreadAction.Open(
                FlowId(id),
                request.version,
                request.node?.let(::NodeId),
                request.el?.let(::ElementId),
                request.body.orEmpty(),
            ),
        )

    @PostMapping("/api/threads/{id}/comments")
    fun reply(
        principal: CallerPrincipal,
        @PathVariable id: UUID,
        @RequestBody request: CommentRequest,
    ): Map<String, Any> = discuss(principal, ThreadAction.Reply(ThreadId(id), request.body.orEmpty()))

    @PostMapping("/api/threads/{id}/resolve")
    fun resolve(
        principal: CallerPrincipal,
        @PathVariable id: UUID,
    ): Map<String, Any> = discuss(principal, ThreadAction.Resolve(ThreadId(id)))

    @PostMapping("/api/threads/{id}/reopen")
    fun reopen(
        principal: CallerPrincipal,
        @PathVariable id: UUID,
    ): Map<String, Any> = discuss(principal, ThreadAction.Reopen(ThreadId(id)))

    @PatchMapping("/api/comments/{id}")
    fun edit(
        principal: CallerPrincipal,
        @PathVariable id: UUID,
        @RequestBody request: CommentRequest,
    ): Map<String, Any> = discuss(principal, ThreadAction.EditComment(CommentId(id), request.body.orEmpty()))

    @DeleteMapping("/api/comments/{id}")
    fun delete(
        principal: CallerPrincipal,
        @PathVariable id: UUID,
    ): Map<String, Any> = discuss(principal, ThreadAction.DeleteComment(CommentId(id)))

    private fun discuss(
        principal: CallerPrincipal,
        action: ThreadAction,
    ): Map<String, Any> = PageJson.thread(discussing.discuss(principal.requester(), action))

    private companion object {
        const val MAX_LATEST = 20
    }
}

/** [version]은 댓글을 달 때 보고 있던 버전이다. 적지 않으면 지금 버전이다. */
data class OpenThreadRequest(
    val node: String?,
    val el: String?,
    val body: String?,
    val version: Int?,
)

data class CommentRequest(
    val body: String?,
)
