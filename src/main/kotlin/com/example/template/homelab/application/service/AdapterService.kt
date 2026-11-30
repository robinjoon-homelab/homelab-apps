package com.example.template.homelab.application.service

import com.example.template.homelab.application.port.input.AdapterNotFoundException
import com.example.template.homelab.application.port.input.AdapterUseCase
import com.example.template.homelab.application.port.output.AdapterRepository
import com.example.template.homelab.application.port.output.PostgresGateway
import com.example.template.homelab.domain.adapter.AdapterRuleViolation
import com.example.template.homelab.domain.adapter.AdapterSettings
import com.example.template.homelab.domain.adapter.HomelabAdapter
import com.example.template.homelab.domain.adapter.SettingsConflictException
import org.springframework.transaction.annotation.Transactional
import java.time.Clock
import java.util.UUID

@Transactional(readOnly = true)
class AdapterService(
    private val adapters: AdapterRepository,
    private val postgres: PostgresGateway,
    private val clock: Clock,
) : AdapterUseCase {
    override fun list(): List<HomelabAdapter> = adapters.list()

    override fun get(id: UUID): HomelabAdapter = adapters.find(id) ?: throw AdapterNotFoundException()

    @Transactional
    override fun create(settings: AdapterSettings): HomelabAdapter {
        val adapter = HomelabAdapter.create(UUID.randomUUID(), settings, clock.instant())
        postgres.verify(adapter.current.settings.output)
        adapters.add(adapter)
        return adapter
    }

    @Transactional
    override fun save(
        id: UUID,
        version: Int,
        settings: AdapterSettings,
    ): HomelabAdapter {
        val current = lock(id)
        val updated = current.save(settings, clock.instant())
        return applyChange(current, updated, version)
    }

    @Transactional
    override fun restore(
        id: UUID,
        version: Int,
        source: Int,
    ): HomelabAdapter {
        val current = lock(id)
        val previous =
            current.versions.find { it.number == source }
                ?: throw AdapterRuleViolation("version", "해당 버전의 보관 기간이 끝났습니다.")
        val updated = current.save(previous.settings, clock.instant(), source)
        return applyChange(current, updated, version)
    }

    @Transactional
    override fun changeState(
        id: UUID,
        active: Boolean,
    ): HomelabAdapter {
        val current = lock(id)
        if (current.active == active) return current
        val updated = current.changeState(active)
        adapters.update(updated)
        return updated
    }

    private fun applyChange(
        current: HomelabAdapter,
        updated: HomelabAdapter,
        version: Int,
    ): HomelabAdapter {
        if (updated === current) return current
        if (current.current.number != version) {
            throw SettingsConflictException("편집하는 동안 현재 설정이 바뀌었습니다. 최신 설정을 확인하세요.")
        }
        postgres.verify(updated.current.settings.output)
        adapters.update(updated)
        return updated
    }

    private fun lock(id: UUID): HomelabAdapter = adapters.lock(id) ?: throw AdapterNotFoundException()
}
