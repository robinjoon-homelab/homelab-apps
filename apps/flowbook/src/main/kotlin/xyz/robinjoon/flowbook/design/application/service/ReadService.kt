package xyz.robinjoon.flowbook.design.application.service

import org.springframework.transaction.annotation.Transactional
import xyz.robinjoon.flowbook.design.application.model.Answer
import xyz.robinjoon.flowbook.design.application.model.KitChoice
import xyz.robinjoon.flowbook.design.application.model.Question
import xyz.robinjoon.flowbook.design.application.model.ReadAim
import xyz.robinjoon.flowbook.design.application.model.ReadRequest
import xyz.robinjoon.flowbook.design.application.model.ReadResult
import xyz.robinjoon.flowbook.design.application.model.Requester
import xyz.robinjoon.flowbook.design.application.port.input.NotFoundException
import xyz.robinjoon.flowbook.design.application.port.input.ReadUseCase
import xyz.robinjoon.flowbook.design.application.port.output.FlowRepository
import xyz.robinjoon.flowbook.design.application.port.output.KitRepository
import xyz.robinjoon.flowbook.design.application.port.output.ReleaseStore
import xyz.robinjoon.flowbook.design.application.port.output.SpaceRepository
import xyz.robinjoon.flowbook.design.domain.SpaceId
import xyz.robinjoon.flowbook.design.domain.flow.Flow
import xyz.robinjoon.flowbook.design.domain.flow.changedSince
import xyz.robinjoon.flowbook.design.domain.kit.Kit

@Transactional(readOnly = true)
class ReadService(
    private val flows: FlowRepository,
    private val spaces: SpaceRepository,
    private val kits: KitRepository,
    private val releases: ReleaseStore,
) : ReadUseCase {
    override fun read(
        requester: Requester,
        request: ReadRequest,
    ): ReadResult =
        when (val aim = request.aim) {
            is ReadAim.OfFlow -> {
                val flow = flows.find(aim.flow).seenBy(requester)
                val answers = FlowAnswers(flow)
                request.answered(flow.version) { answer(flow, answers, it, request.since) }
            }

            is ReadAim.OfSpace -> {
                val kit = kits.find(spaces.seenBy(requester, aim.space).id) ?: throw NotFoundException("space")
                request.answered(kit.revision) { answer(kit, it) }
            }
        }

    private fun ReadRequest.answered(
        version: Int,
        answer: (Question) -> Answer,
    ) = ReadResult(version, if (since == version) null else questions.map(answer))

    private fun answer(
        flow: Flow,
        answers: FlowAnswers,
        question: Question,
        since: Int?,
    ): Answer =
        when (question) {
            Question.Status -> answers.status()
            is Question.GraphAround -> answers.graph(question.node)
            is Question.ScreenText -> answers.screen(question)
            is Question.Rows -> answers.rows(question.node)
            is Question.Search -> answers.search(question.filter)
            is Question.Kit -> kit(flow.space, question.choice, flow.content.kit?.version)
            Question.Changes -> changes(flow, since)
            Question.Versions -> Answer.OfVersions(flows.versions(flow.id, MAX_VERSIONS))
        }

    private fun changes(
        flow: Flow,
        since: Int?,
    ): Answer {
        val before = since?.let { flows.contentAt(flow.id, it) } ?: return Answer.Missing("since")
        return Answer.OfChanges(flow.content.changedSince(before))
    }

    private fun answer(
        kit: Kit,
        question: Question,
    ): Answer =
        when (question) {
            Question.Status -> Answer.OfKitStatus(kit.released, kit.unpublishable)
            is Question.Kit -> kit(kit.space, question.choice, kit.released.takeIf { it > 0 })
            else -> Answer.Missing("flow")
        }

    private fun kit(
        space: SpaceId,
        choice: KitChoice,
        usual: Int?,
    ): Answer {
        val version =
            when (choice) {
                KitChoice.Usual -> usual ?: kits.find(space)?.released?.takeIf { it > 0 }
                KitChoice.Draft -> null
                is KitChoice.Released -> choice.version
            }
        val design = if (version == null) kits.find(space)?.draft else releases.find(space, version)?.design
        return design?.let { Answer.OfKit(version, it) } ?: Answer.Missing("version")
    }

    private companion object {
        const val MAX_VERSIONS = 20
    }
}
