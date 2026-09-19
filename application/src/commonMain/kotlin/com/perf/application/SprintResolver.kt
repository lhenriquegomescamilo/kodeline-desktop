package com.perf.application

import arrow.core.Either
import arrow.core.raise.either
import com.perf.application.readmodel.SprintOption
import com.perf.domain.error.DomainError
import com.perf.domain.model.Sprint
import com.perf.domain.model.SprintId
import com.perf.domain.model.SprintState
import com.perf.domain.model.SprintWindow
import com.perf.domain.port.SettingsRepository
import com.perf.domain.port.SprintRepository
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.minus

fun Sprint.toOption() = SprintOption(id, name, window, state)

// The sprint a screen shows: the requested one, else the active one, else the latest known, else
// the current period (sprint length from settings, ending today) while no issue tracker has
// synced any sprint yet.
class SprintResolver(
    private val sprints: SprintRepository,
    private val settingsRepository: SettingsRepository,
    private val clock: AppClock,
) {
    suspend fun resolve(sprintId: SprintId?): Either<DomainError, Sprint> = either {
        sprintId?.let { sprints.find(it).bind() } ?: sprints.active().bind() ?: sprints.all().bind().lastOrNull() ?: currentPeriod().bind()
    }

    suspend fun options(): Either<DomainError, List<SprintOption>> = either {
        val known = sprints.all().bind()
        if (known.isEmpty()) listOf(currentPeriod().bind().toOption()) else known.sortedByDescending { it.window.start }.map { it.toOption() }
    }

    private suspend fun currentPeriod(): Either<DomainError, Sprint> = either {
        val length = settingsRepository.load().bind().metrics.sprintLengthDays.coerceAtLeast(2)
        val today = clock.today()
        val window = SprintWindow.of(today.minus(length - 1, DateTimeUnit.DAY), today).bind()
        Sprint(SprintId(CURRENT_PERIOD_ID), CURRENT_PERIOD_NAME, window, state = SprintState.Active)
    }

    companion object {
        const val CURRENT_PERIOD_ID = "period:current"
        const val CURRENT_PERIOD_NAME = "Período atual"
    }
}
