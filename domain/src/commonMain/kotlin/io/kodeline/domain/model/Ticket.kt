package io.kodeline.domain.model

import arrow.core.Either
import arrow.core.raise.either
import arrow.core.raise.ensure
import io.kodeline.domain.error.ValidationError
import kotlin.time.Instant

fun Iterable<Ticket>.points(countUnpointedAsOne: Boolean): StoryPoints = map { it.points(countUnpointedAsOne) }.sum()

@ConsistentCopyVisibility
data class Ticket private constructor(
    val key: TicketKey,
    val summary: String,
    val type: TicketType,
    val status: TicketStatus,
    val storyPoints: StoryPoints?,
    val sprintId: SprintId?,
    // null when nobody is assigned (a ticket I only reported or commented on).
    val assignee: DeveloperId?,
    val createdAt: Instant,
    val startedAt: Instant?,
    val doneAt: Instant?,
    // My part in it; the metrics that mean "my tickets" take only the ones assigned to me.
    val roles: Set<TicketRole>,
    // Everyone's comments, oldest first, and the tickets it is linked to in the tracker.
    val comments: List<TicketComment>,
    val links: List<TicketLink>,
) {
    val isDone: Boolean get() = status == TicketStatus.Done
    val isMine: Boolean get() = TicketRole.Assignee in roles

    // Only once Done. Tickets that went straight to Done count from createdAt (estimated).
    val cycleTime: CycleTime? get() = doneAt?.let { CycleTime(it - (startedAt ?: createdAt)) }
    val cycleTimeEstimated: Boolean get() = isDone && startedAt == null

    fun start(at: Instant): Either<ValidationError, Ticket> = either {
        ensure(status == TicketStatus.ToDo) { ValidationError.InvalidTransition(status.name, TicketStatus.InProgress.name) }
        copy(status = TicketStatus.InProgress, startedAt = at)
    }

    fun sendToReview(): Either<ValidationError, Ticket> = either {
        ensure(status == TicketStatus.InProgress) { ValidationError.InvalidTransition(status.name, TicketStatus.InReview.name) }
        copy(status = TicketStatus.InReview)
    }

    fun markDone(at: Instant): Either<ValidationError, Ticket> = either {
        ensure(status != TicketStatus.Done) { ValidationError.InvalidTransition(status.name, TicketStatus.Done.name) }
        ensure(at >= (startedAt ?: createdAt)) { ValidationError.Inconsistent("done before it started") }
        copy(status = TicketStatus.Done, doneAt = at)
    }

    fun assignToSprint(sprintId: SprintId?): Ticket = copy(sprintId = sprintId)

    // What the ticket weighs in a sprint: its points, or one for an unestimated ticket when the
    // "count unpointed as one" setting is on.
    fun points(countUnpointedAsOne: Boolean): StoryPoints = storyPoints ?: if (countUnpointedAsOne) StoryPoints.One else StoryPoints.Zero

    fun estimate(points: StoryPoints?): Ticket = copy(storyPoints = points)

    companion object {
        fun of(
            key: TicketKey,
            summary: String,
            type: TicketType,
            status: TicketStatus,
            assignee: DeveloperId?,
            createdAt: Instant,
            storyPoints: StoryPoints? = null,
            sprintId: SprintId? = null,
            startedAt: Instant? = null,
            doneAt: Instant? = null,
            roles: Set<TicketRole> = setOf(TicketRole.Assignee),
            comments: List<TicketComment> = emptyList(),
            links: List<TicketLink> = emptyList(),
        ): Either<ValidationError, Ticket> = either {
            val inFlight = status == TicketStatus.InProgress || status == TicketStatus.InReview
            ensure(!inFlight || startedAt != null) { ValidationError.Inconsistent("startedAt is required from InProgress onwards") }
            ensure((status == TicketStatus.Done) == (doneAt != null)) { ValidationError.Inconsistent("doneAt is required exactly when the ticket is Done") }
            ensure(startedAt == null || startedAt >= createdAt) { ValidationError.Inconsistent("started before it was created") }
            ensure(doneAt == null || doneAt >= (startedAt ?: createdAt)) { ValidationError.Inconsistent("done before it started") }
            Ticket(key, summary, type, status, storyPoints, sprintId, assignee, createdAt, startedAt, doneAt, roles, comments.sortedBy { it.createdAt }, links)
        }
    }
}

// A comment by anyone; the excerpt is its plain text, cut short.
data class TicketComment(val id: CommentId, val author: String, val createdAt: Instant, val excerpt: String)

// Another ticket this one is linked to, with the link read from this side ("blocks", "relates to").
data class TicketLink(val key: TicketKey, val relation: String, val summary: String)
