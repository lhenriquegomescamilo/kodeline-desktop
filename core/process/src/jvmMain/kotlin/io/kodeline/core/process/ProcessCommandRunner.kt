package io.kodeline.core.process

import arrow.core.Either
import arrow.core.left
import arrow.core.right
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.util.concurrent.TimeUnit
import kotlin.io.path.Path
import kotlin.time.Duration
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext

// ProcessBuilder with captured stdout/stderr and a hard timeout. Never prints the command line.
class ProcessCommandRunner(private val environment: Map<String, String> = emptyMap()) : CommandRunner {
    override suspend fun run(command: List<String>, timeout: Duration, stdin: String?, environment: Map<String, String>): Either<CommandFailure, CommandResult> =
        withContext(Dispatchers.IO) {
            val name = command.firstOrNull().orEmpty()
            val process = try {
                ProcessBuilder(onPath(command, this@ProcessCommandRunner.environment + environment))
                    .apply { environment().putAll(this@ProcessCommandRunner.environment); environment().putAll(environment) }.start()
            } catch (e: IOException) {
                return@withContext if (e.message?.contains("error=2") == true || e.message?.contains("No such file") == true) {
                    CommandFailure.NotFound(name).left()
                } else {
                    CommandFailure.Io(name, e.message ?: e::class.simpleName.orEmpty()).left()
                }
            }
            try {
                coroutineScope {
                    val stdout = async { process.inputStream.bufferedReader().use { it.readText() } }
                    val stderr = async { process.errorStream.bufferedReader().use { it.readText() } }
                    process.outputStream.use { out -> stdin?.let { out.write(it.toByteArray()) } }
                    if (!process.waitFor(timeout.inWholeMilliseconds, TimeUnit.MILLISECONDS)) {
                        process.destroyForcibly()
                        stdout.cancel()
                        stderr.cancel()
                        CommandFailure.TimedOut(name, timeout).left()
                    } else {
                        CommandResult(process.exitValue(), stdout.await(), stderr.await()).right()
                    }
                }
            } catch (e: IOException) {
                CommandFailure.Io(name, e.message ?: e::class.simpleName.orEmpty()).left()
            }
        }

    override suspend fun start(command: List<String>, log: String): Either<CommandFailure, Unit> = withContext(Dispatchers.IO) {
        val name = command.firstOrNull().orEmpty()
        try {
            File(log).parentFile?.mkdirs()
            ProcessBuilder(onPath(command, environment)).apply { environment().putAll(this@ProcessCommandRunner.environment) }
                .redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.appendTo(File(log))).start()
            Unit.right()
        } catch (e: IOException) {
            CommandFailure.Io(name, e.message ?: e::class.simpleName.orEmpty()).left()
        }
    }

    companion object {
        // A bare name is looked up on the PATH the child will see: ProcessBuilder only searches the
        // JVM's own PATH, and a packaged app is started by the desktop with a bare one.
        fun onPath(command: List<String>, environment: Map<String, String>): List<String> {
            val name = command.firstOrNull() ?: return command
            if ('/' in name || '\\' in name) return command
            val path = environment["PATH"] ?: return command
            val found = path.split(File.pathSeparator).asSequence().filter { it.isNotBlank() }
                .map { Path(it, name) }.firstOrNull { Files.isRegularFile(it) && Files.isExecutable(it) } ?: return command
            return listOf(found.toString()) + command.drop(1)
        }
    }
}
