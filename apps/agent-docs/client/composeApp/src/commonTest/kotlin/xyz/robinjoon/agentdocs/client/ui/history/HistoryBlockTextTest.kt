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
            "경고 / 넣은 위치: 화면과 같음 → 상위 레이어: 화면, 자리: 맨 뒤", "안내 / 표시: 숨김 → 화면과 같음"),
            lines(state(again, hide), state(again.replace("다시 시도하세요.", "비밀번호를 확인하세요."), insert), others))
        assertEquals(listOf("화면: L-01 로그인", "화면에서 바꾸는 항목: 2개", "넣은 레이어: 1개"), facts(null, state(again, insert), others))

        val order = detail(state(again, hide), state(hide, again), others).fields.single()
        assertEquals("상태 변경 순서", order.label)
        assertNotEquals(order.before, order.after)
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

        val legacy = json("""{"id":"login","type":"flowScreen","screenId":"L-01","name":"로그인","entry":"첫 화면","frame":null,"desc":"예전 설명"}""")
        val upgraded = screen(more = ""","entry":"첫 화면","description":"새 설명"""")
        assertEquals(listOf("종류: 구형 화면 → 화면", "설명: 예전 설명 → 새 설명", "레이어: 없음 → 1개", "원문: $legacy → $upgraded"),
            lines(legacy, upgraded))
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
        assertEquals(200, clipValue("가".repeat(1_000_000), 0).length)
        assertEquals(5_000, clipValue("가".repeat(1_000_000), 1).length)
        assertEquals("1\n2\n3\n4\n5", clipValue("1\n2\n3\n4\n5\n6", 0))
        assertEquals("짧은 값", clipValue("짧은 값", 0))
    }
}
