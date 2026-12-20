package xyz.robinjoon.agentdocs.client

import io.ktor.http.HttpMethod
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.*

val adminEvents = mapOf(
    "document.changed" to "문서 변경(리비전 확정)",
    "comment.created" to "댓글 생성",
    "comment.mentioned" to "멘션",
)

@Serializable
data class AdminEndpoint(
    val id: String,
    val url: String,
    val events: List<String>,
    val active: Boolean,
    val createdAt: String,
    val secretRotatedAt: String? = null,
    val stoppedAt: String? = null,
    val stopReason: String? = null,
)

@Serializable
data class AdminDelivery(
    val webhookId: String,
    val event: String,
    val mentioned: String? = null,
    val occurredAt: String,
    val state: String,
    val attempts: Int,
    val maxAttempts: Int,
    val nextAttemptAt: String? = null,
    val lastStatus: Int? = null,
    val lastError: String? = null,
) {
    private fun answer() = lastStatus?.let { "HTTP $it" } ?: when (lastError) {
        "timeout" -> "15초 안에 응답 없음"
        "connection_failed" -> "연결 실패"
        "unknown_host" -> "주소를 찾을 수 없음"
        "refused_address" -> "허용하지 않는 주소"
        "no_answer_recorded" -> "응답을 기록하지 못함"
        else -> lastError ?: "응답 없음"
    }

    fun status(active: Boolean): String {
        val tries = "$attempts/${maxAttempts}회"
        return when {
            state == "succeeded" -> "전달됨 · ${answer()} · $tries"
            state == "failed" -> "실패 · ${if (lastStatus == 410) "수신처가 410으로 거부" else answer()} · $tries"
            !active -> "엔드포인트가 중지되어 보내지 않음"
            attempts == 0 -> "보낼 차례를 기다리는 중"
            else -> "재시도 대기 · 마지막 ${answer()} · $tries"
        }
    }
}

suspend fun ClientStore.adminWebhooks(): List<AdminEndpoint> = asOwner {
    list("/api/webhooks").map { it.adminValue<AdminEndpoint>() }
        .sortedWith(compareByDescending<AdminEndpoint> { it.active }.thenByDescending { it.createdAt })
}

private fun JsonElement.issuedEndpoint(): AdminIssued<AdminEndpoint> =
    AdminIssued(jsonObject.getValue("endpoint").adminValue(), jsonObject.required("secret"))

suspend fun ClientStore.registerAdminWebhook(address: String, selected: Set<String>): AdminIssued<AdminEndpoint> = asOwner {
    val url = address.trim()
    val events = adminEvents.keys.filter { it in selected }
    val authority = Regex("^https?://([^/?#]+)").find(url)?.groupValues?.get(1)
    val errors = buildList {
        when {
            url.isEmpty() -> add("받을 주소를 입력하세요.")
            authority == null -> add("주소는 http:// 또는 https://로 시작해야 합니다.")
            else -> {
                if ('@' in authority) add("주소에 사용자 이름이나 비밀번호를 넣을 수 없습니다.")
                if ('#' in url) add("주소에 #으로 시작하는 부분을 넣을 수 없습니다.")
            }
        }
        if (events.isEmpty()) add("받을 이벤트를 하나 이상 고르세요.")
    }
    require(errors.isEmpty()) { errors.joinToString("\n") }
    requestJson("/api/webhooks", HttpMethod.Post, buildJsonObject {
        put("url", url)
        put("events", Json.encodeToJsonElement(events))
    }).issuedEndpoint()
}

suspend fun ClientStore.stopAdminWebhook(id: String): AdminEndpoint = asOwner {
    requestJson("/api/webhooks/${adminKey(id)}/stop", HttpMethod.Post).adminValue()
}

suspend fun ClientStore.rotateAdminWebhook(id: String): AdminIssued<AdminEndpoint> = asOwner {
    requestJson("/api/webhooks/${adminKey(id)}/secret", HttpMethod.Post).issuedEndpoint()
}

suspend fun ClientStore.adminDeliveries(id: String): List<AdminDelivery> = asOwner {
    requestJson("/api/webhooks/${adminKey(id)}/deliveries?limit=50").adminValue()
}
