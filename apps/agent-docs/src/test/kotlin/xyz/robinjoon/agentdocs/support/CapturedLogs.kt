package xyz.robinjoon.agentdocs.support

import ch.qos.logback.classic.Level
import ch.qos.logback.classic.Logger
import ch.qos.logback.classic.PatternLayout
import ch.qos.logback.classic.spi.ILoggingEvent
import ch.qos.logback.core.read.ListAppender
import org.slf4j.LoggerFactory

internal class CapturedLogs private constructor(
    private val events: List<ILoggingEvent>,
) {
    fun warningsFrom(source: Class<*>): List<String> =
        events.filter { it.loggerName == source.name && it.level == Level.WARN }.map { it.formattedMessage }

    // Include nested causes, not just the logger's formatted message.
    fun fullText(): String {
        val layout = PatternLayout()
        layout.context = root.loggerContext
        layout.pattern = "%level %logger %msg %kvp %mdc %ex%n"
        layout.start()
        return try {
            events.joinToString("", transform = layout::doLayout)
        } finally {
            layout.stop()
        }
    }

    companion object {
        private val root = requireNotNull(LoggerFactory.getLogger(Logger.ROOT_LOGGER_NAME)) as Logger

        fun during(action: () -> Unit): CapturedLogs {
            val appender = ListAppender<ILoggingEvent>()
            appender.start()
            root.addAppender(appender)
            try {
                action()
            } finally {
                root.detachAppender(appender)
                appender.stop()
            }
            return CapturedLogs(appender.list)
        }
    }
}
