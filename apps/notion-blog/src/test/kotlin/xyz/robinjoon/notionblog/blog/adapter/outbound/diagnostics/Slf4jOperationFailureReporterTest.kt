package xyz.robinjoon.notionblog.blog.adapter.outbound.diagnostics

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import org.slf4j.event.Level
import org.springframework.boot.test.system.CapturedOutput
import org.springframework.boot.test.system.OutputCaptureExtension
import xyz.robinjoon.notionblog.blog.application.port.output.diagnostics.RecoveredOperation
import xyz.robinjoon.notionblog.support.assertFailureLog
import java.io.IOException
import java.net.SocketTimeoutException
import java.util.UUID

@ExtendWith(OutputCaptureExtension::class)
class Slf4jOperationFailureReporterTest {
    private val reporter = Slf4jOperationFailureReporter()

    @ParameterizedTest
    @EnumSource(RecoveredOperation::class)
    fun `records the operation and the failure and root cause types without sensitive exception details`(
        operation: RecoveredOperation,
        output: CapturedOutput,
    ) {
        val signature = "private-signature-${UUID.randomUUID()}"
        val root = SocketTimeoutException("private root https://files.example.com/a.png?X-Amz-Signature=$signature")
        val failure = SensitiveFailure(IOException("private middle message", root))

        reporter.report(operation, failure)

        output.assertFailureLog(
            Level.WARN,
            "Recovered operation failure",
            "operation=${operation.name}",
            "errorType=${SensitiveFailure::class.java.name}",
            "rootCauseType=${SocketTimeoutException::class.java.name}",
        )
        assertThat(output.all).doesNotContain(
            "private failure message",
            "private middle message",
            "private root",
            "https://files.example.com",
            signature,
            "token=private-token",
            "private toString output",
            "\tat ",
        )
    }

    @Test
    fun `records a failure without a cause as having no root cause`(output: CapturedOutput) {
        reporter.report(RecoveredOperation.POST_REFRESH, IllegalStateException("private refresh failure"))

        output.assertFailureLog(
            Level.WARN,
            "Recovered operation failure",
            "operation=POST_REFRESH",
            "errorType=${IllegalStateException::class.java.name}",
            "rootCauseType=none",
        )
        assertThat(output.all).doesNotContain("private refresh failure", "\tat ")
    }

    @Test
    fun `a cyclic cause chain ends at the last cause not seen before`(output: CapturedOutput) {
        val inner = IllegalArgumentException("inner-${UUID.randomUUID()}")
        val failure = IllegalStateException("outer-${UUID.randomUUID()}", inner)
        inner.initCause(failure)

        reporter.report(RecoveredOperation.POST_REFRESH, failure)

        output.assertFailureLog(
            Level.WARN,
            "Recovered operation failure",
            "operation=POST_REFRESH",
            "errorType=${IllegalStateException::class.java.name}",
            "rootCauseType=${IllegalArgumentException::class.java.name}",
        )
        assertThat(output.all).doesNotContain(requireNotNull(inner.message), requireNotNull(failure.message), "\tat ")
    }

    private class SensitiveFailure(
        cause: Throwable,
    ) : IllegalStateException("private failure message token=private-token", cause) {
        override fun toString(): String = "private toString output"
    }
}
