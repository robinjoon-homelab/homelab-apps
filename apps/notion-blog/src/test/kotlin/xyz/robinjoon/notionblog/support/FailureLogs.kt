package xyz.robinjoon.notionblog.support

import org.assertj.core.api.Assertions.assertThat
import org.slf4j.event.Level
import org.springframework.boot.test.system.CapturedOutput

// 여러 사건의 필드를 조합해 한 요청의 실패로 판정하지 않는다.
internal fun CapturedOutput.assertFailureLog(
    level: Level,
    event: String,
    vararg fields: String,
) {
    assertThat(all.lines()).anySatisfy { line ->
        assertThat(line).contains(" $level ", event)
        assertThat(line.split(' ')).containsAll(fields.asList())
    }
}

internal fun CapturedOutput.assertSynchronizationFailure(
    target: String,
    type: String,
) = assertFailureLog(Level.ERROR, "Synchronization target failed", "targetKind=$target", "errorType=$type")
