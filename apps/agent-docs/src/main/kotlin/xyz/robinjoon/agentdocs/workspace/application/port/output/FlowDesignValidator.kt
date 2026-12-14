package xyz.robinjoon.agentdocs.workspace.application.port.output

import xyz.robinjoon.agentdocs.workspace.application.model.DesignValidationWarning

interface FlowDesignValidator {
    /** Resolve an existing theme to a writable catalog, or use the registry default for an unthemed document. */
    fun writingTheme(previous: Map<String, Any?>?): Map<String, String>

    /** Rejects an invalid candidate before writing; the previous source identifies retained orphan references. */
    fun validate(
        source: String,
        previousSource: String? = null,
    ): List<DesignValidationWarning>
}
