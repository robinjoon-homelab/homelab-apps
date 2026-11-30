package com.example.template.homelab.adapter.outbound.persistence

import org.jetbrains.exposed.v1.core.Table

internal object HomelabAdapters : Table("homelab_adapters") {
    val id = varchar("id", 36)
    val slug = varchar("slug", 64)
    val active = bool("active")
    val versions = text("versions")

    override val primaryKey = PrimaryKey(id)
}

internal object HomelabDeliveries : Table("homelab_deliveries") {
    val id = varchar("id", 36)
    val nextAttempt = long("next_attempt")
    val destination = text("destination")
    val payload = text("payload")

    override val primaryKey = PrimaryKey(id)
}
