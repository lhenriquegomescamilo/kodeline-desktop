package io.kodeline.infrastructure.system

import platform.Foundation.NSHomeDirectory
import platform.Foundation.NSProcessInfo
import platform.posix.getpid

internal actual fun osName(): String = "Mac OS X"

internal actual fun processEnvironment(): Map<String, String> =
    NSProcessInfo.processInfo.environment.entries.associate { (key, value) -> key.toString() to value.toString() }

internal actual fun homeDirectory(): String = NSHomeDirectory()

internal actual fun currentPid(): Long = getpid().toLong()
