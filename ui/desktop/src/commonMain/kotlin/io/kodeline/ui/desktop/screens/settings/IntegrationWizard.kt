package io.kodeline.ui.desktop.screens.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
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
import io.kodeline.ui.desktop.Format
import io.kodeline.ui.desktop.Strings
import io.kodeline.ui.desktop.components.LinkText
import io.kodeline.ui.desktop.components.LoadingButton
import io.kodeline.ui.desktop.components.ShortWait
import io.kodeline.ui.desktop.components.actionCursor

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

@Composable
fun IntegrationWizardDialog(state: WizardState, status: IntegrationStatus, vm: SettingsViewModel) {
    val busy by vm.busy.collectAsState()
    val running = busy[state.source]
    val steps = state.steps
    val index = steps.indexOf(state.step)
    LaunchedEffect(state.step) {
        // The CLI's answer and the board list are fetched as soon as their step opens.
        if (state.step == WizardStep.Credentials && state.method == AccessMethod.Cli && state.source != SourceSystem.Jira && state.verified == null) vm.verifyCli()
        if (state.step == WizardStep.Board && state.tree == null) vm.findJiraBoards()
    }
    AlertDialog(
        onDismissRequest = vm::closeWizard,
        // A click next to the dialog must not throw away what was typed; Cancel and Esc close it.
        properties = DialogProperties(dismissOnClickOutside = false),
        title = {
            Column {
                Text(Strings.wizardTitle.replace("%s", Format.source(state.source)))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    steps.forEachIndexed { i, step ->
                        Text(
                            "${i + 1} ${stepName(step)}",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = if (step == state.step) FontWeight.Bold else FontWeight.Normal,
                            color = if (step == state.step) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        },
        text = {
            Column(Modifier.width(600.dp).heightIn(max = 560.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                when (state.step) {
                    WizardStep.Method -> MethodStep(state, status, vm)
                    WizardStep.Where -> WhereStep(state, vm)
                    WizardStep.Credentials -> CredentialsStep(state, status, vm, running)
                    WizardStep.Board -> BoardStep(state, vm, running)
                    WizardStep.Test -> TestStep(state)
                }
                running?.let { label ->
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ShortWait(18.dp, MaterialTheme.colorScheme.primary)
                        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                    }
                }
                state.error?.let { ErrorPanel(it, state.step, vm) }
            }
        },
        confirmButton = {
            if (state.step == WizardStep.Test) {
                LoadingButton(Strings.testAndSave, onClick = vm::testAndSave, loading = running == Strings.testing, lockedReason = running?.takeIf { it != Strings.testing }?.let { Strings.lockedBusy })
            } else {
                LoadingButton(Strings.next, onClick = vm::nextStep, loading = false, lockedReason = running?.let { Strings.lockedBusy } ?: nextBlockedBy(state, status))
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = vm::closeWizard, modifier = Modifier.actionCursor()) { Text(Strings.cancel) }
                if (index > 0) OutlinedButton(onClick = vm::previousStep, enabled = running == null, modifier = Modifier.actionCursor()) { Text(Strings.back) }
            }
        },
    )
}

@Composable
private fun MethodStep(state: WizardState, status: IntegrationStatus, vm: SettingsViewModel) {
    val tool = cliTool(state.source)
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        listOf(AccessMethod.Api to Strings.accessApi, AccessMethod.Cli to Strings.accessCli.replace("%s", tool.command)).forEachIndexed { i, (method, label) ->
            SegmentedButton(
                selected = state.method == method, onClick = { vm.updateWizard { it.copy(method = method) } },
                shape = SegmentedButtonDefaults.itemShape(i, 2), modifier = Modifier.actionCursor(),
            ) { Text(label) }
        }
    }
    Hint(
        when {
            state.method == AccessMethod.Api -> Strings.methodApiText
            state.source == SourceSystem.Jira -> Strings.methodJiraCliText
            else -> Strings.methodCliText.replace("%s", tool.command)
        },
    )
    val auth = status.cli.firstOrNull { it.tool == tool }?.auth
    if (state.method == AccessMethod.Cli && auth is CliAuth.Authenticated) {
        Hint(Strings.methodCliReady.replaceFirst("%s", tool.command).replaceFirst("%s", auth.login))
    }
}

@Composable
private fun WhereStep(state: WizardState, vm: SettingsViewModel) {
    when (state.source) {
        SourceSystem.GitHub -> {
            Hint(Strings.whereGitHub)
            Field(state.organisation, Strings.organisation) { value -> vm.updateWizard { it.copy(organisation = value) } }
        }
        SourceSystem.GitLab -> {
            Hint(Strings.whereGitLab)
            Field(state.instanceUrl, Strings.instanceUrl, placeholder = IntegrationSettings.GITLAB_URL) { value -> vm.updateWizard { it.copy(instanceUrl = value) } }
            Field(state.organisation, Strings.group) { value -> vm.updateWizard { it.copy(organisation = value) } }
        }
        SourceSystem.Jira -> {
            Hint(Strings.whereJira)
            Field(state.instanceUrl, Strings.site, placeholder = "https://empresa.atlassian.net") { value -> vm.updateWizard { it.copy(instanceUrl = value) } }
        }
    }
}

@Composable
private fun CredentialsStep(state: WizardState, status: IntegrationStatus, vm: SettingsViewModel, running: String?) {
    val detection = status.cli.firstOrNull { it.tool == cliTool(state.source) }
    if (state.source == SourceSystem.Jira || state.method == AccessMethod.Api) {
        tokenLinks(state.source, state.instanceUrl).forEach { link ->
            Text(link.title, style = MaterialTheme.typography.titleSmall)
            Hint(link.how)
            LinkText(Strings.createToken, link.url)
        }
        if (state.source == SourceSystem.GitHub) Hint(Strings.ghSso)
        Hint(Strings.tokenExpiry)
        if (state.source == SourceSystem.Jira) Field(state.login, Strings.jiraLogin) { value -> vm.updateWizard { it.copy(login = value) } }
        OutlinedTextField(
            state.token, { value -> vm.updateWizard { it.copy(token = value) } },
            label = { Text(if (state.source == SourceSystem.Jira) Strings.apiToken else Strings.personalAccessToken) },
            singleLine = true, modifier = Modifier.fillMaxWidth(), visualTransformation = PasswordVisualTransformation(),
            supportingText = if (state.tokenStored) { { Text(Strings.tokenStoredHint) } } else null,
        )
    }
    if (state.method == AccessMethod.Cli) CliSteps(state, detection, vm, running)
}

@Composable
private fun CliSteps(state: WizardState, detection: CliDetection?, vm: SettingsViewModel, running: String?) {
    val tool = cliTool(state.source)
    val login = cliLoginCommand(state.source, state.instanceUrl)
    // Numbered only when signing in and verifying follow; jira-cli is configured by the app.
    Text(if (login == null) Strings.installCli.replace("%s", tool.command) else Strings.cliInstallStep, style = MaterialTheme.typography.titleSmall)
    val installed = detection?.installed
    StatusLine(
        if (installed != null) Icons.Outlined.Terminal else Icons.Outlined.Info,
        if (installed != null) Strings.cliDetected.replaceFirst("%s", tool.command).replaceFirst("%s", installed.version).replaceFirst("%s", installed.path)
        else Strings.cliNotFound.replace("%s", tool.command),
    )
    if (installed == null) {
        detection?.installer?.let { installer ->
            CommandLine(installer.commandLine)
            val installing = Strings.installing.replace("%s", tool.command)
            LoadingButton(Strings.installCli.replace("%s", tool.command), onClick = { vm.askInstall(detection) }, loading = running == installing, outlined = true, lockedReason = running?.takeIf { it != installing }?.let { Strings.lockedBusy })
        }
        LinkText(Strings.cliInstallElsewhere, cliInstallDocs(state.source))
    }
    if (login == null) {
        Hint(Strings.jiraCliHow)
        return
    }
    Text(Strings.cliLoginStep, style = MaterialTheme.typography.titleSmall)
    CommandLine(login)
    Hint(if (state.source == SourceSystem.GitHub) Strings.ghLoginHow else Strings.glLoginHow)
    Text(Strings.cliVerifyStep, style = MaterialTheme.typography.titleSmall)
    LoadingButton(
        Strings.verify, onClick = vm::verifyCli, loading = running == Strings.verifying, outlined = true,
        lockedReason = if (installed == null) Strings.lockedCliNotFound.replace("%s", tool.command) else running?.takeIf { it != Strings.verifying }?.let { Strings.lockedBusy },
    )
    state.verified?.let { StatusLine(Icons.Outlined.CheckCircle, Strings.cliSignedInAs.replaceFirst("%s", tool.command).replaceFirst("%s", it.login)) }
}

@Composable
private fun BoardStep(state: WizardState, vm: SettingsViewModel, running: String?) {
    Hint(Strings.boardDialogHint)
    LoadingButton(Strings.findBoards, onClick = vm::findJiraBoards, loading = running == Strings.searchingBoards, outlined = true, lockedReason = running?.takeIf { it != Strings.searchingBoards }?.let { Strings.lockedBusy })
    state.tree?.let { tree -> JiraBoardPicker(tree, state.board) { board -> vm.updateWizard { it.copy(board = board) } } }
}

@Composable
private fun TestStep(state: WizardState) {
    Hint(Strings.testHow)
    val method = if (state.method == AccessMethod.Api) Strings.accessApi else Strings.accessCli.replace("%s", cliTool(state.source).command)
    val where = when (state.source) {
        SourceSystem.GitHub -> Strings.summaryOrganisation.replace("%s", state.organisation)
        SourceSystem.GitLab -> Strings.summaryGroup.replaceFirst("%s", IntegrationSettings.gitLabHost(state.instanceUrl)).replaceFirst("%s", state.organisation)
        SourceSystem.Jira -> listOfNotNull(state.instanceUrl, state.board?.name).joinToString(" · ")
    }
    Text("$method · $where", style = MaterialTheme.typography.bodyMedium)
}

@Composable
private fun ErrorPanel(error: WizardProblem, current: WizardStep, vm: SettingsViewModel) {
    Surface(shape = MaterialTheme.shapes.small, color = MaterialTheme.colorScheme.errorContainer, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp)) {
            Text(error.text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onErrorContainer)
            val review = error.review
            if (review != null && review != current) {
                TextButton(onClick = { vm.goToStep(review) }, modifier = Modifier.actionCursor()) { Text(Strings.review.replace("%s", stepName(review))) }
            }
        }
    }
}

// A command to run in a terminal, with a button that copies it.
@Composable
private fun CommandLine(command: String) {
    val clipboard = LocalClipboardManager.current
    Surface(shape = MaterialTheme.shapes.small, color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(command, style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace), modifier = Modifier.weight(1f))
            IconButton(onClick = { clipboard.setText(AnnotatedString(command)) }, modifier = Modifier.actionCursor()) {
                Icon(Icons.Outlined.ContentCopy, contentDescription = Strings.copy, modifier = Modifier.size(18.dp))
            }
        }
    }
}

@Composable
private fun StatusLine(icon: ImageVector, text: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun Hint(text: String) = Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

@Composable
private fun Field(value: String, label: String, placeholder: String? = null, onChange: (String) -> Unit) {
    OutlinedTextField(
        value, onChange, label = { Text(label) }, singleLine = true, modifier = Modifier.fillMaxWidth(),
        placeholder = placeholder?.let { { Text(it) } },
    )
}
