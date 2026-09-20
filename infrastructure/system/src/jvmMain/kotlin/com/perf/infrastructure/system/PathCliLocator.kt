package com.perf.infrastructure.system

import arrow.core.Either
import arrow.core.raise.either
import com.perf.core.logging.perfLogger
import com.perf.core.process.CommandFailure
import com.perf.core.process.CommandRunner
import com.perf.domain.error.SystemError
import com.perf.domain.model.CliAuth
import com.perf.domain.model.CliTool
import com.perf.domain.model.CliToolName
import com.perf.domain.port.CliLocatorPort

// Finds gh/glab/jira on the PATH (which/where), reads `--version` and asks each tool who is
// logged in. Never prints or stores tokens: the CLI is the source of authentication.
class PathCliLocator(
    private val runner: CommandRunner,
    private val os: OperatingSystem = OperatingSystem.current(),
    // Extra environment per tool (jira-cli reads its token from JIRA_API_TOKEN).
    private val environment: suspend (CliToolName) -> Map<String, String> = { emptyMap() },
) : CliLocatorPort {
    private val log = perfLogger("com.perf.infrastructure.system.PathCliLocator")

    override suspend fun locate(tool: CliToolName): Either<SystemError, CliTool?> = either {
        val lookup = if (os == OperatingSystem.Windows) listOf("where", tool.command) else listOf("which", tool.command)
        val found = runner.run(lookup).mapLeft { it.toSystemError() }.bind()
        val path = found.stdout.lineSequence().map { it.trim() }.firstOrNull { it.isNotEmpty() }
        if (!found.succeeded || path == null) {
            log.debug { what = "cli not found"; where = tool.command }
            return@either null
        }
        // jira-cli has no --version flag: its version is a subcommand.
        val version = runner.run(listOf(path, if (tool == CliToolName.Jira) "version" else "--version")).mapLeft { it.toSystemError() }.bind()
        val parsed = parseVersion(version.stdout.ifBlank { version.stderr })
        log.debug { what = "cli found"; where = tool.command; metadata("path" to path, "version" to parsed) }
        CliTool(tool, parsed, path)
    }

    override suspend fun authStatus(tool: CliTool): Either<SystemError, CliAuth> = either {
        val env = environment(tool.name)
        val result = when (tool.name) {
            CliToolName.Gh -> runner.run(listOf(tool.path, "auth", "status"), environment = env)
            CliToolName.Glab -> runner.run(listOf(tool.path, "auth", "status"), environment = env)
            CliToolName.Jira -> runner.run(listOf(tool.path, "me"), environment = env)
        }.mapLeft { it.toSystemError() }.bind()
        if (!result.succeeded) return@either CliAuth.NotAuthenticated
        val output = result.stdout + "\n" + result.stderr
        val login = when (tool.name) {
            CliToolName.Gh -> GH_ACCOUNT.find(output)?.groupValues?.get(1)
            CliToolName.Glab -> GLAB_ACCOUNT.find(output)?.groupValues?.get(1)
            CliToolName.Jira -> result.stdout.trim().lineSequence().firstOrNull { it.isNotBlank() }?.trim()
        }
        login?.let { CliAuth.Authenticated(it) } ?: CliAuth.NotAuthenticated
    }

    private fun CommandFailure.toSystemError(): SystemError = when (this) {
        is CommandFailure.NotFound -> SystemError.Io("$command is not available")
        is CommandFailure.TimedOut -> SystemError.Io("$command timed out after $after")
        is CommandFailure.Io -> SystemError.Io("$command: $cause")
    }

    companion object {
        private val VERSION = Regex("""\d+\.\d+(\.\d+)?""")
        private val GH_ACCOUNT = Regex("""(?:account|as) (\S+)""")
        private val GLAB_ACCOUNT = Regex("""(?:as|account) (\S+)""")

        fun parseVersion(text: String): String = VERSION.find(text)?.value ?: text.trim().lineSequence().firstOrNull().orEmpty()
    }
}
