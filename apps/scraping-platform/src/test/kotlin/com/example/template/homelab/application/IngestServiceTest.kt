package com.example.template.homelab.application

import com.example.template.homelab.ReadingSample
import com.example.template.homelab.application.service.IngestService
import com.example.template.homelab.domain.adapter.AdapterRuleViolation
import io.mockk.mockk
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset

class IngestServiceTest {
    private val service = IngestService(mockk(), mockk(), Clock.fixed(Instant.EPOCH, ZoneOffset.UTC), mockk())

    @Test
    fun `ingestion maps original and converted readings with the same precision as preview`() {
        val values = service.prepare(ReadingSample.settings, ReadingSample.input)
        assertThat(values).containsExactlyInAnyOrderEntriesOf(ReadingSample.mapped)
    }

    @Test
    fun `ingestion rejects the same input conversion and mapping errors as preview`() {
        val schema = assertThrows<AdapterRuleViolation> { service.prepare(ReadingSample.settings, emptyMap()) }
        assertThat(schema.field).isEqualTo("input.0.path")
        val invalid = mapOf("device" to mapOf("id" to "invalid"))
        val conversion = assertThrows<AdapterRuleViolation> { service.prepare(ReadingSample.settings, invalid) }
        assertThat(conversion.field).isEqualTo("sequences.0.1.argument")
        val missing = assertThrows<AdapterRuleViolation> { service.prepare(ReadingSample.missingColumn, ReadingSample.input) }
        assertThat(missing.field).isEqualTo("output.columns.0.path")
    }
}
