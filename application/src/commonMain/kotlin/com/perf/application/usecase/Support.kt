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

// A site typed without scheme becomes https; trailing slashes go.
internal fun normaliseServer(raw: String): String {
    val trimmed = raw.trim().trimEnd('/')
    return if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) trimmed else "https://$trimmed"
}

// How far back a sync looks: the last eight sprints plus the current one.
internal fun syncWindow(settings: Settings, today: LocalDate): Either<ValidationError, SprintWindow> =
    SprintWindow.of(today.minus(settings.metrics.sprintLengthDays * 9, DateTimeUnit.DAY), today)

internal fun AppClock.todayWindow(settings: Settings) = syncWindow(settings, today())

