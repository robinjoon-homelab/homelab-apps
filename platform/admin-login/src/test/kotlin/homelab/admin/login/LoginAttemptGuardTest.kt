package homelab.admin.login

import homelab.admin.login.testing.LoginTestClock
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import java.time.Duration

private const val MAX_FAILURES = 5
private val lockDuration: Duration = Duration.ofMinutes(10)

class LoginAttemptGuardTest {
    private val clock = LoginTestClock()
    private val guard = LoginAttemptGuard(MAX_FAILURES, lockDuration, clock)
    private val events = LoginAttemptEvents(guard)

    @Test
    fun `failures below the limit do not lock`() {
        fail(MAX_FAILURES - 1)

        assertThat(guard.isLocked()).isFalse()
    }

    @Test
    fun `reaching the limit locks`() {
        fail(MAX_FAILURES)

        assertThat(guard.isLocked()).isTrue()
    }

    @Test
    fun `independent guards keep their own lock state and clock`() {
        val otherClock = LoginTestClock()
        val other = LoginAttemptGuard(1, Duration.ofSeconds(2), otherClock)
        fail(MAX_FAILURES)
        assertThat(other.isLocked()).isFalse()

        LoginAttemptEvents(other).onBadCredentials()
        assertThat(other.isLocked()).isTrue()
        otherClock.advance(Duration.ofSeconds(2))

        assertThat(other.isLocked()).isFalse()
        assertThat(guard.isLocked()).isTrue()
    }

    @Test
    fun `the lock holds until the duration has passed`() {
        fail(MAX_FAILURES)

        clock.advance(lockDuration.minusSeconds(1))
        assertThat(guard.isLocked()).isTrue()

        clock.advance(Duration.ofSeconds(1))
        assertThat(guard.isLocked()).isFalse()
    }

    @Test
    fun `an expired lock starts counting from zero`() {
        fail(MAX_FAILURES)
        clock.advance(lockDuration)
        assertThat(guard.isLocked()).isFalse()

        fail(MAX_FAILURES - 1)

        assertThat(guard.isLocked()).isFalse()
    }

    @Test
    fun `success clears the accumulated failures`() {
        fail(MAX_FAILURES - 1)

        events.onSuccess()
        fail(MAX_FAILURES - 1)

        assertThat(guard.isLocked()).isFalse()
    }

    @Test
    fun `failures while locked do not extend the lock`() {
        fail(MAX_FAILURES)

        clock.advance(lockDuration.minusMinutes(1))
        events.onBadCredentials()
        clock.advance(Duration.ofMinutes(1))

        assertThat(guard.isLocked()).isFalse()
    }

    private fun fail(times: Int) = repeat(times) { events.onBadCredentials() }
}
