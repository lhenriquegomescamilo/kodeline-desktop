package io.kodeline.core.process

import arrow.core.Either
import arrow.core.left
import arrow.core.right
import kotlin.time.Duration
import kotlin.time.TimeSource
import kotlinx.cinterop.IntVar
import kotlinx.cinterop.MemScope
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.allocArray
import kotlinx.cinterop.allocArrayOf
import kotlinx.cinterop.convert
import kotlinx.cinterop.cstr
import kotlinx.cinterop.get
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.toKString
import kotlinx.cinterop.usePinned
import kotlinx.cinterop.value
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.withContext
import platform.Foundation.NSFileManager
import platform.Foundation.NSProcessInfo
import platform.posix.O_APPEND
import platform.posix.O_CREAT
import platform.posix.O_RDONLY
import platform.posix.O_WRONLY
import platform.posix.EINTR
import platform.posix.ENOENT
import platform.posix.POLLERR
import platform.posix.POLLHUP
import platform.posix.POLLIN
import platform.posix.SIGKILL
import platform.posix.SIGPIPE
import platform.posix.SIG_IGN
import platform.posix.S_IFMT
import platform.posix.S_IFREG
import platform.posix.WNOHANG
import platform.posix.X_OK
import platform.posix.access
import platform.posix.close
import platform.posix.errno
import platform.posix.kill
import platform.posix.pid_tVar
import platform.posix.pipe
import platform.posix.poll
import platform.posix.pollfd
import io.kodeline.core.process.spawn.posix_spawn
import io.kodeline.core.process.spawn.posix_spawn_file_actions_adddup2
import io.kodeline.core.process.spawn.posix_spawn_file_actions_addopen
import io.kodeline.core.process.spawn.posix_spawn_file_actions_destroy
import io.kodeline.core.process.spawn.posix_spawn_file_actions_init
import io.kodeline.core.process.spawn.posix_spawn_file_actions_tVar
import io.kodeline.core.process.spawn.posix_spawnattr_destroy
import io.kodeline.core.process.spawn.posix_spawnattr_init
import io.kodeline.core.process.spawn.posix_spawnattr_setflags
import io.kodeline.core.process.spawn.posix_spawnattr_tVar
import io.kodeline.core.process.spawn.posix_spawnp
import platform.posix.read
import platform.posix.signal
import platform.posix.stat
import platform.posix.strerror
import platform.posix.usleep
import platform.posix.waitpid
import platform.posix.write

// posix_spawn with captured stdout/stderr and a hard timeout (SIGKILL): the macOS counterpart of
// ProcessCommandRunner. Both streams are read together with poll, so a chatty child never blocks on a
// full pipe; the child inherits only its three standard streams (POSIX_SPAWN_CLOEXEC_DEFAULT), not
// the app's open files. Never prints the command line.
class PosixCommandRunner(private val environment: Map<String, String> = emptyMap()) : CommandRunner {
    override suspend fun run(command: List<String>, timeout: Duration, stdin: String?, environment: Map<String, String>): Either<CommandFailure, CommandResult> =
        withContext(Dispatchers.IO) { spawn(command, timeout, stdin, processEnvironment() + this@PosixCommandRunner.environment + environment) }

