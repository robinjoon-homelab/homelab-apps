package xyz.robinjoon.flowbook.access.adapter.outbound.http

import tools.jackson.core.JacksonException
import tools.jackson.databind.JsonNode
import tools.jackson.databind.ObjectMapper
import xyz.robinjoon.flowbook.access.application.model.ClientMetadataDocument
import xyz.robinjoon.flowbook.access.application.model.ClientMetadataUnavailableException
import xyz.robinjoon.flowbook.access.application.port.output.ClientMetadataSource
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.net.http.HttpResponse.BodyHandlers
import java.util.concurrent.ExecutionException
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException

/** 부를 호스트는 부르기 전에 정해져 있다. 그 호스트가 다른 곳으로 보내거나 응답을 늘어뜨리는 경우만 여기서 막는다. */
class HttpClientMetadataSource(
    private val json: ObjectMapper,
    private val client: HttpClient = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NEVER).build(),
) : ClientMetadataSource {
    override fun fetch(clientId: String): ClientMetadataDocument {
        val response = send(clientId)
        if (response.statusCode() != OK) throw ClientMetadataUnavailableException(clientId, null)
        val node =
            try {
                json.readTree(response.body())
            } catch (exception: JacksonException) {
                throw ClientMetadataUnavailableException(clientId, exception)
            }
        return ClientMetadataDocument(
            clientId = node.text("client_id"),
            clientName = node.text("client_name"),
            redirectUris = node.path("redirect_uris").values().mapNotNull { it.takeIf(JsonNode::isString)?.stringValue() },
            tokenEndpointAuthMethod = node.text("token_endpoint_auth_method"),
        )
    }

    // HttpRequest의 timeout은 본문을 받는 시간을 재지 않아서 응답 전체를 따로 기다린다.
    private fun send(clientId: String): HttpResponse<ByteArray> {
        val request = HttpRequest.newBuilder(URI(clientId)).header("Accept", "application/json").build()
        val exchange = client.sendAsync(request, BodyHandlers.limiting(BodyHandlers.ofByteArray(), MAX_BYTES))
        return try {
            exchange.get(TIMEOUT_SECONDS, TimeUnit.SECONDS)
        } catch (exception: ExecutionException) {
            throw ClientMetadataUnavailableException(clientId, exception)
        } catch (exception: TimeoutException) {
            exchange.cancel(true)
            throw ClientMetadataUnavailableException(clientId, exception)
        } catch (exception: InterruptedException) {
            exchange.cancel(true)
            Thread.currentThread().interrupt()
            throw ClientMetadataUnavailableException(clientId, exception)
        }
    }

    private fun JsonNode.text(field: String): String? = get(field)?.takeIf(JsonNode::isString)?.stringValue()

    private companion object {
        const val OK = 200
        const val MAX_BYTES = 64L * 1024
        const val TIMEOUT_SECONDS = 5L
    }
}
