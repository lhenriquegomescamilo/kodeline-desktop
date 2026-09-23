package io.kodeline.domain.model

import arrow.core.Either
import arrow.core.raise.either
import arrow.core.raise.ensure
import io.kodeline.domain.error.ValidationError
import kotlin.jvm.JvmInline
import kotlin.time.Duration
import kotlin.time.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.daysUntil
import kotlinx.datetime.toLocalDateTime

@JvmInline
value class StoryPoints private constructor(val value: Int) {
    operator fun plus(other: StoryPoints) = StoryPoints(value + other.value)

    companion object {
        val Zero = StoryPoints(0)
        val One = StoryPoints(1)

        fun of(value: Int): Either<ValidationError, StoryPoints> = either {
            ensure(value >= 0) { ValidationError.OutOfRange("storyPoints", value.toString()) }
            StoryPoints(value)
        }
    }
}

fun Iterable<StoryPoints>.sum(): StoryPoints = fold(StoryPoints.Zero) { acc, points -> acc + points }

@JvmInline
value class CycleTime(val duration: Duration) {
    val inDays: Double get() = duration.inWholeMinutes / MINUTES_PER_DAY

    companion object {
        private const val MINUTES_PER_DAY = 24.0 * 60.0
    }
}

@JvmInline
value class TicketKey private constructor(val value: String) {
    companion object {
        private val exact = Regex("^[A-Z][A-Z0-9]+-\\d+$")
        private val anywhere = Regex("[A-Z][A-Z0-9]+-\\d+")
        private val anywhereIgnoringCase = Regex("[A-Z][A-Z0-9]+-\\d+", RegexOption.IGNORE_CASE)

        fun of(value: String): Either<ValidationError, TicketKey> = either {
            ensure(exact.matches(value)) { ValidationError.InvalidFormat("ticketKey", value) }
            TicketKey(value)
        }

        // First key found in free text; case-insensitive search normalises to upper case.
        fun findIn(text: String, ignoreCase: Boolean = false): TicketKey? =
            (if (ignoreCase) anywhereIgnoringCase else anywhere).find(text)?.value?.uppercase()?.let(::TicketKey)
    }
}

@JvmInline
value class CommitSha private constructor(val value: String) {
    val short: String get() = value.take(7)

    companion object {
        private val hex = Regex("^[0-9a-fA-F]{7,40}$")

        fun of(value: String): Either<ValidationError, CommitSha> = either {
            ensure(hex.matches(value)) { ValidationError.InvalidFormat("sha", value) }
            CommitSha(value.lowercase())
        }
    }
}

@ConsistentCopyVisibility
data class LinesChanged private constructor(val added: Int, val removed: Int) {
    val total: Int get() = added + removed
    operator fun plus(other: LinesChanged) = LinesChanged(added + other.added, removed + other.removed)

    companion object {
        val None = LinesChanged(0, 0)

        fun of(added: Int, removed: Int): Either<ValidationError, LinesChanged> = either {
            ensure(added >= 0) { ValidationError.OutOfRange("added", added.toString()) }
            ensure(removed >= 0) { ValidationError.OutOfRange("removed", removed.toString()) }
            LinesChanged(added, removed)
        }
    }
}

fun Iterable<LinesChanged>.sum(): LinesChanged = fold(LinesChanged.None) { acc, lines -> acc + lines }

// Inclusive on both ends: "1–14 set" covers the whole 14th.
@ConsistentCopyVisibility
data class SprintWindow private constructor(val start: LocalDate, val end: LocalDate) {
    val lengthInDays: Int get() = start.daysUntil(end) + 1

    fun contains(date: LocalDate): Boolean = date in start..end

    fun contains(instant: Instant, timeZone: TimeZone = TimeZone.UTC): Boolean =
        contains(instant.toLocalDateTime(timeZone).date)

    fun overlaps(other: SprintWindow): Boolean = start <= other.end && other.start <= end

    companion object {
        fun of(start: LocalDate, end: LocalDate): Either<ValidationError, SprintWindow> = either {
            ensure(start < end) { ValidationError.Inconsistent("sprint window must start before it ends: $start..$end") }
            SprintWindow(start, end)
        }
    }
}

enum class SprintState { Planned, Active, Closed }
enum class MergeRequestState { Open, Merged, Closed }
enum class ReviewOutcome { Approved, ChangesRequested, Commented }
enum class ReviewDirection { Given, Received }
enum class TicketType { Story, Task, Bug }
enum class TicketStatus { ToDo, InProgress, InReview, Done }
// How I take part in a ticket: assigned to me, reported by me, or commented by me.
enum class TicketRole { Assignee, Reporter, Commenter }
enum class ContributionKind { Commit, MergeRequest, Review }
