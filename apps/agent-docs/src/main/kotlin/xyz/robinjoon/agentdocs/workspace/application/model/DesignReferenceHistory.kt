package xyz.robinjoon.agentdocs.workspace.application.model

import xyz.robinjoon.agentdocs.workspace.domain.document.InvalidDocumentException

// Equality must include both the reference's location and the complete input at that location.
// The adapter supplies structurally comparable values so object key order has no effect.
internal data class DesignReference<T>(
    val site: List<String>,
    val value: T,
)

internal class DesignReferenceHistory<T>(
    previous: Set<DesignReference<T>>,
) {
    private val retained = previous.mapTo(hashSetOf()) { it.copy(site = it.site.toList()) }

    fun missing(
        reference: DesignReference<T>,
        reason: String,
    ): DesignValidationWarning {
        if (reference !in retained) throw InvalidDocumentException(reason)
        return DesignValidationWarning(reference.site.first(), "orphanedReference", "${reference.site.joinToString("/")}: $reason")
    }

    companion object {
        fun <T> requireSameDocument(
            currentId: T,
            previousId: T,
        ) {
            if (previousId != currentId) throw InvalidDocumentException("the previous design must belong to the same document")
        }
    }
}
