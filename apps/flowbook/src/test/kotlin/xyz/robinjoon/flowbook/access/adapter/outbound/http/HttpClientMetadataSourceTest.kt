package xyz.robinjoon.flowbook.access.adapter.outbound.http

import io.mockk.every
import io.mockk.mockk
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test
import tools.jackson.databind.json.JsonMapper
import xyz.robinjoon.flowbook.access.application.model.ClientMetadataDocument
import xyz.robinjoon.flowbook.access.application.model.ClientMetadataUnavailableException
import java.io.IOException
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.util.concurrent.CompletableFuture

class HttpClientMetadataSourceTest {
    private val client = mockk<HttpClient>()
    private val source = HttpClientMetadataSource(JsonMapper.shared(), client)
    private val clientId = "https://claude.ai/oauth/claude-code-client-metadata"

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
