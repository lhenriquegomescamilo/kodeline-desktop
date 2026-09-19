package com.perf.application.usecase

import arrow.core.Either
import arrow.core.raise.either
import com.perf.application.AppClock
import com.perf.application.readmodel.SprintOption
import com.perf.domain.error.PersistenceError
import com.perf.domain.error.ValidationError
import com.perf.domain.model.Settings
import com.perf.domain.model.Sprint
import com.perf.domain.model.SprintId
import com.perf.domain.model.SprintWindow
import com.perf.domain.port.SprintRepository
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.minus

internal const val LOG_ROOT = "com.perf.application"

// The sprint a screen shows: the requested one, else the active one, else the latest known.
internal suspend fun SprintRepository.resolve(sprintId: SprintId?): Either<PersistenceError, Sprint?> = either {
    sprintId?.let { find(it).bind() } ?: active().bind() ?: all().bind().lastOrNull()
}

internal fun Sprint.toOption() = SprintOption(id, name, window, state)

// How far back a sync looks: the last eight sprints plus the current one.
internal fun syncWindow(settings: Settings, today: LocalDate): Either<ValidationError, SprintWindow> =
    SprintWindow.of(today.minus(settings.metrics.sprintLengthDays * 9, DateTimeUnit.DAY), today)

internal fun AppClock.todayWindow(settings: Settings) = syncWindow(settings, today())
