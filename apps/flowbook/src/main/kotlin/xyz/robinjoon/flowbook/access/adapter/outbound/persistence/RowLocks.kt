package xyz.robinjoon.flowbook.access.adapter.outbound.persistence

import org.jetbrains.exposed.v1.core.vendors.ForUpdateOption.PostgreSQL

internal val skipLocked = PostgreSQL.ForUpdate(PostgreSQL.MODE.SKIP_LOCKED)
