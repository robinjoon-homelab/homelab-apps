package xyz.robinjoon.agentdocs.workspace.application.model

import xyz.robinjoon.agentdocs.workspace.domain.space.SpaceSlug

// Where to search. ordinary also finds the ordinary documents left for agents; the web and REST never ask for them.
data class SearchRange(
    val space: SpaceSlug?,
    val allSpaces: Boolean = false,
    val ordinary: Boolean = false,
)
