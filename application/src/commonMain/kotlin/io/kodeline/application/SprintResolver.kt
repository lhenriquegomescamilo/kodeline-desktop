package io.kodeline.application

import arrow.core.Either
import arrow.core.raise.either
import io.kodeline.application.readmodel.SourceLinks
import io.kodeline.application.readmodel.SprintOption
import io.kodeline.domain.error.DomainError
import io.kodeline.domain.model.Settings
import io.kodeline.domain.model.VelocityPoint
import io.kodeline.domain.model.Sprint
import io.kodeline.domain.model.SprintId
import io.kodeline.domain.model.SprintState
import io.kodeline.domain.model.SprintWindow
import io.kodeline.domain.port.SettingsRepository
import io.kodeline.domain.port.SprintRepository
import kotlin.time.Instant
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.TimeZone
import kotlinx.datetime.minus

// The current-period fallback is not a Jira sprint, so it gets no link.
fun Sprint.toOption(settings: Settings = Settings.Default) =
    SprintOption(id, name, window, state, url = if (id.value == SprintResolver.CURRENT_PERIOD_ID) null else SourceLinks.sprint(id, settings))

// The Jira link of every sprint in a velocity series that has one.
fun List<VelocityPoint>.sprintLinks(settings: Settings): Map<SprintId, String> =
    mapNotNull { point -> point.sprint.toOption(settings).url?.let { point.sprint.id to it } }.toMap()

// The sprints a screen shows, oldest first. A contribution counts when it falls inside any of
// their windows; a ticket when it belongs to any of them. `span` is the one query window that
// covers them all (the repositories take a single window; the gaps are filtered out after).
class SprintSelection(sprints: List<Sprint>, private val settings: Settings = Settings.Default) {
    val sprints: List<Sprint> = sprints.sortedBy { it.window.start }
    val ids: Set<SprintId> = sprints.map { it.id }.toSet()
    val latest: Sprint get() = this.sprints.last()
    val earliest: Sprint get() = this.sprints.first()
    val span: SprintWindow = SprintWindow.of(earliest.window.start, latest.window.end).fold({ latest.window }, { it })
    val isCurrentPeriod: Boolean get() = sprints.size == 1 && latest.id.value == SprintResolver.CURRENT_PERIOD_ID

    fun contains(instant: Instant, timeZone: TimeZone = TimeZone.UTC): Boolean = sprints.any { it.window.contains(instant, timeZone) }
    fun contains(sprintId: SprintId?): Boolean = sprintId != null && sprintId in ids

    val options: List<SprintOption> get() = sprints.map { it.toOption(settings) }
}

// The sprints a screen shows: the requested ones, else the active one, else the latest known,
// else the current period (sprint length from settings, ending today) while no issue tracker
// has synced any sprint yet.
class SprintResolver(
    private val sprints: SprintRepository,
    private val settingsRepository: SettingsRepository,
    private val clock: AppClock,
) {
    suspend fun resolve(sprintIds: Set<SprintId>): Either<DomainError, SprintSelection> = either {
        val requested = sprintIds.mapNotNull { sprints.find(it).bind() }
        SprintSelection(requested.ifEmpty { listOf(default().bind()) }, settingsRepository.load().bind())
    }

    private suspend fun default(): Either<DomainError, Sprint> = either {
        sprints.active().bind() ?: sprints.all().bind().lastOrNull() ?: currentPeriod().bind()
    }

    suspend fun options(): Either<DomainError, List<SprintOption>> = either {
        val known = sprints.all().bind()
        val settings = settingsRepository.load().bind()
        if (known.isEmpty()) listOf(currentPeriod().bind().toOption()) else known.sortedByDescending { it.window.start }.map { it.toOption(settings) }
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
