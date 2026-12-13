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
    private val button = """{$system,"component":"wa-button"}"""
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
    fun `reused components are not mistaken for inline boxes and identify their parent structures`() {
        val action = box(button, "action")
        val input = box("""{$system,"component":"wa-input"}""", "title")
        val first = """{"id":"first","kind":"box","layout":{"mode":"column"},"children":[$action]}"""
        val second = """{"id":"second","kind":"box","layout":{"mode":"column"},"children":[$input]}"""

        assertThat(validator.validate(document("$first,$second"))).isEmpty()
        val repeated = document("$first,$second").replace("wa-input", "wa-button")
        val warning = validator.validate(repeated).single()
        assertThat(warning.code).isEqualTo("repeatedStructure")
        assertThat(warning.detail).contains("screen/first", "screen/second").doesNotContain("screen/action", "screen/title")
    }

    @Test
    fun `each component is resolved in its own versioned catalog`() {
        val minimal = """"systemId":"minimal","version":"0.1.0""""
        val cluster = """{$minimal,"component":"hl-cluster","props":{"justify":"between"}}"""
        val grid = """{$system,"component":"hl-grid","props":{"columns":"2"}}"""
        val children = box(cluster, "group", box(button, "action"))

        assertThatCode { validator.validate(document(box(grid, children = children))) }.doesNotThrowAnyException()
        reject(document(box(cluster.replace(minimal, system))))
        reject(document(box(grid.replace(system, minimal))))
        reject(document(box(button.replace("homelab", "minimal"))))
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
    ) = """
        {"id":"doc","blocks":[
          {"kind":"settings","id":"cfg","modelVersion":4,"frame":"phone","idPrefix":"F","nextScreen":2},
          {"kind":"screen","id":"screen","code":"F-01","name":"화면",
           "root":{"kind":"box","id":"root","layout":{"mode":"free"},"children":[$children]}},
          {"kind":"state","id":"state","screen":"screen","name":"상태","changes":[$changes]}
        ]}
        """.trimIndent()
}
