package io.kodeline.infrastructure.system

import arrow.core.Either
import arrow.core.left
import arrow.core.raise.Raise
import arrow.core.raise.either
import arrow.core.raise.ensure
import io.kodeline.core.process.CommandRunner
import io.kodeline.domain.error.UpdateError
import io.kodeline.domain.port.UpdateAgentPort
import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.readString
import kotlinx.io.writeString

// Has the operating system's scheduler run `<executable> --check-updates` as the user, without
// elevation: at login and every 6 hours on macOS (LaunchAgent) and Linux (systemd user timer), every
// 6 hours on Windows (Task Scheduler). Only written when it changed, so opening the app does not
// reload the scheduler; a failed registration leaves nothing behind and is tried again next time.
// ponytail: an uninstalled app leaves the registration behind (the scheduler logs a failed run
// every 6 hours); remove it from an uninstall hook if that ever matters.
class OsUpdateAgent(
    private val runner: CommandRunner,
    private val home: String,
    private val dataDirectory: String,
    private val os: OperatingSystem = OperatingSystem.current(),
) : UpdateAgentPort {
    override suspend fun register(executable: String): Either<UpdateError, Unit> = when (os) {
        OperatingSystem.MacOs -> launchd(executable)
        OperatingSystem.Windows -> taskScheduler(executable)
        OperatingSystem.Linux -> systemd(executable)
        OperatingSystem.Other -> UpdateError.NotSupported("no scheduler for this system").left()
    }

    private suspend fun launchd(executable: String): Either<UpdateError, Unit> {
        val plist = Path(home, "Library", "LaunchAgents", "$LABEL.plist")
        return written(listOf(plist to launchAgent(executable))) {
            val uid = exec(listOf("id", "-u")).trim()
            runner.run(listOf("launchctl", "bootout", "gui/$uid/$LABEL"))
            exec(listOf("launchctl", "bootstrap", "gui/$uid", plist.toString()))
        }
    }

    private suspend fun taskScheduler(executable: String): Either<UpdateError, Unit> {
        val command = "\\\"$executable\\\" $ARGUMENT"
        return written(listOf(Path(dataDirectory, "update-agent.task") to command)) {
            exec(listOf("schtasks", "/Create", "/F", "/TN", "Kodeline\\Updater", "/SC", "HOURLY", "/MO", "6", "/TR", command))
        }
    }

    private suspend fun systemd(executable: String): Either<UpdateError, Unit> {
        val units = Path(home, ".config", "systemd", "user")
        return written(listOf(Path(units, "$UNIT.service") to service(executable), Path(units, "$UNIT.timer") to TIMER)) {
            exec(listOf("systemctl", "--user", "daemon-reload"))
            exec(listOf("systemctl", "--user", "enable", "--now", "$UNIT.timer"))
        }
    }

    // Writes the files whose content changed and then runs `apply`; on failure they are removed, so
    // the next start registers again.
    private suspend fun written(files: List<Pair<Path, String>>, apply: suspend Raise<UpdateError>.() -> Unit): Either<UpdateError, Unit> = either {
        if (files.all { (file, content) -> SystemFileSystem.exists(file) && SystemFileSystem.source(file).buffered().use { it.readString() } == content }) return@either
        Either.catch {
            files.forEach { (file, content) ->
                file.parent?.let { SystemFileSystem.createDirectories(it) }
                SystemFileSystem.sink(file).buffered().use { it.writeString(content) }
            }
        }.mapLeft { UpdateError.Io(it.message ?: "cannot write the update agent") }.bind()
        either { apply() }.onLeft { files.forEach { (file, _) -> SystemFileSystem.delete(file, mustExist = false) } }.bind()
    }

    private suspend fun Raise<UpdateError>.exec(command: List<String>): String {
        val result = runner.run(command).mapLeft { UpdateError.Io("${it.command}: $it") }.bind()
        ensure(result.succeeded) { UpdateError.Io("'${command.joinToString(" ")}' exited with ${result.exitCode}: ${result.stderr.trim()}") }
        return result.stdout
    }

    companion object {
        const val LABEL = "io.kodeline.updater"
        const val UNIT = "kodeline-updater"
        const val ARGUMENT = "--check-updates"
        private const val EVERY_6_HOURS = 21_600

        private fun xml(text: String): String = text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")

        fun launchAgent(executable: String): String = """
            <?xml version="1.0" encoding="UTF-8"?>
            <!DOCTYPE plist PUBLIC "-//Apple//DTD PLIST 1.0//EN" "http://www.apple.com/DTDs/PropertyList-1.0.dtd">
            <plist version="1.0">
            <dict>
                <key>Label</key><string>$LABEL</string>
                <key>ProgramArguments</key>
                <array><string>${xml(executable)}</string><string>$ARGUMENT</string></array>
                <key>RunAtLoad</key><true/>
                <key>StartInterval</key><integer>$EVERY_6_HOURS</integer>
                <key>ProcessType</key><string>Background</string>
            </dict>
            </plist>
        """.trimIndent() + "\n"

        fun service(executable: String): String = """
            [Unit]
            Description=Kodeline: check for a new version

            [Service]
            Type=oneshot
            ExecStart="${executable.replace("\\", "\\\\").replace("\"", "\\\"")}" $ARGUMENT
        """.trimIndent() + "\n"

        private val TIMER = """
            [Unit]
            Description=Kodeline: check for a new version every 6 hours

            [Timer]
            OnStartupSec=5min
            OnUnitActiveSec=6h

            [Install]
            WantedBy=timers.target
        """.trimIndent() + "\n"
    }
}
