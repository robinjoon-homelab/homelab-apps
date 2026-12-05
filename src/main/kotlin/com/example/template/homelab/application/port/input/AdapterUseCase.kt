package com.example.template.homelab.application.port.input

import com.example.template.homelab.application.model.AppOutputCatalog
import com.example.template.homelab.domain.adapter.AdapterSettings
import com.example.template.homelab.domain.adapter.AppOutputTable
import com.example.template.homelab.domain.adapter.HomelabAdapter
import com.example.template.homelab.domain.adapter.OutputSettings
import com.example.template.homelab.domain.adapter.PostgresConnection
import java.util.UUID

interface AdapterUseCase {
    fun list(): List<HomelabAdapter>

    fun get(id: UUID): HomelabAdapter

    fun create(
        settings: AdapterSettings,
        password: String?,
        newTable: AppOutputTable? = null,
    ): HomelabAdapter

    fun save(
        id: UUID,
        version: Int,
        draft: AdapterSettingsDraft,
    ): HomelabAdapter

    fun appTables(): AppOutputCatalog

    fun validateNewTable(table: AppOutputTable)

    fun validateAppOutput(
        output: OutputSettings,
        newTable: AppOutputTable?,
    )

    fun checkConnection(
        id: UUID?,
        connection: PostgresConnection,
        password: String?,
    )

    fun restore(
        id: UUID,
        version: Int,
        source: Int,
    ): HomelabAdapter

    fun changeState(
        id: UUID,
        active: Boolean,
    ): HomelabAdapter
}

class AdapterSettingsDraft(
    val settings: AdapterSettings,
    val password: String?,
    val newTable: AppOutputTable? = null,
)

class AdapterNotFoundException : RuntimeException("어댑터를 찾을 수 없습니다.")
