package com.perf.ui.desktop.screens.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountTree
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ConfirmationNumber
import androidx.compose.material.icons.outlined.Hub
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material.icons.outlined.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Snackbar
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.perf.application.readmodel.CliDetection
import com.perf.application.readmodel.CliState
import com.perf.application.readmodel.IntegrationStatus
import com.perf.domain.model.AccessMethod
import com.perf.domain.model.Appearance
import com.perf.domain.model.CliAuth
import com.perf.domain.model.SourceSystem
import com.perf.domain.model.SyncOutcome
import com.perf.ui.desktop.Format
import com.perf.ui.desktop.Strings
import com.perf.ui.desktop.UiState
import com.perf.ui.desktop.components.ChipTone
import com.perf.ui.desktop.components.ErrorBanner
import com.perf.ui.desktop.components.LoadingView
import com.perf.ui.desktop.components.PerfCard
import com.perf.ui.desktop.components.ScreenHeader
import com.perf.ui.desktop.components.StatusChip
import com.perf.ui.desktop.components.VerticalGap
import com.perf.ui.desktop.theme.PerfSpacing
import kotlin.time.Clock
import kotlinx.datetime.TimeZone

@Composable
fun SettingsScreen(vm: SettingsViewModel) {
    val state by vm.state.collectAsState()
    val form by vm.form.collectAsState()
    val message by vm.message.collectAsState()
    val saving by vm.saving.collectAsState()
    val pendingInstall by vm.pendingInstall.collectAsState()
    val busy by vm.busy.collectAsState()
    pendingInstall?.let { detection ->
        val installer = detection.installer
        AlertDialog(
            onDismissRequest = vm::dismissInstall,
            title = { Text(Strings.installDialogTitle.replace("%s", detection.tool.command)) },
            text = { Text(Strings.installDialogText.replace("%s", installer?.commandLine.orEmpty())) },
            confirmButton = { Button(onClick = vm::confirmInstall) { Text(Strings.install) } },
            dismissButton = { TextButton(onClick = vm::dismissInstall) { Text(Strings.cancel) } },
        )
    }
    Column {
        ScreenHeader(Strings.settingsTitle, Strings.settingsSubtitle) {
            Button(onClick = vm::save, enabled = form != null && !saving) { Text(Strings.saveChanges) }
        }
        VerticalGap(24.dp)
        if (busy != null) {
            Text(busy.orEmpty(), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            LinearProgressIndicator(Modifier.fillMaxWidth())
            VerticalGap()
        }
        if (message != null) {
            Snackbar(action = { TextButton(onClick = vm::dismissMessage) { Text("OK") } }) { Text(message.orEmpty()) }
            VerticalGap()
        }
        when (val s = state) {
            UiState.Loading, UiState.NotConfigured -> LoadingView()
            is UiState.Failed -> ErrorBanner(s.message) { vm.refresh() }
            is UiState.Ready -> form?.let { SettingsContent(s.data, it, vm) } ?: LoadingView()
        }
    }
}

@Composable
private fun SettingsContent(status: IntegrationStatus, form: SettingsForm, vm: SettingsViewModel) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(PerfSpacing.gap)) {
        SourceSystem.entries.forEach { source ->
            IntegrationCard(source, status, form.integration(source), vm, Modifier.weight(1f))
        }
    }
    VerticalGap()
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(PerfSpacing.gap)) {
        PerfCard(Modifier.weight(1f), title = Strings.sprintAndMetrics) {
            Text(Strings.sprintLength, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                listOf(7 to Strings.oneWeek, 14 to Strings.twoWeeks, 21 to Strings.threeWeeks).forEachIndexed { index, (days, label) ->
                    SegmentedButton(selected = form.metrics.sprintLengthDays == days, onClick = { vm.updateMetrics { it.copy(sprintLengthDays = days) } }, shape = SegmentedButtonDefaults.itemShape(index, 3)) { Text(label) }
                }
            }
            VerticalGap(8.dp)
            OutlinedTextField(
                value = form.integration(SourceSystem.Jira).storyPointsField, onValueChange = { value -> vm.updateIntegration(SourceSystem.Jira) { it.copy(storyPointsField = value) } },
                label = { Text(Strings.storyPointsField) }, singleLine = true, modifier = Modifier.fillMaxWidth(),
            )
            ToggleRow(Strings.countReviews, form.metrics.countReviewsAsContribution) { checked -> vm.updateMetrics { it.copy(countReviewsAsContribution = checked) } }
            ToggleRow(Strings.linkByKey, form.metrics.linkMergeRequestsByKey) { checked -> vm.updateMetrics { it.copy(linkMergeRequestsByKey = checked) } }
            ToggleRow(Strings.countUnpointed, form.metrics.countUnpointedAsOne) { checked -> vm.updateMetrics { it.copy(countUnpointedAsOne = checked) } }
            VerticalGap(8.dp)
            Text(Strings.appearance, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                listOf(Appearance.System to Strings.appearanceSystem, Appearance.Light to Strings.appearanceLight, Appearance.Dark to Strings.appearanceDark).forEachIndexed { index, (appearance, label) ->
                    SegmentedButton(selected = form.appearance == appearance, onClick = { vm.updateAppearance(appearance) }, shape = SegmentedButtonDefaults.itemShape(index, 3)) { Text(label) }
                }
            }
        }
        PerfCard(Modifier.weight(1f), title = Strings.syncSection) {
            Text(Strings.frequency, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                listOf(30 to Strings.every30, 60 to Strings.everyHour, 0 to Strings.manualOnly).forEachIndexed { index, (minutes, label) ->
                    SegmentedButton(selected = form.sync.frequencyMinutes == minutes, onClick = { vm.updateSync { it.copy(frequencyMinutes = minutes) } }, shape = SegmentedButtonDefaults.itemShape(index, 3)) { Text(label) }
                }
            }
            ToggleRow(Strings.preferCli, form.sync.preferCli) { checked -> vm.updateSync { it.copy(preferCli = checked) } }
            VerticalGap(8.dp)
            val zone = TimeZone.currentSystemDefault()
            SourceSystem.entries.forEach { source ->
                val entry = status.lastSync[source]
                Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val ok = entry?.outcome is SyncOutcome.Completed
                    Icon(if (ok) Icons.Outlined.CheckCircle else Icons.Outlined.Warning, contentDescription = null, modifier = Modifier.size(16.dp), tint = if (ok) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.tertiary)
                    Text(
                        when (val outcome = entry?.outcome) {
                            null -> "${Format.source(source)} — ${Strings.never}"
                            is SyncOutcome.Completed -> "${Format.source(source)} — ${Format.time(entry.finishedAt, zone)} · ${Format.duration(entry.finishedAt - entry.startedAt)} · " +
                                if (source == SourceSystem.Jira) Strings.issues.replace("%d", outcome.tickets.toString()) else Strings.events.replace("%d", outcome.contributions.toString())
                            is SyncOutcome.Failed -> "${Format.source(source)} — ${Format.time(entry.finishedAt, zone)} · ${Strings.syncFailed}: ${outcome.error.message}"
                        },
                        style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f),
                    )
                }
            }
            VerticalGap()
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = vm::syncNow) { Text(Strings.navSync) }
                OutlinedButton(onClick = vm::clearCache, colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)) { Text(Strings.clearCache) }
            }
        }
    }
}

