package io.kodeline.ui.desktop.screens.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountTree
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ConfirmationNumber
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Hub
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material.icons.outlined.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButton
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenu
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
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
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import io.kodeline.ui.desktop.components.LockIcon
import io.kodeline.ui.desktop.components.LockedTip
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import io.kodeline.application.readmodel.CliDetection
import io.kodeline.application.readmodel.CliState
import io.kodeline.application.readmodel.IntegrationStatus
import io.kodeline.domain.model.AccessMethod
import io.kodeline.domain.model.Appearance
import io.kodeline.domain.model.Theme
import io.kodeline.ui.desktop.theme.swatch
import io.kodeline.ui.desktop.themeName
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.background
import androidx.compose.material3.FilterChip
import androidx.compose.foundation.layout.FlowRow
import io.kodeline.domain.model.CliAuth
import io.kodeline.domain.model.CliToolName
import io.kodeline.domain.model.IntegrationSettings
import io.kodeline.domain.model.Language
import io.kodeline.domain.model.SourceSystem
import io.kodeline.domain.model.SyncOutcome
import io.kodeline.ui.desktop.Format
import io.kodeline.ui.desktop.ShellViewModel
import io.kodeline.ui.desktop.StepTone
import io.kodeline.ui.desktop.Strings
import io.kodeline.ui.desktop.UiState
import io.kodeline.ui.desktop.components.ChipTone
import io.kodeline.ui.desktop.components.ErrorBanner
import io.kodeline.ui.desktop.components.HelpTip
import io.kodeline.ui.desktop.components.LoadingButton
import io.kodeline.ui.desktop.components.LoadingView
import io.kodeline.ui.desktop.components.KodelineCard
import io.kodeline.ui.desktop.components.ScreenHeader
import io.kodeline.ui.desktop.components.ShortWait
import io.kodeline.ui.desktop.components.StatusChip
import io.kodeline.ui.desktop.components.SyncProgressBar
import io.kodeline.ui.desktop.components.VerticalGap
import io.kodeline.ui.desktop.components.actionCursor
import io.kodeline.ui.desktop.components.syncCountdownLabel
import io.kodeline.ui.desktop.theme.KodelineSpacing
import kotlin.time.Clock
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.delay
import kotlinx.datetime.TimeZone

@Composable
fun SettingsScreen(vm: SettingsViewModel, shell: ShellViewModel) {
    val state by vm.state.collectAsState()
    val form by vm.form.collectAsState()
    val message by vm.message.collectAsState()
    val saving by vm.saving.collectAsState()
    val pendingInstall by vm.pendingInstall.collectAsState()
    pendingInstall?.let { detection ->
        val installer = detection.installer
        AlertDialog(
            onDismissRequest = vm::dismissInstall,
            title = { Text(Strings.installDialogTitle.replace("%s", detection.tool.command)) },
            text = { Text(Strings.installDialogText.replace("%s", installer?.commandLine.orEmpty())) },
            confirmButton = { Button(onClick = vm::confirmInstall, modifier = Modifier.actionCursor()) { Text(Strings.install) } },
            dismissButton = { TextButton(onClick = vm::dismissInstall, modifier = Modifier.actionCursor()) { Text(Strings.cancel) } },
        )
    }
    Column {
        ScreenHeader(Strings.settingsTitle, Strings.settingsSubtitle) {
            LoadingButton(Strings.saveChanges, onClick = vm::save, loading = saving, lockedReason = if (form == null) Strings.lockedLoading else null)
        }
        VerticalGap(24.dp)
        if (message != null) {
            Snackbar(action = { TextButton(onClick = vm::dismissMessage, modifier = Modifier.actionCursor()) { Text("OK") } }) { Text(message.orEmpty()) }
            VerticalGap()
        }
        when (val s = state) {
            UiState.Loading, UiState.NotConfigured -> LoadingView()
            is UiState.Failed -> ErrorBanner(s.message) { vm.refresh() }
            is UiState.Ready -> form?.let { SettingsContent(s.data, it, vm, shell) } ?: LoadingView()
        }
    }
}

