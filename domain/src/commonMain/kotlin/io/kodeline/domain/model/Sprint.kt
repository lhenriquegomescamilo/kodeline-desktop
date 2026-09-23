package io.kodeline.domain.model

import arrow.core.Either
import arrow.core.raise.either
import arrow.core.raise.ensure
import io.kodeline.domain.error.ValidationError

data class Sprint(
    val id: SprintId,
    val name: String,
    val window: SprintWindow,
    val committed: StoryPoints = StoryPoints.Zero,
    // Running total while Planned/Active; definitive once Closed.
    val delivered: StoryPoints = StoryPoints.Zero,
    val ticketKeys: Set<TicketKey> = emptySet(),
    val state: SprintState = SprintState.Planned,
) {
    val isClosed: Boolean get() = state == SprintState.Closed

    // null when nothing was committed: such sprints are excluded from aggregates.
    val predictability: Double? get() = if (committed.value == 0) null else delivered.value.toDouble() / committed.value

    fun activate(): Either<ValidationError, Sprint> = either {
        ensure(state == SprintState.Planned) { ValidationError.InvalidTransition(state.name, SprintState.Active.name) }
        copy(state = SprintState.Active)
    }

    fun close(delivered: StoryPoints): Either<ValidationError, Sprint> = either {
        ensure(state == SprintState.Active) { ValidationError.InvalidTransition(state.name, SprintState.Closed.name) }
        copy(state = SprintState.Closed, delivered = delivered)
    }

    fun commit(points: StoryPoints, tickets: Set<TicketKey>): Either<ValidationError, Sprint> = either {
        ensure(state != SprintState.Closed) { ValidationError.InvalidTransition(state.name, "committed") }
        copy(committed = points, ticketKeys = ticketKeys + tickets)
    }

    // The same sprint seen through one person's tickets: their points committed and delivered.
    fun scored(committed: StoryPoints, delivered: StoryPoints): Sprint = copy(committed = committed, delivered = delivered)

    fun record(deliveredSoFar: StoryPoints): Either<ValidationError, Sprint> = either {
        ensure(state != SprintState.Closed) { ValidationError.InvalidTransition(state.name, "recorded") }
        copy(delivered = deliveredSoFar)
    }
}

// Sprints of one board never overlap; reported as pairs so the caller can say which.
fun List<Sprint>.overlappingPairs(): List<Pair<Sprint, Sprint>> {
    val sorted = sortedBy { it.window.start }
    return sorted.indices.flatMap { i ->
        (i + 1..<sorted.size).mapNotNull { j ->
            (sorted[i] to sorted[j]).takeIf { (a, b) -> a.window.overlaps(b.window) }
        }
    }
}
