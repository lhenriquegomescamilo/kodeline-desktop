package com.perf.application.usecase

import arrow.core.Either
import arrow.core.raise.either
import arrow.core.raise.ensure
import arrow.core.raise.ensureNotNull
import com.perf.application.port.IntegrationPortResolver
import com.perf.core.logging.perfLogger
import com.perf.domain.error.DomainError
import com.perf.domain.error.SyncError
import com.perf.domain.error.ValidationError
import com.perf.domain.model.AccessMethod
import com.perf.domain.model.BoardId
import com.perf.domain.model.JiraCliSetup
import com.perf.domain.model.SecretKey
import com.perf.domain.model.SourceIdentity
import com.perf.domain.model.SourceSystem
import com.perf.domain.port.CliSetupPort
import com.perf.domain.port.SecretStore
import com.perf.domain.port.SettingsRepository

// One Jira setup for either access method: stores email:token, then by CLI writes jira-cli's
// configuration (which yields the board id) or by API validates and looks the board up by name.
class SetUpJira(
    private val cliSetup: CliSetupPort,
    private val secretStore: SecretStore,
    private val resolver: IntegrationPortResolver,
    private val settingsRepository: SettingsRepository,
    private val configureIntegration: ConfigureIntegration,
) {
    private val log = perfLogger("$LOG_ROOT.SetUpJira")

    data class Command(
        val method: AccessMethod,
        val server: String,
        val login: String,
        val apiToken: String,
        val project: String,
        val board: String,
    ) {
        val isComplete: Boolean get() = listOf(server, login, apiToken, project, board).all { it.isNotBlank() }
    }

    suspend operator fun invoke(command: Command): Either<DomainError, SourceIdentity> = either {
        ensure(command.isComplete) { ValidationError.Inconsistent("site, email, API token, project and board are all required") }
        val server = normaliseServer(command.server)
        val login = command.login.trim()
        val token = command.apiToken.trim()
        val project = command.project.trim().uppercase()
        val boardName = command.board.trim()

        secretStore.put(SecretKey.token(SourceSystem.Jira), "$login:$token").bind()
        val boardFromCli = when (command.method) {
            AccessMethod.Cli -> cliSetup.configureJira(JiraCliSetup(server, login, token, project, boardName)).bind()
            AccessMethod.Api -> null
        }
        val identity = configureIntegration(
            ConfigureIntegration.Command(SourceSystem.Jira, command.method, organisation = project, instanceUrl = server, boardId = boardFromCli),
        ).bind()
        val board = boardFromCli ?: resolveBoard(project, boardName).also { resolved ->
            val settings = settingsRepository.load().bind()
            settingsRepository.save(settings.withIntegration(settings.integration(SourceSystem.Jira).withBoard(resolved))).bind()
        }

        log.info {
            what = "jira configured"
            where = server
            who = identity.login
            why = "method ${command.method.name}"
            metadata("project" to project, "board" to board.value)
        }
        identity
    }

    private suspend fun arrow.core.raise.Raise<DomainError>.resolveBoard(project: String, boardName: String): BoardId {
        val boards = resolver.issueTracker(AccessMethod.Api).boards(project).mapLeft(SyncError::IssueTracker).bind()
        val match = boards.firstOrNull { it.name.equals(boardName, ignoreCase = true) }
            ?: boards.firstOrNull { it.name.contains(boardName, ignoreCase = true) }
        return ensureNotNull(match) {
            SyncError.NotConfigured("board '$boardName' not found in project $project" + (if (boards.isEmpty()) "" else "; available: ${boards.joinToString { it.name }}"))
        }.id
    }

    private fun normaliseServer(raw: String): String {
        val trimmed = raw.trim().trimEnd('/')
        return if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) trimmed else "https://$trimmed"
    }
}
