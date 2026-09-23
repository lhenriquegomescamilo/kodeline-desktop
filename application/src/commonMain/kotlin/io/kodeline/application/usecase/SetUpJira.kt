package io.kodeline.application.usecase

import arrow.core.Either
import arrow.core.raise.either
import arrow.core.raise.ensure
import arrow.core.raise.ensureNotNull
import io.kodeline.core.logging.kodelineLogger
import io.kodeline.domain.error.DomainError
import io.kodeline.domain.error.ValidationError
import io.kodeline.domain.model.AccessMethod
import io.kodeline.domain.model.JiraBoard
import io.kodeline.domain.model.JiraCliSetup
import io.kodeline.domain.model.SecretKey
import io.kodeline.domain.model.SourceIdentity
import io.kodeline.domain.model.SourceSystem
import io.kodeline.domain.port.CliSetupPort
import io.kodeline.domain.port.SecretStore

// One Jira setup for either access method with a board the user picked: stores email:token,
// by CLI also writes jira-cli's configuration, then configures and validates the integration.
// A blank token keeps the one already in the keychain.
class SetUpJira(
    private val cliSetup: CliSetupPort,
    private val secretStore: SecretStore,
    private val configureIntegration: ConfigureIntegration,
) {
    private val log = kodelineLogger("$LOG_ROOT.SetUpJira")

    data class Command(val method: AccessMethod, val server: String, val login: String, val apiToken: String, val board: JiraBoard) {
        val isComplete: Boolean get() = listOf(server, login).all { it.isNotBlank() }
    }

    suspend operator fun invoke(command: Command): Either<DomainError, SourceIdentity> = either {
        ensure(command.isComplete) { ValidationError.Inconsistent("site and email are required") }
        val server = normaliseServer(command.server)
        val login = command.login.trim()
        val token = command.apiToken.trim().ifBlank { storedJiraToken(secretStore).bind() }
        val board = command.board

        secretStore.put(SecretKey.token(SourceSystem.Jira), "$login:$token").bind()
        if (command.method == AccessMethod.Cli) {
            val project = ensureNotNull(board.projectKey?.takeIf { it.isNotBlank() }) { ValidationError.Inconsistent("jira-cli needs the board's project key; pick a board listed through the API") }
            cliSetup.configureJira(JiraCliSetup(server, login, token, project, board.name)).bind()
        }
        val identity = configureIntegration(
            ConfigureIntegration.Command(SourceSystem.Jira, command.method, organisation = board.projectKey.orEmpty(), instanceUrl = server, boardId = board.id),
        ).bind()

        log.info {
            what = "jira configured"
            where = server
            who = identity.login
            why = "method ${command.method.name}"
            metadata("project" to board.projectKey, "board" to board.id.value)
        }
        identity
    }
}
