package xyz.robinjoon.flowbook.access.adapter.outbound.http

import io.mockk.every
import io.mockk.mockk
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import tools.jackson.databind.json.JsonMapper
import xyz.robinjoon.flowbook.access.application.model.ClientMetadataDocument
import xyz.robinjoon.flowbook.access.application.model.ClientMetadataUnavailableException
import java.io.IOException
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.util.concurrent.CompletableFuture

/** IP를 직접 적은 주소만 써서 이름을 찾으러 네트워크에 나가지 않는다. */
class HttpClientMetadataSourceTest {
    private val client = mockk<HttpClient>()
    private val source = HttpClientMetadataSource(JsonMapper.shared(), client)
    private val clientId = "https://93.184.216.34/oauth/client-metadata"

    @Test
    fun `서버가 확인하는 값만 읽는다`() {
        answer(
            response(
                200,
                """{"client_id":"$clientId","client_name":"Claude Code","redirect_uris":["http://localhost/callback",1],""" +
                    """"token_endpoint_auth_method":"none","logo_uri":"https://claude.ai/logo.png"}""",
            ),
        )

        assertThat(source.fetch(clientId))
            .isEqualTo(ClientMetadataDocument(clientId, "Claude Code", listOf("http://localhost/callback"), "none"))
    }

    @Test
    fun `실패한 응답과 JSON이 아닌 본문, 끊긴 연결은 읽지 못한 것으로 본다`() {
        answer(response(302, ""), response(200, "<html>"), CompletableFuture.failedFuture(IOException("body exceeds the limit")))

        repeat(3) { assertThatThrownBy { source.fetch(clientId) }.isInstanceOf(ClientMetadataUnavailableException::class.java) }
    }

    @ParameterizedTest
    @ValueSource(
        strings = ["127.0.0.1", "10.0.0.1", "192.168.0.1", "169.254.169.254", "100.64.0.1", "0.0.0.0", "[::1]", "[fd00::1]", "[fe80::1]"],
    )
    fun `내부망 주소는 부르지 않는다`(host: String) {
        answer(response(200, """{"client_id":"https://$host/client"}"""))

        assertThatThrownBy { source.fetch("https://$host/client") }.isInstanceOf(ClientMetadataUnavailableException::class.java)
    }

    private fun answer(vararg responses: CompletableFuture<HttpResponse<ByteArray>>) {
        every { client.sendAsync(any<HttpRequest>(), any<HttpResponse.BodyHandler<ByteArray>>()) } returnsMany responses.toList()
    }

    private fun response(
        status: Int,
        content: String,
    ): CompletableFuture<HttpResponse<ByteArray>> =
        CompletableFuture.completedFuture(
            mockk {
                every { statusCode() } returns status
                every { body() } returns content.toByteArray()
            },
        )
}
