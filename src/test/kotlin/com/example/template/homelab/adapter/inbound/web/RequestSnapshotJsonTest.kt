package com.example.template.homelab.adapter.inbound.web

import com.example.template.homelab.application.model.SnapshotKind
import com.example.template.homelab.domain.adapter.ColumnMapping
import com.example.template.homelab.domain.adapter.MappingSource
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import tools.jackson.databind.json.JsonMapper

class RequestSnapshotJsonTest {
    private val mapper = JsonMapper.builder().build()
    private val json = RequestSnapshotJson(mapper)

    @Test
    fun `nested keys and transformed aliases hide secret values`() {
        val input =
            mapOf(
                "entries" to listOf(mapOf("J_Wt" to "fake-jwt", "토 - 큰" to "fake-token", "enabled" to true)),
                "비_밀 번 호" to "fake-passphrase",
                "ＰＷＤ" to "fake-pwd",
                "count" to 7,
            )
        val source =
            listOf(
                ColumnMapping("shown", MappingSource.INPUT, "count"),
                ColumnMapping("renamed", MappingSource.TRANSFORMED, "renamed"),
                ColumnMapping("moved", MappingSource.INPUT, "비_밀 번 호"),
                ColumnMapping("compat", MappingSource.INPUT, "ＰＷＤ"),
            )
        val inputText = requireNotNull(json.input(input).json)
        val snapshot =
            json.output(
                input,
                mapOf("shown" to 7, "renamed" to "fake-jwt", "moved" to "fake-passphrase", "compat" to "fake-pwd"),
                source,
            )
        val output = mapper.readTree(requireNotNull(snapshot.json))

        assertThat(inputText).contains("enabled", "***").doesNotContain("fake-jwt", "fake-token", "fake-passphrase", "fake-pwd")
        assertThat(output["shown"].asInt()).isEqualTo(7)
        assertThat(output["renamed"].asString()).isEqualTo("***")
        assertThat(output["moved"].asString()).isEqualTo("***")
        assertThat(output["compat"].asString()).isEqualTo("***")
    }

    @Test
    fun `UTF-8 cap omits whole snapshot after masking`() {
        val multibyte = "가".repeat(1400)
        val oversized = json.input(mapOf("comment" to multibyte))
        val masked = json.input(mapOf("Authorization" to multibyte))

        assertThat(oversized.kind).isEqualTo(SnapshotKind.TOO_LARGE)
        assertThat(oversized.json).isNull()
        assertThat(masked.json).isEqualTo("""{"Authorization":"***"}""")
    }

    @Test
    fun `encoding stops before reading subsequent oversized mapped values`() {
        val big = "가".repeat(2000)
        val values =
            object : Map<String, Any?> by mapOf("first" to big) {
                override fun get(key: String): Any? = if (key == "first") big else error("read past snapshot budget")
            }
        val mappings = listOf("first", "second").map { ColumnMapping(it, MappingSource.INPUT, "label") }

        val output = json.output(mapOf("label" to big), values, mappings)
        assertThat(output.kind).isEqualTo(SnapshotKind.TOO_LARGE)
        assertThat(output.json).isNull()
        assertThat(json.input(mapOf("x" to "a".repeat(4088))).json).hasSize(4096)
        assertThat(json.input(mapOf("x" to "a".repeat(4089))).kind).isEqualTo(SnapshotKind.TOO_LARGE)
    }
}
