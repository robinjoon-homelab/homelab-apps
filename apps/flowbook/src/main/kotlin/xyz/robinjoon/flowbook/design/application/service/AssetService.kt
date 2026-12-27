package xyz.robinjoon.flowbook.design.application.service

import org.springframework.transaction.annotation.Transactional
import xyz.robinjoon.flowbook.design.application.model.Requester
import xyz.robinjoon.flowbook.design.application.model.StoredImage
import xyz.robinjoon.flowbook.design.application.model.UploadGrant
import xyz.robinjoon.flowbook.design.application.model.UploadTicket
import xyz.robinjoon.flowbook.design.application.port.input.AssetUseCase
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
        if (!description.hasVisibleText() || description.length > MAX_NOTE) throw InvalidValueException("description")
        val secret = Base64.getUrlEncoder().withoutPadding().encodeToString(ByteArray(SECRET_BYTES).also(random::nextBytes))
        val now = clock.instant()
        val expiresAt = now + lifetime
        grants.add(UploadGrant(hash(secret), target, description, requester.login, requester.client, expiresAt), now)
        return UploadTicket(secret, expiresAt)
    }

    override fun requireOpen(secret: String) {
        usable(grants.find(hash(secret)))
    }

    override fun receive(
        secret: String,
        bytes: ByteArray,
    ): Asset {
        val grant = usable(grants.lock(hash(secret)))
        val info = inspector.inspect(bytes) ?: throw NotAnImageException()
        val asset = Asset(UUID.randomUUID(), grant.space, info, hash(bytes), grant.description)
        grants.remove(grant.secretHash)
        return assets.add(StoredImage(asset, bytes), grant, clock.instant())
    }

    override fun find(
        requester: Requester,
        id: UUID,
    ): Asset = assets.find(id)?.takeIf { requester.sees(it.space) } ?: throw NotFoundException("asset")

    override fun load(
        requester: Requester,
        id: UUID,
    ): StoredImage = assets.load(id)?.takeIf { requester.sees(it.asset.space) } ?: throw NotFoundException("asset")

    private fun usable(grant: UploadGrant?): UploadGrant =
        grant?.takeIf { clock.instant().isBefore(it.expiresAt) } ?: throw UploadClosedException()

    private fun hash(text: String): String = hash(text.toByteArray())

    private fun hash(bytes: ByteArray): String = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes))

    private companion object {
        const val SECRET_BYTES = 32
        val lifetime: Duration = Duration.ofMinutes(10)
    }
}
