package io.kodeline.application.usecase

import arrow.core.Either
import arrow.core.raise.Raise
import arrow.core.raise.either
import arrow.core.raise.ensureNotNull
import io.kodeline.application.AppClock
import io.kodeline.application.port.IntegrationPortResolver
import io.kodeline.application.readmodel.SyncReport
import io.kodeline.core.logging.kodelineLogger
import io.kodeline.domain.error.DomainError
import io.kodeline.domain.error.SyncError
import io.kodeline.domain.event.DomainEvent.ContributionEvent.ContributionsRecorded
import io.kodeline.domain.event.DomainEvent.ContributionEvent.MergeRequestLinkedToTicket
import io.kodeline.domain.event.DomainEvent.ContributionEvent.ReviewRecorded
import io.kodeline.domain.event.DomainEvent.SyncEvent.SyncCompleted
import io.kodeline.domain.event.DomainEvent.SyncEvent.SyncFailed
import io.kodeline.domain.event.DomainEvent.SyncEvent.SyncProgressed
import io.kodeline.domain.event.DomainEvent.SyncEvent.SyncStarted
import io.kodeline.domain.model.Contribution
import io.kodeline.domain.model.Developer
import io.kodeline.domain.model.ReviewDirection
import io.kodeline.domain.model.Settings
import io.kodeline.domain.model.SourceIdentity
import io.kodeline.domain.model.SourceSystem
import io.kodeline.domain.model.SprintWindow
import io.kodeline.domain.model.SyncLogEntry
import io.kodeline.domain.model.SyncOutcome
import io.kodeline.domain.model.SyncStage
import io.kodeline.domain.port.ContributionRepository
import io.kodeline.domain.port.DeveloperRepository
import io.kodeline.domain.port.DomainEventBus
import io.kodeline.domain.port.SettingsRepository
import io.kodeline.domain.port.SprintRepository
import io.kodeline.domain.port.SyncLogRepository
import io.kodeline.domain.port.TicketRepository
import io.kodeline.domain.service.ContributionAttribution
import io.kodeline.domain.service.ContributionLinker

