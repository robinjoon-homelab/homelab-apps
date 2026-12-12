package xyz.robinjoon.notionblog.blog.adapter.inbound.scheduling

import io.mockk.Runs
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.junit.jupiter.params.provider.ValueSource
import org.springframework.boot.test.system.CapturedOutput
import org.springframework.boot.test.system.OutputCaptureExtension
import xyz.robinjoon.notionblog.blog.application.port.input.SynchronizationQueryUseCase
import xyz.robinjoon.notionblog.blog.application.port.input.SynchronizePostUseCase
import xyz.robinjoon.notionblog.blog.application.port.input.SynchronizeSiteConfigurationUseCase
import xyz.robinjoon.notionblog.blog.domain.post.PostId
import xyz.robinjoon.notionblog.blog.domain.publication.PublicationId
import xyz.robinjoon.notionblog.blog.domain.sync.SyncTarget
import xyz.robinjoon.notionblog.support.assertSynchronizationFailure
import java.io.IOException
import java.lang.reflect.UndeclaredThrowableException
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import java.util.UUID

@ExtendWith(OutputCaptureExtension::class)
class SynchronizationSchedulerTest {
    private val now = Instant.parse("2026-08-25T00:00:00Z")
    private val clock = Clock.fixed(now, ZoneOffset.UTC)
    private val queryService = mockk<SynchronizationQueryUseCase>()
    private val siteConfigurationService = mockk<SynchronizeSiteConfigurationUseCase>()
    private val postService = mockk<SynchronizePostUseCase>()

    @Test
    fun `site failure does not prevent reporting a separate post failure`(output: CapturedOutput) {
        val publicationId = PublicationId(UUID.randomUUID())
        val postId = PostId(UUID.randomUUID())
        val siteSecret = "token=${UUID.randomUUID()}"
        val postSecret = "signed-url=${UUID.randomUUID()}"
        every { queryService.findDueTargets(now, 7) } returns
            listOf(
                SyncTarget.SiteConfiguration,
                SyncTarget.Publication(publicationId),
                SyncTarget.Post(postId),
            )
        every { siteConfigurationService.synchronize() } throws RuntimeException(siteSecret)
        every { postService.synchronize(postId) } throws IllegalArgumentException(postSecret)

        scheduler(dueBatchSize = 7).synchronizeDue()

        output.assertSynchronizationFailure("SITE_CONFIGURATION", "RuntimeException")
        output.assertSynchronizationFailure("POST", "IllegalArgumentException")
        assertThat(output.all).doesNotContain(siteSecret, postSecret, postId.value.toString())
    }

    @ParameterizedTest
    @ValueSource(booleans = [true, false])
    fun `wrapped interruption restores interrupt state and propagates the original failure`(duringLookup: Boolean) {
        val failure = IllegalStateException("cancelled", IllegalStateException(InterruptedException("stop")))
        val instance = scheduler(dueBatchSize = 7)
        failSynchronizationAtBoundary(duringLookup, failure)

        try {
            assertThatThrownBy { instance.synchronizeDue() }.isSameAs(failure)
            assertThat(Thread.currentThread().isInterrupted).isTrue()
        } finally {
            Thread.interrupted()
        }
    }

    @ParameterizedTest
    @CsvSource("true, true", "true, false", "false, true", "false, false")
    fun `direct interruption and fatal errors propagate from either boundary`(
        duringLookup: Boolean,
        interrupted: Boolean,
    ) {
        val failure = if (interrupted) InterruptedException("stop") else AssertionError("fatal")
        val instance = scheduler(dueBatchSize = 7)
        failSynchronizationAtBoundary(duringLookup, failure)

        try {
            assertThatThrownBy { instance.synchronizeDue() }.isSameAs(failure)
        } finally {
            Thread.interrupted()
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = [true, false])
    fun `an undeclared checked failure is isolated as the original runtime wrapper`(
        duringLookup: Boolean,
        output: CapturedOutput,
    ) {
        val instance = scheduler(dueBatchSize = 7)
        val secret = "token=${UUID.randomUUID()}"
        failSynchronizationAtBoundary(duringLookup, UndeclaredThrowableException(IOException(secret)))
        every { postService.synchronize(any()) } just Runs

        instance.synchronizeDue()

        assertThat(Thread.currentThread().isInterrupted).isFalse()
        output.assertSynchronizationFailure(if (duringLookup) "LOOKUP" else "SITE_CONFIGURATION", "UndeclaredThrowableException")
        assertThat(output.all).doesNotContain(secret)
    }

    @ParameterizedTest
    @ValueSource(booleans = [true, false])
    fun `an undeclared wrapper without a cause is isolated at either boundary`(
        duringLookup: Boolean,
        output: CapturedOutput,
    ) {
        val instance = scheduler(dueBatchSize = 7)
        failSynchronizationAtBoundary(duringLookup, UndeclaredThrowableException(null))
        every { postService.synchronize(any()) } just Runs

        instance.synchronizeDue()

        assertThat(Thread.currentThread().isInterrupted).isFalse()
        output.assertSynchronizationFailure(if (duringLookup) "LOOKUP" else "SITE_CONFIGURATION", "UndeclaredThrowableException")
    }

    @ParameterizedTest
    @ValueSource(booleans = [true, false])
    fun `an undeclared interruption restores interrupt state and propagates the same wrapper`(duringLookup: Boolean) {
        val failure = UndeclaredThrowableException(InterruptedException("stop"))
        val instance = scheduler(dueBatchSize = 7)
        failSynchronizationAtBoundary(duringLookup, failure)

        try {
            assertThatThrownBy { instance.synchronizeDue() }.isSameAs(failure)
            assertThat(Thread.currentThread().isInterrupted).isTrue()
        } finally {
            Thread.interrupted()
        }
    }

    @Test
    fun `lookup runtime failure is isolated and logged without its message`(output: CapturedOutput) {
        val instance = scheduler(dueBatchSize = 7)
        val secret = "token=${UUID.randomUUID()}"
        every { queryService.findDueTargets(now, 7) } throws IllegalStateException(secret)

        instance.synchronizeDue()

        output.assertSynchronizationFailure("LOOKUP", "IllegalStateException")
        assertThat(output.all).doesNotContain(secret)
    }

    private fun scheduler(dueBatchSize: Int) =
        SynchronizationScheduler(
            queryService = queryService,
            siteConfigurationService = siteConfigurationService,
            postService = postService,
            clock = clock,
            dueBatchSize = dueBatchSize,
        )

    private fun failSynchronizationAtBoundary(
        duringLookup: Boolean,
        failure: Throwable,
    ) {
        if (duringLookup) {
            every { queryService.findDueTargets(now, 7) } throws failure
            return
        }
        every { queryService.findDueTargets(now, 7) } returns
            listOf(
                SyncTarget.SiteConfiguration,
                SyncTarget.Post(PostId(UUID.randomUUID())),
            )
        every { siteConfigurationService.synchronize() } throws failure
    }
}
