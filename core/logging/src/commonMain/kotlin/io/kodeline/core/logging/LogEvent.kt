package io.kodeline.core.logging

import kotlin.time.Instant

// 5W: when (timestamp), what, where, who, why; plus free metadata.
data class LogEvent(
    val timestamp: Instant,
    val level: LogLevel,
    val namespace: String,
    val what: String,
    val where: String? = null,
    val who: String? = null,
    val why: String? = null,
    val metadata: Map<String, Any?> = emptyMap(),
    val error: Throwable? = null,
)

fun interface LogSink {
    fun write(event: LogEvent)
}

@DslMarker
annotation class LogDsl

@LogDsl
class LogEntryBuilder {
    var what: String = ""
    var where: String? = null
    var who: String? = null
    var why: String? = null
    var error: Throwable? = null
    private val metadata = LinkedHashMap<String, Any?>()

    fun metadata(vararg pairs: Pair<String, Any?>) {
        pairs.forEach { (key, value) -> metadata[key] = value }
    }

    internal fun build(timestamp: Instant, level: LogLevel, namespace: String) =
        LogEvent(timestamp, level, namespace, what, where, who, why, metadata.toMap(), error)
}
