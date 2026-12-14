package xyz.robinjoon.agentdocs.workspace.adapter.outbound.design

import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatCode
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import tools.jackson.databind.json.JsonMapper
import tools.jackson.databind.node.ObjectNode
import xyz.robinjoon.agentdocs.workspace.domain.document.InvalidDocumentException

class DesignLibraryValidationTest {
    private val validator = JsonFlowDesignValidator(JsonMapper.builder().build())
    private val system = """"systemId":"homelab","version":"0.2.0""""
    private val homelab = """{"systemId":"homelab","version":"0.4.0"}"""
    private val minimal = """{"systemId":"minimal","version":"0.3.0"}"""
    private val button = """{$system,"component":"wa-button"}"""
    private val themedButton = """{"component":"wa-button","props":{"size":"s"},"text":"저장"}"""
    private val target = """{"owner":"screen","node":"item"}"""
    private val child = """{"kind":"text","id":"caption","text":"제목"}"""

    @Test
    fun `accepts installed components mixed with ordinary v4 nodes`() {
        val stack = """{$system,"component":"hl-stack","props":{"gap":"12","wrap":false}}"""
        val action = """{$system,"component":"wa-button","props":{"variant":"brand","appearance":"plain","size":"s"},"text":"편집 마치기"}"""
        val input = """{$system,"component":"wa-input","props":{"label":"제목","disabled":true}}"""
        val children = """$child,${box(action, "action")},${box(input, "title")}"""
        val source = document(box(stack, children = children))

        assertThatCode { validator.validate(source) }.doesNotThrowAnyException()
        assertThatCode { validator.validate(source, source) }.doesNotThrowAnyException()
    }

    @Test
    fun `repeated library structures have no reuse warning`() {
        val action = box(button, "action")
        val input = box("""{$system,"component":"wa-input"}""", "title")
        val first = """{"id":"first","kind":"box","layout":{"mode":"column"},"children":[$action]}"""
        val second = """{"id":"second","kind":"box","layout":{"mode":"column"},"children":[$input]}"""

        assertThat(validator.validate(document("$first,$second"))).isEmpty()
        val repeated = document("$first,$second").replace("wa-input", "wa-button")
        assertThat(validator.validate(repeated)).isEmpty()
    }

    @Test
    fun `each component is resolved in its own versioned catalog`() {
        val legacy = """"systemId":"minimal","version":"0.1.0""""
        val cluster = """{$legacy,"component":"hl-cluster","props":{"justify":"between"}}"""
        val grid = """{$system,"component":"hl-grid","props":{"columns":"2"}}"""
        val children = box(cluster, "group", box(button, "action"))

        assertThatCode { validator.validate(document(box(grid, children = children))) }.doesNotThrowAnyException()
        assertThat(validator.validate(document(box(button.replace("homelab", "minimal"))))).isEmpty()
        reject(document(box(cluster.replace(legacy, system))))
        reject(document(box(grid.replace(system, legacy))))
        reject(document(box(button.replace("0.2.0", "0.0.0"))))
    }

    @Test
    fun `theme changes and restores keep the same components without affecting subsequent unthemed documents`() {
        val original = document(box(button), theme = null)
        val first = document(box(themedButton), theme = homelab)
        val next = document(box(themedButton), theme = minimal)

        assertThat(validator.validate(first, original)).isEmpty()
        assertThat(validator.validate(next, first)).isEmpty()
        assertThat(validator.validate(first, next)).isEmpty()
        reject(original)
        reject(document(box(themedButton), theme = null))
    }

    @ParameterizedTest
    @ValueSource(
        strings = [
            """{"systemId":"homelab","version":"0.2.0"}""",
            """{"systemId":"minimal","version":"0.1.0"}""",
            """{"systemId":"homelab","version":"0.3.0"}""",
            """{"systemId":"minimal","version":"0.2.0"}""",
            """{"systemId":"unknown","version":"0.4.0"}""",
            """{"systemId":"homelab","version":"latest"}""",
            """{"systemId":"homelab"}""",
            """{"version":"0.3.0"}""",
            """{"systemId":"homelab","version":"0.4.0","url":"https://example.test"}""",
            "null",
        ],
    )
    fun `a theme must select an installed common catalog even in an empty screen`(theme: String) {
        reject(document("", theme = theme))
    }

