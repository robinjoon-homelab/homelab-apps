package com.example.template.homelab.domain.adapter

import com.example.template.homelab.adapterSettings
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import java.time.Instant
import java.util.UUID

class HomelabAdapterTest {
    @Test
    fun `history without a current version is rejected during rehydration`() {
        assertThrows<IllegalArgumentException> { HomelabAdapter.rehydrate(UUID.randomUUID(), true, emptyList()) }
    }

    @ParameterizedTest
    @ValueSource(ints = [6, 7])
    fun `legacy overflow is readable but cannot lose versions on save or restore`(count: Int) {
        val settings = adapterSettings()
        val versions = (count downTo 1).map { SettingsVersion(it, Instant.EPOCH, settings.copy(name = "설정 $it")) }
        val adapter = HomelabAdapter.rehydrate(UUID.randomUUID(), false, versions).changeState(true)

        assertThat(adapter.active).isTrue()
        assertThat(adapter.current).isEqualTo(versions.first())
        assertThat(adapter.save(adapter.current.settings, Instant.EPOCH).versions).isEqualTo(versions)
        val conflict = assertThrows<SettingsConflictException> { adapter.save(settings, Instant.EPOCH) }
        assertThat(conflict.message).contains("5개")
        assertThrows<SettingsConflictException> { adapter.save(versions.last().settings, Instant.EPOCH, 1) }
        assertThat(adapter.versions).isEqualTo(versions)
    }

    @ParameterizedTest
    @ValueSource(ints = [1, 5])
    fun `rehydration owns its current settings and nested collections`(count: Int) {
        val settings = adapterSettings()
        val fields = settings.input.toMutableList()
        val steps = settings.sequences.first().toMutableList()
        val sequences = mutableListOf(steps)
        val columns = settings.output.columns.toMutableList()
        val mutable = settings.copy(input = fields, sequences = sequences, output = settings.output.copy(columns = columns))
        val versions = (count downTo 1).map { SettingsVersion(it, Instant.EPOCH, mutable) }.toMutableList()
        val adapter = HomelabAdapter.rehydrate(UUID.randomUUID(), true, versions)

        versions.clear()
        fields.clear()
        steps.clear()
        sequences.clear()
        columns.clear()

        assertThat(adapter.active).isTrue()
        assertThat(adapter.current).isEqualTo(SettingsVersion(count, Instant.EPOCH, settings))
        assertThat(adapter.versions.map { it.number }).containsExactlyElementsOf((count downTo 1).toList())
        assertThat(adapter.versions.map { it.settings }).containsOnly(settings)
        val updated = adapter.save(settings.copy(name = "다음 설정"), Instant.EPOCH)
        assertThat(updated.versions.map { it.number }).containsExactlyElementsOf(((count + 1) downTo 1).take(5))
    }

    @Test
    fun `first save is inactive and only changed settings consume history slots`() {
        val settings = adapterSettings()
        val initial = HomelabAdapter.create(UUID.randomUUID(), settings, Instant.EPOCH)

        assertThat(initial.active).isFalse()
        assertThat(initial.current.number).isEqualTo(1)

        val active = initial.changeState(true)
        assertThat(active.versions).isEqualTo(initial.versions)
        assertThat(active.save(settings, Instant.EPOCH.plusSeconds(1))).isSameAs(active)

        val current =
            (2..7).fold(active) { adapter, number ->
                adapter.save(settings.copy(name = "설정 $number"), Instant.EPOCH.plusSeconds(number.toLong()))
            }
        assertThat(current.active).isTrue()
        assertThat(current.versions.map { it.number }).containsExactly(7, 6, 5, 4, 3)

        val previous = current.versions.last()
        val restored = current.save(previous.settings, Instant.EPOCH.plusSeconds(8), previous.number)
        assertThat(restored.active).isTrue()
        assertThat(restored.current.restoredFrom).isEqualTo(3)
        assertThat(restored.current.settings).isEqualTo(previous.settings)
        assertThat(restored.versions.map { it.number }).containsExactly(8, 7, 6, 5, 4)
    }
}
