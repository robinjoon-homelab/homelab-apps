package xyz.robinjoon.agentdocs.client.editor

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.v2.runComposeUiTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

@OptIn(ExperimentalTestApi::class)
class DiagramDocumentRenderTest {
    @Test
    fun readingMixedDocumentPreservesSource() = runComposeUiTest { checkDocument(readOnly = true) }

    @Test
    fun editingMixedDocumentPreservesSource() = runComposeUiTest { checkDocument(readOnly = false) }

    private fun ComposeUiTest.checkDocument(readOnly: Boolean) {
        val original = diagrams.mapIndexed { index, code ->
            val id = "diagram00$index"
            val json = buildJsonObject {
                put("id", id)
                put("type", "code")
                put("language", "mermaid")
                put("code", code)
            }
            EditorBlock(id, "code", json.toString())
        }
        var blocks by mutableStateOf(original)
        val changes = mutableListOf<List<EditorBlock>>()
        setContent {
            MaterialTheme {
                DocumentEditor("mixed", blocks, { blocks = it; changes.add(it) }, Modifier.fillMaxSize(), readOnly = readOnly)
            }
        }
        mainClock.advanceTimeBy(550)
        previews().assertCountEquals(6)
        diagrams.forEachIndexed { index, code ->
            checkBlock(index, code)
            runOnIdle {
                assertEquals(original, blocks)
                assertEquals(emptyList(), changes, "보기 전환과 확대는 문서 편집이 아닙니다.")
            }
        }
    }

    private fun ComposeUiTest.previews() = onAllNodesWithContentDescription("다이어그램 크게 보기")

    private fun ComposeUiTest.checkBlock(index: Int, code: String) {
        fun tab(title: String) = onAllNodes(
            hasText(title) and hasAnyAncestor(hasContentDescription("다이어그램 보기")),
        )[index]
        tab("미리보기").assertIsSelected()
        onNodeWithText(code).assertDoesNotExist()
        previews()[index].performScrollTo().assertIsDisplayed().performClick()
        onNodeWithContentDescription("화면에 맞춤").assertIsDisplayed()
        onNodeWithContentDescription("닫기").performClick()
        onNodeWithContentDescription("화면에 맞춤").assertDoesNotExist()
        tab("코드").performScrollTo().performClick()
        tab("코드").assertIsSelected()
        previews().assertCountEquals(5)
        onNodeWithText(code).performScrollTo().assertIsDisplayed()
        tab("함께 보기").performScrollTo().performClick()
        mainClock.advanceTimeBy(550)
        tab("함께 보기").assertIsSelected()
        onNodeWithText(code).assertExists()
        previews().assertCountEquals(6)
        tab("미리보기").performScrollTo().performClick()
        mainClock.advanceTimeBy(550)
        tab("미리보기").assertIsSelected()
        onNodeWithText(code).assertDoesNotExist()
        previews().assertCountEquals(6)
    }
}

private val diagrams = listOf(
    """
        sequenceDiagram
            participant A as 작성자
            participant B as 문서 편집기
            participant C as 변경 저장소
            participant D as 검토 담당자
            Note over A,D: 변경 내용은 저장한 뒤 검토를 요청한다
            A->>B: 초안 작성
            B->>B: 필수 항목 확인
            B->>C: 초안 저장
            alt 저장 성공
                C-->>B: 새 버전 반환
                B->>D: 검토 요청
                D-->>A: 요청 접수
            else 저장 실패
                C-->>B: 재시도 안내
                B-->>A: 입력 내용 유지
            end
    """.trimIndent(),
    """
        sequenceDiagram
            participant A as 검토 담당자
            participant B as 검토 화면
            participant C as 댓글 저장소
            participant D as 알림 서비스
            participant E as 작성자
            Note over B,D: 의견과 알림은 같은 검토 건을 참조한다
            A->>B: 의견 등록
            B->>B: 빈 의견 검사
            B->>C: 검토 의견 저장
            alt 처음 등록
                C-->>B: 의견 번호 반환
                B->>D: 알림 요청
                D-->>E: 새 의견 도착
            else 중복 등록
                C-->>B: 기존 의견 반환
                B-->>A: 저장된 의견 표시
            end
    """.trimIndent(),
    """
        sequenceDiagram
            participant A as 작성자
            participant B as 변경 비교 화면
            participant C as 버전 저장소
            participant D as 공동 편집자
            Note over A,D: 두 사용자가 수정한 문단을 비교한다
            D->>C: 문단 변경 저장
            A->>B: 수정본 제출
            B->>C: 최신 버전 조회
            C-->>B: 변경 이력 반환
            B->>B: 문단별 비교
            alt 같은 문단
                B-->>A: 선택 요청
            else 다른 문단
                B->>C: 자동 병합
                C-->>A: 병합 완료
            end
    """.trimIndent(),
    """
        sequenceDiagram
            participant A as 승인 담당자
            participant B as 게시 화면
            participant C as 문서 보관소
            participant D as 검색 색인
            participant E as 구독자
            Note over A,E: 승인한 버전만 검색 결과에 표시한다
            A->>B: 게시 요청
            B->>B: 승인 버전 확인
            alt 승인 완료
                B->>C: 확정본 저장
                C-->>B: 문서 주소 반환
                B->>D: 검색 정보 갱신
                D-->>E: 새 문서 안내
            else 추가 검토 필요
                B-->>A: 미해결 의견 표시
            end
    """.trimIndent(),
    """
        flowchart TB
            A[작성자] <-->|요청과 결과 전달| B[공동 작업 공간]
            A -->|기록 확인| C[내역 조회]
            B <--> D[검토 담당자]
            B -->|작업 할당| E[실행 대기열]
            C -->|상태 동기화| F[문서 보관소]
            D <-->|의견 교환| E
            E -->|진행 내용 기록| F
            D -->|검토 결과 반영| F
            F <--> G[알림 전송]
            B -->|새 알림| G
    """.trimIndent(),
    """
        stateDiagram-v2
            [*] --> Draft
            state "초안 작성" as Draft
            state "검토 진행 중" as Review
            state "수정 요청" as Change
            state "승인 완료" as Approved
            state "게시 완료" as Published
            Draft --> Review : 검토 요청
            Review --> Change : 의견 등록
            Change --> Review : 재검토 요청
            Change --> Change : 추가 수정
            Review --> Approved : 승인
            Approved --> Published : 게시
            Published --> [*]
    """.trimIndent(),
)
