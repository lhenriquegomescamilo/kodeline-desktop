package com.perf.application.usecase

import arrow.core.Either
import com.perf.application.AppClock
import com.perf.domain.error.ValidationError
import com.perf.domain.model.Settings
import com.perf.domain.model.SprintWindow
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

