package homelab.admin.login.testing

import org.springframework.boot.test.context.TestConfiguration
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Primary
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset

@TestConfiguration(proxyBeanMethods = false)
class LoginClockConfig {
    @Bean
    @Primary
    fun loginTestClock(): LoginTestClock = LoginTestClock()
}

class LoginTestClock : Clock() {
    private var now = Instant.parse("2026-11-09T00:00:00Z")

    override fun instant(): Instant = now

    override fun getZone(): ZoneId = ZoneOffset.UTC

    override fun withZone(zone: ZoneId): Clock = fixed(now, zone)

    fun advance(duration: Duration) {
        now = now.plus(duration)
    }
}
