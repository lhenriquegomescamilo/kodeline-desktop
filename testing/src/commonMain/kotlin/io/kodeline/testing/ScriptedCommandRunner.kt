package io.kodeline.testing

import arrow.core.Either
import arrow.core.right
import io.kodeline.core.process.CommandFailure
import io.kodeline.core.process.CommandResult
import io.kodeline.core.process.CommandRunner
import kotlin.time.Duration

// Answers commands from a script and records every call, so CLI adapters are specified against
// recorded output instead of real binaries.
class ScriptedCommandRunner(private val script: (List<String>) -> Either<CommandFailure, CommandResult>) : CommandRunner {
    val calls = mutableListOf<List<String>>()
    val environments = mutableListOf<Map<String, String>>()
    // Every detached start, with its log.
    val starts = mutableListOf<Pair<List<String>, String>>()

    override suspend fun run(command: List<String>, timeout: Duration, stdin: String?, environment: Map<String, String>): Either<CommandFailure, CommandResult> {
        calls += command
        environments += environment
        return script(command)
    }

    override suspend fun start(command: List<String>, log: String): Either<CommandFailure, Unit> {
        starts += command to log
        return Unit.right()
    }

    companion object {
        fun ok(stdout: String, stderr: String = ""): Either<CommandFailure, CommandResult> = CommandResult(0, stdout, stderr).right()
        fun failed(exitCode: Int, stderr: String, stdout: String = ""): Either<CommandFailure, CommandResult> = CommandResult(exitCode, stdout, stderr).right()
    }
}
