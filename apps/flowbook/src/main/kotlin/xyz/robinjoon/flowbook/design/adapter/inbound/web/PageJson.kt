package xyz.robinjoon.flowbook.design.adapter.inbound.web

import xyz.robinjoon.flowbook.design.application.model.FlowCard
import xyz.robinjoon.flowbook.design.application.model.FlowVersion
import xyz.robinjoon.flowbook.design.application.model.KitPage
import xyz.robinjoon.flowbook.design.application.model.SpaceCard
import xyz.robinjoon.flowbook.design.application.model.SpacePage
import xyz.robinjoon.flowbook.design.application.model.ThreadCounts
import xyz.robinjoon.flowbook.design.application.model.ThreadRow
import xyz.robinjoon.flowbook.design.application.model.ThreadView
import xyz.robinjoon.flowbook.design.domain.Input
import xyz.robinjoon.flowbook.design.domain.InputType
import xyz.robinjoon.flowbook.design.domain.kit.Part
import xyz.robinjoon.flowbook.design.domain.thread.Comment

/** 웹이 읽는 스페이스, 디자인 시스템, 버전 기록, 스레드. */
internal object PageJson {
    fun space(card: SpaceCard): Map<String, Any> =
        compact(
            "id" to card.space.id.toString(),
            "slug" to card.space.slug,
            "name" to card.space.name,
            "flows" to card.flows,
            "release" to card.release,
        ) + threads(card.threads)

    fun space(page: SpacePage): Map<String, Any> {
        val space = page.head.space
        return compact(
            "id" to space.id.toString(),
            "slug" to space.slug,
            "name" to space.name,
            "remotes" to space.remotes.map { it.value },
            "release" to page.head.release,
            "draftChanged" to page.head.draftChanged,
            "flows" to page.flows.map(::flow),
        )
    }

    private fun flow(card: FlowCard): Map<String, Any> =
        compact(
            "id" to card.flow.id.toString(),
            "path" to card.flow.label.path,
            "title" to card.flow.label.title,
            "stage" to card.flow.stage.name,
            "version" to card.flow.version,
            "updatedAt" to card.updated.at.toString(),
            "updatedBy" to person(card.updated.author, card.updated.client),
        ) + threads(card.threads)

    private fun threads(counts: ThreadCounts) = mapOf("openThreads" to counts.open, "answeredThreads" to counts.answered)

    fun kit(page: KitPage): Map<String, Any> =
        compact(
            "version" to (page.version ?: "draft"),
            "releases" to page.releases.map(::version),
            "tokens" to
                page.design.tokens.map {
                    mapOf("name" to it.name, "kind" to it.kind.name, "value" to it.value, "usage" to it.usage)
                },
            "parts" to page.design.parts.map(::part),
        )

    fun version(version: FlowVersion): Map<String, Any> =
        compact(
            "version" to version.number,
            "summary" to version.revision.summary,
            "by" to person(version.revision.author, version.revision.client),
            "at" to version.revision.at.toString(),
        )

    private fun part(part: Part): Map<String, Any> =
        compact(
            "id" to part.id.value,
            "name" to part.name,
            "role" to part.spec.role.name,
            "whenToUse" to part.usage.whenToUse,
            "whenNotToUse" to part.usage.whenNotToUse,
            "states" to part.spec.states.map { it.name },
            "inputs" to part.spec.inputs.map(::input),
            "slots" to part.spec.slots.map { slot -> mapOf("name" to slot.name, "accepts" to slot.accepts.map { it.name }) },
            "look" to part.look?.let { mapOf("html" to it.html, "css" to it.css) },
        )

    private fun input(input: Input): Map<String, Any> {
        val type = input.type
        val name =
            when (type) {
                InputType.Text -> "TEXT"
                InputType.Flag -> "FLAG"
                is InputType.Choice -> "CHOICE"
                InputType.Image -> "IMAGE"
            }
        return compact(
            "name" to input.name,
            "type" to name,
            "options" to (type as? InputType.Choice)?.options,
            "required" to input.required,
            "default" to input.default?.let(FlowJson::input),
        )
    }

    fun thread(view: ThreadView): Map<String, Any> {
        val anchor = view.thread.anchor
        return compact(
            "id" to view.thread.id.toString(),
            "status" to view.thread.status.name,
            "anchor" to compact("version" to anchor.version, "node" to anchor.node?.value, "el" to anchor.element?.value),
            "target" to view.target.name,
            "answers" to view.thread.answers,
        ) + mapOf("comments" to view.thread.comments.map(::comment))
    }

    fun thread(row: ThreadRow): Map<String, Any> =
        mapOf(
            "thread" to thread(row.thread),
            "flow" to mapOf("id" to row.flow.toString(), "title" to row.title),
            "space" to mapOf("slug" to row.space.slug, "name" to row.space.name),
        )

    private fun comment(comment: Comment): Map<String, Any> =
        compact(
            "id" to comment.id.toString(),
            "by" to person(comment.author.login, comment.author.client),
            "at" to comment.at.toString(),
            "editedAt" to comment.editedAt?.toString(),
            "body" to comment.body,
        )

    private fun person(
        login: String,
        client: String?,
    ) = compact("login" to login, "client" to client)
}