    @Test
    fun `a theme cannot make an unsupported component valid in the original catalog`() {
        val grid = """{"component":"hl-grid","props":{"columns":"2"}}"""
        val pinned = """{"systemId":"minimal","version":"0.1.0","component":"hl-grid","props":{"columns":"2"}}"""
        val insert = """{"op":"insert","at":{"parent":$target,"edge":"last"},"node":${box(pinned, "grid")}}"""

        assertThat(validator.validate(document(box(grid), theme = homelab))).isEmpty()
        reject(document(box(pinned)))
        reject(document(box(pinned), theme = homelab))
        reject(document(box("""{"component":"hl-stack"}"""), insert, homelab))
        reject(document(box(grid.replace("hl-grid", "unknown")), theme = homelab))
        reject(document(box(grid.replace("columns", "onclick")), theme = homelab))
    }

    @Test
    fun `pinned components and state edits remain valid after switching themes`() {
        val pinned = """{"systemId":"minimal","version":"0.1.0","component":"wa-button","props":{"size":"s"}}"""
        val leaf = """{"op":"leaf","target":$target,"path":"library.props.size","value":"m"}"""
        val mask = """{"op":"mask","target":$target,"path":"library.props.size"}"""
        val changes = "$leaf,$mask"
        val themed = document(box(pinned), changes, homelab)

        assertThat(validator.validate(themed)).isEmpty()
        assertThat(validator.validate(document(box(pinned), changes, minimal), themed)).isEmpty()
        reject(document(box(pinned.replace("0.1.0", "unknown")), theme = homelab))
        reject(document(box(pinned.replace(""""systemId":"minimal",""", "")), theme = homelab))
        reject(document(box(pinned.replace(""""version":"0.1.0",""", "")), theme = homelab))
        reject(document(box(pinned.replace("size", "onclick")), theme = homelab))
        reject(document(box(pinned), changes.replace("\"m\"", "\"bad\""), homelab))
        reject(document(box(pinned), mask.replace("size", "onclick"), homelab))
    }

    @Test
    fun `repeated structures with different pins have no reuse warning`() {
        val pinned = box(button, "pinned")
        val unpinned = box(themedButton, "unpinned")
        val first = """{"id":"first","kind":"box","layout":{"mode":"column"},"children":[$pinned]}"""
        val second = """{"id":"second","kind":"box","layout":{"mode":"column"},"children":[$unpinned]}"""

        assertThat(validator.validate(document("$first,$second", theme = minimal))).isEmpty()
    }

    @Test
    fun `state insertions moves and edits resolve against the theme even for newly inserted nodes`() {
        val stack = box("""{"component":"hl-stack"}""")
        val action = box(themedButton, "action")
        val insert = """{"op":"insert","at":{"parent":$target,"edge":"last"},"node":$action}"""
        val move = """{"op":"move","at":{"parent":$target,"edge":"first"},"target":{"owner":"screen","node":"caption"}}"""
        val inserted = """{"owner":"state","node":"action"}"""
        val leaf = """{"op":"leaf","target":$inserted,"path":"library.props.size","value":"m"}"""
        val mask = """{"op":"mask","target":$inserted,"path":"library.props.size"}"""
        val text = """{"op":"leaf","target":$inserted,"path":"library.text","value":"완료"}"""
        val changes = "$insert,$leaf,$mask,$text,$move"

        assertThat(validator.validate(document("$stack,$child", changes, minimal))).isEmpty()
        reject(document("$stack,$child", changes.replace("\"m\"", "\"bad\""), minimal))
        reject(document(stack, "$insert,${mask.replace("size", "onclick")}", minimal))
        reject(document(stack, insert.replace("wa-button", "unknown"), minimal))
        reject(document(box(themedButton), insert, minimal))
        reject(document("${box(themedButton)},$child", move, minimal))
    }

