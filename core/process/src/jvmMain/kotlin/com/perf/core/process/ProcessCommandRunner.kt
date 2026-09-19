package com.perf.core.process

import arrow.core.Either
import arrow.core.left
import arrow.core.right
import java.io.IOException
import java.util.concurrent.TimeUnit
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
                ProcessBuilder(command).apply { environment().putAll(this@ProcessCommandRunner.environment); environment().putAll(environment) }.start()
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
}
