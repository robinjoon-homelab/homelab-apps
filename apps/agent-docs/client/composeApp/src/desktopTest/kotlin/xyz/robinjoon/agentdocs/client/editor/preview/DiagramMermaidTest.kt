package xyz.robinjoon.agentdocs.client.editor.preview

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.v2.runComposeUiTest
import kotlin.test.Test
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class DiagramMermaidTest {
    @Test
    fun renderDirectedGraphsAndCharts() = runComposeUiTest {
        var source by mutableStateOf("")
        setContent {
            MaterialTheme(darkColorScheme()) { DiagramPreview(source, "mermaid") }
        }
        for ((name, code) in examples) {
            runOnIdle { source = code.trimIndent() }
            mainClock.advanceTimeBy(550)
            val image = onNodeWithContentDescription("다이어그램 크게 보기").captureToImage()
            val pixels = image.toPixelMap()
            var painted = 0
            for (y in 0 until image.height) for (x in 0 until image.width) {
                if (pixels[x, y].alpha > .2f) {
                    painted++
                    assertTrue(x > 0 && y > 0 && x < image.width - 1 && y < image.height - 1, "$name 잘림 ($x, $y)")
                }
            }
            assertTrue(painted > 1200, "$name 도형 누락")
        }
        runOnIdle { source = "stateDiagram-v2\n[*] -->" }
        mainClock.advanceTimeBy(550)
        onNodeWithText("다이어그램 오류 · 2번째 줄").assertExists()
    }
}

private val examples = mapOf(
    "state" to """
        stateDiagram-v2
          [*] --> New
          state "접수 대기" as New
          state "작업 진행 중" as Active
          state "추가 정보 확인" as Review
          state "승인 완료" as Done
          state "종료" as Closed
          New --> Active : 작업자 배정
          Active --> Review : 검토 요청
          Review --> Active : 변경 요청 및 재작업
          Review --> Review : 추가 확인
          Review --> Done : 승인
          Done --> Closed : 결과 발송
          Closed --> [*]
    """,
    "flow10" to """
        flowchart TB
          A[작업 요청자] <-->|요청과 결과 전달| B[공용 작업 공간]
          A -->|기록 확인| C[내역 조회]
          B <--> D[검토 담당자]
          B -->|작업 할당| E[실행 대기열]
          C -->|상태 동기화| F[작업 저장소]
          D <-->|의견 교환| E
          E -->|진행 내용 기록| F
          D -->|검토 결과 반영| F
          F <--> G[알림 전송]
          B -->|새 알림| G
    """,
    "class" to """
        classDiagram
          Animal <|-- Bird
          Animal : +String name
          class Bird {
              +int age
              +fly()
          }
    """,
    "entity" to """
        erDiagram
          USER ||--o{ ORDER : "주문"
          USER {
              int id PK
              string name
          }
    """,
    "pie" to """
        pie showData title 작업 비율
          "진행" : 12
          "완료" : 20
          "대기" : 5
    """,
    "gantt" to """
        gantt
          title 작업 일정
          dateFormat YYYY-MM-DD
          section 기획
          분석 :done, a1, 2026-12-10, 3d
          설계 :active, a2, after a1, 4d
          section 검증
          테스트 :crit, after a2, 2d
    """,
    "mindmap" to """
        mindmap
          root((업무))
            등록
              수동
              자동
            검토
              승인
              거절
    """,
)
