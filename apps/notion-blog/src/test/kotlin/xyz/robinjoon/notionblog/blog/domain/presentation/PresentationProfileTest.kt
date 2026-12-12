package xyz.robinjoon.notionblog.blog.domain.presentation

import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test
import java.util.Collections
import java.util.UUID

class PresentationProfileTest {
    @Test
    fun `restoring a profile keeps the version and load order of its trusted assets`() {
        val base = PresentationAssetRef("base", 1, "base-hash")
        val theme = PresentationAssetRef("theme", 2, "theme-hash")
        val script = PresentationAssetRef("script", 3, "script-hash")
        val styles = mutableListOf(base, theme)
        val scripts = mutableListOf(script)
        val assets = PresentationAssets(styles, scripts)
        val profile =
            PresentationProfile.restore(
                PresentationProfileRef(PresentationProfileId(UUID.randomUUID()), 1),
                PresentationProfileKey("test"),
                PresentationTokens(),
                assets.copy(styleSheets = styles, scripts = scripts),
            )

        styles.reverse()
        scripts.clear()

        assertThat(assets.styleSheets).containsExactly(base, theme)
        assertThat(assets.scripts).containsExactly(script)
        assertThat(profile.assets.styleSheets).containsExactly(base, theme)
        assertThat(profile.assets.scripts).containsExactly(script)
        assertThatThrownBy { Collections.reverse(profile.assets.styleSheets) }.isInstanceOf(UnsupportedOperationException::class.java)
    }
}
