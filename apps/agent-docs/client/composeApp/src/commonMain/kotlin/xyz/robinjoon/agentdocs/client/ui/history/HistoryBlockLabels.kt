package xyz.robinjoon.agentdocs.client.ui.history

import xyz.robinjoon.agentdocs.client.editor.flow.flowFrames
import xyz.robinjoon.agentdocs.client.ui.features.flowActionModes

internal const val MISSING = "없음"
internal const val EMPTY = "(비어 있음)"

// 이 파일의 낱말은 웹 이력 화면과 같아야 한다. 같은 변경을 두 곳에서 다른 이름으로 부르지 않게 한다.
internal val blockKinds = mapOf(
    "settings" to "설정", "tokens" to "토큰", "component" to "공통 부품", "screen" to "화면", "state" to "상태", "annotation" to "주석",
    "flowSettings" to "구형 설정", "flowScreen" to "구형 화면", "flowElement" to "구형 요소",
)

internal val layerKinds = mapOf(
    "box" to "상자", "text" to "텍스트", "instance" to "인스턴스", "group" to "그룹", "shape" to "도형", "vector" to "벡터",
    "boolean" to "불리언", "mask" to "마스크", "icon" to "아이콘", "image" to "이미지", "slot" to "슬롯", "repeat" to "반복",
)

/** The readable fields of a block that was added or removed. */
internal val summaryFields = mapOf(
    "settings" to listOf("frame", "idPrefix", "nextScreen", "theme"),
    "screen" to listOf("entry", "description", "frame"),
    "state" to listOf("screen", "entry", "description"),
    "annotation" to listOf("screen", "state", "target", "description", "actions"),
    "flowSettings" to listOf("frame", "idPrefix", "nextScreen"),
    "flowScreen" to listOf("entry", "desc", "frame"),
    "flowElement" to listOf("kind", "value", "items", "date", "desc", "actions", "states"),
)

private val labels = mapOf(
    "id" to "ID", "kind" to "종류", "name" to "이름", "code" to "화면 코드", "entry" to "진입 경로", "description" to "설명", "frame" to "기기 틀",
    "idPrefix" to "화면 코드 접두어", "nextScreen" to "다음 화면 번호", "modelVersion" to "모델 버전", "theme" to "문서 테마", "systemId" to "디자인 시스템",
    "version" to "버전", "screen" to "화면", "state" to "상태", "target" to "대상 레이어", "enabled" to "주석 표시", "actions" to "이동", "when" to "조건",
    "to" to "이동할 곳", "legacyStateNames" to "이전 형식의 상태 이름", "props" to "속성", "prop" to "속성", "choice" to "선택지", "choices" to "선택지",
    "initial" to "기본값", "type" to "유형", "variants" to "변형", "set" to "바꾸는 값", "entries" to "토큰", "styles" to "공유 스타일", "value" to "값",
    "modes" to "모드별 값", "mode" to "방식", "alias" to "별칭", "role" to "역할", "accessibleName" to "접근성 이름", "visible" to "표시", "locked" to "잠금",
    "group" to "묶음", "size" to "크기", "text.size" to "글자 크기", "position" to "위치", "boxSizing" to "크기 계산", "aspectRatio" to "가로세로 비율",
    "localTransform" to "변형 행렬", "transform" to "변형", "margin" to "바깥 여백", "padding" to "안쪽 여백", "flexItem" to "늘임과 줄임", "alignSelf" to "정렬",
    "cell" to "격자 칸", "sharedStyle" to "공유 스타일", "themeMode" to "테마 모드", "style" to "모양", "layout" to "배치", "clipContent" to "넘친 내용 자르기",
    "scroll" to "스크롤", "library" to "디자인 시스템 부품", "text" to "문구", "style.text" to "글자", "typography" to "글자 토큰", "font" to "글꼴", "family" to "글꼴",
    "weight" to "굵기", "italic" to "기울임", "lineHeight" to "줄 높이", "letterSpacing" to "자간", "color" to "색", "ink" to "색", "icon" to "아이콘",
    "asset" to "이미지", "alt" to "대체 텍스트", "fit" to "이미지 맞춤", "component" to "공통 부품", "library.component" to "부품", "inputs" to "입력값",
    "items" to "목록 항목", "fields" to "항목 값", "viewBox" to "좌표 영역", "geometry" to "도형", "network" to "벡터 망", "contours" to "윤곽", "vertices" to "꼭짓점",
    "segments" to "선분", "regions" to "면", "operation" to "합치는 방식", "fill" to "채움 색", "fills" to "채움", "strokes" to "획", "paint" to "획의 채움",
    "effects" to "효과", "stops" to "색상 정지점", "runs" to "글자 구간", "paragraphs" to "문단", "opacity" to "불투명도", "blend" to "혼합", "border" to "테두리",
    "line" to "선", "radius" to "모서리", "topLeft" to "왼쪽 위", "topRight" to "오른쪽 위", "bottomLeft" to "왼쪽 아래", "bottomRight" to "오른쪽 아래",
    "zIndex" to "겹침 순서", "overflow" to "넘침", "align" to "정렬", "justify" to "나눔", "wrap" to "줄바꿈", "gap" to "간격", "rowGap" to "행 간격",
    "columnGap" to "열 간격", "columns" to "열", "rows" to "행", "x" to "가로", "y" to "세로", "top" to "위", "right" to "오른쪽", "bottom" to "아래",
    "left" to "왼쪽", "start" to "시작", "end" to "끝", "center" to "가운데", "width" to "너비", "height" to "높이", "min" to "최소", "max" to "최대",
    "parent" to "상위 레이어", "before" to "바로 뒤 레이어", "after" to "바로 앞 레이어", "edge" to "자리", "children" to "하위 레이어", "fallback" to "기본 내용",
    "flowScreen.screenId" to "화면 코드", "flowScreen.desc" to "설명", "flowScreen.frameW" to "틀 너비", "flowScreen.frameH" to "틀 높이", "flowScreen.elements" to "요소 수",
    "flowElement.label" to "이름", "flowElement.value" to "화면 글자", "flowElement.date" to "날짜", "flowElement.look" to "모양",
    "flowElement.x" to "가로 위치", "flowElement.y" to "세로 위치", "flowElement.w" to "너비", "flowElement.h" to "높이", "flowElement.pinned" to "위치 잠금",
    "flowElement.annotated" to "번호와 설명", "flowElement.desc" to "설명", "flowElement.actions" to "누르면", "flowElement.states" to "상태",
)