@Composable
private fun IntegrationCard(source: SourceSystem, status: IntegrationStatus, form: IntegrationForm, vm: SettingsViewModel, modifier: Modifier) {
    val settings = status.settings.integration(source)
    val detection = status.cli.firstOrNull { it.tool.source == source }
    val cliName = detection?.tool?.command ?: source.name.lowercase()
    PerfCard(modifier) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val icon = when (source) {
                SourceSystem.GitHub -> Icons.Outlined.Hub
                SourceSystem.GitLab -> Icons.Outlined.AccountTree
                SourceSystem.Jira -> Icons.Outlined.ConfirmationNumber
            }
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Text(Format.source(source), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            val expires = settings.tokenExpiresAt?.let { it - Clock.System.now() }
            when {
                expires != null && expires.inWholeDays <= 7 -> StatusChip(Strings.tokenExpiresIn.replace("%s", Format.duration(expires)), ChipTone.Warning, Icons.Outlined.Warning)
                settings.enabled -> StatusChip(Strings.connected, ChipTone.Success, Icons.Outlined.CheckCircle)
                else -> StatusChip(Strings.notConfigured, ChipTone.Neutral)
            }
        }
        VerticalGap()
        Text(Strings.accessMethod, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            SegmentedButton(selected = form.accessMethod == AccessMethod.Api, onClick = { vm.updateIntegration(source) { it.copy(accessMethod = AccessMethod.Api) } }, shape = SegmentedButtonDefaults.itemShape(0, 2)) { Text(Strings.accessApi) }
            SegmentedButton(
                selected = form.accessMethod == AccessMethod.Cli, enabled = detection?.installed != null,
                onClick = { vm.updateIntegration(source) { it.copy(accessMethod = AccessMethod.Cli) } }, shape = SegmentedButtonDefaults.itemShape(1, 2),
            ) { Text(Strings.accessCli.replace("%s", cliName)) }
        }
        VerticalGap(8.dp)
        when (source) {
            SourceSystem.GitHub -> OutlinedTextField(form.organisation, { value -> vm.updateIntegration(source) { it.copy(organisation = value) } }, label = { Text(Strings.organisation) }, singleLine = true, modifier = Modifier.fillMaxWidth())
            SourceSystem.GitLab -> {
                OutlinedTextField(form.instanceUrl, { value -> vm.updateIntegration(source) { it.copy(instanceUrl = value) } }, label = { Text(Strings.instanceUrl) }, singleLine = true, modifier = Modifier.fillMaxWidth(), placeholder = { Text("https://gitlab.com") })
                OutlinedTextField(form.organisation, { value -> vm.updateIntegration(source) { it.copy(organisation = value) } }, label = { Text(Strings.group) }, singleLine = true, modifier = Modifier.fillMaxWidth())
            }
            SourceSystem.Jira -> {
                OutlinedTextField(form.instanceUrl, { value -> vm.updateIntegration(source) { it.copy(instanceUrl = value) } }, label = { Text(Strings.site) }, singleLine = true, modifier = Modifier.fillMaxWidth(), placeholder = { Text("https://empresa.atlassian.net") })
                OutlinedTextField(form.boardId, { value -> vm.updateIntegration(source) { it.copy(boardId = value) } }, label = { Text(Strings.board) }, singleLine = true, modifier = Modifier.fillMaxWidth())
            }
        }
        if (form.accessMethod == AccessMethod.Api) {
            OutlinedTextField(
                form.token, { value -> vm.updateIntegration(source) { it.copy(token = value) } },
                label = { Text(if (source == SourceSystem.Jira) Strings.apiToken else Strings.personalAccessToken) }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                visualTransformation = PasswordVisualTransformation(),
                supportingText = if (source == SourceSystem.Jira) ({ Text(Strings.jiraTokenHint) }) else null,
            )
        }
        VerticalGap(8.dp)
        CliDetectionRow(detection, cliName, form.accessMethod)
        if (detection != null && detection.installed == null && detection.installer != null) {
            VerticalGap(8.dp)
            OutlinedButton(onClick = { vm.askInstall(detection) }) { Text(Strings.installCli.replace("%s", cliName)) }
        }
        if (source == SourceSystem.Jira && detection?.installed != null && detection.auth !is CliAuth.Authenticated) {
            VerticalGap()
            JiraCliSetupSection(vm)
        }
    }
}