    @Test
    fun `a catalog reader cannot change subsequent validation or discovery`() {
        val catalogs = DesignSystemResources.catalogs
        assertThat(catalogs.keys).contains("homelab" to "0.2.0", "minimal" to "0.1.0")
        val components = catalogs.getValue("homelab" to "0.2.0").path("components")
        check(components is ObjectNode)
        components.without("wa-button")
        (DesignSystemResources.registry as ObjectNode).without("systems")

        assertThat(DesignSystemResources.registry.path("systems").size()).isGreaterThanOrEqualTo(2)
        assertThat(
            DesignSystemResources.catalogs
                .getValue("homelab" to "0.2.0")
                .path("components")
                .has("wa-button"),
        ).isTrue()
        assertThat(validator.validate(document(box(button)))).isEmpty()
    }

    @ParameterizedTest
    @ValueSource(
        strings = [
            """{"systemId":"../homelab","version":"0.2.0","component":"wa-button"}""",
            """{"systemId":"homelab","version":"latest","component":"wa-button"}""",
            """{"systemId":"homelab","component":"wa-button"}""",
            """{"systemId":"homelab","version":"0.2.0","component":"script"}""",
            """{"systemId":"homelab","version":"0.2.0","component":"wa-input","text":"잘못된 내용"}""",
            """{"systemId":"homelab","version":"0.2.0","component":"wa-card","text":""}""",
            """{"systemId":"homelab","version":"0.2.0","component":"wa-input","props":{"value":false}}""",
        ],
    )
    fun `rejects uninstalled references or incompatible content`(reference: String) {
        reject(document(box(reference)))
    }

    @ParameterizedTest
    @ValueSource(
        strings = [
            """"props":{"variant":"pink"}""",
            """"props":{"disabled":"true"}""",
            """"props":{"size":12}""",
            """"props":{"value":"제목"}""",
            """"props":{"onclick":"doSomething()"}""",
            """"props":{"href":"https://example.test"}""",
            """"props":{"form":"submit"}""",
            """"props":{"style":"display:none"}""",
            """"props":{"__proto__":true}""",
            """"html":"<strong>제목</strong>"""",
            """"children":[]""",
            """"text":{"prop":"value"}""",
        ],
    )
    fun `rejects undeclared properties and executable fields`(fields: String) {
        reject(document(box("""{$system,"component":"wa-button",$fields}""")))
    }

    @Test
    fun `only containers may receive children in source or through a state edit`() {
        val card = """{$system,"component":"wa-card"}"""
        val insert = """{"op":"insert","at":{"parent":$target,"edge":"last"},"node":$child}"""
        val move = """{"op":"move","at":{"parent":$target,"edge":"first"},"target":{"owner":"screen","node":"caption"}}"""

        assertThatCode { validator.validate(document(box(card), insert)) }.doesNotThrowAnyException()
        assertThatCode { validator.validate(document("${box(card)},$child", move)) }.doesNotThrowAnyException()
        reject(document(box(button, children = child)))
        reject(document(box(button), insert))
        reject(document("${box(button)},$child", move))
    }

    @Test
    fun `checks every library edit against the addressed component even if another edit overwrites it`() {
        val text = """{"op":"leaf","target":$target,"path":"library.text","value":"저장"}"""
        val size = """{"op":"leaf","target":$target,"path":"library.props.size","value":"s"}"""
        val clear = """{"op":"mask","target":$target,"path":"library.props.size"}"""
        val edit = "$text,$size,$clear"

        assertThat(validator.validate(document(box(button), edit))).isEmpty()
        reject(document(box(button), edit.replace("\"s\"", "\"xxl\"")))
        reject(document(box(button), clear.replace("size", "onclick")))
        reject(document(box(button), text.replace("library.text", "library.component")))
        reject(document(box("""{$system,"component":"wa-input"}"""), text))
        reject(document(box(button), text.replace("item", "root")))
    }

