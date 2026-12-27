package xyz.robinjoon.flowbook.support

import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.concurrent.atomic.AtomicReference

class MovableClock(
    start: Instant,
) : Clock() {
    private val now = AtomicReference(start)

    fun advance(by: Duration) {
        now.updateAndGet { it.plus(by) }
    }

    override fun instant(): Instant = now.get()

    override fun getZone(): ZoneId = ZoneOffset.UTC

    override fun withZone(zone: ZoneId): Clock = this
}
