package xyz.robinjoon.flowbook.access.adapter.outbound.http

import tools.jackson.core.JacksonException
import tools.jackson.databind.JsonNode
import tools.jackson.databind.ObjectMapper
import xyz.robinjoon.flowbook.access.application.model.ClientMetadataDocument
import xyz.robinjoon.flowbook.access.application.model.ClientMetadataUnavailableException
import xyz.robinjoon.flowbook.access.application.port.output.ClientMetadataSource
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress
import java.net.URI
import java.net.UnknownHostException
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.net.http.HttpResponse.BodyHandlers
import java.util.concurrent.ExecutionException
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException

/**
 * 로그인하지 않은 사람도 아무 주소나 보낼 수 있다. 서버가 내부망을 대신 찌르지 않도록 공개 주소만 부르고 리다이렉트를
 * 따라가지 않는다. 응답 크기와 전체 시간도 제한한다.
 */
class HttpClientMetadataSource(
    private val json: ObjectMapper,
    private val client: HttpClient = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NEVER).build(),
) : ClientMetadataSource {
    override fun fetch(clientId: String): ClientMetadataDocument {
        val uri = URI(clientId)
        if (!isPublic(clientId, uri.host)) throw ClientMetadataUnavailableException(clientId, null)
        val response = send(clientId, uri)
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
    private fun send(
        clientId: String,
        uri: URI,
    ): HttpResponse<ByteArray> {
        val request = HttpRequest.newBuilder(uri).header("Accept", "application/json").build()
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

    private fun isPublic(
        clientId: String,
        host: String,
    ): Boolean =
        try {
            InetAddress.getAllByName(host).none(::isInternal)
        } catch (exception: UnknownHostException) {
            throw ClientMetadataUnavailableException(clientId, exception)
        }

    // Java는 공유 주소 대역 100.64.0.0/10과 IPv6 내부망 fc00::/7을 내부 주소로 알려 주지 않는다.
    private fun isInternal(address: InetAddress): Boolean {
        val bytes = address.address
        val sharedAddressSpace = address is Inet4Address && bytes[0] == 100.toByte() && (bytes[1].toInt() and 0xC0) == 0x40
        val uniqueLocal = address is Inet6Address && (bytes[0].toInt() and 0xFE) == 0xFC
        return address.isAnyLocalAddress || address.isLoopbackAddress || address.isLinkLocalAddress || address.isSiteLocalAddress ||
            address.isMulticastAddress || sharedAddressSpace || uniqueLocal
    }

    private fun JsonNode.text(field: String): String? = get(field)?.takeIf(JsonNode::isString)?.stringValue()

    private companion object {
        const val OK = 200
        const val MAX_BYTES = 64L * 1024
        const val TIMEOUT_SECONDS = 5L
    }
}