@Composable
private fun SettingsContent(status: IntegrationStatus, form: SettingsForm, vm: SettingsViewModel, shell: ShellViewModel) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(KodelineSpacing.gap)) {
        listOf(SourceSystem.GitHub, SourceSystem.GitLab).forEach { source ->
            IntegrationCard(source, status, form.integration(source), vm, Modifier.weight(1f))
        }
        JiraCard(status, form.jira, vm, Modifier.weight(1f))
    }
    VerticalGap()
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(KodelineSpacing.gap)) {
        KodelineCard(Modifier.weight(1f), title = Strings.sprintAndMetrics, help = Strings.helpMetricsCard) {
            Text(Strings.sprintLength, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                listOf(7 to Strings.oneWeek, 14 to Strings.twoWeeks, 21 to Strings.threeWeeks).forEachIndexed { index, (days, label) ->
                    SegmentedButton(selected = form.metrics.sprintLengthDays == days, onClick = { vm.updateMetrics { it.copy(sprintLengthDays = days) } }, shape = SegmentedButtonDefaults.itemShape(index, 3), modifier = Modifier.actionCursor()) { Text(label) }
                }
            }
            VerticalGap(8.dp)
            OutlinedTextField(
                value = form.storyPointsField, onValueChange = vm::updateStoryPointsField,
                label = { Text(Strings.storyPointsField) }, singleLine = true, modifier = Modifier.fillMaxWidth(),
            )
            ToggleRow(Strings.countReviews, form.metrics.countReviewsAsContribution) { checked -> vm.updateMetrics { it.copy(countReviewsAsContribution = checked) } }
            ToggleRow(Strings.linkByKey, form.metrics.linkMergeRequestsByKey) { checked -> vm.updateMetrics { it.copy(linkMergeRequestsByKey = checked) } }
            ToggleRow(Strings.countUnpointed, form.metrics.countUnpointedAsOne) { checked -> vm.updateMetrics { it.copy(countUnpointedAsOne = checked) } }
            VerticalGap(8.dp)
            Text(Strings.appearance, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                listOf(Appearance.System to Strings.appearanceSystem, Appearance.Light to Strings.appearanceLight, Appearance.Dark to Strings.appearanceDark).forEachIndexed { index, (appearance, label) ->
                    SegmentedButton(selected = form.appearance == appearance, onClick = { vm.updateAppearance(appearance) }, shape = SegmentedButtonDefaults.itemShape(index, 3), modifier = Modifier.actionCursor()) { Text(label) }
                }
            }
            VerticalGap(8.dp)
            Text(Strings.themeLabel, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Theme.entries.forEach { theme ->
                    FilterChip(
                        selected = form.theme == theme, onClick = { vm.updateTheme(theme) }, label = { Text(themeName(theme)) },
                        leadingIcon = { Box(Modifier.size(12.dp).background(theme.swatch(), CircleShape)) }, modifier = Modifier.actionCursor(),
                    )
                }
            }
            VerticalGap(8.dp)
            Text(Strings.languageLabel, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                listOf(Language.System to Strings.languageSystem, Language.Portuguese to Strings.languagePortuguese, Language.English to Strings.languageEnglish).forEachIndexed { index, (language, label) ->
                    SegmentedButton(selected = form.language == language, onClick = { vm.updateLanguage(language) }, shape = SegmentedButtonDefaults.itemShape(index, 3), modifier = Modifier.actionCursor()) { Text(label) }
                }
            }
        }
        KodelineCard(Modifier.weight(1f), title = Strings.syncSection, help = Strings.helpSyncCard) {
            Text(Strings.frequency, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                listOf(30 to Strings.every30, 60 to Strings.everyHour, 0 to Strings.manualOnly).forEachIndexed { index, (minutes, label) ->
                    SegmentedButton(selected = form.sync.frequencyMinutes == minutes, onClick = { vm.updateSync { it.copy(frequencyMinutes = minutes) } }, shape = SegmentedButtonDefaults.itemShape(index, 3), modifier = Modifier.actionCursor()) { Text(label) }
                }
            }
            ToggleRow(Strings.preferCli, form.sync.preferCli) { checked -> vm.updateSync { it.copy(preferCli = checked) } }
            VerticalGap(8.dp)
            Text(syncCountdownLabel(shell), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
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
            val syncing by shell.syncing.collectAsState()
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                LoadingButton(Strings.navSync, onClick = vm::syncNow, loading = syncing, icon = Icons.Outlined.Sync)
                LockedTip(if (syncing) Strings.lockedSyncing else null) {
                    OutlinedButton(onClick = vm::clearCache, enabled = !syncing, colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error), modifier = Modifier.actionCursor()) {
                        if (syncing) { LockIcon(); Spacer(Modifier.width(8.dp)) }
                        Text(Strings.clearCache)
                    }
                }
            }
            VerticalGap()
            SyncProgressPanel(shell, status)
        }
    }
    VerticalGap()
    CloudCard(vm, shell, Modifier.fillMaxWidth())
}

