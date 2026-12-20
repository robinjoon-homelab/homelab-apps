package xyz.robinjoon.agentdocs.client.editor.media

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.*
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class MediaFieldTest {
    @Test
    fun acceptsAlternativeTextUpToFiveHundredCharacters() = runComposeUiTest {
        var value by mutableStateOf("")
        setContent { MediaField(value, "대체 텍스트") { value = it } }
        onNodeWithText("대체 텍스트").assertExists()
        val field = onNode(hasSetTextAction())
        field.performTextInput("그림")
        waitForIdle()
        assertEquals("그림", value)
        val full = "한".repeat(500)
        field.performTextReplacement(full)
        waitForIdle()
        assertEquals(full, value)
        field.performTextReplacement(full + "글")
        waitForIdle()
        assertEquals(full, value)
    }
}
