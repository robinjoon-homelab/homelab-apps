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
    fun `input and mapped output keep 4096 masked UTF-8 bytes and omit 4097`() {
        val secret = "fixture-snapshot-token"
        val prefix = "가".repeat(1000)
        val maskedBytes = mapper.writeValueAsBytes(mapOf("token" to "***", "note" to prefix)).size
        val note = prefix + "x".repeat(4096 - maskedBytes)
        val atLimit = mapOf("token" to secret, "note" to note)
        val overLimit = atLimit + ("note" to "${note}x")
        val mappings = atLimit.keys.map { ColumnMapping(it, MappingSource.INPUT, it) }

        for (snapshot in listOf(json.input(atLimit), json.output(atLimit, atLimit, mappings))) {
            assertThat(snapshot.kind).isEqualTo(SnapshotKind.JSON)
            val text = requireNotNull(snapshot.json)
            assertThat(text.toByteArray(Charsets.UTF_8)).hasSize(4096)
            assertThat(text).doesNotContain(secret)
            val body = mapper.readTree(text)
            assertThat(body["token"].asString()).isEqualTo("***")
            assertThat(body["note"].asString()).isEqualTo(note)
        }
        for (snapshot in listOf(json.input(overLimit), json.output(overLimit, overLimit, mappings))) {
            assertThat(snapshot.kind).isEqualTo(SnapshotKind.TOO_LARGE)
            assertThat(snapshot.json).isNull()
            assertThat(snapshot.reason.orEmpty()).doesNotContain(secret)
        }
    }
}
