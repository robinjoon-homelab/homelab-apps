package xyz.robinjoon.agentdocs.client

import io.ktor.http.decodeURLQueryComponent
import io.ktor.http.encodeURLParameter
import kotlinx.serialization.json.*
import xyz.robinjoon.agentdocs.client.editor.flow.*

data class FlowLocation(val scope: FlowScope, val target: JsonObject?)

fun flowQuery(screen: String, state: String?, target: JsonObject?) = buildString {
    append("?flowScreen=" + screen.encodeURLParameter())
    state?.let { append("&flowState=" + it.encodeURLParameter()) }
    target?.let {
        append("&flowElement=" + it.str("node").encodeURLParameter())
        append("&flowOwner=" + it.str("owner").encodeURLParameter())
        it["via"]?.let { hops -> append("&flowVia=" + hops.toString().encodeURLParameter()) }
    }
}

fun FlowBlocks.flowLocation(href: String): FlowLocation? {
    val params = mutableMapOf<String, String>()
    try {
        href.substringAfter('?').split('&').forEach {
            val name = it.substringBefore('=')
            if (name in params || name !in setOf("flowScreen", "flowState", "flowOwner", "flowElement", "flowVia")) return null
            params[name] = it.substringAfter('=', "").decodeURLQueryComponent(plusIsSpace = true)
        }
        val screen = models("screen").firstOrNull { it.flowId == params["flowScreen"] }?.design?.flowId ?: return null
        val state = params["flowState"]?.let { id ->
            models("state").firstOrNull { it.flowId == id && it.design.str("screen") == screen }?.design?.flowId ?: return null
        }
        val scope = FlowScope(screen, state.orEmpty())
        if ("flowElement" !in params && ("flowOwner" in params || "flowVia" in params)) return null
        val target = params["flowElement"]?.let { node ->
            val via = params["flowVia"]?.let { json -> Json.parseToJsonElement(json).jsonArray.map { it.jsonObject } }.orEmpty()
            val address = flowTarget(params["flowOwner"] ?: screen, node, via)
            if (FlowScene(this, scope).root?.flatten()?.none { it.target == address } != false) return null
            address
        }
        return FlowLocation(scope, target)
    } catch (_: IllegalArgumentException) {
        return null
    }
}
