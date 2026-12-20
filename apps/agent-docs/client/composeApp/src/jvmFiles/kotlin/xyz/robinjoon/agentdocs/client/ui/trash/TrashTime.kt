package xyz.robinjoon.agentdocs.client.ui.trash

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

internal actual fun deletionTime(iso: String): String =
    runCatching { Instant.parse(iso).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")) }
        .getOrDefault(iso)
