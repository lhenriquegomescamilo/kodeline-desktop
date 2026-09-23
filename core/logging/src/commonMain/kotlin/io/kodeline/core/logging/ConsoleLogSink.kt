package io.kodeline.core.logging

class ConsoleLogSink(private val format: LogFormat, private val out: (String) -> Unit = ::println) : LogSink {
    override fun write(event: LogEvent) = out(LogFormatter.format(event, format))
}

object LogFormatter {
    fun format(event: LogEvent, format: LogFormat): String = when (format) {
        LogFormat.Simple -> simple(event, colour = false)
        LogFormat.Ansi -> simple(event, colour = true)
        LogFormat.Clef -> clef(event)
    }

    private fun simple(event: LogEvent, colour: Boolean): String {
        val level = event.level.name.padEnd(5)
        val head = if (colour) "${colourOf(event.level)}$level$RESET" else level
        val fields = buildList {
            add("what=${quote(event.what)}")
            event.where?.let { add("where=${quote(it)}") }
            event.who?.let { add("who=${quote(it)}") }
            event.why?.let { add("why=${quote(it)}") }
            event.metadata.forEach { (key, value) -> add("$key=${quote(value.toString())}") }
            event.error?.let { add("error=${quote(it.toString())}") }
        }
        return "${event.timestamp} $head ${event.namespace} ${fields.joinToString(" ")}"
    }

    // Compact Log Event Format: one JSON object per line.
    private fun clef(event: LogEvent): String {
        val properties = buildMap<String, Any?> {
            put("@t", event.timestamp.toString())
            put("@l", clefLevel(event.level))
            put("@m", event.what)
            put("namespace", event.namespace)
            event.where?.let { put("where", it) }
            event.who?.let { put("who", it) }
            event.why?.let { put("why", it) }
            event.metadata.forEach { (key, value) -> put(key, value) }
            event.error?.let { put("@x", it.toString()) }
        }
        return properties.entries.joinToString(",", "{", "}") { (key, value) -> "${json(key)}:${jsonValue(value)}" }
    }

    private fun clefLevel(level: LogLevel) = when (level) {
        LogLevel.TRACE -> "Verbose"
        LogLevel.DEBUG -> "Debug"
        LogLevel.INFO -> "Information"
        LogLevel.WARN -> "Warning"
        LogLevel.ERROR -> "Error"
    }

    private fun jsonValue(value: Any?): String = when (value) {
        null -> "null"
        is Number, is Boolean -> value.toString()
        else -> json(value.toString())
    }

    private fun json(text: String): String = buildString {
        append('"')
        text.forEach { c ->
            when {
                c == '"' -> append("\\\"")
                c == '\\' -> append("\\\\")
                c == '\n' -> append("\\n")
                c == '\r' -> append("\\r")
                c == '\t' -> append("\\t")
                c < ' ' -> append("\\u").append(c.code.toString(16).padStart(4, '0'))
                else -> append(c)
            }
        }
        append('"')
    }

    private fun quote(text: String): String =
        if (text.any { it.isWhitespace() || it == '=' }) "\"${text.replace("\"", "\\\"")}\"" else text

    private fun colourOf(level: LogLevel) = when (level) {
        LogLevel.TRACE -> "$ESC[90m"
        LogLevel.DEBUG -> "$ESC[36m"
        LogLevel.INFO -> "$ESC[32m"
        LogLevel.WARN -> "$ESC[33m"
        LogLevel.ERROR -> "$ESC[31m"
    }

    private const val ESC = ''
    private const val RESET = "$ESC[0m"
}
