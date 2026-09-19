package com.perf.application.usecase

import arrow.core.Either
import arrow.core.raise.Raise
import arrow.core.raise.either
import arrow.core.raise.ensure
import com.perf.application.AppClock
import com.perf.domain.error.DomainError
import com.perf.domain.error.PersistenceError
import com.perf.domain.error.ValidationError
import com.perf.domain.model.SecretKey
import com.perf.domain.model.Settings
import com.perf.domain.model.SourceSystem
import com.perf.domain.model.Sprint
import com.perf.domain.model.SprintWindow
import com.perf.domain.port.SecretStore
import com.perf.domain.port.SettingsRepository
import com.perf.domain.port.SprintRepository
import com.perf.domain.port.TicketRepository
import com.perf.domain.service.VelocityCalculator
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.minus

internal const val LOG_ROOT = "com.perf.application"

// A site typed without scheme becomes https; a pasted board URL is cut down to its origin, so
// "https://x.atlassian.net/jira/software/c/projects/CUS/boards/93" becomes "https://x.atlassian.net".
internal fun normaliseServer(raw: String): String {
    val trimmed = raw.trim()
    val withScheme = if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) trimmed else "https://$trimmed"
    val scheme = withScheme.substringBefore("://")
    val host = withScheme.substringAfter("://").substringBefore('/').substringBefore('?').substringBefore('#')
    return "$scheme://$host"
}

// How far back a sync looks: the last eight sprints plus the current one.
internal fun syncWindow(settings: Settings, today: LocalDate): Either<ValidationError, SprintWindow> =
    SprintWindow.of(today.minus(settings.metrics.sprintLengthDays * 9, DateTimeUnit.DAY), today)

internal fun AppClock.todayWindow(settings: Settings) = syncWindow(settings, today())

// Every known sprint re-scored with my story points (see VelocityCalculator.personal).
internal suspend fun Raise<PersistenceError>.personalSprints(
    sprints: SprintRepository,
    tickets: TicketRepository,
    settings: SettingsRepository,
): List<Sprint> = VelocityCalculator.personal(sprints.all().bind(), tickets.all().bind(), settings.load().bind().metrics.countUnpointedAsOne)


// The Jira token already in the keychain (stored as email:token), for forms that leave the
// token blank on purpose: the secret is never shown, only reused.
internal suspend fun storedJiraToken(secrets: SecretStore): Either<DomainError, String> = either {
    val stored = secrets.get(SecretKey.token(SourceSystem.Jira)).bind()?.substringAfter(':')?.trim().orEmpty()
    ensure(stored.isNotBlank()) { ValidationError.Inconsistent("API token is required") }
    stored
}
