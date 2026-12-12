package com.example.template.homelab.application.port.output

import com.example.template.homelab.domain.adapter.HomelabAdapter
import java.util.UUID

interface AdapterRepository {
    fun list(): List<HomelabAdapter>

    fun find(id: UUID): HomelabAdapter?

    fun lock(id: UUID): HomelabAdapter?

    fun findActive(slug: String): HomelabAdapter?

    fun add(adapter: HomelabAdapter)

    fun update(adapter: HomelabAdapter)

    fun updateState(
        id: UUID,
        active: Boolean,
    )
}
