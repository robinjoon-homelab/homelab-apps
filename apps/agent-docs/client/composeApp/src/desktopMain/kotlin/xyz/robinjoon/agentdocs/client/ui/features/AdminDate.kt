package xyz.robinjoon.agentdocs.client.ui.features

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

internal actual fun adminDate(iso: String, time: Boolean): String = runCatching {
    val pattern = if (time) "yyyy-MM-dd HH:mm" else "yyyy-MM-dd"
    Instant.parse(iso).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern(pattern))
}.getOrDefault(iso)
