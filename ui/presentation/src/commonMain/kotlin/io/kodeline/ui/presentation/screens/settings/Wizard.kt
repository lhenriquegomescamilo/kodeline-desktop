package io.kodeline.ui.presentation.screens.settings

import io.kodeline.application.readmodel.CliDetection
import io.kodeline.application.readmodel.IntegrationStatus
import io.kodeline.application.readmodel.JiraBoardTree
import io.kodeline.domain.error.DomainError
import io.kodeline.domain.error.IssueTrackerError
import io.kodeline.domain.error.SourceControlError
import io.kodeline.domain.error.SyncError
import io.kodeline.domain.model.AccessMethod
import io.kodeline.domain.model.BoardId
import io.kodeline.domain.model.CliAuth
import io.kodeline.domain.model.CliToolName
import io.kodeline.domain.model.IntegrationSettings
import io.kodeline.domain.model.JiraBoard
import io.kodeline.domain.model.SourceIdentity
import io.kodeline.domain.model.SourceSystem
import io.kodeline.ui.presentation.Format
import io.kodeline.ui.presentation.Strings


enum class WizardStep { Method, Where, Credentials, Board, Test }

// What went wrong, in the user's words, and the step where it can be fixed (null: try again).
data class WizardProblem(val text: String, val review: WizardStep?)

// One source's wizard: what it asks, the step it is on and what it learnt on the way. A blank
// token keeps the one already in the keychain.
data class WizardState(
    val source: SourceSystem,
    val method: AccessMethod,
    val step: WizardStep = WizardStep.Method,
    // GitHub organisation or GitLab group.
    val organisation: String = "",
    // GitLab instance or Jira site.
    val instanceUrl: String = "",
    // Jira account e-mail.
    val login: String = "",
    val token: String = "",
    val tokenStored: Boolean = false,
    // Who gh or glab answered as for this instance, after "Verificar".
    val verified: SourceIdentity? = null,
    val tree: JiraBoardTree? = null,
    val board: JiraBoard? = null,
    val savedBoard: BoardId? = null,
    val error: WizardProblem? = null,
) {
    val steps: List<WizardStep> get() = wizardSteps(source)

    fun moved(by: Int): WizardState = copy(step = steps[(steps.indexOf(step) + by).coerceIn(steps.indices)], error = null)

    // Any edit clears the last error, and whatever depended on what changed: the verified session
    // on the method or the instance, the boards found on the site or the credentials.
    fun edited(change: (WizardState) -> WizardState): WizardState {
        val after = change(this).copy(error = null)
        val sessionStale = after.method != method || after.instanceUrl != instanceUrl
        val boardsStale = after.instanceUrl != instanceUrl || after.login != login || after.token != token
        return after.copy(
            verified = if (sessionStale) null else after.verified,
            tree = if (boardsStale) null else after.tree,
            board = if (boardsStale) null else after.board,
        )
    }
}

fun wizardSteps(source: SourceSystem): List<WizardStep> =
    if (source == SourceSystem.Jira) WizardStep.entries else WizardStep.entries - WizardStep.Board

// Starts from what is saved. A source not configured yet comes on CLI when its tool is already
// signed in, on API otherwise.
fun wizardFor(source: SourceSystem, status: IntegrationStatus): WizardState {
    val saved = status.settings.integration(source)
    val cliReady = status.cli.firstOrNull { it.tool.source == source }?.auth is CliAuth.Authenticated
    return WizardState(
        source = source,
        method = if (saved.enabled) saved.accessMethod else if (cliReady) AccessMethod.Cli else AccessMethod.Api,
        organisation = if (source == SourceSystem.Jira) "" else saved.organisation,
        instanceUrl = saved.instanceUrl,
        login = if (source == SourceSystem.Jira) status.identities[source]?.login.orEmpty() else "",
        tokenStored = source in status.storedTokens,
        savedBoard = saved.boardId,
    )
}

// Why "Seguinte" is blocked on this step, or null when it is not.
fun nextBlockedBy(state: WizardState, status: IntegrationStatus): String? = when (state.step) {
    WizardStep.Method, WizardStep.Test -> null
    WizardStep.Where -> when (state.source) {
        SourceSystem.GitHub -> Strings.lockedFillOrganisation.takeIf { state.organisation.isBlank() }
        SourceSystem.GitLab -> Strings.lockedFillGroup.takeIf { state.organisation.isBlank() }
        SourceSystem.Jira -> Strings.lockedFillSite.takeIf { state.instanceUrl.isBlank() }
    }
    WizardStep.Credentials -> {
        val tool = cliTool(state.source)
        val installed = status.cli.firstOrNull { it.tool == tool }?.installed != null
        val hasToken = state.token.isNotBlank() || state.tokenStored
        when {
            state.source == SourceSystem.Jira && (state.login.isBlank() || !hasToken) -> Strings.lockedFillJiraCredentials
            state.method == AccessMethod.Cli && !installed -> Strings.lockedCliNotFound.replace("%s", tool.command)
            state.source == SourceSystem.Jira -> null
            state.method == AccessMethod.Api -> Strings.lockedFillToken.takeIf { !hasToken }
            else -> Strings.lockedVerifyCli.replace("%s", tool.command).takeIf { state.verified == null }
        }
    }
    WizardStep.Board -> Strings.lockedPickBoard.takeIf { state.board == null }
}

data class TokenLink(val title: String, val url: String, val how: String)

