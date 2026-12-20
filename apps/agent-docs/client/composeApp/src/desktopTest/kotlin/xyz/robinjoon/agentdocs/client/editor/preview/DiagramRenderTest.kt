package xyz.robinjoon.agentdocs.client.editor.preview

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.input.key.Key
import kotlin.test.Test
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class DiagramRenderTest {
    @Test
    fun sequenceNotesAndFlowShapesRenderAndOpen() = runComposeUiTest {
        var source by mutableStateOf(
            """
            sequenceDiagram
                participant A as 요청
                participant B as 처리
                participant C as 저장
                participant D as 확인
                Note over A,D: 모의 데이터
                A->>B: 실행
                Note over B,D: 두 번째 메모
                B->>+C: 기록
                C-->>-B: 성공
                alt 완료
                    B->>D: 확인
                else 대기
                    B->>B: 재시도
                end
            """.trimIndent(),
        )
        var dark by mutableStateOf(true)
        setContent {
            MaterialTheme(if (dark) darkColorScheme() else lightColorScheme()) { DiagramPreview(source, "mermaid") }
        }
        mainClock.advanceTimeBy(400)
        val preview = onNodeWithContentDescription("다이어그램 크게 보기")
        waitForIdle()
        val sequence = preview.captureToImage()
        assertTrue(sequence.width > 300 && sequence.height > 100)
        assertTrue(sequence.longestStroke() > 500)
        preview.performClick()
        onNodeWithContentDescription("확대").performClick()
        onNodeWithContentDescription("원래 크기로 보기").performClick()
        onNodeWithText("100%").assertExists()
        onNodeWithContentDescription("확대").performKeyInput { pressKey(Key.Equals) }
        onNodeWithText("125%").assertExists()
        onNodeWithContentDescription("닫기").performClick()
        runOnIdle {
            dark = false
            source = "flowchart LR\nA[\"입력\"] --> B{검사}\nB -->|성공| C[(저장)]\nB -.->|실패| D((취소))"
        }
        mainClock.advanceTimeBy(500)
        val flow = preview.captureToImage()
        assertTrue(flow.width > flow.height)
        assertTrue(flow.longestStroke() > 60)
        runOnIdle { source = "flowchart TB\n A[누락" }
        mainClock.advanceTimeBy(500)
        onNodeWithText("다이어그램 오류 · 2번째 줄").assertExists()
        preview.assertDoesNotExist()
    }

    @Test
    fun graphDirectionChangesLayoutAndEmptyInputClearsDrawing() = runComposeUiTest {
        var source by mutableStateOf("graph LR; A[접수] --> B[처리] --> C[완료]")
        setContent { MaterialTheme { DiagramPreview(source, "mermaid") } }
        val preview = onNodeWithContentDescription("다이어그램 크게 보기")
        mainClock.advanceTimeBy(500)
        val horizontal = preview.captureToImage()
        runOnIdle { source = source.replace("LR", "TD") }
        mainClock.advanceTimeBy(500)
        val vertical = preview.captureToImage()
        assertTrue(vertical.height > horizontal.height * 3)
        assertTrue(vertical.longestStroke() < horizontal.longestStroke() * 2)
        runOnIdle { source = "" }
        onNodeWithText("다이어그램 코드를 입력하세요.").assertExists()
        preview.assertDoesNotExist()
    }

    @Test
    fun formulaAliasesRenderNestedFractionsAndRejectInvalidCommands() = runComposeUiTest {
        var source by mutableStateOf("\\frac{-b\\pm\\sqrt{b^2-4ac}}{2a}")
        var lang by mutableStateOf("math")
        setContent { MaterialTheme { DiagramPreview(source, lang) } }
        for (alias in listOf("math", "latex", "katex")) {
            runOnIdle { lang = alias }
            val image = onNodeWithContentDescription(source).captureToImage()
            assertTrue(image.height > 55)
            assertTrue(image.longestStroke() > 85)
        }
        runOnIdle { source = "\\frac{x}{" }
        onNodeWithText("수식 오류 · 1번째 줄").assertExists()
    }
}

// 캔버스 크기만 올바르고 실제 선이나 도형이 빠진 경우도 검출한다.
private fun ImageBitmap.longestStroke(): Int {
    val pixels = toPixelMap()
    var longest = 0
    for (y in 0 until height) {
        var run = 0
        for (x in 0 until width) {
            run = if (pixels[x, y].alpha > .25f) run + 1 else 0
            longest = maxOf(longest, run)
        }
    }
    return longest
}
