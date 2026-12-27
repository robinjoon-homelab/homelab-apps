package xyz.robinjoon.flowbook.design.application.service

import org.springframework.transaction.annotation.Transactional
import xyz.robinjoon.flowbook.design.application.model.LocatedFinding
import xyz.robinjoon.flowbook.design.application.model.Management
import xyz.robinjoon.flowbook.design.application.model.Progress
import xyz.robinjoon.flowbook.design.application.model.Receipt
import xyz.robinjoon.flowbook.design.application.model.RequestMark
import xyz.robinjoon.flowbook.design.application.model.Requester
import xyz.robinjoon.flowbook.design.application.port.input.BaseRequiredException
import xyz.robinjoon.flowbook.design.application.port.input.BaseUnknownException
import xyz.robinjoon.flowbook.design.application.port.input.ConflictException
import xyz.robinjoon.flowbook.design.application.port.input.ForbiddenException
import xyz.robinjoon.flowbook.design.application.port.input.ManageUseCase
import xyz.robinjoon.flowbook.design.application.port.input.NotFoundException
import xyz.robinjoon.flowbook.design.application.port.input.RejectedException
import xyz.robinjoon.flowbook.design.application.port.input.TrashedException
import xyz.robinjoon.flowbook.design.application.port.output.FlowRepository
import xyz.robinjoon.flowbook.design.application.port.output.KitRepository
import xyz.robinjoon.flowbook.design.application.port.output.SpaceRepository
import xyz.robinjoon.flowbook.design.domain.SpaceId
import xyz.robinjoon.flowbook.design.domain.Verdict
import xyz.robinjoon.flowbook.design.domain.flow.Flow
import xyz.robinjoon.flowbook.design.domain.flow.FlowId
import xyz.robinjoon.flowbook.design.domain.kit.Kit
import xyz.robinjoon.flowbook.design.domain.space.Space
import java.util.UUID

@Transactional
class ManageService(
    private val spaces: SpaceRepository,
    private val kits: KitRepository,
    private val flows: FlowRepository,
    private val journal: WriteJournal,
) : ManageUseCase {
    override fun manage(
        requester: Requester,
        management: Management,
        mark: RequestMark?,
    ): Receipt = journal.once(requester, mark) { apply(requester, management) }

    private fun apply(
        requester: Requester,
        management: Management,
    ): Receipt =
        when (management) {
            is Management.CreateSpace -> create(requester, management)
            is Management.LinkRemote -> space(requester, management.space) { it.link(management.remote) }
            is Management.RenameSpace -> space(requester, management.space) { it.rename(management.name) }
            is Management.RenameFlow -> relabel(requester, management.flow) { it.relabel(it.label.titled(management.title)) }
            is Management.MoveFlow -> relabel(requester, management.flow) { it.relabel(it.label.moved(management.path)) }
            is Management.TrashFlow -> flow(requester, management.flow) { it.trash(journal.now()) }
            is Management.UntrashFlow -> flow(requester, management.flow, Flow::untrash)
            is Management.RestoreFlow -> restore(requester, management)
        }

    // 스페이스를 만들면 어느 스페이스든 다룰 수 있어야 한다. 고른 스페이스만 받은 연결은 새 스페이스를 볼 수도 없다.
    private fun create(
        requester: Requester,
        management: Management.CreateSpace,
    ): Receipt {
        requester.requireEditor()
        if (requester.spaces != null) throw ForbiddenException()
        val space = Space.create(SpaceId(UUID.randomUUID()), management.name, management.slug)
        spaces.add(management.remote?.let(space::link) ?: space)
        kits.add(Kit.start(space.id))
        return Receipt(space.id, created = space.id.value)
    }

    private fun space(
        requester: Requester,
        ref: String,
        change: (Space) -> Space,
    ): Receipt {
        val id = spaces.seenBy(requester, ref).id
        requester.requireEditor()
        // 잠근 뒤에 다시 읽지 않으면 동시에 고친 이름이나 주소를 옛 값으로 덮어쓴다.
        spaces.save(change(checkNotNull(spaces.lock(id))))
        return Receipt(id)
    }

    private fun relabel(
        requester: Requester,
        id: FlowId,
        change: (Flow) -> Flow,
    ): Receipt = flow(requester, id) { if (it.trashedAt == null) change(it) else throw TrashedException() }

    private fun flow(
        requester: Requester,
        id: FlowId,
        change: (Flow) -> Flow,
    ): Receipt {
        val flow = flows.lock(id).seenBy(requester)
        requester.requireEditor()
        flows.relabel(change(flow))
        return Receipt(flow.space)
    }

    // 흐름 전체를 바꾸므로 읽은 뒤에 무엇이든 바뀌었으면 겹친 것이다.
    private fun restore(
        requester: Requester,
        management: Management.RestoreFlow,
    ): Receipt {
        val flow = flows.lock(management.flow).seenBy(requester)
        requester.requireEditor()
        if (flow.trashedAt != null) throw TrashedException()
        val base = management.base ?: throw BaseRequiredException(flow.version)
        if (base !in 1..flow.version) throw BaseUnknownException(flow.version)
        if (base != flow.version) throw ConflictException(flow.version, emptyList())
        val earlier = flows.contentAt(flow.id, management.version) ?: throw NotFoundException("version")
        val next =
            when (val verdict = flow.revert(earlier)) {
                is Verdict.Accepted -> verdict.value
                is Verdict.Rejected -> throw RejectedException(verdict.findings.map(::LocatedFinding))
            }
        flows.save(next, journal.revision(requester, "버전 ${management.version} 복원"))
        return Receipt(flow.space, version = next.version, progress = next.progressFrom(flow))
    }
}
