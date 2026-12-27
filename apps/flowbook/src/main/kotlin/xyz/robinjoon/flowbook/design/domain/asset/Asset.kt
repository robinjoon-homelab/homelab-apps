package xyz.robinjoon.flowbook.design.domain.asset

import xyz.robinjoon.flowbook.design.domain.Rule
import xyz.robinjoon.flowbook.design.domain.SpaceId
import java.util.UUID

/** 받는 그림 형식. SVG는 스크립트와 외부 주소를 담을 수 있어 받지 않는다. */
enum class ImageFormat {
    PNG,
    JPEG,
    WEBP,
    GIF,
}

/** 내용에서 읽은 형식과 크기. */
data class ImageInfo(
    val format: ImageFormat,
    val width: Int,
    val height: Int,
)

/** 스페이스에 올린 이미지 하나. 화면은 이 ID로 이미지를 가리킨다. 한 번 올리면 내용이 바뀌지 않는다. */
data class Asset(
    val id: UUID,
    val space: SpaceId,
    val info: ImageInfo,
    val sha256: String,
    val description: String,
)

enum class AssetRule : Rule {
    /** 가리킨 이미지가 이 스페이스에 없다. */
    ASSET_MISSING,
}
