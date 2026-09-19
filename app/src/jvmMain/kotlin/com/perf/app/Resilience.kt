package com.perf.app

import arrow.core.Either
import arrow.resilience.Schedule
import arrow.resilience.retryEither
import com.perf.domain.error.IssueTrackerError
import com.perf.domain.error.SourceControlError
import com.perf.domain.model.BoardId
import com.perf.domain.model.Contribution
import com.perf.domain.model.JiraBoard
import com.perf.domain.model.JiraProject
import com.perf.domain.model.SourceIdentity
import com.perf.domain.model.SourceSystem
import com.perf.domain.model.Sprint
import com.perf.domain.model.SprintWindow
import com.perf.domain.model.Ticket
import com.perf.domain.port.IssueTrackerPort
import com.perf.domain.port.SourceControlPort
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds

// Retries live only here, as port decorators: exponential backoff, three attempts, and only for
// failures that can go away on their own (network, rate limit). Never at a call site.
private const val ATTEMPTS = 3L
private val BASE = 300.milliseconds

private fun <E> retryTransient(isTransient: (E) -> Boolean): Schedule<E, Pair<Duration, Long>> =
    (Schedule.exponential<E>(BASE) and Schedule.recurs<E>(ATTEMPTS)).doWhile { error, _ -> isTransient(error) }

class ResilientSourceControl(private val delegate: SourceControlPort) : SourceControlPort {
    override val source: SourceSystem get() = delegate.source
    private val schedule = retryTransient<SourceControlError> { it is SourceControlError.Network || it is SourceControlError.RateLimited }

    override suspend fun whoAmI(): Either<SourceControlError, SourceIdentity> = schedule.retryEither { delegate.whoAmI() }
    override suspend fun mergeRequests(me: SourceIdentity, window: SprintWindow): Either<SourceControlError, List<Contribution.MergeRequest>> = schedule.retryEither { delegate.mergeRequests(me, window) }
    override suspend fun commits(me: SourceIdentity, window: SprintWindow): Either<SourceControlError, List<Contribution.Commit>> = schedule.retryEither { delegate.commits(me, window) }
    override suspend fun reviews(me: SourceIdentity, window: SprintWindow): Either<SourceControlError, List<Contribution.Review>> = schedule.retryEither { delegate.reviews(me, window) }
}

class ResilientIssueTracker(private val delegate: IssueTrackerPort) : IssueTrackerPort {
    private val schedule = retryTransient<IssueTrackerError> { it is IssueTrackerError.Network || it is IssueTrackerError.RateLimited }

    override suspend fun whoAmI(): Either<IssueTrackerError, SourceIdentity> = schedule.retryEither { delegate.whoAmI() }
    override suspend fun sprints(board: BoardId): Either<IssueTrackerError, List<Sprint>> = schedule.retryEither { delegate.sprints(board) }
    override suspend fun tickets(me: SourceIdentity, window: SprintWindow): Either<IssueTrackerError, List<Ticket>> = schedule.retryEither { delegate.tickets(me, window) }
    override suspend fun boards(project: String?): Either<IssueTrackerError, List<JiraBoard>> = schedule.retryEither { delegate.boards(project) }
    override suspend fun projects(): Either<IssueTrackerError, List<JiraProject>> = schedule.retryEither { delegate.projects() }
}
