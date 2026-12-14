package io.kodeline.infrastructure.system

import arrow.core.Either
import io.kodeline.core.logging.kodelineLogger
import io.kodeline.core.process.CommandRunner
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem

// Releases up to 2.3 updated themselves: the system's scheduler ran `<executable> --check-updates`
// at login and every 6 hours (a LaunchAgent on macOS, a Task Scheduler task on Windows, a systemd
// user timer on Linux). The auto-update is gone, and this takes that registration away from the
// machines that still have it, so the scheduler stops starting the app. Nothing registered: nothing
// runs. Best effort: a registration that could not be removed is tried again on the next start.
object RetiredUpdateAgent {
    const val ARGUMENT = "--check-updates"
    private const val LABEL = "io.kodeline.updater"
    private const val UNIT = "kodeline-updater"
    private val log = kodelineLogger("io.kodeline.infrastructure.system.RetiredUpdateAgent")

    suspend fun remove(runner: CommandRunner, home: String, dataDirectory: String, os: OperatingSystem = OperatingSystem.current()) {
        when (os) {
            // The job goes last: when launchd itself started this process, booting it out ends it.
            OperatingSystem.MacOs -> retire(listOf(Path(home, "Library", "LaunchAgents", "$LABEL.plist")), after = {
                val uid = runner.run(listOf("id", "-u")).getOrNull()?.stdout?.trim().orEmpty()
                runner.run(listOf("launchctl", "bootout", "gui/$uid/$LABEL"))
            })
            OperatingSystem.Windows -> retire(listOf(Path(dataDirectory, "update-agent.task")), before = {
                runner.run(listOf("schtasks", "/Delete", "/F", "/TN", "Kodeline\\Updater"))
            })
            // systemd needs the unit files to disable the timer, and a reload once they are gone.
            OperatingSystem.Linux -> Path(home, ".config", "systemd", "user").let { units ->
                retire(
                    listOf(Path(units, "$UNIT.timer"), Path(units, "$UNIT.service")),
                    before = { runner.run(listOf("systemctl", "--user", "disable", "--now", "$UNIT.timer")) },
                    after = { runner.run(listOf("systemctl", "--user", "daemon-reload")) },
                )
            }
            OperatingSystem.Other -> Unit
        }
    }

    private suspend fun retire(files: List<Path>, before: suspend () -> Unit = {}, after: suspend () -> Unit = {}) {
        if (files.none { SystemFileSystem.exists(it) }) return
        before()
        Either.catch { files.forEach { SystemFileSystem.delete(it, mustExist = false) } }
            .onLeft { log.warn { what = "update agent not removed"; where = files.first().toString(); why = it.message ?: it::class.simpleName.orEmpty() } }
            .onRight { after() }
    }
}
