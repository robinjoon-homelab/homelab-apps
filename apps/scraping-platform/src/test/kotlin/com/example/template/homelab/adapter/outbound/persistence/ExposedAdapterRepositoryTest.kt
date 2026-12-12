package com.example.template.homelab.adapter.outbound.persistence

import com.example.template.homelab.adapterSettings
import com.example.template.homelab.domain.adapter.HomelabAdapter
import com.example.template.homelab.domain.adapter.SettingsConflictException
import com.example.template.support.persistence.MigratedH2Database
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import tools.jackson.databind.json.JsonMapper
import java.time.Instant
import java.util.UUID

class ExposedAdapterRepositoryTest {
    private val mapper = JsonMapper.builder().findAndAddModules().build()
    private val repository = ExposedAdapterRepository(mapper)
    private val id = UUID.randomUUID()

    @ParameterizedTest
    @ValueSource(ints = [1, 5, 6, 7])
    fun `legacy settings survive migration reads and switching on and off byte for byte`(count: Int) {
        MigratedH2Database(target = "5").use { db ->
            val json = (count downTo 1).joinToString(",\n", "[", "]", transform = ::legacyVersion)
            db.inTransaction {
                fixtureJdbc().update(
                    "INSERT INTO homelab_adapters (id, slug, active, versions) VALUES (?, 'lab', FALSE, ?)",
                    id.toString(),
                    json,
                )
            }
            db.migrate()
            val saved = db.inTransaction { repository.list().single() }
            assertThat(saved.current.settings).isEqualTo(adapterSettings().copy(name = "설정 $count"))
            assertThat(saved.versions.map { it.number }).containsExactlyElementsOf((count downTo 1).toList())
            assertThat(saved.versions.map { it.settings.name }).containsExactlyElementsOf((count downTo 1).map { "설정 $it" })
            assertThat(db.inTransaction { repository.findActive("lab") }).isNull()

            db.inTransaction { repository.updateState(id, true) }
            val active = db.inTransaction { requireNotNull(repository.findActive("lab")) }
            assertThat(active.active).isTrue()
            assertThat(active.versions).isEqualTo(saved.versions)
            if (count > 5) {
                assertThrows<SettingsConflictException> { active.save(adapterSettings(), Instant.EPOCH) }
            }
            db.inTransaction { repository.updateState(id, false) }
            db.inTransaction {
                assertThat(repository.find(id)?.active).isFalse()
                assertThat(fixtureJdbc().queryForObject("SELECT versions FROM homelab_adapters", String::class.java)).isEqualTo(json)
            }
        }
    }

    @Test
    fun `a new version expires only the oldest setting and the restored version survives reload`() {
        MigratedH2Database().use { db ->
            val settings = adapterSettings()
            val initial = HomelabAdapter.create(id, settings, Instant.EPOCH)
            db.inTransaction { repository.add(initial) }
            for (number in 2..6) {
                db.inTransaction {
                    val adapter = requireNotNull(repository.lock(id))
                    repository.update(adapter.save(settings.copy(name = "설정 $number"), Instant.EPOCH))
                }
            }
            db.inTransaction {
                val adapter = requireNotNull(repository.lock(id))
                assertThat(adapter.versions.map { it.number }).containsExactly(6, 5, 4, 3, 2)
                repository.update(adapter.save(adapter.versions.last().settings, Instant.EPOCH, 2))
            }
            val restored = db.inTransaction { requireNotNull(repository.find(id)) }
            assertThat(restored.current.restoredFrom).isEqualTo(2)
            assertThat(restored.current.settings.name).isEqualTo("설정 2")
            assertThat(restored.versions.map { it.number }).containsExactly(7, 6, 5, 4, 3)
        }
    }

    // V5 predated credentialRef, source and appTableToken. Do not regenerate this JSON with today's mapper.
    private fun legacyVersion(number: Int): String =
        """
        {"number":$number,"changedAt":"1970-01-01T00:00:00Z","restoredFrom":null,"settings":{
          "name":"설정 $number","slug":"lab","input":[{"path":"device.id","type":"STRING","required":true}],
          "sequences":[[{"kind":"EXTRACT","path":"device.id","argument":""}]],
          "output":{"schema":"public","table":"readings","connection":{"host":"127.0.0.1","port":5432,
          "database":"lab","user":"sample","passwordEnv":"HOMELAB_PG_SAMPLE","tls":false},
          "columns":[{"column":"device_id","source":"TRANSFORMED","path":"id"}]}}}
        """.trimIndent()
}
