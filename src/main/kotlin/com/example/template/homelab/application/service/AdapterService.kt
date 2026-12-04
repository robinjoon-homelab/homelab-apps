package com.example.template.homelab.application.service

import com.example.template.homelab.application.port.input.AdapterNotFoundException
import com.example.template.homelab.application.port.input.AdapterUseCase
import com.example.template.homelab.application.port.output.AdapterRepository
import com.example.template.homelab.application.port.output.PostgresCredentialStore
import com.example.template.homelab.application.port.output.PostgresGateway
import com.example.template.homelab.domain.adapter.AdapterRuleViolation
import com.example.template.homelab.domain.adapter.AdapterSettings
import com.example.template.homelab.domain.adapter.HomelabAdapter
import com.example.template.homelab.domain.adapter.OutputSettings
import com.example.template.homelab.domain.adapter.PostgresConnection
import com.example.template.homelab.domain.adapter.SettingsConflictException
import org.springframework.transaction.annotation.Transactional
import java.time.Clock
import java.util.UUID

@Transactional(readOnly = true)
class AdapterService(
    private val adapters: AdapterRepository,
    private val postgres: PostgresGateway,
    private val credentials: PostgresCredentialStore,
    private val clock: Clock,
) : AdapterUseCase {
    override fun list(): List<HomelabAdapter> = adapters.list()

    override fun get(id: UUID): HomelabAdapter = adapters.find(id) ?: throw AdapterNotFoundException()

    @Transactional
    override fun create(
        settings: AdapterSettings,
        password: String?,
    ): HomelabAdapter {
        val id = UUID.randomUUID()
        val output = registerPassword(id, settings.output, requirePassword(password))
        return createValidated(id, settings.copy(output = output))
    }

    private fun createValidated(
        id: UUID,
        settings: AdapterSettings,
    ): HomelabAdapter {
        val adapter = HomelabAdapter.create(id, settings, clock.instant())
        postgres.verify(adapter.current.settings.output)
        adapters.add(adapter)
        return adapter
    }

    @Transactional
    override fun save(
        id: UUID,
        version: Int,
        settings: AdapterSettings,
        password: String?,
    ): HomelabAdapter {
        val current = lock(id)
        checkVersion(current, version)
        val previous = current.current.settings.output
        val output =
            if (password == null) {
                keepPassword(settings.output, previous)
            } else {
                registerPassword(id, settings.output, requirePassword(password))
            }
        val updated = current.save(settings.copy(output = output), clock.instant())
        postgres.verify(output)
        return persistChange(current, updated)
    }

    override fun checkConnection(
        id: UUID?,
        connection: PostgresConnection,
        password: String?,
    ) {
        val draft = connection.withCanonicalHost().copy(passwordEnv = null)
        draft.check()
        if (password != null) {
            postgres.check(draft, null, requirePassword(password))
            return
        }
        val previous = id?.let { get(it).current.settings.output }
        val stored = matchingPassword(draft, previous)
        postgres.check(draft.copy(passwordEnv = stored.connection.passwordEnv), stored.credentialRef, null)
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
        val output = restorePassword(id, previous.settings.output)
        val updated = current.save(previous.settings.copy(output = output), clock.instant(), source)
        if (updated === current) return current
        checkVersion(current, version)
        postgres.verify(output)
        return persistChange(current, updated)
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

    private fun persistChange(
        current: HomelabAdapter,
        updated: HomelabAdapter,
    ): HomelabAdapter {
        if (updated !== current) adapters.update(updated)
        return updated
    }

    private fun checkVersion(
        current: HomelabAdapter,
        version: Int,
    ) {
        if (current.current.number != version) {
            throw SettingsConflictException("편집하는 동안 현재 설정이 바뀌었습니다. 최신 설정을 확인하세요.")
        }
    }

    private fun registerPassword(
        id: UUID,
        desired: OutputSettings,
        password: String,
    ): OutputSettings {
        val connection = desired.connection.withCanonicalHost().copy(passwordEnv = null)
        connection.check()
        desired.checkTarget()
        val reference = credentials.put(id, connection, password)
        return desired.copy(connection = connection, credentialRef = reference)
    }

    private fun keepPassword(
        desired: OutputSettings,
        previous: OutputSettings,
    ): OutputSettings {
        val stored = matchingPassword(desired.connection, previous)
        return desired.copy(
            connection = desired.connection.withCanonicalHost().copy(passwordEnv = stored.connection.passwordEnv),
            credentialRef = stored.credentialRef,
        )
    }

    private fun matchingPassword(
        connection: PostgresConnection,
        previous: OutputSettings?,
    ): OutputSettings {
        if (previous == null || connection.accountKey() != previous.connection.accountKey()) {
            throw AdapterRuleViolation("output.connection.password", "이 연결에 사용할 새 비밀번호를 입력하세요.")
        }
        return previous
    }

    private fun restorePassword(
        id: UUID,
        output: OutputSettings,
    ): OutputSettings {
        val reference = output.credentialRef ?: credentials.find(id, output.connection) ?: return output
        return output.copy(connection = output.connection.copy(passwordEnv = null), credentialRef = reference)
    }

    private fun requirePassword(password: String?): String {
        if (password.isNullOrEmpty() || password.encodeToByteArray().size > 4096) {
            throw AdapterRuleViolation("output.connection.password", "비밀번호는 1~4096바이트로 입력하세요.")
        }
        return password
    }

    private fun lock(id: UUID): HomelabAdapter = adapters.lock(id) ?: throw AdapterNotFoundException()
}
