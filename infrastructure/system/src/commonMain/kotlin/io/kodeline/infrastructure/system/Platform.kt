package io.kodeline.infrastructure.system

// What the system adapters read from the running process, per platform.
internal expect fun osName(): String

internal expect fun processEnvironment(): Map<String, String>

internal expect fun homeDirectory(): String

internal expect fun currentPid(): Long
