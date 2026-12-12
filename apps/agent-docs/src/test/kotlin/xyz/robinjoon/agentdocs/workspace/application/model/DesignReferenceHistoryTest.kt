package xyz.robinjoon.agentdocs.workspace.application.model

import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test
import xyz.robinjoon.agentdocs.workspace.domain.document.InvalidDocumentException

class DesignReferenceHistoryTest {
    @Test
    fun `only a reference retained at its original location may lose its target`() {
        val original = DesignReference(listOf("screen", "label", "text"), "title")
        val history = DesignReferenceHistory(setOf(original))
        val reason = "undeclared binding"

        assertThat(history.missing(original.copy(), reason))
            .isEqualTo(DesignValidationWarning("screen", "orphanedReference", "screen/label/text: undeclared binding"))
        assertThatThrownBy { history.missing(original.copy(value = "name"), reason) }
            .isInstanceOf(InvalidDocumentException::class.java)
            .hasMessage(reason)
        assertThatThrownBy { history.missing(original.copy(site = listOf("other", "label", "text")), reason) }
            .isInstanceOf(InvalidDocumentException::class.java)
            .hasMessage(reason)
    }

    @Test
    fun `changes to the supplied locations cannot rewrite the saved history`() {
        val location = mutableListOf("screen", "label")
        val references = mutableSetOf(DesignReference(location, "title"))
        val history = DesignReferenceHistory(references)
        references.clear()
        location[0] = "other"

        val original = DesignReference(listOf("screen", "label"), "title")
        assertThat(history.missing(original, "missing").designId).isEqualTo("screen")
        assertThatThrownBy { history.missing(original.copy(site = location), "missing") }
            .isInstanceOf(InvalidDocumentException::class.java)
    }

    @Test
    fun `a history from a different document cannot authorize an orphan`() {
        assertThatThrownBy { DesignReferenceHistory.requireSameDocument("doc", "foreign") }
            .isInstanceOf(InvalidDocumentException::class.java)
            .hasMessageContaining("same document")
    }
}
