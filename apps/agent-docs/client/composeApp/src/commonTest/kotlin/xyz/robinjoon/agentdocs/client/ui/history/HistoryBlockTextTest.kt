package xyz.robinjoon.agentdocs.client.ui.history

import kotlin.test.*
import kotlin.time.Duration.Companion.seconds
import kotlin.time.measureTime
import kotlinx.serialization.json.*
import xyz.robinjoon.agentdocs.client.editor.flow.*

/** The examples and expected words follow the web's `domain/flow/blockHistory.test.ts`, so both histories read the same. */
class HistoryBlockTextTest {
    private fun json(source: String) = Json.parseToJsonElement(source).jsonObject
    private fun design(source: String) = flowBlock(json(source))
    private fun text(id: String, name: String, value: String, more: String = "") = """{"id":"$id","kind":"text","name":"$name","text":"$value"$more}"""
    private fun box(id: String, name: String, vararg children: String) =
        """{"id":"$id","kind":"box","name":"$name","layout":{"mode":"free"},"children":[${children.joinToString(",")}]}"""
    private fun screen(vararg children: String, more: String = "") =
        design("""{"id":"login","kind":"screen","code":"L-01","name":"로그인"$more,"root":${box("canvas", "화면", *children)}}""")
    private fun state(vararg changes: String) =
        design("""{"id":"failed","kind":"state","screen":"login","name":"실패","changes":[${changes.joinToString(",")}]}""")
    private val button = design("""{"id":"button","kind":"component","name":"버튼","props":[{"id":"p1","name":"표시할 글자","type":"text"}],
        "root":{"id":"body","kind":"box","name":"몸통","children":[{"id":"caption","kind":"text","name":"글자","text":{"prop":"p1"}}]}}""")

    private fun detail(before: JsonObject?, after: JsonObject?, others: FlowBlocks = emptyList()) = describeBlock(
        if (before == null) "added" else if (after == null) "removed" else "modified", (after ?: before)!!, before,
        HistoryNames(others + listOfNotNull(before)), HistoryNames(others + listOfNotNull(after)),
    )
    private fun facts(before: JsonObject?, after: JsonObject?, others: FlowBlocks = emptyList()) =
        detail(before, after, others).fields.onEach { assertNull(it.before) }.map { it.label + ": " + it.after }
    private fun lines(before: JsonObject, after: JsonObject, others: FlowBlocks = emptyList()) =
        detail(before, after, others).fields.map { listOf(it.layer, it.label).filter(String::isNotEmpty).joinToString(" / ") + ": ${it.before} → ${it.after}" }

    @Test
    fun theTitleNamesTheKindOfEveryFormatWithItsScreenCode() {
        val blocks = listOf(
            json("""{"id":"settings01","type":"flowSettings","frame":"phone","idPrefix":"M","nextScreen":2}"""),
            json("""{"id":"screen0001","type":"flowScreen","screenId":"M-01","name":"메모","entry":"","frame":null,"desc":""}"""),
            json("""{"id":"element001","type":"flowElement","kind":"button","label":"저장"}"""),
            design("""{"id":"s","kind":"settings"}"""), design("""{"id":"t","kind":"tokens","entries":[]}"""), button, screen(), state(),
            design("""{"id":"a","kind":"annotation","screen":"login","name":"안내","target":{}}"""),
        )
        val names = HistoryNames(blocks)
        val shown = blocks.map { describeBlock(null, it, null, names, names) }
        assertTrue(shown.all { it.fields.isEmpty() })
        assertEquals(listOf("구형 설정", "구형 화면 M-01 메모", "구형 요소 M-01 저장", "설정", "토큰", "공통 부품 버튼", "화면 L-01 로그인", "상태 L-01 실패", "주석 L-01 안내"),
            shown.map { (title) -> listOf(title.kind, title.code, title.name).filter(String::isNotEmpty).joinToString(" ") })
    }