    override suspend fun start(command: List<String>, log: String): Either<CommandFailure, Unit> = withContext(Dispatchers.IO) {
        memScoped {
            ignoreBrokenPipes
            val environment = processEnvironment() + this@PosixCommandRunner.environment
            val resolved = onPath(command, environment)
            val name = command.firstOrNull().orEmpty()
            NSFileManager.defaultManager.createDirectoryAtPath(log.substringBeforeLast('/'), true, null, null)
            val actions = alloc<posix_spawn_file_actions_tVar>()
            posix_spawn_file_actions_init(actions.ptr)
            posix_spawn_file_actions_addopen(actions.ptr, 0, "/dev/null", O_RDONLY, 0u)
            posix_spawn_file_actions_addopen(actions.ptr, 1, log, O_WRONLY or O_CREAT or O_APPEND, 0x1a4u)
            posix_spawn_file_actions_adddup2(actions.ptr, 1, 2)
            val attributes = alloc<posix_spawnattr_tVar>()
            posix_spawnattr_init(attributes.ptr)
            // Its own session: nothing the app's end sends to its group reaches the helper.
            posix_spawnattr_setflags(attributes.ptr, (POSIX_SPAWN_CLOEXEC_DEFAULT or POSIX_SPAWN_SETSID).convert())
            val argv = allocArrayOf(resolved.map { it.cstr.ptr } + null)
            val envp = allocArrayOf(environment.map { (key, value) -> "$key=$value".cstr.ptr } + null)
            val pid = alloc<pid_tVar>()
            val program = resolved.first()
            val spawned = if ('/' in program) posix_spawn(pid.ptr, program, actions.ptr, attributes.ptr, argv, envp)
            else posix_spawnp(pid.ptr, program, actions.ptr, attributes.ptr, argv, envp)
            posix_spawn_file_actions_destroy(actions.ptr)
            posix_spawnattr_destroy(attributes.ptr)
            when (spawned) {
                0 -> Unit.right()
                ENOENT -> CommandFailure.NotFound(name).left()
                else -> CommandFailure.Io(name, errorText(spawned)).left()
            }
        }
    }

    private fun spawn(command: List<String>, timeout: Duration, stdin: String?, environment: Map<String, String>): Either<CommandFailure, CommandResult> = memScoped {
        ignoreBrokenPipes
        val name = command.firstOrNull().orEmpty()
        val resolved = onPath(command, environment)
        val input = allocArray<IntVar>(2)
        val output = allocArray<IntVar>(2)
        val errors = allocArray<IntVar>(2)
        if (pipe(input) != 0 || pipe(output) != 0 || pipe(errors) != 0) return CommandFailure.Io(name, errorText(errno)).left()

        val actions = alloc<posix_spawn_file_actions_tVar>()
        posix_spawn_file_actions_init(actions.ptr)
        posix_spawn_file_actions_adddup2(actions.ptr, input[0], 0)
        posix_spawn_file_actions_adddup2(actions.ptr, output[1], 1)
        posix_spawn_file_actions_adddup2(actions.ptr, errors[1], 2)
        val attributes = alloc<posix_spawnattr_tVar>()
        posix_spawnattr_init(attributes.ptr)
        posix_spawnattr_setflags(attributes.ptr, POSIX_SPAWN_CLOEXEC_DEFAULT.convert())
        val argv = allocArrayOf(resolved.map { it.cstr.ptr } + null)
        val envp = allocArrayOf(environment.map { (key, value) -> "$key=$value".cstr.ptr } + null)
        val pid = alloc<pid_tVar>()
        val program = resolved.first()
        val spawned = if ('/' in program) posix_spawn(pid.ptr, program, actions.ptr, attributes.ptr, argv, envp)
        else posix_spawnp(pid.ptr, program, actions.ptr, attributes.ptr, argv, envp)
        posix_spawn_file_actions_destroy(actions.ptr)
        posix_spawnattr_destroy(attributes.ptr)
        close(input[0]); close(output[1]); close(errors[1])
        if (spawned != 0) {
            close(input[1]); close(output[0]); close(errors[0])
            return if (spawned == ENOENT) CommandFailure.NotFound(name).left() else CommandFailure.Io(name, errorText(spawned)).left()
        }

        stdin?.encodeToByteArray()?.let { writeAll(input[1], it) }
        close(input[1])

        val started = TimeSource.Monotonic.markNow()
        val stdout = Bytes()
        val stderr = Bytes()
        if (!drain(output[0], errors[0], stdout, stderr) { timeout - started.elapsedNow() }) {
            kill(pid.value, SIGKILL)
            waitpid(pid.value, null, 0)
            return CommandFailure.TimedOut(name, timeout).left()
        }
        val status = alloc<IntVar>()
        while (waitpid(pid.value, status.ptr, WNOHANG) == 0) {
            if (timeout - started.elapsedNow() <= Duration.ZERO) {
                kill(pid.value, SIGKILL)
                waitpid(pid.value, null, 0)
                return CommandFailure.TimedOut(name, timeout).left()
            }
            usleep(10_000u)
        }
        CommandResult(exitCode(status.value), stdout.text(), stderr.text()).right()
    }