    @Test
    fun `default and inherited versions must resolve to an installed writable release`() {
        val home = mapOf("systemId" to "homelab", "version" to "0.4.0")
        val other = mapOf("systemId" to "minimal", "version" to "0.3.0")
        assertThat(validator.writingTheme(null)).isEqualTo(home)
        assertThat(validator.writingTheme(home)).isEqualTo(home)
        assertThat(validator.writingTheme(home + ("version" to "0.3.0"))).isEqualTo(home)
        assertThat(validator.writingTheme(other + ("version" to "0.2.0"))).isEqualTo(other)
        listOf(home + ("version" to "9.9.9"), home + ("systemId" to "new"), home + ("url" to "custom")).forEach {
            assertThatThrownBy { validator.writingTheme(it) }.isInstanceOf(InvalidDocumentException::class.java)
        }
    }

    @Test
    fun `invalid shapes in slots and overwritten size operations are checked against the selected release`() {
        val shape = """{"kind":"shape","id":"item","geometry":{"kind":"line","from":{"x":0,"y":0},"to":{"x":9,"y":4}}}"""
        val leaf = """{"op":"leaf","target":$target,"path":"size.x","value":{"mode":"percent","percent":12}}"""
        val fixed = """{"op":"leaf","target":$target,"path":"size.x","value":{"mode":"fixed","px":9}}"""
        assertThat(validator.validate(document(shape, "$leaf,$fixed"))).isEmpty()
        reject(document(shape, "${leaf.replace("12", "-1")},$fixed"))
        reject(document(shape.replace("line", "circle")))
        reject(document(shape, fixed.replace("fixed", "auto")))
        val invalid = box("""{"component":"wa-invalid"}""")
        reject(document("""{"kind":"instance","id":"button","component":"lost","slots":{"icon":[$invalid]}}"""))
        val source = JsonMapper.builder().build().readTree(document(shape, "$leaf,$fixed"))
        val catalogs = DesignSystemResources.catalogs
        val catalog = catalogs.getValue("homelab" to "0.4.0")
        val sizing = catalog.path("sizing")
        check(sizing is tools.jackson.databind.node.ArrayNode)
        sizing.remove(3)
        assertThatThrownBy { DesignGraphRules(DesignLibraryRules(source, catalogs)).validate(source) }
            .isInstanceOf(InvalidDocumentException::class.java)
            .hasMessageContaining("unregistered sizing")
        val primitives = catalog.path("primitives")
        check(primitives is ObjectNode)
        primitives.without("shape")
        assertThatThrownBy { DesignGraphRules(DesignLibraryRules(source, catalogs)).validate(source) }
            .isInstanceOf(InvalidDocumentException::class.java)
            .hasMessageContaining("unregistered design primitive")
    }

    @Test
    fun `wire references require a registered definition and catalog input declarations`() {
        val instance = """{"kind":"instance","id":"item","component":"wire:made-up"}"""
        reject(document(instance))
        reject(document(instance.replace("made-up", "button")))
        val definition = """{"kind":"component","id":"wire:button","name":"버튼","props":[],"root":${box(button, "body")}}"""
        reject(document("").dropLast(2) + ",$definition]}")
        val missing = document(instance.replace("wire:made-up", "local"))
        assertThat(validator.validate(missing).single().code).isEqualTo("missingComponent")
    }

