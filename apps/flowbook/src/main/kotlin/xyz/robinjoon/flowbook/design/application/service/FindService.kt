package xyz.robinjoon.flowbook.design.application.service

import org.springframework.transaction.annotation.Transactional
import xyz.robinjoon.flowbook.design.application.model.FindRequest
import xyz.robinjoon.flowbook.design.application.model.FlowCursor
import xyz.robinjoon.flowbook.design.application.model.FlowListQuery
import xyz.robinjoon.flowbook.design.application.model.Listing
import xyz.robinjoon.flowbook.design.application.model.Requester
import xyz.robinjoon.flowbook.design.application.model.SpaceRow
import xyz.robinjoon.flowbook.design.application.port.input.FindUseCase
import xyz.robinjoon.flowbook.design.application.port.output.FlowListStore
import xyz.robinjoon.flowbook.design.application.port.output.SpaceRepository
import xyz.robinjoon.flowbook.design.domain.space.Space

@Transactional(readOnly = true)
class FindService(
    private val spaces: SpaceRepository,
    private val flows: FlowListStore,
) : FindUseCase {
    override fun find(
        requester: Requester,
        request: FindRequest,
    ): Listing {
        val seen = spaces.findAll(requester.spaces).filter { it.matches(request) }
        val query = FlowListQuery(seen.map { it.id }.toSet(), request.text, request.trashed, request.after, PAGE + 1)
        val rows = if (seen.isEmpty()) emptyList() else flows.list(query)
        val page = rows.take(PAGE)
        return Listing(
            spaces =
                if (request.after ==
                    null
                ) {
                    seen.filter { it.mentions(request.text) }.map { SpaceRow(it.id, it.name, it.slug) }
                } else {
                    emptyList()
                },
            flows = page,
            next = page.lastOrNull()?.takeIf { rows.size > PAGE }?.let { FlowCursor(it.label.path, it.id) },
        )
    }

    private fun Space.matches(request: FindRequest): Boolean =
        (request.remote == null || request.remote in remotes) &&
            (request.space == null || request.space == slug || request.space == id.toString())

    private fun Space.mentions(text: String?): Boolean =
        text == null || name.contains(text, ignoreCase = true) || slug.contains(text, ignoreCase = true)

    private companion object {
        const val PAGE = 50
    }
}
