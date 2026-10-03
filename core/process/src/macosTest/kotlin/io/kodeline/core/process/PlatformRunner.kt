package io.kodeline.core.process

actual fun platformRunner(environment: Map<String, String>): CommandRunner = PosixCommandRunner(environment)

actual val posixShell: Boolean = true