// Progress of the running cycle, what is happening under the hood (expandable, open while a
// cycle runs) and the elapsed time; when idle, the last cycle's steps and how long it took
// (persisted per source in the sync log).
@Composable
private fun SyncProgressPanel(shell: ShellViewModel, status: IntegrationStatus) {
    val syncing by shell.syncing.collectAsState()
    val activity by shell.syncActivity.collectAsState()
    val enabled by shell.enabledSources.collectAsState()
    var now by remember { mutableStateOf(Clock.System.now()) }
    LaunchedEffect(syncing) {
        while (syncing) {
            now = Clock.System.now()
            delay(1.seconds)
        }
        now = Clock.System.now()
    }
    if (syncing) SyncProgressBar(activity.progress(enabled))
    val elapsed = activity.elapsed(now) ?: status.lastSync.values.takeIf { it.isNotEmpty() }?.let { entries -> entries.maxOf { it.finishedAt } - entries.minOf { it.startedAt } }
    if (elapsed != null) {
        VerticalGap(8.dp)
        Text(
            if (syncing) Strings.syncElapsed.replace("%s", Format.elapsed(elapsed)) else Strings.syncLastTook.replace("%s", Format.elapsed(elapsed)),
            style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    if (activity.steps.isNotEmpty()) {
        var expanded by remember { mutableStateOf(syncing) }
        LaunchedEffect(syncing) { if (syncing) expanded = true }
        VerticalGap(8.dp)
        Row(Modifier.fillMaxWidth().clickable { expanded = !expanded }.actionCursor().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                "${Strings.syncUnderTheHood} · ${Strings.nSteps.replace("%d", activity.steps.size.toString())}",
                style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f),
            )
            Icon(if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore, contentDescription = null, modifier = Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (expanded) {
            val zone = TimeZone.currentSystemDefault()
            val scroll = rememberScrollState()
            // Follow the newest step while the cycle runs.
            LaunchedEffect(activity.steps.size) { if (syncing) scroll.animateScrollTo(scroll.maxValue) }
            Surface(shape = MaterialTheme.shapes.small, color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.heightIn(max = 260.dp).verticalScroll(scroll).padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    activity.steps.forEach { step ->
                        val colour = when (step.tone) {
                            StepTone.Info -> MaterialTheme.colorScheme.onSurfaceVariant
                            StepTone.Success -> MaterialTheme.colorScheme.primary
                            StepTone.Error -> MaterialTheme.colorScheme.error
                        }
                        Text("${Format.clock(step.at, zone)}  ${step.text}", style = MaterialTheme.typography.bodySmall, color = colour, maxLines = 2)
                    }
                }
            }
        }
    }
}

// A field that stays blocked, padlock on the right, until the user clicks the padlock; hovering
// says so. A masked stand-in is shown for a secret that exists but never leaves the keychain.
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LockedField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    locked: Boolean,
    onUnlock: () -> Unit,
    password: Boolean = false,
    mask: Boolean = false,
    supporting: String? = null,
) {
    TooltipBox(
        positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Above),
        tooltip = { PlainTooltip { Text(Strings.lockedHint) } },
        state = rememberTooltipState(),
        enableUserInput = locked,
    ) {
        OutlinedTextField(
            value = if (locked && mask) Strings.tokenMask else value,
            onValueChange = onValueChange,
            label = { Text(label) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
            enabled = !locked,
            visualTransformation = if (password && !(locked && mask)) PasswordVisualTransformation() else VisualTransformation.None,
            trailingIcon = {
                IconButton(onClick = onUnlock, enabled = locked, modifier = Modifier.actionCursor()) {
                    Icon(if (locked) Icons.Outlined.Lock else Icons.Outlined.LockOpen, contentDescription = Strings.unlock, tint = if (locked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                }
            },
            supportingText = supporting?.let { { Text(it) } },
        )
    }
}

@Composable
private fun IntegrationCard(source: SourceSystem, status: IntegrationStatus, form: IntegrationForm, vm: SettingsViewModel, modifier: Modifier) {
    val settings = status.settings.integration(source)
    val detection = status.cli.firstOrNull { it.tool.source == source }
    val cliName = detection?.tool?.command ?: source.name.lowercase()
    val busy by vm.busy.collectAsState()
    val busyLabel = busy[source]
    KodelineCard(modifier) {
        CardHeader(source, settings, Strings.helpIntegrationCard.replace("%s", Format.source(source)))
        CardProgress(busyLabel)
        VerticalGap()
        Text(Strings.accessMethod, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            SegmentedButton(selected = form.accessMethod == AccessMethod.Api, onClick = { vm.updateIntegration(source) { it.copy(accessMethod = AccessMethod.Api) } }, shape = SegmentedButtonDefaults.itemShape(0, 2), modifier = Modifier.actionCursor()) { Text(Strings.accessApi) }
            // CLI stays behind a padlock until the tool is found on the PATH; the label says so on hover.
            val cliLocked = if (detection?.installed == null) Strings.lockedCliNotFound.replace("%s", cliName) else null
            SegmentedButton(
                selected = form.accessMethod == AccessMethod.Cli, enabled = cliLocked == null,
                onClick = { vm.updateIntegration(source) { it.copy(accessMethod = AccessMethod.Cli) } }, shape = SegmentedButtonDefaults.itemShape(1, 2), modifier = Modifier.actionCursor(),
                icon = { if (cliLocked != null) LockIcon(Modifier.size(SegmentedButtonDefaults.IconSize)) else SegmentedButtonDefaults.Icon(form.accessMethod == AccessMethod.Cli) },
            ) { LockedTip(cliLocked) { Text(Strings.accessCli.replace("%s", cliName)) } }
        }
        VerticalGap(8.dp)
        when (source) {
            SourceSystem.GitHub -> OutlinedTextField(form.organisation, { value -> vm.updateIntegration(source) { it.copy(organisation = value) } }, label = { Text(Strings.organisation) }, singleLine = true, modifier = Modifier.fillMaxWidth())
            SourceSystem.GitLab -> {
                OutlinedTextField(form.instanceUrl, { value -> vm.updateIntegration(source) { it.copy(instanceUrl = value) } }, label = { Text(Strings.instanceUrl) }, singleLine = true, modifier = Modifier.fillMaxWidth(), placeholder = { Text("https://gitlab.com") })
                OutlinedTextField(form.organisation, { value -> vm.updateIntegration(source) { it.copy(organisation = value) } }, label = { Text(Strings.group) }, singleLine = true, modifier = Modifier.fillMaxWidth())
            }
            SourceSystem.Jira -> Unit
        }
        if (form.accessMethod == AccessMethod.Api) {
            OutlinedTextField(
                form.token, { value -> vm.updateIntegration(source) { it.copy(token = value) } },
                label = { Text(Strings.personalAccessToken) }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                visualTransformation = PasswordVisualTransformation(),
            )
        } else {
            VerticalGap(8.dp)
            CliDetectionRow(detection, cliName)
            InstallButton(detection, cliName, vm, busyLabel)
        }
    }
}

// The card's own short wait: a loading indicator and its label under the header while one of
// its actions runs.
@Composable
private fun CardProgress(label: String?) {
    if (label == null) return
    VerticalGap(8.dp)
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        ShortWait(20.dp, MaterialTheme.colorScheme.primary)
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
    }
}

// One form for either method: the board is chosen by name and resolved to its id, by the API
// or by jira-cli's own configuration.
@Composable
private fun JiraCard(status: IntegrationStatus, form: JiraForm, vm: SettingsViewModel, modifier: Modifier) {
    val settings = status.settings.integration(SourceSystem.Jira)
    val detection = status.cli.firstOrNull { it.tool == CliToolName.Jira }
    val busy by vm.busy.collectAsState()
    val busyLabel = busy[SourceSystem.Jira]
    val installed = detection?.installed != null
    KodelineCard(modifier) {
        CardHeader(SourceSystem.Jira, settings, Strings.helpJiraCard)
        settings.boardId?.let { board ->
            Text(Strings.boardConfigured.replace("%s", board.value), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        CardProgress(busyLabel)
        VerticalGap()
        Text(Strings.accessMethod, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            SegmentedButton(selected = form.method == AccessMethod.Api, onClick = { vm.updateJira { it.copy(method = AccessMethod.Api) } }, shape = SegmentedButtonDefaults.itemShape(0, 2), modifier = Modifier.actionCursor()) { Text(Strings.accessApi) }
            SegmentedButton(selected = form.method == AccessMethod.Cli, onClick = { vm.updateJira { it.copy(method = AccessMethod.Cli) } }, shape = SegmentedButtonDefaults.itemShape(1, 2), modifier = Modifier.actionCursor()) { Text(Strings.accessCli.replace("%s", "jira")) }
        }
        VerticalGap(8.dp)
        Text(Strings.jiraIntro, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        OutlinedTextField(form.site, { value -> vm.updateJira { it.copy(site = value) } }, label = { Text(Strings.site) }, singleLine = true, modifier = Modifier.fillMaxWidth(), placeholder = { Text("https://empresa.atlassian.net") })
        val unlock = { vm.updateJira { it.copy(unlocked = true) } }
        LockedField(form.login, { value -> vm.updateJira { it.copy(login = value) } }, Strings.jiraLogin, locked = form.locked, onUnlock = unlock)
        LockedField(
            form.token, { value -> vm.updateJira { it.copy(token = value) } }, Strings.apiToken, locked = form.locked, onUnlock = unlock,
            password = true, mask = form.tokenStored, supporting = if (form.tokenStored) Strings.tokenStoredHint else null,
        )
        VerticalGap(8.dp)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            LoadingButton(
                Strings.findBoards, onClick = vm::findJiraBoards, loading = busyLabel == Strings.searchingBoards, outlined = true,
                lockedReason = when { busyLabel != null -> Strings.lockedBusy; !form.canSearch -> Strings.lockedFillJira; else -> null },
            )
            BoardPicker(form, vm)
        }
        if (form.method == AccessMethod.Cli) {
            VerticalGap(8.dp)
            CliDetectionRow(detection, "jira")
            InstallButton(detection, "jira", vm, busyLabel)
            if (!installed) Text(Strings.cliRequired, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.tertiary)
        }
        VerticalGap(8.dp)
        LoadingButton(
            Strings.configure, onClick = vm::configureJira, loading = busyLabel == Strings.configuringJira,
            lockedReason = when {
                busyLabel != null -> Strings.lockedBusy
                !form.canSearch -> Strings.lockedFillJira
                form.selected == null -> Strings.lockedChooseBoard
                form.method == AccessMethod.Cli && !installed -> Strings.lockedCliNotFound.replace("%s", "jira")
                else -> null
            },
        )
    }
}

@Composable
private fun BoardPicker(form: JiraForm, vm: SettingsViewModel) {
    val tree = form.tree ?: return
    val open by vm.boardDialogOpen.collectAsState()
    OutlinedButton(onClick = vm::openBoardDialog, modifier = Modifier.actionCursor()) { Text(form.selected?.label ?: Strings.chooseBoard) }
    if (open) JiraBoardDialog(tree, form.selected, onSelect = vm::selectJiraBoard, onDismiss = vm::closeBoardDialog)
}

@Composable
private fun CardHeader(source: SourceSystem, settings: IntegrationSettings, help: String) {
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
        HelpTip(help)
    }
}

@Composable
private fun InstallButton(detection: CliDetection?, cliName: String, vm: SettingsViewModel, busyLabel: String?) {
    if (detection != null && detection.installed == null && detection.installer != null) {
        VerticalGap(8.dp)
        val installing = Strings.installing.replace("%s", cliName)
        LoadingButton(Strings.installCli.replace("%s", cliName), onClick = { vm.askInstall(detection) }, loading = busyLabel == installing, outlined = true, lockedReason = if (busyLabel != null) Strings.lockedBusy else null)
    }
}

// Three states: found and authenticated, found but not authenticated, not found.
@Composable
private fun CliDetectionRow(detection: CliDetection?, cliName: String) {
    val installed = detection?.installed
    val (icon, text) = when {
        installed == null -> Icons.Outlined.Info to Strings.cliNotFound.replace("%s", cliName)
        else -> {
            val auth = detection.auth
            Icons.Outlined.Terminal to Strings.cliDetected.replaceFirst("%s", cliName).replaceFirst("%s", installed.version).replaceFirst("%s", installed.path) + "\n" +
                if (auth is CliAuth.Authenticated) Strings.cliAuthenticated.replaceFirst("%s", auth.login).replaceFirst("%s", if (cliName == "jira") "jira me" else "$cliName auth status") else Strings.cliNotAuthenticated.replace("%s", if (cliName == "jira") "Configurar" else "$cliName auth login")
        }
    }
    val state = detection?.state ?: CliState.NotFound
    Surface(shape = MaterialTheme.shapes.small, color = MaterialTheme.colorScheme.surfaceContainer) {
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
        Switch(checked = checked, onCheckedChange = onChange, modifier = Modifier.actionCursor())
    }
}
