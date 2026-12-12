package com.example.template.homelab.application.service

import com.example.template.homelab.application.model.AppOutputCatalog
import com.example.template.homelab.application.port.input.AdapterNotFoundException
import com.example.template.homelab.application.port.input.AdapterSettingsDraft
import com.example.template.homelab.application.port.input.AdapterUseCase
import com.example.template.homelab.application.port.output.AdapterRepository
import com.example.template.homelab.application.port.output.AppOutputStore
import com.example.template.homelab.application.port.output.PostgresCredentialStore
import com.example.template.homelab.application.port.output.PostgresGateway
import com.example.template.homelab.domain.adapter.AdapterRuleViolation
import com.example.template.homelab.domain.adapter.AdapterSettings
import com.example.template.homelab.domain.adapter.AppOutputTable
import com.example.template.homelab.domain.adapter.HomelabAdapter
import com.example.template.homelab.domain.adapter.OutputSettings
import com.example.template.homelab.domain.adapter.OutputSource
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
    private val appOutput: AppOutputStore,
) : AdapterUseCase {
    override fun list(): List<HomelabAdapter> = adapters.list()

    override fun get(id: UUID): HomelabAdapter = adapters.find(id) ?: throw AdapterNotFoundException()

    @Transactional
    override fun create(
        settings: AdapterSettings,
        password: String?,
        newTable: AppOutputTable?,
    ): HomelabAdapter {
        val id = UUID.randomUUID()
        val output =
            if (settings.output.source == OutputSource.APP_DB) {
                withoutPassword(settings.output, password)
            } else {
                registerPassword(id, settings.output, requirePassword(password))
            }
        val checked = settings.copy(output = output).checked()
        val verified = verifyOutput(checked.output, newTable)
        val adapter = HomelabAdapter.create(id, checked.copy(output = verified), clock.instant())
        adapters.add(adapter)
        return adapter
    }

    @Transactional
    override fun save(
        id: UUID,
        version: Int,
        draft: AdapterSettingsDraft,
    ): HomelabAdapter {
        val settings = draft.settings
        val password = draft.password
        val current = lock(id)
        checkVersion(current, version)
        val previous = current.current.settings.output
        val output =
            when {
                settings.output.source == OutputSource.APP_DB -> appDraft(settings.output, password, previous)
                password == null -> keepPassword(settings.output, previous)
                else -> registerPassword(id, settings.output, requirePassword(password))
            }
        val checked = settings.copy(output = output).checked()
        val verified = verifyOutput(checked.output, draft.newTable)
        val updated = current.save(checked.copy(output = verified), clock.instant())
        return persistChange(current, updated)
    }

    override fun appTables(): AppOutputCatalog = appOutput.catalog()

    override fun validateNewTable(table: AppOutputTable) {
        appOutput.validateNew(table)
    }

    override fun validateAppOutput(
        output: OutputSettings,
        newTable: AppOutputTable?,
    ) {
        output.check()
        if (output.source != OutputSource.APP_DB) {
            throw AdapterRuleViolation("output.source", "앱 DB 출력을 선택하세요.")
        }
        if (newTable == null) {
            appOutput.registered(output.copy(appTableToken = null))
        } else {
            validateTableDraft(output, newTable)
        }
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
        postgres.check(draft.copy(passwordEnv = stored.externalConnection().passwordEnv), stored.credentialRef, null)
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
        val restored = updated.current.settings.output
        if (restored.source == OutputSource.APP_DB && restored.appTableToken == null) {
            throw AdapterRuleViolation("output.table", "복원할 설정에 앱 DB 테이블 참조가 없습니다.")
        }
        verifyOutput(restored, null)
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
        adapters.updateState(updated.id, updated.active)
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
        val connection = desired.externalConnection().withCanonicalHost().copy(passwordEnv = null)
        connection.check()
        desired.checkTarget()
        val reference = credentials.put(id, connection, password)
        return desired.copy(connection = connection, credentialRef = reference)
    }

    private fun keepPassword(
        desired: OutputSettings,
        previous: OutputSettings,
    ): OutputSettings {
        val connection = desired.externalConnection()
        val stored = matchingPassword(connection, previous)
        return desired.copy(
            connection = connection.withCanonicalHost().copy(passwordEnv = stored.externalConnection().passwordEnv),
            credentialRef = stored.credentialRef,
        )
    }

    private fun matchingPassword(
        connection: PostgresConnection,
        previous: OutputSettings?,
    ): OutputSettings {
        if (previous == null || connection.accountKey() != previous.connection?.accountKey()) {
            throw AdapterRuleViolation("output.connection.password", "이 연결에 사용할 새 비밀번호를 입력하세요.")
        }
        return previous
    }

    private fun restorePassword(
        id: UUID,
        output: OutputSettings,
    ): OutputSettings {
        if (output.source == OutputSource.APP_DB) return output
        val connection = output.externalConnection()
        val reference = output.credentialRef ?: credentials.find(id, connection) ?: return output
        return output.copy(connection = connection.copy(passwordEnv = null), credentialRef = reference)
    }

    private fun verifyOutput(
        output: OutputSettings,
        newTable: AppOutputTable?,
    ): OutputSettings {
        if (output.source == OutputSource.EXTERNAL) {
            if (newTable != null) throw AdapterRuleViolation("output.source", "새 테이블은 앱 DB 출력에서 만들 수 있습니다.")
            postgres.verify(output)
            return output
        }
        val token =
            if (newTable == null) {
                appOutput.registered(output).token
            } else {
                validateTableDraft(output, newTable)
                appOutput.create(newTable)
            }
        return output.copy(appTableToken = token)
    }

    private fun validateTableDraft(
        output: OutputSettings,
        table: AppOutputTable,
    ) {
        if (table.name != output.table) throw AdapterRuleViolation("newTable.name", "선택한 출력 테이블과 이름을 맞추세요.")
        appOutput.validateNew(table)
        table.checkMappings(output)
    }

    private fun appDraft(
        output: OutputSettings,
        password: String?,
        previous: OutputSettings,
    ): OutputSettings {
        val savedToken = previous.appTableToken.takeIf { output.table == previous.table }
        return withoutPassword(output, password).copy(appTableToken = savedToken)
    }

    private fun withoutPassword(
        output: OutputSettings,
        password: String?,
    ): OutputSettings {
        if (password != null) throw AdapterRuleViolation("output.connection", "앱 DB에는 별도 비밀번호를 보내지 마세요.")
        return output.copy(appTableToken = null)
    }

    private fun requirePassword(password: String?): String {
        if (password.isNullOrEmpty() || password.encodeToByteArray().size > 4096) {
            throw AdapterRuleViolation("output.connection.password", "비밀번호는 1~4096바이트로 입력하세요.")
        }
        return password
    }

    private fun lock(id: UUID): HomelabAdapter = adapters.lock(id) ?: throw AdapterNotFoundException()
}