// Where to create the token, filled in as far as each service allows.
fun tokenLinks(source: SourceSystem, instanceUrl: String): List<TokenLink> = when (source) {
    SourceSystem.GitHub -> listOf(
        TokenLink(Strings.ghFineGrained, "https://github.com/settings/personal-access-tokens/new", Strings.ghFineGrainedHow),
        TokenLink(Strings.ghClassic, "https://github.com/settings/tokens/new?scopes=repo&description=Kodeline", Strings.ghClassicHow),
    )
    SourceSystem.GitLab -> listOf(
        TokenLink(Strings.personalAccessToken, "${instanceUrl.trim().trimEnd('/').ifBlank { IntegrationSettings.GITLAB_URL }}/-/user_settings/personal_access_tokens?name=Kodeline&scopes=read_api", Strings.glTokenHow),
    )
    SourceSystem.Jira -> listOf(TokenLink(Strings.apiToken, "https://id.atlassian.com/manage-profile/security/api-tokens", Strings.jiraTokenHow))
}

// What to run in a terminal to sign the CLI in; null for jira-cli, which the app configures.
fun cliLoginCommand(source: SourceSystem, instanceUrl: String): String? = when (source) {
    SourceSystem.GitHub -> "gh auth login --web"
    SourceSystem.GitLab -> "glab auth login --hostname ${IntegrationSettings.gitLabHost(instanceUrl)}"
    SourceSystem.Jira -> null
}

fun cliInstallDocs(source: SourceSystem): String = when (source) {
    SourceSystem.GitHub -> "https://github.com/cli/cli#installation"
    SourceSystem.GitLab -> "https://gitlab.com/gitlab-org/cli#installation"
    SourceSystem.Jira -> "https://github.com/ankitpokhrel/jira-cli#installation"
}

fun cliTool(source: SourceSystem): CliToolName = CliToolName.entries.first { it.source == source }

fun stepName(step: WizardStep): String = when (step) {
    WizardStep.Method -> Strings.stepMethod
    WizardStep.Where -> Strings.stepWhere
    WizardStep.Credentials -> Strings.stepCredentials
    WizardStep.Board -> Strings.stepBoard
    WizardStep.Test -> Strings.stepTest
}

// A failed verification, board search or test, in the user's words.
fun integrationErrorText(error: DomainError, source: SourceSystem): WizardProblem {
    val name = Format.source(source)
    fun temporary(cause: String) = WizardProblem(Strings.errTemporary.replace("%s", cause), null)
    fun cliMissing(tool: CliToolName) = WizardProblem(Strings.errCliMissing.replace("%s", tool.command), WizardStep.Credentials)
    fun cliFailed(tool: CliToolName, stderr: String) = WizardProblem(Strings.errCliFailed.replaceFirst("%s", tool.command).replaceFirst("%s", stderr), WizardStep.Credentials)
    if (error is SyncError.SourceControl) return when (val e = error.error) {
        SourceControlError.Unauthorized -> WizardProblem(Strings.errUnauthorized.replace("%s", name), WizardStep.Credentials)
        is SourceControlError.Forbidden -> WizardProblem(Strings.errForbidden.replaceFirst("%s", name).replaceFirst("%s", e.reason), WizardStep.Credentials)
        is SourceControlError.NotFound -> WizardProblem(Strings.errNotFound.replace("%s", e.repository.namespace), WizardStep.Where)
        is SourceControlError.RateLimited, is SourceControlError.Network -> temporary(e.message)
        is SourceControlError.CliNotInstalled -> cliMissing(e.tool)
        is SourceControlError.CliFailed -> cliFailed(e.tool, e.stderr)
        is SourceControlError.Parse -> WizardProblem(e.message, null)
    }
    if (error is SyncError.IssueTracker) return when (val e = error.error) {
        IssueTrackerError.Unauthorized -> WizardProblem(Strings.errJiraUnauthorized, WizardStep.Credentials)
        is IssueTrackerError.NotFound -> WizardProblem(Strings.errNotFound.replace("%s", e.what), WizardStep.Where)
        is IssueTrackerError.RateLimited, is IssueTrackerError.Network -> temporary(e.message)
        is IssueTrackerError.CliNotInstalled -> cliMissing(e.tool)
        is IssueTrackerError.CliFailed -> cliFailed(e.tool, e.stderr)
        is IssueTrackerError.Rejected, is IssueTrackerError.Parse -> WizardProblem(e.message, null)
    }
    if (error is SyncError.NotConfigured) return WizardProblem(error.reason, WizardStep.Credentials)
    return WizardProblem(error.message, null)
}

// The card's lines under the header: how it is connected, where, and as whom.
fun integrationSummary(settings: IntegrationSettings, identity: SourceIdentity?): List<String> {
    if (!settings.enabled) return listOf(Strings.notConfiguredYet)
    val method = when (settings.accessMethod) {
        AccessMethod.Api -> Strings.accessApi
        AccessMethod.Cli -> Strings.accessCli.replace("%s", cliTool(settings.source).command)
    }
    val where = when (settings.source) {
        SourceSystem.GitHub -> Strings.summaryOrganisation.replace("%s", settings.organisation)
        SourceSystem.GitLab -> Strings.summaryGroup.replaceFirst("%s", IntegrationSettings.gitLabHost(settings.instanceUrl)).replaceFirst("%s", settings.organisation)
        SourceSystem.Jira -> Strings.summaryBoard.replaceFirst("%s", settings.instanceUrl.substringAfter("://"))
            .replaceFirst("%s", settings.organisation).replaceFirst("%s", settings.boardId?.value.orEmpty())
    }
    return listOfNotNull("$method · $where", identity?.let { Strings.connectedAs.replace("%s", it.login) })
}