@Composable
private fun JiraCliSetupSection(vm: SettingsViewModel) {
    val jira by vm.jiraCli.collectAsState()
    val busy by vm.busy.collectAsState()
    Text(Strings.configureJiraCli, style = MaterialTheme.typography.titleSmall)
    Text(Strings.jiraCliIntro, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    OutlinedTextField(jira.login, { value -> vm.updateJiraCli { it.copy(login = value) } }, label = { Text(Strings.jiraLogin) }, singleLine = true, modifier = Modifier.fillMaxWidth())
    OutlinedTextField(jira.token, { value -> vm.updateJiraCli { it.copy(token = value) } }, label = { Text(Strings.apiToken) }, singleLine = true, modifier = Modifier.fillMaxWidth(), visualTransformation = PasswordVisualTransformation())
    OutlinedTextField(jira.project, { value -> vm.updateJiraCli { it.copy(project = value) } }, label = { Text(Strings.jiraProject) }, singleLine = true, modifier = Modifier.fillMaxWidth(), placeholder = { Text("CUS") })
    OutlinedTextField(jira.board, { value -> vm.updateJiraCli { it.copy(board = value) } }, label = { Text(Strings.jiraBoardName) }, singleLine = true, modifier = Modifier.fillMaxWidth())
    VerticalGap(8.dp)
    Button(onClick = vm::setUpJira, enabled = busy == null && jira.login.isNotBlank() && jira.token.isNotBlank() && jira.project.isNotBlank() && jira.board.isNotBlank()) { Text(Strings.configure) }
}

@Composable
private fun CliDetectionRow(detection: CliDetection?, cliName: String, chosen: AccessMethod) {
    val installed = detection?.installed
    val (icon, text, container) = when {
        installed == null -> Triple(Icons.Outlined.Info, Strings.cliNotFound.replace("%s", cliName), MaterialTheme.colorScheme.surfaceContainer)
        chosen == AccessMethod.Cli -> {
            val auth = detection.auth
            val line = Strings.cliDetected.replaceFirst("%s", cliName).replaceFirst("%s", installed.version).replaceFirst("%s", installed.path) + "\n" +
                if (auth is CliAuth.Authenticated) Strings.cliAuthenticated.replaceFirst("%s", auth.login).replaceFirst("%s", "$cliName auth status") else Strings.cliNotAuthenticated.replace("%s", "$cliName auth login")
            Triple(Icons.Outlined.Terminal, line, MaterialTheme.colorScheme.surfaceContainer)
        }
        else -> Triple(Icons.Outlined.Terminal, Strings.cliDetectedNotChosen.replaceFirst("%s", cliName).replaceFirst("%s", installed.version), MaterialTheme.colorScheme.surfaceContainer)
    }
    val state = detection?.state ?: CliState.NotFound
    Surface(shape = MaterialTheme.shapes.small, color = container) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(icon, contentDescription = state.name, modifier = Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun ToggleRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}
