package io.kodeline.infrastructure.system

internal actual fun osName(): String = System.getProperty("os.name").orEmpty()

internal actual fun processEnvironment(): Map<String, String> = System.getenv()

internal actual fun homeDirectory(): String = System.getProperty("user.home").orEmpty()

internal actual fun currentPid(): Long = ProcessHandle.current().pid()