    // Reads both pipes until both close; false when the time ran out first.
    private fun MemScope.drain(out: Int, err: Int, stdout: Bytes, stderr: Bytes, left: () -> Duration): Boolean {
        val fds = allocArray<pollfd>(2)
        fds[0].fd = out
        fds[0].events = POLLIN.convert()
        fds[1].fd = err
        fds[1].events = POLLIN.convert()
        val buffer = ByteArray(64 * 1024)
        var open = 2
        while (open > 0) {
            val remaining = left()
            if (remaining <= Duration.ZERO) {
                if (fds[0].fd >= 0) close(fds[0].fd)
                if (fds[1].fd >= 0) close(fds[1].fd)
                return false
            }
            val ready = poll(fds, 2u, minOf(remaining.inWholeMilliseconds, 100).toInt())
            if (ready < 0 && errno != EINTR) break
            for (i in 0..1) {
                val fd = fds[i].fd
                if (fd < 0 || (fds[i].revents.toInt() and (POLLIN or POLLHUP or POLLERR)) == 0) continue
                val count = buffer.usePinned { read(fd, it.addressOf(0), buffer.size.convert()) }
                if (count > 0) (if (i == 0) stdout else stderr).append(buffer, count.toInt())
                else if (count == 0L || errno != EINTR) {
                    close(fd)
                    fds[i].fd = -1
                    open--
                }
            }
        }
        return true
    }

    private fun writeAll(fd: Int, bytes: ByteArray) {
        var offset = 0
        bytes.usePinned { pinned ->
            while (offset < bytes.size) {
                val written = write(fd, pinned.addressOf(offset), (bytes.size - offset).convert())
                if (written <= 0) return
                offset += written.toInt()
            }
        }
    }

    private class Bytes {
        private var data = ByteArray(16 * 1024)
        private var size = 0

        fun append(source: ByteArray, count: Int) {
            if (size + count > data.size) data = data.copyOf(maxOf(data.size * 2, size + count))
            source.copyInto(data, size, 0, count)
            size += count
        }

        fun text(): String = data.decodeToString(0, size)
    }

    companion object {
        // Darwin's flag: only the file actions' descriptors survive into the child.
        private const val POSIX_SPAWN_CLOEXEC_DEFAULT = 0x4000
        private const val POSIX_SPAWN_SETSID = 0x0400

        // Writing to a child that already exited must fail with EPIPE, not kill the app (as on the JVM).
        private val ignoreBrokenPipes: Unit by lazy { signal(SIGPIPE, SIG_IGN); Unit }

        private fun exitCode(status: Int): Int = if (status and 0x7f == 0) (status shr 8) and 0xff else 128 + (status and 0x7f)

        private fun errorText(code: Int): String = strerror(code)?.toKString() ?: "error $code"

        private fun processEnvironment(): Map<String, String> =
            NSProcessInfo.processInfo.environment.entries.associate { (key, value) -> key.toString() to value.toString() }

        // A bare name is looked up on the PATH the child will see, as ProcessCommandRunner.onPath does.
        fun onPath(command: List<String>, environment: Map<String, String>): List<String> {
            val name = command.firstOrNull() ?: return command
            if ('/' in name) return command
            val path = environment["PATH"] ?: return command
            val found = path.split(':').asSequence().filter { it.isNotBlank() }.map { "$it/$name" }.firstOrNull(::isExecutableFile) ?: return command
            return listOf(found) + command.drop(1)
        }

        private fun isExecutableFile(path: String): Boolean = memScoped {
            val info = alloc<stat>()
            stat(path, info.ptr) == 0 && (info.st_mode.toInt() and S_IFMT) == S_IFREG && access(path, X_OK) == 0
        }
    }
}
