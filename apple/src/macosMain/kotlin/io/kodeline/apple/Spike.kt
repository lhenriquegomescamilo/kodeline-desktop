package io.kodeline.apple

import arrow.core.getOrElse
import io.kodeline.application.AppClock
import io.kodeline.application.SprintResolver
import io.kodeline.application.usecase.GetPerformanceOverview
import io.kodeline.application.usecase.ListSprints
import io.kodeline.domain.dsl.FixtureTime
import io.kodeline.domain.dsl.commit
import io.kodeline.domain.dsl.developer
import io.kodeline.domain.dsl.mergeRequest
import io.kodeline.domain.dsl.review
import io.kodeline.domain.dsl.sprint
import io.kodeline.domain.dsl.ticket
import io.kodeline.domain.port.memory.InMemoryContributionRepository
import io.kodeline.domain.port.memory.InMemoryDeveloperRepository
import io.kodeline.domain.port.memory.InMemorySettingsRepository
import io.kodeline.domain.port.memory.InMemorySprintRepository
import io.kodeline.domain.port.memory.InMemorySyncLogRepository
import io.kodeline.domain.port.memory.InMemoryTicketRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.datetime.TimeZone

// Fase 0 (prova): os casos de uso reais sobre repositórios em memória, com os dados dos builders,
// para a app SwiftUI provar a interop (suspend → async, StateFlow → AsyncSequence, sealed → enum)
// e medir arranque, memória e tamanho. Sai quando o AppleGraph da Fase 3 o substituir.
class SpikeGraph {
    private val clock = AppClock({ FixtureTime.at(2026, 9, 10, 12) }, TimeZone.UTC)
    private val settings = InMemorySettingsRepository()
    private val developers = InMemoryDeveloperRepository()
    private val contributions = InMemoryContributionRepository()
    private val tickets = InMemoryTicketRepository()
    private val sprints = InMemorySprintRepository()
    private val resolver = SprintResolver(sprints, settings, clock)
    private val listSprints = ListSprints(resolver)
    private val overview = GetPerformanceOverview(sprints, resolver, contributions, tickets, developers, InMemorySyncLogRepository(), settings, clock)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    private val _state = MutableStateFlow<SpikeState>(SpikeState.Loading)
    val state: StateFlow<SpikeState> = _state.asStateFlow()

    fun start() {
        scope.launch {
            seed()
            val sprintNames = listSprints().getOrElse { error -> _state.value = SpikeState.Failed(error.message); return@launch }.map { it.name }
            _state.value = overview().fold(
                { SpikeState.Failed(it.message) },
                { view ->
                    val card = view.scorecard
                    SpikeState.Ready(
                        sprints = sprintNames,
                        commits = card?.commits ?: 0,
                        merged = card?.mergeRequestsMerged ?: 0,
                        reviews = card?.reviewsGiven ?: 0,
                        tickets = card?.ticketsDone ?: 0,
                        points = card?.pointsDelivered?.value ?: 0,
                        velocity = view.velocity.series.map { it.delivered.value },
                    )
                },
            )
        }
    }

    private suspend fun seed() {
        developers.save(developer { github("me", externalId = "77"); jira("acc-1", login = "luis@example.com") })
        sprints.upsertAll(
            listOf(
                sprint { id = "S23"; name = "Sprint 23"; starts(2026, 8, 18); committed(8); delivered(8); closed() },
                sprint { id = "S24"; name = "Sprint 24"; starts(2026, 9, 1); committed(8); active() },
            ),
        )
        tickets.upsertAll(
            listOf(
                ticket { key("PT-1"); sprint("S24"); points(5); created(2026, 9, 1); started(); done(); comment(); linkedTo("PT-2") },
                ticket { key("PT-2"); sprint("S24"); points(3); bug(); created(2026, 9, 2); started(); inReview() },
                ticket { key("PT-3"); sprint("S23"); points(8); task(); created(2026, 8, 18); started(); done() },
            ),
        )
        val mine = mergeRequest { number = 311; title = "PT-1 Retry payments"; opened(2026, 9, 2); merged(); lines(120, 30); linked("PT-1") }
        val theirs = mergeRequest { number = 305; author = "alice"; opened(2026, 9, 5); merged() }
        contributions.upsertAll(
            listOf(mine, theirs, commit { on(2026, 9, 3); lines(10, 2) }, review { of(theirs); changesRequested(); comments = 2; submitted() }),
        )
    }
}

sealed interface SpikeState {
    data object Loading : SpikeState
    data class Ready(
        val sprints: List<String>,
        val commits: Int,
        val merged: Int,
        val reviews: Int,
        val tickets: Int,
        val points: Int,
        val velocity: List<Int>,
    ) : SpikeState
    data class Failed(val message: String) : SpikeState
}
