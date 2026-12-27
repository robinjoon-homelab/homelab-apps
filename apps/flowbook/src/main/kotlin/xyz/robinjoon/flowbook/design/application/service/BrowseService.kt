package xyz.robinjoon.flowbook.design.application.service

import org.springframework.transaction.annotation.Transactional
import xyz.robinjoon.flowbook.design.application.model.FlowMark
import xyz.robinjoon.flowbook.design.application.model.FlowPage
import xyz.robinjoon.flowbook.design.application.model.FlowVersion
import xyz.robinjoon.flowbook.design.application.model.KitChoice
import xyz.robinjoon.flowbook.design.application.model.KitPage
import xyz.robinjoon.flowbook.design.application.model.Requester
import xyz.robinjoon.flowbook.design.application.model.SpaceCard
import xyz.robinjoon.flowbook.design.application.model.SpaceHead
import xyz.robinjoon.flowbook.design.application.model.SpacePage
import xyz.robinjoon.flowbook.design.application.model.SpaceRow
import xyz.robinjoon.flowbook.design.application.port.input.BrowseUseCase
import xyz.robinjoon.flowbook.design.application.port.input.NotFoundException
import xyz.robinjoon.flowbook.design.application.port.output.BrowseStore
import xyz.robinjoon.flowbook.design.application.port.output.FlowRepository
import xyz.robinjoon.flowbook.design.application.port.output.SpaceRepository
import xyz.robinjoon.flowbook.design.domain.flow.FlowId

@Transactional(readOnly = true)
class BrowseService(
    private val pages: BrowseStore,
    private val flows: FlowRepository,
    private val spaces: SpaceRepository,
    private val versions: KitVersions,
) : BrowseUseCase {
    override fun spaces(requester: Requester): List<SpaceCard> = pages.spaces(requester.spaces)

    override fun space(
        requester: Requester,
        slug: String,
    ): SpacePage {
        val head = seen(requester, slug)
        return SpacePage(head, pages.flows(head.space.id))
    }

    override fun kit(
        requester: Requester,
        slug: String,
        choice: KitChoice,
    ): KitPage {
        val head = seen(requester, slug)
        val (version, design) = versions.chosen(head.space.id, choice, head.release) ?: throw NotFoundException("version")
        return KitPage(version, pages.releases(head.space.id, MAX_VERSIONS), design)
    }

    override fun flow(
        requester: Requester,
        id: FlowId,
        version: Int?,
    ): FlowPage {
        val now = flows.find(id).seenBy(requester)
        if (now.trashedAt != null) throw NotFoundException("flow")
        val shown =
            if (version == null || version == now.version) {
                now
            } else {
                now.asOf(version, flows.contentAt(id, version) ?: throw NotFoundException("version"))
            }
        val space = checkNotNull(spaces.find(now.space)) { "The space of a stored flow is missing." }
        return FlowPage(shown, now.version, SpaceRow(space.id, space.name, space.slug))
    }

    override fun versions(
        requester: Requester,
        id: FlowId,
    ): List<FlowVersion> {
        mark(requester, id)
        return flows.versions(id, MAX_VERSIONS)
    }

    override fun mark(
        requester: Requester,
        id: FlowId,
    ): FlowMark = pages.mark(id)?.takeIf { requester.sees(it.space.id) } ?: throw NotFoundException("flow")

    private fun seen(
        requester: Requester,
        slug: String,
    ): SpaceHead = pages.space(slug)?.takeIf { requester.sees(it.space.id) } ?: throw NotFoundException("space")

    private companion object {
        const val MAX_VERSIONS = 200
    }
}
