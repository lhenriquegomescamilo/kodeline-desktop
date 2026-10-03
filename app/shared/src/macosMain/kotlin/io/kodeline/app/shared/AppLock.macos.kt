package io.kodeline.app.shared

import platform.Foundation.NSFileManager
import platform.posix.LOCK_EX
import platform.posix.LOCK_NB
import platform.posix.O_CREAT
import platform.posix.O_WRONLY
import platform.posix.close
import platform.posix.flock
import platform.posix.open

// flock on the file: released by the system when the app ends, however it ends.
actual object AppLock {
    private var held = -1

    actual fun hold(dataDirectory: String) {
        held = locked(dataDirectory)
    }

    // A lock this process cannot take is held by another one: the app.
    actual fun heldByTheApp(dataDirectory: String): Boolean {
        val fd = locked(dataDirectory)
        if (fd < 0) return true
        close(fd)
        return false
    }

    private fun locked(dataDirectory: String): Int {
        NSFileManager.defaultManager.createDirectoryAtPath(dataDirectory, withIntermediateDirectories = true, attributes = null, error = null)
        val fd = open("$dataDirectory/app.lock", O_CREAT or O_WRONLY, 0x1a4)
        if (fd < 0) return -1
        if (flock(fd, LOCK_EX or LOCK_NB) != 0) {
            close(fd)
            return -1
        }
        return fd
    }
}
