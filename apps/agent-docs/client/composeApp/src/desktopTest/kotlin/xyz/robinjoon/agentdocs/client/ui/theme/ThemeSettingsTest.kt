package xyz.robinjoon.agentdocs.client.ui.theme

import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runComposeUiTest
import java.io.File
import java.io.IOException
import kotlin.io.path.createTempDirectory
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import xyz.robinjoon.agentdocs.client.AppContent
import xyz.robinjoon.agentdocs.client.ui.AppState
import xyz.robinjoon.agentdocs.client.ui.FakeSessionStore

/** The screen theme survives a restart like the web's saved choice, and a broken store never holds the app back. */
@OptIn(ExperimentalTestApi::class)
class ThemeSettingsTest {
    private val directory = createTempDirectory("agent-docs-theme").toFile()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @AfterTest
    fun cleanUp() {
        scope.cancel()
        directory.deleteRecursively()
    }

    /** A theme store in memory that can fail or never answer. */
    private class MemoryTheme(var saved: ThemeMode? = null) : ThemeSettings {
        var readFailure: Exception? = null
        var writeFailure: Exception? = null
        var hangs = false
        val writes = mutableListOf<ThemeMode>()

        override suspend fun read(): ThemeMode? {
            if (hangs) awaitCancellation()
            readFailure?.let { throw it }
            return saved
        }

        override suspend fun write(mode: ThemeMode) {
            writes += mode
            writeFailure?.let { throw it }
            saved = mode
        }
    }

    private fun ComposeUiTest.waitFor(text: String) =
        waitUntil(timeoutMillis = 10_000) { onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }

    private fun ComposeUiTest.toggleLabel(): String = listOf("라이트 모드로 전환", "다크 모드로 전환").first { label ->
        onAllNodesWithContentDescription(label).fetchSemanticsNodes().isNotEmpty()
    }

    @Test
    fun `the file keeps each choice and reads a missing or unknown one as none`() = runBlocking {
        val settings = ThemeFileSettings(File(directory, "app"))
        assertNull(settings.read(), "nothing saved yet")
        for (mode in ThemeMode.entries) {
            settings.write(mode)
            assertEquals(mode, ThemeFileSettings(File(directory, "app")).read(), "a new launch reads $mode")
        }
        File(directory, "app/theme").writeText("sepia")
        assertNull(settings.read())
        assertEquals(listOf("theme"), File(directory, "app").list()!!.toList(), "no temporary file is left behind")
    }

    @Test
    fun `a file store that cannot write throws for the caller to ignore`() = runBlocking {
        val blocked = File(directory, "not-a-directory").apply { writeText("") }
        val settings = ThemeFileSettings(blocked)
        assertFailsWith<IOException> { settings.write(ThemeMode.DARK) }
        assertNull(settings.read())
    }

    @Test
    fun `the chosen theme is back after a restart on the real file store`() = runComposeUiTest {
        val fake = FakeSessionStore(saved = "tester")
        val settings = ThemeFileSettings(directory)
        var launch by mutableIntStateOf(0)
        setContent { key(launch) { AppContent(fake.store, theme = settings) } }
        waitFor("팀 문서")
        val first = toggleLabel()
        onAllNodesWithContentDescription(first)[0].performClick()
        val chosen = if (first == "다크 모드로 전환") ThemeMode.DARK else ThemeMode.LIGHT
        waitUntil(timeoutMillis = 5_000) { runBlocking { settings.read() } == chosen }

        launch++
        waitFor("팀 문서")
        waitForIdle()
        assertEquals(if (chosen == ThemeMode.DARK) "라이트 모드로 전환" else "다크 모드로 전환", toggleLabel())
    }

    @Test
    fun `a saved dark theme opens dark and every change is saved, explicit system included`() = runComposeUiTest {
        val settings = MemoryTheme(saved = ThemeMode.DARK)
        val state = AppState(FakeSessionStore().store, scope)
        setContent { SavedTheme(state, settings) { Text("화면") } }
        waitFor("화면")
        assertEquals(ThemeMode.DARK, state.themeMode)
        assertEquals(emptyList(), settings.writes, "reading the choice does not write it back")

        runOnIdle { state.themeMode = ThemeMode.LIGHT }
        waitUntil(timeoutMillis = 5_000) { settings.saved == ThemeMode.LIGHT }
        runOnIdle { state.themeMode = ThemeMode.SYSTEM }
        waitUntil(timeoutMillis = 5_000) { settings.saved == ThemeMode.SYSTEM }
        assertEquals(listOf(ThemeMode.LIGHT, ThemeMode.SYSTEM), settings.writes)
    }

    @Test
    fun `an unreadable or unwritable store still opens the app and lets the theme change`() = runComposeUiTest {
        val settings = MemoryTheme().apply {
            readFailure = IOException("읽기 실패")
            writeFailure = IOException("쓰기 실패")
        }
        val fake = FakeSessionStore(saved = "tester")
        setContent { AppContent(fake.store, theme = settings) }
        waitFor("팀 문서")

        val before = toggleLabel()
        onAllNodesWithContentDescription(before)[0].performClick()
        waitUntil(timeoutMillis = 5_000) { settings.writes.size == 1 }
        waitForIdle()
        assertEquals(if (before == "다크 모드로 전환") "라이트 모드로 전환" else "다크 모드로 전환", toggleLabel())
        onNodeWithText("팀 문서").assertExists()
    }

    @Test
    fun `a store that never answers gives up and the saved login still opens`() = runComposeUiTest {
        val settings = MemoryTheme(saved = ThemeMode.DARK).apply { hangs = true }
        val fake = FakeSessionStore(saved = "tester")
        setContent { AppContent(fake.store, theme = settings) }
        waitFor("팀 문서")
        assertEquals(1, fake.restoreCalls)
    }
}
