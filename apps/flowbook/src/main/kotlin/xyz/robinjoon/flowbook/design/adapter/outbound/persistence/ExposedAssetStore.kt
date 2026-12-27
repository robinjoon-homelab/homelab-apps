package xyz.robinjoon.flowbook.design.adapter.outbound.persistence

import org.jetbrains.exposed.v1.core.ResultRow
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.inList
import org.jetbrains.exposed.v1.core.innerJoin
import org.jetbrains.exposed.v1.jdbc.insertIgnore
import org.jetbrains.exposed.v1.jdbc.select
import org.jetbrains.exposed.v1.jdbc.selectAll
import xyz.robinjoon.flowbook.design.application.model.StoredImage
import xyz.robinjoon.flowbook.design.application.model.UploadGrant
import xyz.robinjoon.flowbook.design.application.port.output.AssetStore
import xyz.robinjoon.flowbook.design.domain.SpaceId
import xyz.robinjoon.flowbook.design.domain.asset.Asset
import xyz.robinjoon.flowbook.design.domain.asset.ImageFormat
import xyz.robinjoon.flowbook.design.domain.asset.ImageInfo
import java.time.Instant
import java.time.ZoneOffset
import java.util.UUID

class ExposedAssetStore : AssetStore {
    override fun existing(
        space: SpaceId,
        ids: Set<UUID>,
    ): Set<UUID> =
        AssetsTable
            .select(AssetsTable.id)
            .where { (AssetsTable.space eq space.value) and (AssetsTable.id inList ids) }
            .map { it[AssetsTable.id] }
            .toSet()

    // 같은 그림을 동시에 올려도 하나만 남는다. 뒤에 온 쪽은 앞의 저장이 끝나기를 기다린다.
    override fun add(
        image: StoredImage,
        grant: UploadGrant,
        at: Instant,
    ): Asset {
        val asset = image.asset
        AssetContentsTable.insertIgnore {
            it[sha256] = asset.sha256
            it[bytes] = image.bytes
        }
        val added =
            AssetsTable.insertIgnore {
                it[id] = asset.id
                it[space] = asset.space.value
                it[sha256] = asset.sha256
                it[format] = asset.info.format.name
                it[width] = asset.info.width
                it[height] = asset.info.height
                it[description] = asset.description
                it[author] = grant.by.login
                it[client] = grant.by.client
                it[createdAt] = at.atOffset(ZoneOffset.UTC)
            }
        if (added.insertedCount == 1) return asset
        return AssetsTable
            .selectAll()
            .where { (AssetsTable.space eq asset.space.value) and (AssetsTable.sha256 eq asset.sha256) }
            .single()
            .let(::asset)
    }

    override fun find(id: UUID): Asset? =
        AssetsTable
            .selectAll()
            .where { AssetsTable.id eq id }
            .singleOrNull()
            ?.let(::asset)

    override fun load(id: UUID): StoredImage? =
        AssetsTable
            .innerJoin(AssetContentsTable, { sha256 }, { AssetContentsTable.sha256 })
            .selectAll()
            .where { AssetsTable.id eq id }
            .singleOrNull()
            ?.let { StoredImage(asset(it), it[AssetContentsTable.bytes]) }

    private fun asset(row: ResultRow) =
        Asset(
            id = row[AssetsTable.id],
            space = SpaceId(row[AssetsTable.space]),
            info = ImageInfo(ImageFormat.valueOf(row[AssetsTable.format]), row[AssetsTable.width], row[AssetsTable.height]),
            sha256 = row[AssetsTable.sha256],
            description = row[AssetsTable.description],
        )
}