private val frames = flowFrames.mapValues { it.value.label } + mapOf("note" to "글 페이지", "custom" to "직접 입력")

private val values = mapOf(
    "frame" to frames,
    "kind" to layerKinds,
    "flowElement.kind" to mapOf(
        "title" to "제목", "text" to "텍스트", "field" to "입력칸", "select" to "선택", "area" to "여러 줄 입력", "button" to "버튼",
        "link" to "링크", "list" to "목록", "option" to "선택 항목", "notice" to "알림", "path" to "값 표시", "bar" to "상단 바",
        "crumb" to "위치 표시", "block" to "본문 블록", "box" to "사각형", "image" to "이미지 자리",
    ),
    "actions.mode" to flowActionModes,
    "layout.mode" to mapOf("free" to "자유 배치", "row" to "가로", "column" to "세로", "grid" to "격자"),
    "position.mode" to mapOf("flow" to "배치 규칙 따름", "absolute" to "좌표 지정", "sticky" to "스크롤 고정"),
    "edge" to mapOf("first" to "맨 앞", "last" to "맨 뒤"),
)

/** What leaving a field out means where it takes over something else. */
private val inherited = mapOf(
    "screen.frame" to "문서 기본값", "flowScreen.frame" to "문서 기본값", "state.frame" to "화면과 같음", "state.entry" to "화면과 같음",
    // 크기 한쪽만 바꿀 수 있는 틀은 상태의 틀뿐이다.
    "frame.width" to "화면과 같음", "frame.height" to "화면과 같음",
)

/** Looks a stored field up by its [path] of names: an entry for the field it is in wins over the plain one. */
private fun <T> Map<String, T>.at(path: List<String>): T? {
    val field = path.lastOrNull().orEmpty()
    return get(path.getOrElse(path.size - 2) { "" } + "." + field) ?: get(field)
}

/** The words for a stored field, or its stored name when there are none. */
internal fun fieldLabel(path: List<String>) = labels.at(path) ?: path.lastOrNull().orEmpty()
internal fun fieldLabel(field: String) = fieldLabel(listOf(field))
internal fun valueLabel(path: List<String>, value: String) = values.at(path)?.get(value)
internal fun inheritedLabel(path: List<String>) = inherited.at(path)
