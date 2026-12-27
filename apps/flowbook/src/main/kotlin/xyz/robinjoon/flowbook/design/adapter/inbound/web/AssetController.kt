package xyz.robinjoon.flowbook.design.adapter.inbound.web

import org.springframework.http.CacheControl
import org.springframework.http.MediaType
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.RestController
import org.springframework.web.context.request.WebRequest
import xyz.robinjoon.flowbook.application.model.CallerPrincipal
import xyz.robinjoon.flowbook.design.application.port.input.AssetUseCase
import xyz.robinjoon.flowbook.design.domain.asset.ImageFormat
import java.time.Duration
import java.util.UUID

@RestController
class AssetController(
    private val assets: AssetUseCase,
) {
    // 올린 이미지는 바뀌지 않으므로 브라우저가 다시 묻지 않게 한다. 다시 물어도 바이트는 읽지 않는다.
    @GetMapping("/api/assets/{id}/content")
    fun content(
        principal: CallerPrincipal,
        @PathVariable id: UUID,
        request: WebRequest,
    ): ResponseEntity<ByteArray>? {
        val requester = principal.requester()
        if (request.checkNotModified("\"${assets.find(requester, id).sha256}\"")) return null
        val image = assets.load(requester, id)
        return ResponseEntity
            .ok()
            .contentType(types.getValue(image.asset.info.format))
            .cacheControl(CacheControl.maxAge(Duration.ofDays(365)).cachePrivate().immutable())
            .header("X-Content-Type-Options", "nosniff")
            .body(image.bytes)
    }

    private companion object {
        val types =
            mapOf(
                ImageFormat.PNG to MediaType.IMAGE_PNG,
                ImageFormat.JPEG to MediaType.IMAGE_JPEG,
                ImageFormat.WEBP to MediaType.valueOf("image/webp"),
                ImageFormat.GIF to MediaType.IMAGE_GIF,
            )
    }
}
