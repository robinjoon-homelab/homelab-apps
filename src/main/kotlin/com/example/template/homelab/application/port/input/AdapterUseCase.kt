package com.example.template.homelab.application.port.input

import com.example.template.homelab.domain.adapter.AdapterSettings
import com.example.template.homelab.domain.adapter.HomelabAdapter
import java.util.UUID

interface AdapterUseCase {
    fun list(): List<HomelabAdapter>

    fun get(id: UUID): HomelabAdapter

    fun create(settings: AdapterSettings): HomelabAdapter

    fun save(
        id: UUID,
        version: Int,
        settings: AdapterSettings,
    ): HomelabAdapter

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

class AdapterNotFoundException : RuntimeException("어댑터를 찾을 수 없습니다.")
