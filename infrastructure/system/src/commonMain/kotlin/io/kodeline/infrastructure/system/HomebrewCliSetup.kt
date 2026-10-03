package io.kodeline.infrastructure.system

import arrow.core.Either
import arrow.core.raise.either
import arrow.core.raise.ensure
import arrow.core.raise.ensureNotNull
import io.kodeline.core.logging.kodelineLogger
import io.kodeline.core.process.CommandFailure
import io.kodeline.core.process.CommandRunner
import io.kodeline.domain.error.SystemError
import io.kodeline.domain.model.BoardId
import io.kodeline.domain.model.CliInstaller
import io.kodeline.domain.model.CliToolName
import io.kodeline.domain.model.JiraCliSetup
import io.kodeline.domain.port.CliSetupPort
import kotlin.time.Duration.Companion.minutes
import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.readString

// Installs CLIs through Homebrew (macOS, Linuxbrew) and writes jira-cli's configuration with
// `jira init` and its flags, the token travelling only as JIRA_API_TOKEN of that process.
class HomebrewCliSetup(
    private val runner: CommandRunner,
    private val os: OperatingSystem = OperatingSystem.current(),
    private val jiraConfigFile: String = defaultJiraConfigFile(),
    private val jira: String = "jira",
) : CliSetupPort {
    private val log = kodelineLogger("io.kodeline.infrastructure.system.HomebrewCliSetup")

    override suspend fun installer(tool: CliToolName): Either<SystemError, CliInstaller?> = either {
        if (os == OperatingSystem.Windows || os == OperatingSystem.Other) return@either null
        val brew = runner.run(listOf("which", "brew")).mapLeft { it.toSystemError() }.bind()
        if (!brew.succeeded) null else CliInstaller("Homebrew", listOf("brew", "install", formula(tool)))
    }

    override suspend fun install(tool: CliToolName): Either<SystemError, Unit> = either {
        val installer = ensureNotNull(installer(tool).bind()) { SystemError.NotSupported("Homebrew is not available on this machine") }
        val result = runner.run(installer.command, timeout = 15.minutes).mapLeft { it.toSystemError() }.bind()
        ensure(result.succeeded) { SystemError.ProcessFailed(installer.commandLine, result.exitCode, result.stderr.trim().takeLast(500)) }
        log.info { what = "cli installed"; where = installer.commandLine; why = "user request"; metadata("tool" to tool.command) }
    }

    override suspend fun configureJira(setup: JiraCliSetup): Either<SystemError, BoardId> = either {
        keepUsersJiraConfig().bind()
        val command = listOf(
            jira, "init", "--installation", "cloud", "--server", setup.server, "--login", setup.login,
            "--auth-type", "basic", "--project", setup.project, "--board", setup.board, "--force",
        )
        val result = runner.run(command, timeout = 2.minutes, environment = mapOf("JIRA_API_TOKEN" to setup.apiToken)).mapLeft { it.toSystemError() }.bind()
        ensure(result.succeeded) { SystemError.ProcessFailed("jira init", result.exitCode, (result.stderr + result.stdout).trim().takeLast(500)) }
        val config = Path(jiraConfigFile)
        ensure(SystemFileSystem.exists(config)) { SystemError.Io("jira init finished but $jiraConfigFile was not written") }
        val lines = SystemFileSystem.source(config).buffered().use { it.readString() }.lines()
        val board = ensureNotNull(boardIdIn(lines)) { SystemError.Io("no board id in $jiraConfigFile: is '${setup.board}' a board of ${setup.project}?") }
        log.debug { what = "jira-cli configured"; where = setup.server; metadata("project" to setup.project, "board" to board.value) }
        board
    }

    // `jira init --force` replaces the user's own jira-cli configuration. The first one found is
    // kept aside and never overwritten, since a later setup would only find the app's.
    private fun keepUsersJiraConfig(): Either<SystemError, Unit> = Either.catch {
        val config = Path(jiraConfigFile)
        val backup = Path("$jiraConfigFile$BACKUP_SUFFIX")
        if (SystemFileSystem.exists(config) && !SystemFileSystem.exists(backup)) {
            SystemFileSystem.source(config).buffered().use { source -> SystemFileSystem.sink(backup).buffered().use { it.transferFrom(source) } }
        }
        Unit
    }.mapLeft { SystemError.Io("cannot keep a copy of $jiraConfigFile: ${it.message}") }

    private fun CommandFailure.toSystemError(): SystemError = when (this) {
        is CommandFailure.NotFound -> SystemError.Io("$command is not available")
        is CommandFailure.TimedOut -> SystemError.Io("$command timed out after $after")
        is CommandFailure.Io -> SystemError.Io("$command: $cause")
    }

    companion object {
        const val BACKUP_SUFFIX = ".kodeline-bak"

        fun formula(tool: CliToolName): String = when (tool) {
            CliToolName.Gh -> "gh"
            CliToolName.Glab -> "glab"
            CliToolName.Jira -> "jira-cli"
        }

        fun defaultJiraConfigFile(): String =
            processEnvironment()["JIRA_CONFIG_FILE"]?.takeIf { it.isNotBlank() } ?: "${homeDirectory()}/.config/.jira/.config.yml"

        // The `board:` block of jira-cli's YAML config: the first `id:` under it.
        fun boardIdIn(lines: List<String>): BoardId? {
            val start = lines.indexOfFirst { it.trimEnd() == "board:" }
            if (start < 0) return null
            return lines.drop(start + 1)
                .takeWhile { it.startsWith(" ") || it.startsWith("\t") }
                .firstNotNullOfOrNull { line -> Regex("""^\s+id:\s*(\d+)\s*$""").find(line)?.groupValues?.get(1) }
                ?.let(::BoardId)
        }
    }
}