    @Test
    fun anAddedOrRemovedBlockTellsWhatPeopleReadAndHowManyLayersItHolds() {
        val added = screen(box("card", "카드", text("guide", "안내", "로그인하세요.")),
            more = ""","entry":"첫 화면","description":"초대받은 사람만 들어온다.","frame":"phone"""")
        val facts = listOf("진입 경로: 첫 화면", "설명: 초대받은 사람만 들어온다.", "기기 틀: 휴대폰", "레이어: 3개")
        assertEquals(facts, facts(null, added))
        assertEquals(facts, facts(added, null))
        val annotation = design("""{"id":"note","kind":"annotation","screen":"login","name":"계속하기","description":"","target":{"owner":"login","node":"go"},
            "actions":[{"when":"누르면","to":{"screen":"login"},"mode":"page"}]}""")
        assertEquals(listOf("화면: L-01 로그인", "대상 레이어: 계속 버튼", "이동: 조건: 누르면, 이동할 곳: (화면: L-01 로그인), 방식: 페이지 이동"),
            facts(annotation, null, listOf(screen(text("go", "계속 버튼", "계속")))))
    }

    @Test
    fun aChangedBlockListsOnlyWhatDiffersWithTheLayerItBelongsTo() {
        assertEquals(listOf("설명: 없음 → 새 설명", "기기 틀: 문서 기본값 → 데스크톱",
            "안내 / 문구: 로그인하세요. → 초대받은 계정으로.", "안내 / 크기 · 가로: 고정 354px → 영역 채우기"),
            lines(screen(text("guide", "안내", "로그인하세요.", ""","size":{"x":{"mode":"fixed","px":354}}""")),
                screen(text("guide", "안내", "초대받은 계정으로.", ""","size":{"x":{"mode":"fill"}}"""), more = ""","description":"새 설명","frame":"desktop"""")))
        assertEquals(listOf("안내 / futureField: 1 → 2"),
            lines(screen(text("guide", "안내", "글", ""","futureField":1""")), screen(text("guide", "안내", "글", ""","futureField":2"""))))
        assertEquals(listOf("글 (two) / 문구: 나 → 다"),
            lines(screen(text("one", "글", "가"), text("two", "글", "나")), screen(text("one", "글", "가"), text("two", "글", "다"))))
    }

    @Test
    fun layersThatCameWentOrMovedAreToldOnceEach() {
        val before = screen(box("old", "예전 카드", text("old-text", "예전 글", "글")), box("card", "카드", text("moved", "옮긴 글", "글")), text("last", "끝", "글"))
        val after = screen(text("moved", "옮긴 글", "글"), text("last", "끝", "글"), box("card", "카드"),
            box("new", "새 카드", text("a", "가", "글"), box("b", "나", text("c", "다", "글"))))
        assertEquals(listOf("옮긴 글 / 상위 레이어: 카드 → 화면", "새 카드 / 레이어: 없음 → 상자 · 하위 레이어 3개",
            "예전 카드 / 레이어: 상자 · 하위 레이어 1개 → 없음", "화면 / 하위 레이어 순서: 카드, 끝 → 끝, 카드"), lines(before, after))
    }

    @Test
    fun aStateNamesWhatItChangesOnItsScreen() {
        val guide = """"target":{"owner":"login","node":"guide"}"""
        val others = listOf(screen(text("guide", "안내", "로그인하세요.")))
        val again = """{"op":"leaf",$guide,"path":"text","value":"다시 시도하세요."}"""
        val hide = """{"op":"hide",$guide}"""
        val insert = """{"op":"insert","at":{"parent":{"owner":"login","node":"canvas"},"edge":"last"},"node":${text("alert", "경고", "실패")}}"""
        assertEquals(listOf("경고 / 레이어: 없음 → 텍스트 · 실패", "안내 / 문구: 다시 시도하세요. → 비밀번호를 확인하세요.",
            "안내 / 표시: 아니요 → 화면과 같음", "경고 / 넣은 위치: 없음 → 상위 레이어: 화면, 자리: 맨 뒤"),
            lines(state(again, hide), state(again.replace("다시 시도하세요.", "비밀번호를 확인하세요."), insert), others))
        assertEquals(listOf("화면: L-01 로그인", "화면에서 바꾸는 항목: 1개", "넣은 레이어: 1개"), facts(null, state(again, insert), others))
    }

    @Test
    fun anInstanceNamesItsInputsAndTheInnerLayersItChanges() {
        fun instance(label: String, overrides: String) =
            screen("""{"id":"go","kind":"instance","name":"계속","component":"button","inputs":{"p1":"$label"},"overrides":[$overrides]}""")
        assertEquals(listOf("계속 / 입력값 · 표시할 글자: 계속 → 계속하기", "계속 › 글자 / 표시: 원본과 같음 → 아니요"),
            lines(instance("계속", ""), instance("계속하기", """{"op":"set","target":{"owner":"button","node":"caption"},"fields":{"visible":false}}"""), listOf(button)))
    }

    @Test
    fun rowsAreFollowedByIdOrElseByPosition() {
        fun tokens(vararg entries: String) = design("""{"id":"tokens","kind":"tokens","entries":[${entries.joinToString(",")}]}""")
        val ink = """{"id":"ink","name":"본문","type":"color","value":"#000"}"""
        assertEquals(listOf("토큰 본문 · 값: #000 → #222", "토큰 예전: 이름: 예전, 유형: color, 값: #111 → 없음"),
            lines(tokens(ink, """{"id":"old","name":"예전","type":"color","value":"#111"}"""), tokens(ink.replace("#000", "#222"))))

        fun filled(id: String) = screen(text("guide", "안내", "글", ""","style":{"fills":[{"id":"$id","color":"#111"}]}"""))
        assertEquals(listOf("안내 / 모양 · 채움 1: 없음 → 색: #111", "안내 / 모양 · 채움 1 (a): 색: #111 → 없음"), lines(filled("a"), filled("b")))

        fun actions(vararg times: String) = design("""{"id":"note","kind":"annotation","screen":"login","name":"계속","target":{},
            "actions":[${times.joinToString(",") { """{"when":"$it","mode":"same"}""" }}]}""")
        assertEquals(listOf("이동 1: 없음 → 조건: 밀면, 방식: 같은 화면"), lines(actions("누르면", "길게 누르면"), actions("밀면", "누르면", "길게 누르면")))
    }

    @Test
    fun legacyBlocksAreToldInTheWordsOfTheirEditor() {
        val before = """{"id":"element001","type":"flowElement","kind":"button","label":"저장","x":10,"pinned":false,"actions":[]}"""
        val after = before.replace("\"button\"", "\"link\"").replace("\"x\":10", "\"x\":18").replace("false", "true")
            .replace("[]", """[{"when":"누르면","to":"M-02","mode":"page"}]""")
        assertEquals(listOf("종류: 버튼 → 링크", "가로 위치: 10 → 18", "위치 잠금: 아니요 → 예",
            "누르면 1: 없음 → 조건: 누르면, 이동할 곳: M-02, 방식: 페이지 이동"), lines(json(before), json(after)))
    }

    @Test
    fun valuesThatReadTheSameAreToldApartByTheirSource() {
        fun annotation(node: String) = design("""{"id":"note","kind":"annotation","screen":"login","name":"글","target":{"owner":"login","node":"$node"}}""")
        assertEquals(listOf("""대상 레이어: {"owner":"login","node":"one"} → {"owner":"login","node":"two"}"""),
            lines(annotation("one"), annotation("two"), listOf(screen(text("one", "글", "가"), text("two", "글", "나")))))
    }

    @Test
    fun aBlockItCannotReadShowsItsKindAndSource() {
        val future = design("""{"id":"future","kind":"hologram","steps":[]}""")
        val rootless = design("""{"id":"login","kind":"screen","code":"L-01","name":"로그인"}""")
        val broken = json("""{"id":"y","type":"flowDesign","design":"깨짐"}""")
        assertEquals("알 수 없는 종류 hologram", detail(null, future).title.kind)
        assertEquals("알 수 없는 종류", detail(null, broken).title.kind)
        for (block in listOf(future, rootless, broken)) {
            assertEquals(listOf("원문: $block"), facts(null, block))
            assertEquals(listOf("원문: ${screen()} → $block"), lines(screen(), block))
            val names = HistoryNames(listOf(block))
            assertEquals(listOf(BlockField("", "원문", null, block.toString())), describeBlock(null, block, null, names, names).fields)
        }
        assertEquals(listOf("원문: ${screen()} → ${screen()}"), lines(screen(), screen()), "the server may mark a block whose values are equal")
    }

    private val guide = """"target":{"owner":"login","node":"guide"}"""
    private val canvas = """"parent":{"owner":"login","node":"canvas"}"""
    private val base = listOf(button, screen(text("guide", "안내", "로그인하세요.", ""","size":{"x":{"mode":"fixed","px":354},"y":{"mode":"hug"}},
        "position":{"mode":"absolute","x":{"start":18},"y":{"start":40}},"style":{"fills":[{"id":"f1","kind":"solid","color":"#fff"}]}"""), text("note", "도움말", "글"),
        """{"id":"go","kind":"instance","name":"계속","component":"button","inputs":{"p1":"계속","items":[{"itemKey":"k1","fields":{"text":"가"}}]}}""",
        """{"id":"rich","kind":"text","name":"서식 글","text":{"runs":[{"id":"r1","text":"조각"}]}}"""), state())
    private fun edits(before: List<String>, after: List<String>) =
        lines(state(*before.toTypedArray()), state(*after.toTypedArray()), base).also { assertTrue(it.isNotEmpty()) }.filterNot { it.startsWith("원문") }

    private fun change(path: String, value: String) = """{"op":"leaf",$guide,"path":"$path","value":$value}"""

    /** What the history tells after the app's own editor made [earlier] and then [later], each a layer, a path and a value. */
    private fun edited(scope: FlowScope, block: String, earlier: List<Triple<JsonObject, String, String?>>, later: List<Triple<JsonObject, String, String?>>): List<String> {
        fun FlowBlocks.apply(edits: List<Triple<JsonObject, String, String?>>) =
            edits.fold(this) { blocks, (target, path, value) -> scope.editNode(blocks, target, path, value?.let(Json::parseToJsonElement)) }
        val was = base.apply(earlier)
        val now = was.apply(later)
        val (before, after) = listOf(was, now).map { side -> side.single { it.flowId == block } }
        assertNotEquals(before, after)
        return lines(before, after, now).filterNot { it.startsWith("원문") }
    }

    @Test
    fun repeatedEditsOfOneItemAreComparedByTheirLastValue() {
        val state = FlowScope("login", "failed")
        val guide = flowTarget("login", "guide")
        val other = Triple(flowTarget("login", "note"), "text", "\"다른 글\"")
        fun says(value: String) = Triple(guide, "text", "\"$value\"")
        assertEquals(listOf("안내 / 문구: 첫 문구 → 둘째 문구"), edited(state, "failed", listOf(says("첫 문구"), other), listOf(says("둘째 문구"))))
        assertEquals(emptyList(), edited(state, "failed", listOf(says("첫 문구"), other), listOf(says("첫 문구"))), "the last value stayed")
        assertEquals(listOf("안내 / 크기 · 가로: 고정 100px → 영역 채우기"), edited(state, "failed",
            listOf(Triple(guide, "size", """{"x":{"mode":"fixed","px":100},"y":{"mode":"hug"}}"""), other), listOf(Triple(guide, "size.x", """{"mode":"fill"}"""))))

        val via = listOf(json("""{"owner":"login","instance":"go","component":"button"}"""))
        val caption = flowTarget("button", "caption", via)
        assertEquals(listOf("계속 › 글자 / 문구: 첫 글자 → 둘째 글자"), edited(FlowScope("login"), "login",
            listOf(Triple(caption, "text", "\"첫 글자\""), Triple(flowTarget("button", "body", via), "visible", "false")), listOf(Triple(caption, "text", "\"둘째 글자\""))))

        val first = """{"op":"leaf",${this.guide},"path":"text","value":"첫 문구"}"""
        val note = """{"op":"leaf","target":{"owner":"login","node":"note"},"path":"text","value":"다른 글"}"""
        val mask = """{"op":"mask",${this.guide},"path":"text"}"""
        assertEquals(listOf("안내 / 문구: 첫 문구 → 값 지움"), edits(listOf(first, note), listOf(first, note, mask)))
        assertEquals(listOf("안내 / 문구: 값 지움 → 첫 문구"), edits(listOf(mask, note), listOf(mask, note, first)))
        assertEquals(emptyList(), edits(listOf(first), listOf("""{"op":"set",${this.guide},"fields":{"text":"첫 문구"}}""")), "the same value written another way")
        assertEquals("화면에서 바꾸는 항목: 2개", facts(null, state(first, note, mask), base)[1], "an item edited twice counts once")
    }

    @Test
    fun anInnerEditIsComparedAtTheDepthOfTheWholeValueThatReplacedIt() {
        val state = FlowScope("login", "failed")
        val guide = flowTarget("login", "guide")
        val note = Triple(flowTarget("login", "note"), "text", "\"다른 글\"")
        fun set(path: String, value: String) = Triple(guide, path, value)
        val width = set("size.x.px", "358")
        val whole = set("size.x", """{"mode":"fixed","px":240}""")
        assertEquals(listOf("안내 / 크기 · 가로: 고정 358px → 고정 240px"), edited(state, "failed", listOf(width), listOf(whole)))
        assertEquals(listOf("안내 / 크기 · 가로: 고정 358px → 고정 240px"), edited(state, "failed", listOf(width, note), listOf(whole)))
        assertEquals(listOf("안내 / 크기 · 가로: 고정 240px → 고정 358px"), lines(state(change("size.x", """{"mode":"fixed","px":240}""")), state(change("size.x.px", "358")), base))
        assertEquals(emptyList(), edits(listOf(change("size.x.px", "240")), listOf(change("size.x", """{"mode":"fixed","px":240}"""))), "the same size either way")
        assertEquals(listOf("안내 / 위치 · 가로 · 시작: 30 → 없음", "안내 / 위치 · 가로 · 끝: 없음 → 5"),
            edited(state, "failed", listOf(set("position.x.start", "30")), listOf(set("position.x", """{"end":5}"""))).sortedDescending())

        val sized = """{"op":"leaf","target":{"owner":"button","node":"caption"},"path":"size.x","value":{"mode":"fixed","px":100}}"""
        val placed = listOf(button, screen("""{"id":"go","kind":"instance","name":"계속","component":"button","overrides":[$sized]}"""))
        fun caption(path: String, value: String) = state("""{"op":"leaf","target":{"owner":"button","node":"caption","via":[{"owner":"login","instance":"go",
            "component":"button"}]},"path":"$path","value":$value}""")
        assertEquals(listOf("계속 › 글자 / 크기 · 가로: 고정 358px → 고정 240px"),
            lines(caption("size.x.px", "358"), caption("size.x", """{"mode":"fixed","px":240}"""), placed), "the instance already gives the size")

        val paint = """{"op":"detailSet",${this.guide},"parts":[{"collection":"fills","id":"f1"}],"field":"color","value":"#111"}"""
        assertEquals(listOf("안내 / 모양 · 채움 1 · 색: #111 → #222"),
            edits(listOf(paint), listOf(paint, change("style.fills", """[{"id":"f1","kind":"solid","color":"#222"}]"""))))
        assertEquals(listOf("안내 / 모양 · 채움 1 · 색: #111 → #fff", "안내 / 모양 · 채움 2: 없음 → 종류: solid, 색: #222"), edits(listOf(paint), listOf(
            """{"op":"set",${this.guide},"fields":{"style":{"fills":[{"id":"f1","kind":"solid","color":"#fff"},{"id":"f2","kind":"solid","color":"#222"}]}}}""")))

        val removed = """{"op":"detailRemove",${this.guide},"parts":[{"collection":"fills","id":"f1"}]}"""
        assertEquals(listOf("안내 / 모양 · 채움 f1: 종류: solid, 색: #111 → 삭제"), edits(listOf(paint), listOf(paint, removed)))
        assertEquals(listOf("안내 / 크기: 가로: 고정 358px, 세로: 내용에 맞춤 → 값 지움"), edits(listOf(change("size.x.px", "358")), listOf("""{"op":"mask",${this.guide},"path":"size"}""")))

        val go = """"target":{"owner":"login","node":"go"}"""
        val row = """{"op":"itemSet",$go,"prop":"items","itemKey":"k1","field":"text","value":"나"}"""
        val rows = """{"op":"input",$go,"prop":"items","value":[{"itemKey":"k1","fields":{"text":"다"}}]}"""
        assertEquals(listOf("계속 / 입력값 · items 1 · 항목 값 · 문구: 나 → 다"), edits(listOf(row), listOf(row, rows)))
        val run = """{"op":"run","target":{"owner":"login","node":"rich"},"run":"r1","fields":{"text":"새 조각"}}"""
        val words = """{"op":"leaf","target":{"owner":"login","node":"rich"},"path":"text","value":"새 문구"}"""
        assertEquals(listOf("서식 글 / 문구: 글자 구간: (문구: 새 조각) → 새 문구"), edits(listOf(run), listOf(run, words)))
    }

    @Test
    fun partsNobodyEditedAreReadFromTheComponentAndItsInstance() {
        val chip = design("""{"id":"chip","kind":"component","name":"칩","props":[{"id":"look","name":"모양","type":"choice","initial":"plain"}],
            "variants":[{"when":{"prop":"look","choice":"wide"},"target":{"owner":"chip","node":"in"},"set":{"size":{"y":{"mode":"fixed","px":50}}}}],
            "root":${box("out", "바깥", text("in", "글자", "글", ""","size":{"x":{"mode":"fixed","px":10},"y":{"mode":"hug"}}"""))}}""")
        val owner = screen("""{"id":"one","kind":"instance","name":"칩 하나","component":"chip","inputs":{"look":"wide"}}""")
        fun inner(path: String, value: String) = state("""{"op":"leaf","target":{"owner":"chip","node":"in","via":[{"owner":"login","instance":"one",
            "component":"chip"}]},"path":"$path","value":$value}""")
        assertEquals(listOf("칩 하나 › 글자 / 크기 · 가로: 고정 20px → 고정 30px"), lines(inner("size.x.px", "20"),
            inner("size", """{"x":{"mode":"fixed","px":30},"y":{"mode":"fixed","px":50}}"""), listOf(chip, owner)))
    }

    @Test
    fun entriesOfAListAreFollowedByTheirId() {
        fun fill(id: String, color: String) =
            """{"op":"detailInsert",$guide,"parents":[],"collection":"fills","at":{"edge":"last"},"item":{"id":"$id","kind":"solid","color":"$color"}}"""
        fun remove(id: String) = """{"op":"detailRemove",$guide,"parts":[{"collection":"fills","id":"$id"}]}"""
        fun row(key: String) = """{"op":"itemInsert",$guide,"prop":"items","at":{"edge":"last"},"item":{"itemKey":"$key","fields":{"text":"$key"}}}"""
        val gone = listOf("안내 / 모양 · 채움 a: 종류: solid, 색: #111 → 없음", "안내 / 모양 · 채움 a · 자리: 맨 뒤 → 없음")
        assertEquals(gone, edits(listOf(fill("a", "#111"), fill("b", "#111")), listOf(fill("b", "#111"))))
        assertEquals(gone, edits(listOf(fill("a", "#111")), listOf(fill("a", "#111"), remove("a"))), "it was only ever in this state")
        assertEquals(listOf("안내 / 모양 · 채움 b: 없음 → 종류: solid, 색: #222", "안내 / 모양 · 채움 b · 자리: 없음 → 맨 뒤") + gone,
            edits(listOf(fill("a", "#111")), listOf(fill("a", "#111"), fill("b", "#222"), remove("a"))))
        assertEquals(listOf("안내 / 모양 · 채움 f1: 화면과 같음 → 삭제"), edits(emptyList(), listOf(remove("f1"))))
        assertEquals(listOf("안내 / 모양: 화면과 같음 → 채움 색: #333, 채움: (종류: solid, 색: #111)"),
            edits(emptyList(), listOf(change("style", """{"fill":"#333"}"""), fill("a", "#111"))), "an entry added to a style that was replaced as a whole")
        assertEquals(listOf("안내 / 입력값 · items a: itemKey: a, 항목 값: (문구: a) → 없음", "안내 / 입력값 · items a · 자리: 맨 뒤 → 없음"),
            edits(listOf(row("a"), row("b")), listOf(row("b"))))
        val paint = """{"op":"detailSet",$guide,"parts":[{"collection":"fills","id":"a"}],"field":"color","value":"#333"}"""
        assertEquals(listOf("안내 / 모양 · 채움 a · 색: #111 → #333"), edits(listOf(fill("a", "#111")), listOf(fill("a", "#111"), paint)))
    }

    @Test
    fun onlyWhereThereIsNoEditTheScreenDecides() {
        fun move(at: String) = """{"op":"move",$guide,"at":{$canvas,$at}}"""
        assertEquals(listOf("안내 / 옮긴 위치 · 바로 뒤 레이어: 없음 → 안내", "안내 / 옮긴 위치 · 자리: 맨 뒤 → 없음"),
            edits(listOf(move(""""edge":"last"""")), listOf(move(""""before":{"owner":"login","node":"guide"}"""))))
        fun slot(assignment: String) = """{"op":"slot",$guide,"prop":"icon","assignment":$assignment}"""
        assertEquals(listOf("안내 / 슬롯 icon: (비어 있음) → 기본 내용"), edits(listOf(slot("""{"children":[]}""")), listOf(slot("""{"fallback":true}"""))))
        fun fills(more: String) = """{"op":"set",$guide,"fields":{"style":{"fills":[{"id":"f1","kind":"solid","color":"#111"$more}]}}}"""
        assertEquals(listOf("안내 / 모양 · 채움 1 · 불투명도: 없음 → 0.5"), edits(listOf(fills("")), listOf(fills(""","opacity":0.5"""))))
        fun frame(size: String) = design("""{"id":"failed","kind":"state","screen":"login","name":"실패","changes":[],"frame":$size}""")
        assertEquals(listOf("기기 틀 · 높이: 화면과 같음 → 900"), lines(frame("""{"width":390}"""), frame("""{"width":390,"height":900}"""), base))
    }

    @Test
    fun onlyAnOrderThatChangesTheScreenIsTold() {
        fun insert(id: String, name: String, at: String = """"edge":"last"""") = """{"op":"insert","at":{$canvas,$at},"node":${text(id, name, "글")}}"""
        val says = """{"op":"leaf",$guide,"path":"text","value":"문구"}"""
        val hide = """{"op":"hide",$guide}"""
        assertEquals(emptyList(), edits(listOf(says, hide), listOf(hide, says)))
        val layers = listOf(insert("a", "경고"), insert("b", "배너"), insert("c", "배너"))
        assertEquals(listOf("화면 / 하위 레이어 순서: 경고, 배너 (b), 배너 (c) → 배너 (c), 배너 (b), 경고"), edits(layers, layers.reversed()))
        val first = insert("d", "머리", """"edge":"first"""")
        assertEquals(emptyList(), edits(listOf(layers[0], first), listOf(first, layers[0])))
        assertEquals(listOf("경고 / 문구: 글 → 새 글"), edits(listOf(layers[0]),
            listOf(layers[0], """{"op":"leaf","target":{"owner":"failed","node":"a"},"path":"text","value":"새 글"}""")), "an edit of an added layer is a part of it")
    }

    @Test
    fun aConvertedBlockIsComparedByMeaning() {
        val legacy = listOf(
            json("""{"id":"config","type":"flowSettings","frame":"phone","idPrefix":"M","nextScreen":3}"""),
            json("""{"id":"memo","type":"flowScreen","screenId":"M-01","name":"메모","entry":"첫 화면","frame":"custom","frameW":400,"frameH":700,"desc":"메모를 쓴다."}"""),
            json("""{"id":"save","type":"flowElement","kind":"button","look":"primary","items":null,"date":null,"label":"저장","value":"저장하기","desc":"메모를 저장한다.",
                "x":10,"y":20,"w":120,"h":44,"pinned":false,"group":null,"annotated":true,"actions":[{"when":"누르면","to":"M-01","mode":"same"},
                {"when":"실패하면","to":"M-09","mode":"error"},{"when":"길게 누르면","to":null,"mode":"same"}],"states":["저장 중"]}"""),
        )
        fun converted(label: String, height: Int) = listOf(
            design("""{"id":"config","kind":"settings","modelVersion":4,"frame":"phone","idPrefix":"M","nextScreen":3}"""),
            design("""{"id":"memo","kind":"screen","code":"M-01","name":"메모","entry":"첫 화면","description":"메모를 쓴다.","frame":{"width":400,"height":$height},
                "root":{"kind":"box","id":"wire/root","layout":{"mode":"free"},"children":[{"kind":"instance","id":"save","name":"저장","component":"wire:button",
                "inputs":{"label":"저장","value":"$label","look":"primary"},"position":{"mode":"absolute","x":{"start":10},"y":{"start":20}},
                "size":{"x":{"mode":"fixed","px":120},"y":{"mode":"fixed","px":44}}}]}}"""),
            design("""{"id":"save","kind":"annotation","screen":"memo","target":{"owner":"memo","node":"save"},"name":"저장","description":"메모를 저장한다.","enabled":true,
                "legacyStateNames":["저장 중"],"actions":[{"when":"누르면","to":{"screen":"memo"},"mode":"same"},
                {"when":"실패하면","to":{"screen":{"unresolvedName":"M-09"}},"mode":"error"},{"when":"길게 누르면","mode":"same"}]}"""),
        )
        fun changed(before: FlowBlocks, after: FlowBlocks) = after.indices.map { index ->
            val (_, fields, note) = describeBlock("modified", after[index], before[index], HistoryNames(before), HistoryNames(after))
            assertTrue("원문에서 확인" in note, "what only one format has, such as the drawing order, is left to the source")
            assertEquals(BlockField("", "원문", before[index].toString(), after[index].toString()), fields.last())
            fields.dropLast(1).map { "${it.label}: ${it.before} → ${it.after}" }
        }
        val same = converted("저장하기", 700)
        assertEquals(listOf(listOf("블록 종류: 구형 설정 → 설정"), listOf("블록 종류: 구형 화면 → 화면"), listOf("블록 종류: 구형 요소 → 주석")), changed(legacy, same))
        assertEquals(listOf("블록 종류: 주석 → 구형 요소"), changed(same, legacy)[2])
        assertEquals(listOf(listOf("블록 종류: 구형 설정 → 설정"), listOf("블록 종류: 구형 화면 → 화면", "틀 높이: 700 → 800"),
            listOf("블록 종류: 구형 요소 → 주석", "화면 글자: 저장하기 → 보관하기")), changed(legacy, converted("보관하기", 800)))

        fun part(words: String) = same.map { Json.parseToJsonElement(it.toString().replace(""""component":"wire:button"""", """"component":"part"""")
            .replace(""""inputs":{"label":"저장","value":"저장하기","look":"primary"}""", """"library":{"component":"wa-button","text":"$words"}""")).jsonObject }
        assertEquals(listOf("블록 종류: 구형 요소 → 주석", "종류: 버튼 → 인스턴스", "모양: primary → 없음"), changed(legacy, part("저장하기"))[2])
        assertTrue("화면 글자: 저장하기 → 보내기" in changed(legacy, part("보내기"))[2])
        val renamed = same.map { Json.parseToJsonElement(it.toString().replace(""""name":"저장"""", """"name":"보관"""")).jsonObject }
        assertEquals(listOf(listOf("블록 종류: 구형 화면 → 화면"), listOf("블록 종류: 구형 요소 → 주석", "이름: 저장 → 보관")), changed(legacy, renamed).drop(1))
        fun link(id: String, name: String) = json("""{"id":"$id","type":"flowElement","kind":"link","label":"$name"}""")
        val swapped = same.map { block ->
            if (block.design.kind != "screen") block else block.field("design", block.design.field("root", block.design.obj("root").let { root ->
                root.field("children", JsonArray(listOf(json(text("new", "새 글", "글")), json("""{"id":"open","kind":"instance","name":"열기","component":"wire:link"}""")) + root.rows("children")))
            }))
        }
        assertEquals(listOf("블록 종류: 구형 화면 → 화면", "요소 새 글: 없음 → 이름: 새 글", "요소 사라짐: 이름: 사라짐 → 없음", "요소 순서: 저장, 열기 → 열기, 저장"),
            changed(legacy + link("open", "열기") + link("gone", "사라짐"), swapped)[1])
        val sparse = legacy.map { JsonObject(it - setOf("items", "date", "group")) }
        assertEquals(changed(legacy, same), changed(sparse, same), "a field that is left out is the same as an empty one")
    }

    @Test
    fun aFoldedValueKeepsTheFirstDifferenceInView() {
        val long = "가나다라마바사아자차".repeat(40)
        assertEquals("짧은 글", foldedText("짧은 글", "다른 글"))
        assertEquals(long.take(200) + "…", foldedText(long))
        assertEquals("1\n2\n3\n4\n5…", foldedText("1\n2\n3\n4\n5\n6"))
        assertEquals("…" + long.takeLast(60) + "끝", foldedText("${long}끝", "${long}마침"))
        assertEquals("…" + long.takeLast(60), foldedText(long, "${long}마침"))
        assertEquals("…끝", foldedText("$long\n끝", "$long\n마침"))
        assertEquals("…" + long.takeLast(59) + "\n", foldedText("$long\n", "$long\n마침"))
        assertEquals("처음" + long.take(198) + "…", foldedText("처음$long", "다른$long"), "a difference already in sight")
        val smile = "😀".repeat(200)
        assertEquals("…" + "😀".repeat(30) + "a끝", foldedText("${smile}a끝", "${smile}a"))
        assertEquals("a" + "😀".repeat(99) + "…", foldedText("a$smile"))
    }

    /** Every copy of the value with one leaf changed or one field or entry left out. */
    private fun mutations(value: JsonElement): List<JsonElement> = when (value) {
        is JsonArray -> value.indices.flatMap { index ->
            listOf(JsonArray(value.filterIndexed { at, _ -> at != index })) +
                mutations(value[index]).map { next -> JsonArray(value.mapIndexed { at, item -> if (at == index) next else item }) }
        }
        is JsonObject -> value.keys.flatMap { key ->
            listOf(JsonObject(value - key)) + mutations(value.getValue(key)).map { JsonObject(value + (key to it)) }
        }
        is JsonPrimitive -> listOf(when {
            value.isString -> JsonPrimitive(value.content + "~")
            value.booleanOrNull != null -> JsonPrimitive(!value.boolean)
            else -> JsonPrimitive(value.double + 1)
        })
    }

    @Test
    fun anySingleEditOfAReadableBlockIsListed() {
        val target = """"target":{"owner":"login","node":"guide"}"""
        val designs = listOf(
            screen(
                """{"id":"guide","kind":"text","name":"안내","text":{"runs":[{"id":"r1","text":"굵게","style":{"weight":700}}]}}""",
                text("plain", "글", "글", ""","position":{"mode":"absolute","x":{"start":18},"y":{"start":{"percent":10}}},
                    "style":{"fills":[{"id":"f1","kind":"solid","color":"#fff"}],"radius":{"topLeft":8},"text":{"color":{"token":"ink"},"size":14}}"""),
                """{"id":"go","kind":"instance","name":"계속","component":"button","inputs":{"p1":"계속","items":[{"itemKey":"k1","fields":{"text":"가"}}]},
                    "slots":{"icon":[${text("slot-text", "슬롯 글", "글")}]},"overrides":[{"op":"set",$target,"fields":{"visible":false}},
                    {"op":"slot",$target,"prop":"icon","assignment":{"children":[${text("o", "덮은 글", "글")}]}}]}""",
                """{"id":"mask","kind":"mask","name":"가림","source":${text("m", "원본", "글")},"children":[${text("n", "속", "글")}]}""",
            ),
            state(
                """{"op":"set",$target,"fields":{"visible":true,"size":{"x":{"mode":"hug","max":10}}}}""",
                """{"op":"mask",$target,"path":"style.fill"}""", """{"op":"run",$target,"run":"r1","fields":{"text":"글"}}""",
                """{"op":"detailSet",$target,"parts":[{"collection":"fills","id":"f1"}],"field":"color","value":"#000"}""",
                """{"op":"itemInsert",$target,"prop":"items","at":{"edge":"last"},"item":{"itemKey":"k2","fields":{}}}""",
                """{"op":"move",$target,"at":{"parent":{"owner":"login","node":"guide"},"edge":"first"}}""",
                """{"op":"insert","at":{"parent":{"owner":"login","node":"guide"},"edge":"last"},"node":${box("in", "상자", text("x", "속", "글"))}}""",
            ),
            design("""{"id":"note","kind":"annotation","screen":"login","name":"글","description":"설명","target":{"owner":"login","node":"guide",
                "via":[{"owner":"login","instance":"go","component":"button"}]},"actions":[{"when":"누르면","to":{"screen":"login","state":"failed"},"mode":"page"}],
                "legacyStateNames":["오류"]}"""),
            design("""{"id":"button","kind":"component","name":"버튼","props":[{"id":"p1","name":"글자","type":"choice","choices":[{"id":"a","name":"가"}]}],
                "variants":[{"when":{"prop":"p1","choice":"a"},$target,"set":{"style":{"opacity":0.5}}}],"root":${box("body", "몸통", text("caption", "글자", "글"))}}"""),
        )
        var tried = 0
        for (before in designs) for (next in mutations(before.design)) {
            next as JsonObject
            if (next["kind"] != before.design["kind"] || "root" in next != "root" in before.design || "changes" in next != "changes" in before.design) continue
            tried++
            val fields = detail(before, before.field("design", next), designs).fields
            assertTrue(fields.isNotEmpty() && fields.none { it.label == "원문" || it.before == it.after }, next.toString())
        }
        assertTrue(tried > 300, "$tried")
    }

    @Test
    fun aHugeBlockIsComparedInTimeAndItsValuesAreCut() {
        fun huge(value: String) = screen(*Array(20_000) { text("t$it", "글 $it", value) })
        val before = huge("가")
        val after = huge("나")
        var count = 0
        assertTrue(measureTime { count = detail(before, after).fields.size } < 10.seconds)
        assertEquals(20_000, count)
        val long = "가".repeat(1_000_000)
        assertEquals("…" + "가".repeat(60) + "나", foldedText(long + "나", long))
    }
}
