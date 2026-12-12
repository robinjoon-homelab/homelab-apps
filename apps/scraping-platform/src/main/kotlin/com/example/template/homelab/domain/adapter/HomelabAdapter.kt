package com.example.template.homelab.domain.adapter

import com.example.template.domain.AggregateRoot
import java.time.Instant
import java.util.Collections
import java.util.UUID

@AggregateRoot
class HomelabAdapter private constructor(
    val id: UUID,
    val active: Boolean,
    val versions: List<SettingsVersion>,
) {
    init {
        require(versions.isNotEmpty()) { "현재 설정 버전이 없습니다." }
    }

    val current: SettingsVersion get() = versions.first()

    fun save(
        settings: AdapterSettings,
        at: Instant,
        restoredFrom: Int? = null,
    ): HomelabAdapter {
        val checked = settings.checkedFor(id)
        if (checked == current.settings) return this
        // Reading legacy history is safe. Applying the normal window here would discard multiple versions.
        if (versions.size > HISTORY_LIMIT) {
            throw SettingsConflictException("기존 설정 이력이 ${HISTORY_LIMIT}개를 초과해 새 버전을 만들 수 없습니다. 이력을 보존한 뒤 정리해 주세요.")
        }
        val version = SettingsVersion(current.number + 1, at, checked, restoredFrom)
        return HomelabAdapter(id, active, Collections.unmodifiableList((listOf(version) + versions).take(HISTORY_LIMIT)))
    }

    fun changeState(active: Boolean): HomelabAdapter = HomelabAdapter(id, active, versions)

    companion object {
        private const val HISTORY_LIMIT = 5

        fun create(
            id: UUID,
            settings: AdapterSettings,
            at: Instant,
        ): HomelabAdapter = HomelabAdapter(id, false, listOf(SettingsVersion(1, at, settings.checkedFor(id))))

        fun rehydrate(
            id: UUID,
            active: Boolean,
            versions: List<SettingsVersion>,
        ): HomelabAdapter =
            HomelabAdapter(
                id,
                active,
                Collections.unmodifiableList(versions.map { it.copy(settings = it.settings.checkedFor(id)) }),
            )
    }
}

data class SettingsVersion(
    val number: Int,
    val changedAt: Instant,
    val settings: AdapterSettings,
    val restoredFrom: Int? = null,
)

private fun AdapterSettings.checkedFor(id: UUID): AdapterSettings {
    val reference = output.credentialRef
    ensure(reference == null || reference.adapterId == id, "output.connection.password", "이 어댑터의 연결 자격을 등록하세요.")
    return checked()
}