// For every enabled source: SyncStarted -> fetch -> link -> store -> SyncCompleted/SyncFailed.
// One source failing never blocks the others.
class SyncContributions(
    private val settingsRepository: SettingsRepository,
    private val developerRepository: DeveloperRepository,
    private val resolver: IntegrationPortResolver,
    private val contributions: ContributionRepository,
    private val tickets: TicketRepository,
    private val sprints: SprintRepository,
    private val syncLog: SyncLogRepository,
    private val bus: DomainEventBus,
    private val clock: AppClock,
) {
    private val log = kodelineLogger("$LOG_ROOT.SyncContributions")

    suspend operator fun invoke(sources: List<SourceSystem>? = null): Either<DomainError, SyncReport> = either {
        val settings = settingsRepository.load().bind()
        val me = developerRepository.me().bind()
        val window = clock.todayWindow(settings).bind()
        val targets = sources ?: settings.enabledSources
        SyncReport(targets.associateWith { source -> syncOne(source, settings, me, window) })
    }

    private suspend fun syncOne(source: SourceSystem, settings: Settings, me: Developer?, window: SprintWindow): SyncOutcome {
        val method = settings.accessMethod(source)
        val startedAt = clock.now()
        bus.publish(SyncStarted(source, method, startedAt))

        val outcome = either {
            ensureNotNull(me) { SyncError.NotConfigured("no developer configured yet") }
            val identity = ensureNotNull(me.identity(source)) { SyncError.NotConfigured("no ${source.name} identity: configure the integration first") }
            when (source) {
                SourceSystem.GitHub, SourceSystem.GitLab -> syncSourceControl(source, method, me, identity, window, settings)
                SourceSystem.Jira -> syncIssueTracker(method, me, identity, window, settings)
            }
        }.fold({ SyncOutcome.Failed(it) }, { it })

        val finishedAt = clock.now()
        syncLog.record(SyncLogEntry(source, method, startedAt, finishedAt, outcome)).onLeft { error ->
            log.warn { what = "sync log not recorded"; where = source.name; why = error.message }
        }
        when (outcome) {
            is SyncOutcome.Completed -> bus.publish(SyncCompleted(source, outcome.contributions, outcome.tickets, outcome.sprints, finishedAt))
            is SyncOutcome.Failed -> bus.publish(SyncFailed(source, outcome.error, finishedAt))
        }
        log.info {
            what = if (outcome is SyncOutcome.Completed) "sync completed" else "sync failed"
            where = source.name
            who = me?.identity(source)?.login
            why = "method ${method.name}, window ${window.start}..${window.end}"
            metadata("outcome" to outcome.toString())
        }
        return outcome
    }

    // Progress is narration, not a write: published as it happens so the UI can show the step.
    private suspend fun progress(source: SourceSystem, stage: SyncStage, count: Int) = bus.publish(SyncProgressed(source, stage, count, clock.now()))

    private suspend fun Raise<SyncError>.syncSourceControl(
        source: SourceSystem,
        method: io.kodeline.domain.model.AccessMethod,
        me: Developer,
        identity: SourceIdentity,
        window: SprintWindow,
        settings: Settings,
    ): SyncOutcome.Completed {
        val port = resolver.sourceControl(source, method)
        val fetchedMergeRequests = port.mergeRequests(identity, window).mapLeft(SyncError::SourceControl).bind()
        progress(source, SyncStage.MergeRequests, fetchedMergeRequests.size)
        val fetchedCommits = port.commits(identity, window).mapLeft(SyncError::SourceControl).bind()
        progress(source, SyncStage.Commits, fetchedCommits.size)
        val fetchedReviews = port.reviews(identity, window).mapLeft(SyncError::SourceControl).bind()
        progress(source, SyncStage.Reviews, fetchedReviews.size)

        val mergeRequests = ContributionAttribution.attribute(fetchedMergeRequests, identity, me.id).filterIsInstance<Contribution.MergeRequest>()
        val linked = if (settings.metrics.linkMergeRequestsByKey) ContributionLinker.link(mergeRequests) else mergeRequests
        val commits = ContributionAttribution.attribute(fetchedCommits, identity, me.id)
        val reviews = ContributionAttribution.attribute(fetchedReviews, identity, me.id).filterIsInstance<Contribution.Review>()
        val all = commits + linked + reviews
        contributions.upsertAll(all).mapLeft(SyncError::Persistence).bind()
        progress(source, SyncStage.Stored, all.size)

        val now = clock.now()
        bus.publish(ContributionsRecorded(all.size, source, now))
        linked.zip(mergeRequests)
            .filter { (after, before) -> before.linkedTicket == null && after.linkedTicket != null }
            .forEach { (after, _) -> bus.publish(MergeRequestLinkedToTicket(after.ref, after.linkedTicket!!, now)) }
        reviews.forEach { review ->
            val direction = if (review.developerId == me.id) ReviewDirection.Given else ReviewDirection.Received
            bus.publish(ReviewRecorded(review.mergeRequest, review.outcome, direction, now))
        }
        return SyncOutcome.Completed(contributions = all.size, tickets = 0, sprints = 0)
    }

    private suspend fun Raise<SyncError>.syncIssueTracker(
        method: io.kodeline.domain.model.AccessMethod,
        me: Developer,
        identity: SourceIdentity,
        window: SprintWindow,
        settings: Settings,
    ): SyncOutcome.Completed {
        val port = resolver.issueTracker(method)
        val board = ensureNotNull(settings.integration(SourceSystem.Jira).boardId) { SyncError.NotConfigured("no Jira board configured") }
        val fetchedSprints = port.sprints(board).mapLeft(SyncError::IssueTracker).bind()
        progress(SourceSystem.Jira, SyncStage.Sprints, fetchedSprints.size)
        val fetchedTickets = port.tickets(identity, window).mapLeft(SyncError::IssueTracker).bind()
        // The adapter marks my roles in each issue; one without any is somebody else's.
        val mine = fetchedTickets.filter { it.roles.isNotEmpty() }
        progress(SourceSystem.Jira, SyncStage.Tickets, mine.size)
        sprints.upsertAll(fetchedSprints).mapLeft(SyncError::Persistence).bind()
        tickets.upsertAll(mine).mapLeft(SyncError::Persistence).bind()
        progress(SourceSystem.Jira, SyncStage.Stored, fetchedSprints.size + mine.size)
        return SyncOutcome.Completed(contributions = 0, tickets = mine.size, sprints = fetchedSprints.size)
    }
}
