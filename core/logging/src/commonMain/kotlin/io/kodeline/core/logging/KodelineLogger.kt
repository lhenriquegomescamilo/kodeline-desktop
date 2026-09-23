package io.kodeline.core.logging

import kotlin.time.Clock
import kotlin.time.Instant

class KodelineLogger internal constructor(val namespace: String, private val runtime: LoggingRuntime) {
    fun isEnabled(level: LogLevel): Boolean = level >= runtime.config.levelFor(namespace)

    fun trace(block: LogEntryBuilder.() -> Unit) = log(LogLevel.TRACE, block)
    fun debug(block: LogEntryBuilder.() -> Unit) = log(LogLevel.DEBUG, block)
    fun info(block: LogEntryBuilder.() -> Unit) = log(LogLevel.INFO, block)
    fun warn(block: LogEntryBuilder.() -> Unit) = log(LogLevel.WARN, block)
    fun error(block: LogEntryBuilder.() -> Unit) = log(LogLevel.ERROR, block)

    private fun log(level: LogLevel, block: LogEntryBuilder.() -> Unit) {
        if (!isEnabled(level)) return
        runtime.sink.write(LogEntryBuilder().apply(block).build(runtime.now(), level, namespace))
    }
}

class LoggingRuntime(
    var config: LoggingConfig = LoggingConfig(),
    var sink: LogSink = ConsoleLogSink(LogFormat.Simple),
    var now: () -> Instant = { Clock.System.now() },
)

// One process-wide runtime, configured once at startup before anything logs; specs build their
// own LoggingRuntime instead of touching this one.
object Logging {
    val runtime = LoggingRuntime()

    fun configure(config: LoggingConfig, sink: LogSink = ConsoleLogSink(config.format), now: () -> Instant = { Clock.System.now() }) {
        runtime.config = config
        runtime.sink = sink
        runtime.now = now
    }

    fun logger(namespace: String): KodelineLogger = KodelineLogger(namespace, runtime)
}

fun kodelineLogger(namespace: String): KodelineLogger = Logging.logger(namespace)
