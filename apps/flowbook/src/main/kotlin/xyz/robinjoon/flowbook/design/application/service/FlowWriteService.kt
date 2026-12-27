package xyz.robinjoon.flowbook.design.application.service

import org.springframework.transaction.annotation.Transactional
import xyz.robinjoon.flowbook.design.application.model.CurrentValue
import xyz.robinjoon.flowbook.design.application.model.FlowAim
import xyz.robinjoon.flowbook.design.application.model.FlowWrite
import xyz.robinjoon.flowbook.design.application.model.Receipt
import xyz.robinjoon.flowbook.design.application.model.Requester
import xyz.robinjoon.flowbook.design.application.port.input.BaseRequiredException
import xyz.robinjoon.flowbook.design.application.port.input.BaseUnknownException
import xyz.robinjoon.flowbook.design.application.port.input.ConflictException
import xyz.robinjoon.flowbook.design.application.port.input.NotFoundException
import xyz.robinjoon.flowbook.design.application.port.input.RejectedException
import xyz.robinjoon.flowbook.design.application.port.input.TrashedException
import xyz.robinjoon.flowbook.design.application.port.input.WriteFlowUseCase
import xyz.robinjoon.flowbook.design.application.port.output.FlowRepository
import xyz.robinjoon.flowbook.design.application.port.output.SpaceRepository
import xyz.robinjoon.flowbook.design.application.port.output.ThreadRepository
import xyz.robinjoon.flowbook.design.domain.Verdict
import xyz.robinjoon.flowbook.design.domain.flow.Flow
import xyz.robinjoon.flowbook.design.domain.flow.FlowChange
import xyz.robinjoon.flowbook.design.domain.flow.FlowId
import xyz.robinjoon.flowbook.design.domain.flow.FlowTarget
import xyz.robinjoon.flowbook.design.domain.thread.Thread
import xyz.robinjoon.flowbook.design.domain.thread.ThreadId
import java.util.UUID

@Transactional
class FlowWriteService(
    private val flows: FlowRepository,
    private val spaces: SpaceRepository,
    private val threads: ThreadRepository,
    private val versions: KitVersions,
    private val images: ImageCheck,
    private val journal: WriteJournal,
) : WriteFlowUseCase {
    override fun write(
        requester: Requester,
        request: FlowWrite,
    ): Receipt = journal.once(requester, request.mark) { apply(requester, request) }

    private fun apply(
        requester: Requester,
        request: FlowWrite,
    ): Receipt {
        val flow = aimed(requester, request)
        requester.requireEditor()
        if (flow.trashedAt != null) throw TrashedException()
        val answered = request.answering?.let { thread(flow, it) }
        val catalog = versions.after(request.ops, flow)
        val plan = FlowOpReader(flow, catalog, request.ops).read()
        if (request.aim is FlowAim.Existing) requireNoOverlap(flow, request.aim.base, plan.changes)
        val causes = FlowCauses(request.ops, plan, flow, catalog)
        if (plan.problems.isNotEmpty()) throw RejectedException(plan.problems)
        val next =
            when (val verdict = flow.change(plan.changes)) {
                is Verdict.Accepted -> verdict.value
                is Verdict.Rejected -> throw RejectedException(causes.locate(verdict.findings, flow.left))
            }
        val missing = images.missing(next, flow)
        if (missing.isNotEmpty()) throw RejectedException(causes.locate(missing, emptyList()))
        if (request.mark != null) {
            save(requester, request, next)
            // 상태는 바꾸지 않는다. 답변함은 에이전트가 무엇을 고쳤는지 댓글로 알릴 때 바꾼다.
            answered?.let { threads.save(it.answeredWith(next.version)) }
        }
        return receipt(flow, next, created = request.aim is FlowAim.New && request.mark != null)
    }

    // 판정만 할 때는 다른 요청을 막지 않는다.
    private fun aimed(
        requester: Requester,
        request: FlowWrite,
    ): Flow =
        when (val aim = request.aim) {
            is FlowAim.New -> Flow.start(FlowId(UUID.randomUUID()), spaces.seenBy(requester, aim.space).id, aim.label)
            is FlowAim.Existing -> (if (request.mark == null) flows.find(aim.flow) else flows.lock(aim.flow)).seenBy(requester)
        }

    private fun thread(
        flow: Flow,
        id: ThreadId,
    ): Thread = threads.find(id)?.takeIf { it.flow == flow.id } ?: throw NotFoundException("answering")

    private fun requireNoOverlap(
        flow: Flow,
        base: Int?,
        changes: List<FlowChange>,
    ) {
        if (base == flow.version) return
        if (base == null) throw BaseRequiredException(flow.version)
        val read = base.takeIf { it in 1..flow.version }?.let { flows.contentAt(flow.id, it) } ?: throw BaseUnknownException(flow.version)
        val overlaps = flow.overlaps(changes, read)
        if (overlaps.isNotEmpty()) throw ConflictException(flow.version, overlaps.map { current(flow, it) })
    }

    private fun current(
        flow: Flow,
        target: FlowTarget,
    ): CurrentValue =
        when (target) {
            is FlowTarget.OfNode -> {
                CurrentValue.OfNode(target.id, flow.graph.node(target.id))
            }

            is FlowTarget.OfBody -> {
                CurrentValue.OfBody(
                    target.node,
                    flow.content.bodies[target.node]?.let(MarkupWriter(flow.content.kit)::write),
                )
            }

            FlowTarget.OfFrame -> {
                CurrentValue.OfFrame(flow.content.frame)
            }

            FlowTarget.OfKit -> {
                CurrentValue.OfKitVersion(flow.content.kit?.version)
            }
        }

    private fun save(
        requester: Requester,
        request: FlowWrite,
        flow: Flow,
    ) {
        val revision = journal.revision(requester, request.summary)
        if (request.aim is FlowAim.New) flows.add(flow, revision) else flows.save(flow, revision)
    }

    private fun receipt(
        before: Flow,
        flow: Flow,
        created: Boolean,
    ) = Receipt(
        space = flow.space,
        created = flow.id.value.takeIf { created },
        version = flow.version,
        progress = flow.progressFrom(before),
    )
}
