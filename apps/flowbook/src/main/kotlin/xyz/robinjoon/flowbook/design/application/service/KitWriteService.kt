package xyz.robinjoon.flowbook.design.application.service

import org.springframework.transaction.annotation.Transactional
import xyz.robinjoon.flowbook.design.application.model.CurrentValue
import xyz.robinjoon.flowbook.design.application.model.KitOp
import xyz.robinjoon.flowbook.design.application.model.KitWrite
import xyz.robinjoon.flowbook.design.application.model.Receipt
import xyz.robinjoon.flowbook.design.application.model.Requester
import xyz.robinjoon.flowbook.design.application.port.input.BaseRequiredException
import xyz.robinjoon.flowbook.design.application.port.input.BaseUnknownException
import xyz.robinjoon.flowbook.design.application.port.input.ConflictException
import xyz.robinjoon.flowbook.design.application.port.input.NotFoundException
import xyz.robinjoon.flowbook.design.application.port.input.RejectedException
import xyz.robinjoon.flowbook.design.application.port.input.WriteKitUseCase
import xyz.robinjoon.flowbook.design.application.port.output.KitRepository
import xyz.robinjoon.flowbook.design.application.port.output.LookVerifier
import xyz.robinjoon.flowbook.design.application.port.output.ReleaseStore
import xyz.robinjoon.flowbook.design.application.port.output.SpaceRepository
import xyz.robinjoon.flowbook.design.domain.PartId
import xyz.robinjoon.flowbook.design.domain.Verdict
import xyz.robinjoon.flowbook.design.domain.kit.Kit
import xyz.robinjoon.flowbook.design.domain.kit.KitChange
import xyz.robinjoon.flowbook.design.domain.kit.Release

@Transactional
class KitWriteService(
    private val kits: KitRepository,
    private val releases: ReleaseStore,
    private val spaces: SpaceRepository,
    private val looks: LookVerifier,
    private val images: ImageCheck,
    private val journal: WriteJournal,
) : WriteKitUseCase {
    override fun write(
        requester: Requester,
        request: KitWrite,
    ): Receipt = journal.once(requester, request.mark) { apply(requester, request) }

    private fun apply(
        requester: Requester,
        request: KitWrite,
    ): Receipt {
        val space = spaces.seenBy(requester, request.space).id
        requester.requireEditor()
        val kit = (if (request.mark == null) kits.find(space) else kits.lock(space)) ?: throw NotFoundException("space")
        val changes = request.ops.filterIsInstance<KitOp.Change>().map { it.change }
        requireBase(kit, request.base, changes)
        val causes = KitCauses(request.ops)
        val changed = if (changes.isEmpty()) kit else kit.change(changes, looks::verify).orReject(causes)
        val missing = images.missing(changed, kit)
        if (missing.isNotEmpty()) throw RejectedException(causes.locate(missing, publishing = false))
        val published = if (KitOp.Publish in request.ops) changed.publish(looks::unseen).orReject(causes, publishing = true) else null
        val next = published?.kit ?: changed
        if (request.mark != null) save(requester, request, next, published?.release?.takeIf { it.version > kit.released })
        return Receipt(space, version = next.revision, released = next.released, progress = next.progress(looks))
    }

    // 초안은 지난 내용을 남기지 않아 무엇이 바뀌었는지 견줄 수 없다. 읽은 뒤에 바뀌었으면 고치려던 것의 지금 값을 돌려준다.
    private fun requireBase(
        kit: Kit,
        base: Int?,
        changes: List<KitChange>,
    ) {
        if (base == kit.revision) return
        if (base == null) throw BaseRequiredException(kit.revision)
        if (base !in 0..kit.revision) throw BaseUnknownException(kit.revision)
        throw ConflictException(kit.revision, changes.map { current(kit, it) }.distinct())
    }

    private fun current(
        kit: Kit,
        change: KitChange,
    ): CurrentValue =
        when (change) {
            is KitChange.PutToken -> token(kit, change.token.name)
            is KitChange.RemoveToken -> token(kit, change.name)
            is KitChange.PutPart -> part(kit, change.part.id)
            is KitChange.RemovePart -> part(kit, change.id)
        }

    private fun token(
        kit: Kit,
        name: String,
    ) = CurrentValue.OfToken(name, kit.draft.tokens.firstOrNull { it.name == name })

    private fun part(
        kit: Kit,
        id: PartId,
    ) = CurrentValue.OfPart(id, kit.draft.parts.firstOrNull { it.id == id })

    private fun <T> Verdict<T>.orReject(
        causes: KitCauses,
        publishing: Boolean = false,
    ): T =
        when (this) {
            is Verdict.Accepted -> value
            is Verdict.Rejected -> throw RejectedException(causes.locate(findings, publishing))
        }

    private fun save(
        requester: Requester,
        request: KitWrite,
        kit: Kit,
        release: Release?,
    ) {
        kits.save(kit)
        if (release != null) releases.add(kit.space, release, journal.revision(requester, request.summary))
    }
}
