package xyz.robinjoon.flowbook.design.mcp

import xyz.robinjoon.flowbook.design.adapter.inbound.web.mcp.FlowOpJson
import xyz.robinjoon.flowbook.design.adapter.inbound.web.mcp.KitJson
import xyz.robinjoon.flowbook.design.adapter.inbound.web.mcp.NodeJson
import xyz.robinjoon.flowbook.design.adapter.outbound.look.AllowListLookVerifier
import xyz.robinjoon.flowbook.design.application.model.BodyText
import xyz.robinjoon.flowbook.design.application.service.MarkupWriter
import xyz.robinjoon.flowbook.design.domain.accepted
import xyz.robinjoon.flowbook.design.domain.flow.FlowChange
import xyz.robinjoon.flowbook.design.domain.flow.space
import xyz.robinjoon.flowbook.design.domain.kit.Kit
import xyz.robinjoon.flowbook.design.domain.kit.KitChange
import xyz.robinjoon.flowbook.design.example.NotesFlow
import xyz.robinjoon.flowbook.design.example.NotesKit

/** 메모 앱 예시를 에이전트가 보낼 도구 연산으로 옮긴 것. */
object NotesOps {
    private val catalog =
        Kit
            .start(space)
            .change(NotesKit.changes, AllowListLookVerifier()::verify)
            .accepted()
            .publish(AllowListLookVerifier()::unseen)
            .accepted()
            .release
            .catalog(space)

    val kit: List<Map<String, Any?>> =
        NotesKit.changes.map {
            when (it) {
                is KitChange.PutToken -> mapOf("token" to KitJson.token(it.token))
                is KitChange.PutPart -> mapOf("part" to KitJson.part(it.part))
                else -> error("예시는 넣기만 한다")
            }
        } + mapOf("publish" to true)

    val graph: List<Map<String, Any?>> = listOf(mapOf("use_kit" to "latest")) + NotesFlow.nodes.map { mapOf("node" to NodeJson.write(it)) }

    val screens: List<Map<String, Any?>> = NotesFlow.bodies.map(::op).filter { "screen" in it }
    val states: List<Map<String, Any?>> = NotesFlow.bodies.map(::op).filter { "state" in it }

    private fun op(drawing: FlowChange.DrawBody): Map<String, Any?> {
        val body = MarkupWriter(catalog).write(drawing.body)
        val kind = if (body is BodyText.Screen) "screen" else "state"
        return mapOf(kind to drawing.node.value) + FlowOpJson.write(body)
    }
}
