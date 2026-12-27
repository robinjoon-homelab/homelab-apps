package xyz.robinjoon.flowbook.design.adapter.inbound.web.mcp

import io.modelcontextprotocol.json.McpJsonMapper
import io.modelcontextprotocol.spec.McpError
import io.modelcontextprotocol.spec.McpSchema
import org.springframework.http.HttpStatus
import org.springframework.http.HttpStatusCode
import org.springframework.http.MediaType
import org.springframework.web.servlet.function.EntityResponse
import org.springframework.web.servlet.function.HandlerFilterFunction
import org.springframework.web.servlet.function.HandlerFunction
import org.springframework.web.servlet.function.ServerRequest
import org.springframework.web.servlet.function.ServerResponse

/**
 * MCP SDK를 감싸 받을 크기를 정하고 오류를 짧게 만든다.
 *
 * SDK는 읽지 못한 요청에 예외 객체를 그대로 실어 답한다. 그대로 두면 클래스 이름과 줄 번호가 밖으로 나간다.
 */
internal class McpEnvelope(
    private val mapper: McpJsonMapper,
) : HandlerFilterFunction<ServerResponse, ServerResponse> {
    override fun filter(
        request: ServerRequest,
        next: HandlerFunction<ServerResponse>,
    ): ServerResponse {
        // 길이를 밝히지 않은 본문도 있으므로 한도보다 한 바이트 더 읽어 본다.
        val body = request.servletRequest().inputStream.readNBytes(MAX_BYTES + 1)
        if (body.size > MAX_BYTES) {
            return error(HttpStatus.CONTENT_TOO_LARGE, McpSchema.ErrorCodes.INVALID_REQUEST, "Request too large: at most $MAX_BYTES bytes")
        }
        if (!wellFormed(body)) return error(HttpStatus.BAD_REQUEST, McpSchema.ErrorCodes.INVALID_PARAMS, "Invalid params")
        val response = next.handle(ServerRequest.from(request).body(body).build())
        val failure = ((response as? EntityResponse<*>)?.entity() as? McpError)?.jsonRpcError ?: return response
        return error(response.statusCode(), failure.code(), failure.message())
    }

    // SDK는 형식이 틀린 params를 처리하다 실패하고 서버 오류로 답한다. SDK와 같은 형식으로 먼저 옮겨 보고 요청 오류로 답한다.
    private fun wellFormed(body: ByteArray): Boolean {
        val request = runCatching { McpSchema.deserializeJsonRpcMessage(mapper, body.decodeToString()) }.getOrNull()
        val type = (request as? McpSchema.JSONRPCRequest)?.let { params[it.method()] } ?: return true
        return runCatching { mapper.convertValue(request.params() ?: emptyMap<String, Any>(), type) }.isSuccess
    }

    private fun error(
        status: HttpStatusCode,
        code: Int,
        message: String,
    ): ServerResponse =
        ServerResponse
            .status(status)
            .contentType(MediaType.APPLICATION_JSON)
            .body(mapOf("jsonrpc" to "2.0", "id" to null, "error" to mapOf("code" to code, "message" to message)))

    private companion object {
        const val MAX_BYTES = 2 * 1024 * 1024
        val params =
            mapOf(
                McpSchema.METHOD_INITIALIZE to McpSchema.InitializeRequest::class.java,
                McpSchema.METHOD_TOOLS_LIST to McpSchema.PaginatedRequest::class.java,
                McpSchema.METHOD_TOOLS_CALL to McpSchema.CallToolRequest::class.java,
            )
    }
}
