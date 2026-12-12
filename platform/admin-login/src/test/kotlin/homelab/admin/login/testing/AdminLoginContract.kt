package homelab.admin.login.testing

import ch.qos.logback.classic.Level
import ch.qos.logback.classic.Logger
import ch.qos.logback.classic.spi.ILoggingEvent
import ch.qos.logback.core.read.ListAppender
import homelab.admin.login.GuardedAuthenticationProvider
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.junit.jupiter.api.parallel.ResourceLock
import org.junit.jupiter.api.parallel.Resources
import org.slf4j.LoggerFactory
import org.springframework.boot.test.system.CapturedOutput
import org.springframework.boot.test.system.OutputCaptureExtension
import org.springframework.security.authentication.BadCredentialsException
import org.springframework.security.authentication.LockedException
import org.springframework.security.authentication.event.AuthenticationFailureBadCredentialsEvent
import org.springframework.security.authentication.event.AuthenticationFailureLockedEvent
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestBuilders.formLogin
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter
import org.springframework.test.annotation.DirtiesContext
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import org.springframework.test.context.event.ApplicationEvents
import org.springframework.test.context.event.RecordApplicationEvents
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.ResultActions
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import java.time.Duration
import java.util.UUID

// Each probe gets a fresh application guard and clock, even when the test order changes.
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_EACH_TEST_METHOD)
@RecordApplicationEvents
@ResourceLock(Resources.GLOBAL)
@ExtendWith(OutputCaptureExtension::class)
abstract class AdminLoginContract(
    private val mockMvc: MockMvc,
    private val clock: LoginTestClock,
    private val loginPath: String,
    private val successPath: String,
    private val maxFailures: Int,
    private val lockDuration: Duration,
) {
    @Test
    fun `a wrong password produces a credential failure without disclosing it`(
        events: ApplicationEvents,
        output: CapturedOutput,
    ) {
        val password = "wrong-${UUID.randomUUID()}"
        val logs = captureLoginLogs(Level.DEBUG) { rejected(USER, password, "error", output) }

        assertThat(events.stream(AuthenticationFailureBadCredentialsEvent::class.java)).isNotEmpty()
        assertThat(logs).anyMatch { it.providerFailure("password does not match") }
    }

    @Test
    fun `an unknown account fails without disclosing the valid password`(
        events: ApplicationEvents,
        output: CapturedOutput,
    ) {
        val logs = captureLoginLogs(Level.TRACE) { rejected("nobody", validPassword, "error", output) }

        assertThat(events.stream(AuthenticationFailureBadCredentialsEvent::class.java)).isNotEmpty()
        assertThat(logs).anyMatch { it.providerFailure("Failed to find user") }
        assertThat(logs).anyMatch { it.failureTrace(BadCredentialsException::class.java) }
    }

    @Test
    fun `the limit blocks valid credentials until expiry and then grants a full retry budget`(
        events: ApplicationEvents,
        output: CapturedOutput,
    ) {
        fail(maxFailures)
        events.clear()
        val logs = captureLoginLogs(Level.TRACE) { rejected(USER, validPassword, "locked", output) }

        assertThat(events.stream(AuthenticationFailureLockedEvent::class.java)).isNotEmpty()
        assertThat(logs).anyMatch { it.failureTrace(LockedException::class.java) }
        clock.advance(lockDuration.minusSeconds(1))
        login(USER, validPassword).andExpect(redirectedUrl("$loginPath?locked"))
        clock.advance(Duration.ofSeconds(1))
        fail(maxFailures - 1)
        login(USER, validPassword).andExpect(redirectedUrl(successPath))
    }

    @Test
    fun `successful login clears previous failures`() {
        repeat(2) {
            fail(maxFailures - 1)
            login(USER, validPassword).andExpect(redirectedUrl(successPath))
        }
    }

    private fun fail(times: Int) {
        repeat(times) {
            login(USER, "wrong-${UUID.randomUUID()}").andExpect(redirectedUrl("$loginPath?error"))
        }
    }

    private fun login(
        username: String,
        password: String,
    ): ResultActions = mockMvc.perform(formLogin(loginPath).user(username).password(password)).andExpect(status().isFound)

    private fun rejected(
        username: String,
        password: String,
        state: String,
        output: CapturedOutput,
    ) {
        val start = output.all.length
        val response = login(username, password).andExpect(redirectedUrl("$loginPath?$state")).andReturn().response

        assertThat(response.contentAsString).doesNotContain(password, validPassword)
        response.headerNames.forEach { header ->
            assertThat(header).doesNotContain(password, validPassword)
            assertThat(response.getHeaders(header)).allSatisfy { assertThat(it).doesNotContain(password, validPassword) }
        }
        assertThat(output.all.substring(start)).isNotBlank()
        assertThat(output.all).doesNotContain(password, validPassword)
    }

    private fun ILoggingEvent.providerFailure(reason: String): Boolean =
        level == Level.DEBUG && loggerName == GuardedAuthenticationProvider::class.java.name && reason in formattedMessage

    private fun ILoggingEvent.failureTrace(exception: Class<*>): Boolean =
        level == Level.TRACE && loggerName == UsernamePasswordAuthenticationFilter::class.java.name &&
            throwableProxy?.className == exception.name

    private fun captureLoginLogs(
        level: Level,
        request: () -> Unit,
    ): List<ILoggingEvent> {
        val root = LoggerFactory.getLogger(org.slf4j.Logger.ROOT_LOGGER_NAME)
        check(root is Logger)
        val original = root.level
        val events = ListAppender<ILoggingEvent>()
        try {
            events.start()
            root.addAppender(events)
            root.level = level
            request()
            return events.list.toList()
        } finally {
            root.level = original
            root.detachAppender(events)
            events.stop()
        }
    }

    companion object {
        private const val USER = "lock-admin"
        private val validPassword = "fixture-${UUID.randomUUID()}"

        @JvmStatic
        @DynamicPropertySource
        fun credentials(registry: DynamicPropertyRegistry) {
            registry.add("app.admin.username") { USER }
            registry.add("app.admin.password") { validPassword }
        }
    }
}
