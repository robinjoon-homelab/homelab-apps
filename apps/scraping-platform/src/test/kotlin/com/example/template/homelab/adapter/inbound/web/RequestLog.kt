package com.example.template.homelab.adapter.inbound.web

import ch.qos.logback.classic.Level
import ch.qos.logback.classic.Logger
import ch.qos.logback.classic.spi.ILoggingEvent
import ch.qos.logback.classic.spi.ThrowableProxyUtil
import ch.qos.logback.core.read.ListAppender
import org.assertj.core.api.Assertions.assertThat
import org.slf4j.LoggerFactory
import org.springframework.mock.web.MockHttpServletResponse

// Capture the whole request, including messages and exception chains from other loggers.
internal fun captureRequest(
    source: Class<*>,
    level: Level,
    request: () -> MockHttpServletResponse,
): Pair<MockHttpServletResponse, List<ILoggingEvent>> {
    val logger = checkNotNull(LoggerFactory.getLogger(source) as? Logger)
    val root = checkNotNull(LoggerFactory.getLogger(Logger.ROOT_LOGGER_NAME) as? Logger)
    val previous = logger.level
    val captured = ListAppender<ILoggingEvent>()
    try {
        captured.start()
        root.addAppender(captured)
        logger.level = level
        return request() to captured.list
    } finally {
        logger.level = previous
        root.detachAppender(captured)
        captured.stop()
    }
}

internal fun assertPrivate(
    response: MockHttpServletResponse,
    events: List<ILoggingEvent>,
    vararg secrets: String,
) {
    assertThat(response.redirectedUrl).isNull()
    val exposed =
        buildString {
            append(response.contentAsString)
            append(response.errorMessage)
            response.headerNames.forEach { append(it).append(response.getHeaders(it)) }
            events.forEach {
                append(it.formattedMessage)
                append(it.mdcPropertyMap)
                append(it.keyValuePairs)
                it.throwableProxy?.let { throwable -> append(ThrowableProxyUtil.asString(throwable)) }
            }
        }
    assertThat(secrets.none { it in exposed }).describedAs("No sensitive value in the response, headers or logs").isTrue()
}
