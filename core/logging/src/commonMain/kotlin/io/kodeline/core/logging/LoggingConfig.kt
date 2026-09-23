package io.kodeline.core.logging

enum class LogFormat { Simple, Ansi, Clef }

// Read once at startup from the environment. Parsing is pure: unknown values are ignored so a
// typo never prevents the application from starting.
data class LoggingConfig(
    val rootLevel: LogLevel = LogLevel.INFO,
    val namespaceLevels: Map<String, LogLevel> = emptyMap(),
    val format: LogFormat = LogFormat.Simple,
) {
    // The most specific configured namespace prefix wins; prefixes match whole segments.
    fun levelFor(namespace: String): LogLevel =
        namespaceLevels.entries
            .filter { (prefix, _) -> namespace == prefix || namespace.startsWith("$prefix.") }
            .maxByOrNull { it.key.length }
            ?.value
            ?: rootLevel

    companion object {
        private const val LEVEL = "LOG_LEVEL"
        private const val LEVEL_PREFIX = "LOG_LEVEL_"
        private const val FORMAT = "LOG_FORMAT"

        fun fromEnv(env: Map<String, String>): LoggingConfig {
            val root = env[LEVEL]?.let(::parseLevel) ?: LogLevel.INFO
            val namespaces = env
                .filterKeys { it.startsWith(LEVEL_PREFIX) && it.length > LEVEL_PREFIX.length }
                .mapNotNull { (key, value) -> parseLevel(value)?.let { key.removePrefix(LEVEL_PREFIX).lowercase().replace('_', '.') to it } }
                .toMap()
            val format = env[FORMAT]?.let(::parseFormat) ?: LogFormat.Simple
            return LoggingConfig(root, namespaces, format)
        }

        private fun parseLevel(value: String): LogLevel? = LogLevel.entries.firstOrNull { it.name.equals(value.trim(), ignoreCase = true) }
        private fun parseFormat(value: String): LogFormat? = LogFormat.entries.firstOrNull { it.name.equals(value.trim(), ignoreCase = true) }
    }
}
