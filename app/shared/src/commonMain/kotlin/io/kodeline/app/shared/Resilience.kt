package io.kodeline.app.shared

import arrow.core.Either
import arrow.resilience.Schedule
import arrow.resilience.retryEither
import io.kodeline.domain.error.CloudError
import io.kodeline.domain.error.IssueTrackerError
import io.kodeline.domain.error.SourceControlError
import io.kodeline.domain.model.BoardId
import io.kodeline.domain.model.Contribution
import io.kodeline.domain.model.JiraBoard
import io.kodeline.domain.model.JiraProject
import io.kodeline.domain.model.MetricsCapture
import io.kodeline.domain.model.RemoteSnapshotId
import io.kodeline.domain.model.SourceIdentity
import io.kodeline.domain.model.SourceSystem
import io.kodeline.domain.model.Sprint
import io.kodeline.domain.model.SprintWindow
import io.kodeline.domain.model.Ticket
import io.kodeline.domain.port.IssueTrackerPort
import io.kodeline.domain.port.MetricsUploadPort
import io.kodeline.domain.port.SourceControlPort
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

// Within one sync only: an unreachable or failing server gets the same three tries. Between syncs
// the queue is what retries, with the capture's own idempotency key.
class ResilientMetricsUpload(private val delegate: MetricsUploadPort) : MetricsUploadPort {
    private val schedule = retryTransient<CloudError> { it is CloudError.Offline || it is CloudError.Retryable }

    override suspend fun push(capture: MetricsCapture, accessToken: String): Either<CloudError, RemoteSnapshotId> =
        schedule.retryEither { delegate.push(capture, accessToken) }
}
