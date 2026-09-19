package com.perf.application.usecase

import arrow.core.Either
import arrow.core.raise.either
import arrow.core.raise.ensure
import com.perf.core.logging.perfLogger
import com.perf.domain.error.DomainError
import com.perf.domain.error.ValidationError
import com.perf.domain.model.AccessMethod
import com.perf.domain.model.JiraCliSetup
import com.perf.domain.model.SecretKey
import com.perf.domain.model.SourceIdentity
import com.perf.domain.model.SourceSystem
import com.perf.domain.port.CliSetupPort
import com.perf.domain.port.SecretStore

// Stores the credentials, writes jira-cli's configuration without prompts, then configures the
// Jira integration through the CLI (validated by `jira me`).
class SetUpJiraCli(
    private val cliSetup: CliSetupPort,
    private val secretStore: SecretStore,
    private val configureIntegration: ConfigureIntegration,
) {
    private val log = perfLogger("$LOG_ROOT.SetUpJiraCli")

    suspend operator fun invoke(setup: JiraCliSetup): Either<DomainError, SourceIdentity> = either {
        ensure(setup.isComplete) { ValidationError.Inconsistent("server, login, API token, project and board are all required") }
        val normalised = setup.copy(server = setup.server.trim().trimEnd('/'), login = setup.login.trim(), project = setup.project.trim().uppercase(), board = setup.board.trim())
        secretStore.put(SecretKey.token(SourceSystem.Jira), "${normalised.login}:${normalised.apiToken.trim()}").bind()
        val board = cliSetup.configureJira(normalised).bind()
        val identity = configureIntegration(
            ConfigureIntegration.Command(
                source = SourceSystem.Jira,
                accessMethod = AccessMethod.Cli,
                organisation = normalised.project,
                instanceUrl = normalised.server,
                boardId = board,
            ),
        ).bind()
        log.info {
            what = "jira-cli configured"
            where = normalised.server
            who = identity.login
            why = "user request"
            metadata("project" to normalised.project, "board" to board.value)
        }
        identity
    }
}
