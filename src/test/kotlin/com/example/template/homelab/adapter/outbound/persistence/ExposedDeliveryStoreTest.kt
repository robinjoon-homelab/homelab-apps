package com.example.template.homelab.adapter.outbound.persistence

import com.example.template.homelab.adapterSettings
import com.example.template.homelab.application.model.Delivery
import com.example.template.support.persistence.MigratedH2Database
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import tools.jackson.databind.json.JsonMapper
import java.time.Instant
import java.util.UUID

class ExposedDeliveryStoreTest {
    @Test
    fun `a payload larger than the JSON parser number limit preserves itself and the next delivery`() {
        MigratedH2Database().use { database ->
            val store = ExposedDeliveryStore(JsonMapper.builder().findAndAddModules().build())
            val output = adapterSettings().output
            val largeId = UUID.randomUUID()
            val normalId = UUID.randomUUID()
            val digits = "9".repeat(1_001)
            val next = Instant.EPOCH.plusSeconds(1)

            database.inTransaction {
                store.add(largeId, output, mapOf("reading" to digits.toBigDecimal()), Instant.EPOCH)
                store.add(normalId, output, mapOf("reading" to 42), next)
            }

            val ids = database.inTransaction { store.dueIds(next) }
            val due = database.inTransaction { ids.map { store.lockDue(it, next) } }
            assertThat(ids).containsExactly(largeId, normalId)
            assertThat(due).containsExactly(
                Delivery(largeId, output, """{"reading":$digits}"""),
                Delivery(normalId, output, """{"reading":42}"""),
            )
        }
    }
}
