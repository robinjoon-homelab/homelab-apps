package xyz.robinjoon.flowbook.design.application.service

import org.springframework.transaction.annotation.Propagation
import org.springframework.transaction.annotation.Transactional
import xyz.robinjoon.flowbook.application.port.output.LiveConnections
import xyz.robinjoon.flowbook.design.application.model.CheckedImage
import xyz.robinjoon.flowbook.design.application.model.Requester
import xyz.robinjoon.flowbook.design.application.model.StoredImage
import xyz.robinjoon.flowbook.design.application.model.UploadGrant
import xyz.robinjoon.flowbook.design.application.model.UploadTicket
import xyz.robinjoon.flowbook.design.application.model.Uploader
import xyz.robinjoon.flowbook.design.application.port.input.AssetUseCase
import xyz.robinjoon.flowbook.design.application.port.input.ForbiddenException
import xyz.robinjoon.flowbook.design.application.port.input.NotAnImageException
import xyz.robinjoon.flowbook.design.application.port.input.NotFoundException
import xyz.robinjoon.flowbook.design.application.port.input.UploadClosedException
import xyz.robinjoon.flowbook.design.application.port.output.AssetStore
import xyz.robinjoon.flowbook.design.application.port.output.ImageInspector
import xyz.robinjoon.flowbook.design.application.port.output.SpaceRepository
import xyz.robinjoon.flowbook.design.application.port.output.UploadGrantStore
import xyz.robinjoon.flowbook.design.domain.InvalidValueException
import xyz.robinjoon.flowbook.design.domain.MAX_NOTE
import xyz.robinjoon.flowbook.design.domain.asset.Asset
import xyz.robinjoon.flowbook.design.domain.hasVisibleText
import java.security.MessageDigest
import java.security.SecureRandom
import java.time.Clock
import java.time.Duration
import java.util.Base64
import java.util.HexFormat
import java.util.UUID

@Transactional
class AssetService(
    private val assets: AssetStore,
    private val grants: UploadGrantStore,
    private val spaces: SpaceRepository,
    private val inspector: ImageInspector,
    private val connections: LiveConnections,
    private val clock: Clock,
) : AssetUseCase {
    private val random = SecureRandom()

    override fun grant(
        requester: Requester,
        space: String,
        description: String,
    ): UploadTicket {
        val target = spaces.seenBy(requester, space).id
        requester.requireEditor()
        val by = Uploader(requester.connection ?: throw ForbiddenException(), requester.login, requester.client)
        if (!description.hasVisibleText() || description.length > MAX_NOTE) throw InvalidValueException("description")
        val secret = Base64.getUrlEncoder().withoutPadding().encodeToString(ByteArray(SECRET_BYTES).also(random::nextBytes))
        val now = clock.instant()
        val expiresAt = now + lifetime
        grants.add(UploadGrant(hash(secret), target, description, by, expiresAt), now)
        return UploadTicket(secret, expiresAt)
    }

    override fun requireOpen(secret: String) {
        usable(grants.find(hash(secret)))
    }

    // 큰 그림을 푸는 동안 데이터베이스 연결을 잡고 있지 않는다.
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    override fun check(bytes: ByteArray): CheckedImage = CheckedImage(inspector.inspect(bytes) ?: throw NotAnImageException(), bytes)

    override fun receive(
        secret: String,
        image: CheckedImage,
    ): Asset {
        val grant = usable(grants.lock(hash(secret)))
        val asset = Asset(UUID.randomUUID(), grant.space, image.info, hash(image.bytes), grant.description)
        grants.remove(grant.secretHash)
        return assets.add(StoredImage(asset, image.bytes), grant, clock.instant())
    }

    override fun find(
        requester: Requester,
        id: UUID,
    ): Asset = assets.find(id)?.takeIf { requester.sees(it.space) } ?: throw NotFoundException("asset")

    override fun load(
        requester: Requester,
        id: UUID,
    ): StoredImage = assets.load(id)?.takeIf { requester.sees(it.asset.space) } ?: throw NotFoundException("asset")

    // 업로드는 토큰 없이 오므로, 허가를 받은 뒤에 회수한 연결도 여기서 막아야 한다.
    private fun usable(grant: UploadGrant?): UploadGrant =
        grant?.takeIf { clock.instant().isBefore(it.expiresAt) && connections.isLive(it.by.connection) } ?: throw UploadClosedException()

    private fun hash(text: String): String = hash(text.toByteArray())

    private fun hash(bytes: ByteArray): String = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes))

    private companion object {
        const val SECRET_BYTES = 32
        val lifetime: Duration = Duration.ofMinutes(10)
    }
}
