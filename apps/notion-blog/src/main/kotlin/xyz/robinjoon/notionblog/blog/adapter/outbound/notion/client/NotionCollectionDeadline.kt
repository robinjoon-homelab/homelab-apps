package xyz.robinjoon.notionblog.blog.adapter.outbound.notion.client

import java.time.Duration
import java.util.concurrent.TimeUnit

/** 하위 블록과 페이지를 요청해도 상위 수집의 남은 시간만 사용할 수 있다. */
internal object NotionCollectionDeadline {
    private val deadline = ScopedValue.newInstance<Long>()

    fun remaining(): Long = if (deadline.isBound) deadline.get() - System.nanoTime() else Long.MAX_VALUE

    fun <T> collect(
        timeout: Duration,
        action: () -> T,
    ): T {
        val end = System.nanoTime() + minOf(remaining(), TimeUnit.NANOSECONDS.convert(timeout))
        return ScopedValue.where(deadline, end).call<T, RuntimeException> { action() }
    }
}