    @Test
    fun `wire text accepts both the original definition and the registered optional roles when editing older releases`() {
        val inputs = """"role":"hl-title""""
        val unthemed = wireText(textRole(), inputs, theme = null)
        val oldTheme = wireText(textRole(), inputs, theme = """{"systemId":"minimal","version":"0.2.0"}""")
        for (theme in listOf(homelab, minimal)) {
            val original = wireText("", "", theme)
            val extended = wireText(textRole(), inputs, theme)
            assertThat(validator.validate(original)).isEmpty()
            assertThat(validator.validate(extended, unthemed)).isEmpty()
            assertThat(validator.validate(extended, oldTheme)).isEmpty()
            assertThat(validator.validate(wireText(textRole(), "", theme))).isEmpty()
            assertThat(validator.validate(extended, original)).isEmpty()
        }
    }

    @Test
    fun `optional declarations never allow unknown properties choices inputs or state overrides`() {
        val role = textRole()
        val valid = wireText(role, """"role":"hl-body"""", homelab)
        reject(wireText(role.replace("hl-good", "custom"), "", homelab))
        reject(wireText(role.replace("role", "custom"), "", homelab))
        reject(wireText(role.replace("normal", "custom"), "", homelab))
        reject(wireText(""",{"id":"extra","name":"extra","type":"text"}""", "", minimal))
        reject(wireText("", """"role":"hl-body"""", minimal))
        reject(valid.replace(""""id":"label"""", """"id":"extra""""))
        reject(valid.replace(""",{"id":"value","name":"value","type":"text"}""", ""))
        val state = """{"op":"input","prop":"role","target":$target,"value":"hl-mid"}"""
        val changed = valid.replace(""""changes":[]""", """"changes":[$state]""")
        assertThat(validator.validate(changed, valid)).isEmpty()
        for (invalid in listOf(
            changed.replace(""""value":"hl-mid"""", """"value":"unknown""""),
            changed.replace(""""prop":"role"""", """"prop":"unknown""""),
            valid.replace(""""role":"hl-body"""", """"role":"unknown""""),
            valid.replace(""""role":"hl-body"""", """"extra":"hl-body""""),
        )) {
            assertThatThrownBy { validator.validate(invalid, invalid) }.isInstanceOf(InvalidDocumentException::class.java)
        }
    }

    private fun textRole(): String {
        val roles = "normal hl-brand hl-title hl-mid hl-body hl-sub hl-label hl-mono hl-id hl-pending hl-good hl-retry hl-fail"
        val choices = roles.split(' ').joinToString(",") { """{"id":"$it","name":"$it"}""" }
        return """,{"id":"role","type":"choice","name":"글자 역할","initial":"normal","choices":[$choices]}"""
    }

    private fun wireText(
        role: String,
        inputs: String,
        theme: String?,
    ): String {
        val props = """{"id":"label","name":"label","type":"text"},{"id":"value","name":"value","type":"text"}"""
        val root = """{"kind":"box","id":"body","layout":{"mode":"column"},"children":[$child]}"""
        val definition = """{"kind":"component","id":"wire:text","name":"텍스트","props":[$props$role],"root":$root}"""
        val instance = """{"kind":"instance","id":"item","component":"wire:text","inputs":{$inputs}}"""
        return document(instance, theme = theme).dropLast(2) + ",$definition]}"
    }

    private fun reject(document: String) {
        assertThatThrownBy { validator.validate(document) }.isInstanceOf(InvalidDocumentException::class.java)
    }

    private fun box(
        reference: String,
        id: String = "item",
        children: String = "",
    ) = """{"kind":"box","id":"$id","layout":{"mode":"column"},"library":$reference,"children":[$children]}"""

    private fun document(
        children: String,
        changes: String = "",
        theme: String? = homelab,
    ) = """
        {"id":"doc","blocks":[
          {"kind":"settings","id":"cfg","modelVersion":4,"frame":"phone","idPrefix":"F",
           "nextScreen":2${theme?.let { ",\"theme\":$it" }.orEmpty()}},
          {"kind":"screen","id":"screen","code":"F-01","name":"화면",
           "root":{"kind":"box","id":"root","layout":{"mode":"free"},"children":[$children]}},
          {"kind":"state","id":"state","screen":"screen","name":"상태","changes":[$changes]}
        ]}
        """.trimIndent()
}
