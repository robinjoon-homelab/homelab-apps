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
    val current: SettingsVersion get() = versions.first()

    fun save(
        settings: AdapterSettings,
        at: Instant,
        restoredFrom: Int? = null,
    ): HomelabAdapter {
        val checked = settings.checked()
        if (checked == current.settings) return this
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
        ): HomelabAdapter = HomelabAdapter(id, false, listOf(SettingsVersion(1, at, settings.checked())))

        fun rehydrate(
            id: UUID,
            active: Boolean,
            versions: List<SettingsVersion>,
        ): HomelabAdapter =
            HomelabAdapter(
                id,
                active,
                Collections.unmodifiableList(versions.map { it.copy(settings = it.settings.checked()) }),
            )
    }
}

data class SettingsVersion(
    val number: Int,
    val changedAt: Instant,
    val settings: AdapterSettings,
    val restoredFrom: Int? = null,
)
