package xyz.robinjoon.agentdocs.client

import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsChannel
import io.ktor.utils.io.readLine
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject

// 스트림을 읽는 동안 저장 잠금을 쥐지 않는다. 다른 계정으로 바뀐 뒤 도착한 신호는 폐기한다.
fun ClientStore.documentEvents(id: String): Flow<ClientDocumentEvent> = channelFlow {
    val source = withRemote { this }
    while (true) {
        val request = withRemote {
            if (this !== source) error("로그인 상태가 변경됐습니다.")
            eventRequest(id)
        }
        var ended = false
        try {
            request.execute { response ->
                response.readEvents { event ->
                    if (event.type == "revoked") ended = true
                    withRemote {
                        if (this !== source) error("로그인 상태가 변경됐습니다.")
                        if (event.reason == "unauthenticated") throw SessionExpired()
                    }
                    send(event)
                }
            }
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (_: SessionExpired) {
            send(ClientDocumentEvent("revoked", reason = "unauthenticated"))
            return@channelFlow
        } catch (_: Exception) {
            if (ended) return@channelFlow
        }
        if (ended) return@channelFlow
        delay(3_000)
    }
}

private suspend fun HttpResponse.readEvents(emit: suspend (ClientDocumentEvent) -> Unit) {
    when (status.value) {
        401 -> return emit(ClientDocumentEvent("revoked", reason = "unauthenticated"))
        403, 404 -> return emit(ClientDocumentEvent("revoked", reason = "not_found"))
        200 -> Unit
        else -> error("문서 변경 알림에 연결하지 못했습니다.")
    }
    val channel = bodyAsChannel()
    var type = ""
    var data = ""
    while (true) {
        val line = channel.readLine() ?: return
        when {
            line.startsWith("event:") -> type = line.substringAfter(':').trim()
            line.startsWith("data:") -> data += line.substringAfter(':').trim()
            line.isEmpty() -> {
                event(type, data)?.let { emit(it) }
                if (type == "revoked") return
                type = ""
                data = ""
            }
        }
    }
}

private fun event(type: String, data: String): ClientDocumentEvent? {
    if (type == "invalidate") return ClientDocumentEvent(type)
    if (type != "permission" && type != "revoked") return null
    val payload = runCatching { Json.parseToJsonElement(data).jsonObject }.getOrNull()
    return if (type == "permission") {
        val value = payload?.value("permission")?.takeIf { it in listOf("read", "comment", "edit", "owner") }
        ClientDocumentEvent(type, permission = value ?: "read")
    } else {
        ClientDocumentEvent(type, reason = if (payload?.value("reason") == "unauthenticated") "unauthenticated" else "not_found")
    }
}
