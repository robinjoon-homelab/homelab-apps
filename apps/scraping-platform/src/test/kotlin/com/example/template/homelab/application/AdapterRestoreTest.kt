package com.example.template.homelab.application

import com.example.template.homelab.adapterSettings
import com.example.template.homelab.application.port.output.AdapterRepository
import com.example.template.homelab.application.port.output.PostgresCredentialStore
import com.example.template.homelab.application.port.output.PostgresGateway
import com.example.template.homelab.application.service.AdapterService
import com.example.template.homelab.domain.adapter.AdapterRuleViolation
import com.example.template.homelab.domain.adapter.HomelabAdapter
import com.example.template.homelab.domain.adapter.SettingsConflictException
import io.mockk.every
import io.mockk.mockk
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import java.util.UUID

class AdapterRestoreTest {
    @ParameterizedTest
    @ValueSource(booleans = [true, false])
    fun `restore only uses retained settings and preserves the running state`(active: Boolean) {
        val repository = mockk<AdapterRepository>(relaxUnitFun = true)
        val credentials = mockk<PostgresCredentialStore>()
        val clock = Clock.fixed(Instant.EPOCH.plusSeconds(10), ZoneOffset.UTC)
        val service = AdapterService(repository, mockk<PostgresGateway>(relaxUnitFun = true), credentials, clock, mockk())
        val id = UUID.randomUUID()
        val settings = adapterSettings()
        val initial = HomelabAdapter.create(id, settings, Instant.EPOCH).changeState(active)
        val current = (2..6).fold(initial) { adapter, number -> adapter.save(settings.copy(name = "설정 $number"), Instant.EPOCH) }
        every { repository.lock(id) } returns current
        every { credentials.find(id, any()) } returns null

        val expired = assertThrows<AdapterRuleViolation> { service.restore(id, 6, 1) }
        assertThat(expired.field).isEqualTo("version")
        assertThrows<SettingsConflictException> { service.restore(id, 5, 2) }
        assertThat(service.restore(id, 6, 6).versions).isEqualTo(current.versions)
        val restored = service.restore(id, 6, 2)
        assertThat(restored.active).isEqualTo(active)
        assertThat(restored.current.settings).isEqualTo(settings.copy(name = "설정 2"))
        assertThat(restored.current.changedAt).isEqualTo(clock.instant())
        assertThat(restored.current.restoredFrom).isEqualTo(2)
        assertThat(restored.versions.map { it.number }).containsExactly(7, 6, 5, 4, 3)
    }
}
