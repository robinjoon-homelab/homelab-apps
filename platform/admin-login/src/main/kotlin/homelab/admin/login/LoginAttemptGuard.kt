package homelab.admin.login

import java.time.Clock
import java.time.Duration
import java.time.Instant

// 보호할 운영자 계정이 하나뿐이라 실패 횟수와 잠금을 애플리케이션 전체에서 센다.
public class LoginAttemptGuard(
    private val maxFailures: Int,
    private val lockDuration: Duration,
    private val clock: Clock,
) {
    private var failures = 0
    private var lockedUntil: Instant? = null

    @Synchronized
    public fun isLocked(): Boolean {
        val until = lockedUntil ?: return false
        if (clock.instant().isBefore(until)) {
            return true
        }
        clear()
        return false
    }

    @Synchronized
    internal fun recordFailure() {
        if (isLocked()) {
            return
        }
        failures += 1
        if (failures >= maxFailures) {
            lockedUntil = clock.instant().plus(lockDuration)
        }
    }

    @Synchronized
    internal fun recordSuccess() = clear()

    private fun clear() {
        failures = 0
        lockedUntil = null
    }
}
