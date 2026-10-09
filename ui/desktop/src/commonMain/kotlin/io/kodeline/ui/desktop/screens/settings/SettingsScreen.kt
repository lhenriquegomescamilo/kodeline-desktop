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
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material.icons.outlined.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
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
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import io.kodeline.ui.desktop.components.LockIcon
import io.kodeline.ui.desktop.components.LockedTip
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.kodeline.ui.desktop.theme.WindowGlass
import kotlin.math.roundToInt
import io.kodeline.application.readmodel.IntegrationStatus
import io.kodeline.domain.model.Appearance
import io.kodeline.domain.model.Theme
import io.kodeline.ui.desktop.theme.swatch
import io.kodeline.ui.presentation.themeName
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.background
import androidx.compose.material3.FilterChip
import androidx.compose.foundation.layout.FlowRow
import io.kodeline.domain.model.IntegrationSettings
import io.kodeline.domain.model.Language
import io.kodeline.domain.model.SourceSystem
import io.kodeline.domain.model.SyncOutcome
import io.kodeline.ui.presentation.Format
import io.kodeline.ui.presentation.ShellViewModel
import io.kodeline.ui.presentation.StepTone
import io.kodeline.ui.presentation.Strings
import io.kodeline.ui.presentation.UiState
import io.kodeline.ui.desktop.components.ChipTone
import io.kodeline.ui.desktop.components.ErrorBanner
import io.kodeline.ui.desktop.components.HelpTip
import io.kodeline.ui.desktop.components.LoadingButton
import io.kodeline.ui.desktop.components.LoadingView
import io.kodeline.ui.desktop.components.KodelineCard
import io.kodeline.ui.desktop.components.ScreenHeader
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
import io.kodeline.ui.presentation.screens.settings.SettingsForm
import io.kodeline.ui.presentation.screens.settings.SettingsViewModel
import io.kodeline.ui.presentation.screens.settings.integrationSummary

@Composable
fun SettingsScreen(vm: SettingsViewModel, shell: ShellViewModel, glass: WindowGlass) {
    val state by vm.state.collectAsState()
    val form by vm.form.collectAsState()
    // The window shows the form's glass while it is edited (and while it is saved); leaving Settings
    // goes back to the saved one.
    LaunchedEffect(form?.translucency) { form?.translucency?.let(shell::previewTranslucency) }
    DisposableEffect(Unit) { onDispose { shell.previewTranslucency(null) } }
    val message by vm.message.collectAsState()
    val saving by vm.saving.collectAsState()
    val pendingInstall by vm.pendingInstall.collectAsState()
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
            is UiState.Ready -> form?.let { SettingsContent(s.data, it, vm, shell, glass) } ?: LoadingView()
        }
    }
    // After the content, so it opens above the wizard that asked for it.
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
}

@Composable
private fun SettingsContent(status: IntegrationStatus, form: SettingsForm, vm: SettingsViewModel, shell: ShellViewModel, glass: WindowGlass) {
    val wizard by vm.wizard.collectAsState()
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(KodelineSpacing.gap)) {
        SourceSystem.entries.forEach { source -> IntegrationCard(source, status, vm, Modifier.weight(1f)) }
    }
    wizard?.let { IntegrationWizardDialog(it, status, vm) }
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
            if (glass != WindowGlass.None) {
                val translucency = form.translucency
                ToggleRow(Strings.translucency, translucency.enabled) { on -> vm.updateTranslucency { it.copy(enabled = on) } }
                LevelRow(Strings.transparencyLevel, translucency.transparency, translucency.enabled) { level -> vm.updateTranslucency { it.copy(transparency = level) } }
                if (glass == WindowGlass.AdjustableBlur) LevelRow(Strings.blurLevel, translucency.blur, translucency.enabled) { level -> vm.updateTranslucency { it.copy(blur = level) } }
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
            VerticalGap(8.dp)
            Text(syncCountdownLabel(shell), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
            ToggleRow(Strings.autoUpdate, form.updates.autoInstall, vm::updateAutoInstall)
            Text(Strings.autoUpdateHint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            val available by shell.updateStatus.available.collectAsState()
            Text(Strings.currentVersion.replace("%s", shell.updateStatus.current.value), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            available?.let { next ->
                val line = if (form.updates.autoInstall) Strings.nextVersionAuto else Strings.nextVersionManual
                Text(line.replace("%s", next.version.value), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
            }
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

// Status only: how it is connected and as whom. Configuring happens in the wizard.
@Composable
private fun IntegrationCard(source: SourceSystem, status: IntegrationStatus, vm: SettingsViewModel, modifier: Modifier) {
    val settings = status.settings.integration(source)
    KodelineCard(modifier) {
        CardHeader(source, settings, Strings.helpIntegrationCard.replace("%s", Format.source(source)))
        VerticalGap(8.dp)
        integrationSummary(settings, status.identities[source]).forEach { line ->
            Text(line, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        VerticalGap()
        Button(onClick = { vm.openWizard(source) }, modifier = Modifier.actionCursor()) {
            Text(if (settings.enabled) Strings.reconfigure else Strings.configure)
        }
    }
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
private fun ToggleRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onChange, modifier = Modifier.actionCursor())
    }
}

// A level from 0 to 100%, in whole steps.
@Composable
private fun LevelRow(label: String, level: Int, enabled: Boolean, onChange: (Int) -> Unit) {
    val color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(KodelineSpacing.tableGap)) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = color, modifier = Modifier.width(112.dp))
        Slider(value = level.toFloat(), onValueChange = { onChange(it.roundToInt()) }, valueRange = 0f..100f, enabled = enabled, modifier = Modifier.weight(1f).actionCursor())
        Text("${Format.int(level)}%", style = MaterialTheme.typography.bodyMedium, color = color, textAlign = TextAlign.End, modifier = Modifier.width(48.dp))
    }
}
