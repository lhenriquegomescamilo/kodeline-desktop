package io.kodeline.application.usecase

import arrow.core.Either
import arrow.core.raise.Raise
import arrow.core.raise.either
import arrow.core.raise.ensure
import io.kodeline.application.AppClock
import io.kodeline.domain.error.DomainError
import io.kodeline.domain.error.PersistenceError
import io.kodeline.domain.error.ValidationError
import io.kodeline.domain.model.SecretKey
import io.kodeline.domain.model.Settings
import io.kodeline.domain.model.SourceSystem
import io.kodeline.domain.model.Sprint
import io.kodeline.domain.model.SprintWindow
import io.kodeline.domain.port.SecretStore
import io.kodeline.domain.port.SettingsRepository
import io.kodeline.domain.port.SprintRepository
import io.kodeline.domain.port.TicketRepository
import io.kodeline.domain.service.VelocityCalculator
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.minus

internal const val LOG_ROOT = "io.kodeline.application"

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
