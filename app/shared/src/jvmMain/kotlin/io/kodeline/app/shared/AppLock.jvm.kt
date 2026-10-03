package io.kodeline.app.shared

import java.nio.channels.FileChannel
import java.nio.channels.FileLock
import java.nio.file.StandardOpenOption
import kotlin.io.path.Path
import kotlin.io.path.createDirectories

actual object AppLock {
    private var held: FileLock? = null

    actual fun hold(dataDirectory: String) {
        held = channel(dataDirectory).tryLock()
    }

    actual fun heldByTheApp(dataDirectory: String): Boolean = channel(dataDirectory).use { channel -> channel.tryLock()?.release() == null }

    private fun channel(dataDirectory: String): FileChannel =
        FileChannel.open(Path(dataDirectory).createDirectories().resolve("app.lock"), StandardOpenOption.CREATE, StandardOpenOption.WRITE)
}
