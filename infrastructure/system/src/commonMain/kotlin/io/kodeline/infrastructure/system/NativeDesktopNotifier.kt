package io.kodeline.infrastructure.system

import arrow.core.Either
import arrow.core.left
import arrow.core.raise.either
import arrow.core.raise.ensure
import io.kodeline.core.process.CommandRunner
import io.kodeline.domain.error.UpdateError
import io.kodeline.domain.port.DesktopNotifierPort

// A notification from the operating system, for the update agent, which runs with the app closed.
//   macOS: osascript's `display notification` (no click action: the text says what to do);
//   Linux: notify-send;
//   Windows: `windowsTray`, a tray icon's balloon that opens `link` on click (AwtTrayNotifier, JVM).
class NativeDesktopNotifier(
    private val runner: CommandRunner,
    private val os: OperatingSystem = OperatingSystem.current(),
    private val windowsTray: DesktopNotifierPort? = null,
) : DesktopNotifierPort {
    override suspend fun notify(title: String, text: String, link: String?): Either<UpdateError, Unit> = when (os) {
        OperatingSystem.MacOs -> exec(listOf("osascript", "-e", "display notification ${appleScript(text)} with title ${appleScript(title)}"))
        OperatingSystem.Linux -> exec(listOf("notify-send", "--app-name=Kodeline", title, text))
        OperatingSystem.Windows -> windowsTray?.notify(title, text, link) ?: UpdateError.NotSupported("no system tray").left()
        OperatingSystem.Other -> UpdateError.NotSupported("no notifications on this system").left()
    }

    private suspend fun exec(command: List<String>): Either<UpdateError, Unit> = either {
        val result = runner.run(command).mapLeft { UpdateError.Io("${it.command}: $it") }.bind()
        ensure(result.succeeded) { UpdateError.Io("${command.first()} exited with ${result.exitCode}: ${result.stderr.trim()}") }
    }


    companion object {
        fun appleScript(text: String): String = "\"" + text.replace("\\", "\\\\").replace("\"", "\\\"") + "\""
    }
}
