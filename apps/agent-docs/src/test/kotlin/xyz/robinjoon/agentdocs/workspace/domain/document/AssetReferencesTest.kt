package xyz.robinjoon.agentdocs.workspace.domain.document

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import xyz.robinjoon.agentdocs.workspace.application.WorkspaceFixtures.flow
import xyz.robinjoon.agentdocs.workspace.application.WorkspaceFixtures.screen
import xyz.robinjoon.agentdocs.workspace.domain.asset.AssetId
import java.util.UUID

class AssetReferencesTest {
    private val asset = AssetId(UUID.fromString("88888888-8888-4888-8888-888888888888"))
    private val other = "99999999-9999-4999-8999-999999999999"

    @Test
    fun `a description links to its attachments while code and escaped links do not count`() {
        val described = "[첨부](asset:$asset) `[코드](asset:$other)` \\[문자](asset:$other)"
        val blocks = flow(screen("page01", "Page").let { it.withFields(it.fields + ("description" to described)) })

        assertThat(AssetReferences.of(blocks)).containsExactly(asset)
    }

    @Test
    fun `a legacy image element refers to its asset while the same value on another kind does not`() {
        fun element(
            id: String,
            kind: String,
            value: String,
        ) = FlowElement(
            BlockId(id),
            FlowAppearance.of(kind, FlowAppearance.defaultLook(kind), null, null),
            FlowPlacement(0, 0, 100, 40),
            FlowDescription("화면 캡처", value, ""),
            FlowBehavior.of(FlowControls(false, null, false), emptyList(), emptyList()),
        )
        val blocks =
            FlowRules.initial("phone", "M") + element("image1", "image", "asset:$asset") + element("text01", "text", "asset:$other")

        assertThat(AssetReferences.of(blocks)).containsExactly(asset)
    }
}
