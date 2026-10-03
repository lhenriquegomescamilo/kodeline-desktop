package io.kodeline.core.process

actual fun platformRunner(environment: Map<String, String>): CommandRunner = ProcessCommandRunner(environment)

actual val posixShell: Boolean = !System.getProperty("os.name").lowercase().contains("win")
