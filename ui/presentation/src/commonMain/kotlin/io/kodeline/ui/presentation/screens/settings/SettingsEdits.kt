package io.kodeline.ui.presentation.screens.settings

import io.kodeline.application.readmodel.IntegrationStatus
import io.kodeline.domain.model.AccessMethod
import io.kodeline.domain.model.IntegrationSettings
import io.kodeline.domain.model.JiraBoard
import io.kodeline.domain.model.SourceSystem
import io.kodeline.domain.model.SyncLogEntry
import io.kodeline.domain.model.SyncOutcome
import io.kodeline.ui.presentation.Format
import io.kodeline.ui.presentation.Strings
import io.kodeline.ui.presentation.SyncActivity
import kotlin.time.Instant
import kotlinx.datetime.TimeZone

// The settings edits one field at a time, for the macOS app: Swift sees a data class's copy() with
// every parameter, and no Duration or Instant arithmetic.

fun SettingsViewModel.wizardMethod(method: AccessMethod) = updateWizard { it.copy(method = method) }
fun SettingsViewModel.wizardOrganisation(value: String) = updateWizard { it.copy(organisation = value) }
fun SettingsViewModel.wizardInstanceUrl(value: String) = updateWizard { it.copy(instanceUrl = value) }
fun SettingsViewModel.wizardLogin(value: String) = updateWizard { it.copy(login = value) }
fun SettingsViewModel.wizardToken(value: String) = updateWizard { it.copy(token = value) }
fun SettingsViewModel.wizardBoard(board: JiraBoard) = updateWizard { it.copy(board = board) }

fun SettingsViewModel.sprintLength(days: Int) = updateMetrics { it.copy(sprintLengthDays = days) }
fun SettingsViewModel.countReviews(on: Boolean) = updateMetrics { it.copy(countReviewsAsContribution = on) }
fun SettingsViewModel.linkByKey(on: Boolean) = updateMetrics { it.copy(linkMergeRequestsByKey = on) }
fun SettingsViewModel.countUnpointed(on: Boolean) = updateMetrics { it.copy(countUnpointedAsOne = on) }
fun SettingsViewModel.syncFrequency(minutes: Int) = updateSync { it.copy(frequencyMinutes = minutes) }

fun SettingsViewModel.cloudApiUrl(value: String) = updateCloud { it.copy(apiUrl = value) }
fun SettingsViewModel.cloudEmail(value: String) = updateCloud { it.copy(email = value) }
fun SettingsViewModel.cloudDisplayName(value: String) = updateCloud { it.copy(displayName = value) }
fun SettingsViewModel.cloudPassword(value: String) = updateCloud { it.copy(password = value) }
fun SettingsViewModel.toggleCloudCreating() = updateCloud { it.copy(creating = !it.creating) }

// Strings.copy, which Swift sees shadowed by NSObject's copy().
val copyText: String get() = Strings.copy

// "Token expira em 3 d" from a week before the token expires; null until then.
fun tokenExpiryWarning(settings: IntegrationSettings, now: Instant): String? =
    settings.tokenExpiresAt?.let { it - now }?.takeIf { it.inWholeDays <= 7 }?.let { Strings.tokenExpiresIn.replace("%s", Format.duration(it)) }

// A source's last sync in the sync card: when, how long and what it brought, or why it failed.
fun lastSyncLine(source: SourceSystem, entry: SyncLogEntry?, zone: TimeZone): String = when (val outcome = entry?.outcome) {
    null -> "${Format.source(source)} — ${Strings.never}"
    is SyncOutcome.Completed -> "${Format.source(source)} — ${Format.time(entry.finishedAt, zone)} · ${Format.duration(entry.finishedAt - entry.startedAt)} · " +
        if (source == SourceSystem.Jira) Strings.issues.replace("%d", outcome.tickets.toString()) else Strings.events.replace("%d", outcome.contributions.toString())
    is SyncOutcome.Failed -> "${Format.source(source)} — ${Format.time(entry.finishedAt, zone)} · ${Strings.syncFailed}: ${outcome.error.message}"
}

// How long the running cycle has taken, or the last one took (from the sync log); null when unknown.
fun syncElapsedLine(activity: SyncActivity, status: IntegrationStatus, syncing: Boolean, now: Instant): String? {
    val elapsed = activity.elapsed(now)
        ?: status.lastSync.values.takeIf { it.isNotEmpty() }?.let { entries -> entries.maxOf { it.finishedAt } - entries.minOf { it.startedAt } }
        ?: return null
    return (if (syncing) Strings.syncElapsed else Strings.syncLastTook).replace("%s", Format.elapsed(elapsed))
}
