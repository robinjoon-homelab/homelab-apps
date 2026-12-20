package xyz.robinjoon.agentdocs.client.ui.history

import java.time.LocalDate
import java.time.ZoneId

internal actual fun historyBoundary(date: String, end: Boolean): String {
    val day = LocalDate.parse(date)
    val zone = ZoneId.systemDefault()
    return if (end) day.plusDays(1).atStartOfDay(zone).toInstant().minusMillis(1).toString()
    else day.atStartOfDay(zone).toInstant().toString()
}
