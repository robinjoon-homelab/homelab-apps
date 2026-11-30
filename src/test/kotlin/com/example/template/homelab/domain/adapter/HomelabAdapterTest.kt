package com.example.template.homelab.domain.adapter

import com.example.template.homelab.adapterSettings
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import java.time.Instant
import java.util.UUID

class HomelabAdapterTest {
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
