package xyz.robinjoon.flowbook.design.adapter.inbound.web

import jakarta.servlet.http.HttpServletRequest
import org.springframework.http.HttpStatus
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestHeader
import org.springframework.web.bind.annotation.RestController
import org.springframework.web.server.ResponseStatusException
import xyz.robinjoon.flowbook.design.application.port.input.AssetUseCase
import java.util.UUID

/**
 * 에이전트가 명령 하나로 파일을 올리는 자리. 로그인 대신 `upload` 도구가 준 일회용 비밀만 본다.
 *
 * 파일 이름과 Content-Type은 쓰지 않는다. 형식은 내용으로 정한다.
 */
@RestController
class UploadController(
    private val assets: AssetUseCase,
) {
    // 비밀이 맞는지 먼저 본다. 아무나 5MB씩 메모리에 올리게 하지 않는다.
    @PostMapping(PATH)
    fun upload(
        @RequestHeader(SECRET_HEADER) secret: String,
        request: HttpServletRequest,
    ): UploadResponse {
        assets.requireOpen(secret)
        val bytes = request.inputStream.readNBytes(MAX_BYTES + 1)
        if (bytes.size > MAX_BYTES) throw ResponseStatusException(HttpStatus.CONTENT_TOO_LARGE)
        val asset = assets.receive(secret, assets.check(bytes))
        return UploadResponse(
            asset.id,
            asset.info.format.name
                .lowercase(),
            asset.info.width,
            asset.info.height,
        )
    }

    companion object {
        const val PATH = "/api/uploads"
        const val SECRET_HEADER = "X-Upload-Token"
        const val MAX_BYTES = 5 * 1024 * 1024
    }
}

data class UploadResponse(
    val asset: UUID,
    val type: String,
    val width: Int,
    val height: Int,
)
