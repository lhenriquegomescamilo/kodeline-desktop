package io.kodeline.core.process

import arrow.core.Either
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

data class CommandResult(val exitCode: Int, val stdout: String, val stderr: String) {
    val succeeded: Boolean get() = exitCode == 0
}

sealed interface CommandFailure {
    val command: String

    data class NotFound(override val command: String) : CommandFailure
    data class TimedOut(override val command: String, val after: Duration) : CommandFailure
    data class Io(override val command: String, val cause: String) : CommandFailure
}

// A non-zero exit code is a result, not a failure: adapters decide what it means.
interface CommandRunner {
    suspend fun run(
        command: List<String>,
        timeout: Duration = DEFAULT_TIMEOUT,
        stdin: String? = null,
        environment: Map<String, String> = emptyMap(),
    ): Either<CommandFailure, CommandResult>

    // Starts the command and returns at once, its stdout and stderr appended to `log`: for a helper
    // that has to outlive the app (the auto-update's installer). Never waited for.
    suspend fun start(command: List<String>, log: String): Either<CommandFailure, Unit> =
        Either.Left(CommandFailure.Io(command.firstOrNull().orEmpty(), "this runner cannot start a detached process"))

    companion object {
        val DEFAULT_TIMEOUT = 30.seconds
    }
}
