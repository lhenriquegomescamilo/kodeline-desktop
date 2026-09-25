package io.kodeline.application.cloud

import io.kodeline.application.readmodel.ActivityRow
import io.kodeline.application.readmodel.CommitRow
import io.kodeline.application.readmodel.ContributionRow
import io.kodeline.application.readmodel.ContributionsView
import io.kodeline.application.readmodel.LinkedMergeRequest
import io.kodeline.application.readmodel.PerformanceOverview
import io.kodeline.application.readmodel.ReviewMetricsView
import io.kodeline.application.readmodel.ReviewRow
import io.kodeline.application.readmodel.SprintOption
import io.kodeline.application.readmodel.TicketRow
import io.kodeline.application.readmodel.TicketsView
import io.kodeline.application.readmodel.VelocityHistory
import io.kodeline.domain.model.CodeComment
import io.kodeline.domain.model.RepositoryRef
import io.kodeline.domain.model.Sprint
import io.kodeline.domain.model.SprintId
import io.kodeline.domain.model.SprintScorecard
import io.kodeline.domain.model.VelocityReport
import kotlin.time.Duration

// Read model → the server's contract: one body per module, exactly as its screen shows it.
// Durations become whole seconds; ratios that are not finite (no data to divide) are left out, or
// zero where the contract requires a value.

internal fun PerformanceOverview.toContract() = OverviewMetrics(
    sprints = sprints.map { it.toContract() },
    scorecard = scorecard?.toContract(),
    velocity = velocity.toContract(sprintLinks),
    recentActivity = recentActivity.map { it.toContract() },
    commitsByRepository = commitsByRepository.map { (repository, commits) -> MetricsRepositoryCommits(repository.toContract(), commits.map { it.toContract() }) },
)

internal fun ContributionsView.toContract() = ContributionMetrics(
    kpis = with(kpis) {
        MetricsContributionKpis(merged, medianTimeToMerge?.seconds(), linesAdded, linesRemoved, reviewsGiven, averageFirstResponse?.seconds())
    },
    groups = groups.map { group -> MetricsRepositoryGroup(group.repository, group.source, group.rows.map { it.toContract() }) },
    timeToMerge = timeToMerge.map { MetricsMergeDuration(it.reference, it.title, it.repository, it.openedAt, it.mergedAt, it.url) },
)

internal fun TicketsView.toContract() = TicketMetrics(
    tiles = tiles.map { MetricsStatusTile(it.status, it.count, it.points) },
    rows = rows.map { it.toContract() },
    cycleTime = MetricsCycleTime(
        ticketsDone = cycleTime.ticketsDone,
        averageSeconds = cycleTime.average?.duration?.seconds(),
        medianByType = cycleTime.medianByType.map { (type, median) -> MetricsTypeDuration(type, median.duration.seconds()) },
    ),
    pointsByType = pointsByType.map { (type, points) -> MetricsTypeCount(type, points) },
    ticketsByType = ticketsByType.map { (type, count) -> MetricsTypeCount(type, count) },
    byRole = byRole.map { (role, rows) -> MetricsRoleTickets(role, rows.map { it.toContract() }) },
)

internal fun VelocityHistory.toContract() = VelocityMetrics(
    report = report.toContract(sprintLinks),
    rows = rows.map { row ->
        MetricsVelocityRow(
            sprint = row.sprint.toContract(),
            committed = row.committed,
            delivered = row.delivered,
            tickets = row.tickets,
            mergeRequestsMerged = row.mergeRequestsMerged,
            predictability = row.predictability?.finite(),
            reviewsGiven = row.reviewsGiven,
            reviewDays = row.reviewDays,
            ticketRows = row.ticketRows.map { it.toContract() },
        )
    },
    reviewCorrelation = reviewCorrelation?.finite(),
)

internal fun ReviewMetricsView.toContract() = ReviewMetrics(
    given = with(metrics.given) {
        MetricsGivenReviews(
            reviewsGiven = reviewsGiven,
            medianFirstResponseSeconds = medianFirstResponse?.seconds(),
            commentsPerReview = commentsPerReview.finite() ?: 0.0,
            approved = approved,
            changesRequested = changesRequested,
            reviewsPerSprint = reviewsPerSprint.map { (sprint, count) -> MetricsSprintCount(sprint.value, count) },
        )
    },
    received = with(metrics.received) {
        MetricsReceivedReviews(mergeRequests, commentsReceived, medianTimeToFirstReview?.seconds(), approvedFirstTime, distinctReviewers, averageIterations?.finite())
    },
    givenRows = given.map { it.toContract() },
    receivedRows = received.map { it.toContract() },
    firstResponseTargetSeconds = firstResponseTarget.seconds(),
    reviewsPerSprint = reviewsPerSprint.map { MetricsSprintReviews(it.sprint.toContract(), it.count) },
)

private fun SprintOption.toContract() = MetricsSprint(id.value, name, window.start.toString(), window.end.toString(), state, url)

private fun Sprint.toContract(url: String?) = MetricsSprint(id.value, name, window.start.toString(), window.end.toString(), state, url)

private fun RepositoryRef.toContract() = MetricsRepository(source, namespace, name)

private fun SprintScorecard.toContract() = MetricsScorecard(
    commits = commits,
    mergeRequestsMerged = mergeRequestsMerged,
    reviewsGiven = reviewsGiven,
    ticketsDone = ticketsDone,
    pointsDelivered = pointsDelivered.value,
    averageCycleTimeSeconds = averageCycleTime?.duration?.seconds(),
    contributionsByRepository = contributionsByRepository.map { MetricsRepositoryContributions(it.repository.toContract(), it.count, it.commits, it.mergeRequests) },
    deltaCommitsVsPreviousSprint = deltaCommitsVsPreviousSprint?.finite(),
)

private fun VelocityReport.toContract(links: Map<SprintId, String>) = MetricsVelocityReport(
    series = series.map { MetricsVelocityPoint(it.sprint.toContract(links[it.sprint.id]), it.committed.value, it.delivered.value, it.predictability?.finite()) },
    average = average.finite() ?: 0.0,
    predictability = predictability.finite() ?: 0.0,
    trend = trend?.finite(),
)

private fun ActivityRow.toContract() = MetricsActivity(kind, title, source, context, occurredAt, url)

private fun CommitRow.toContract() = MetricsCommit(sha, message, branch, occurredAt, url)

private fun ContributionRow.toContract() = MetricsContributionRow(
    id = id.value,
    kind = kind,
    title = title,
    reference = reference,
    repository = repository,
    source = source,
    state = state,
    commits = commits,
    linesAdded = linesAdded,
    linesRemoved = linesRemoved,
    linkedTicket = linkedTicket?.value,
    occurredAt = occurredAt,
    url = url,
    filesChanged = filesChanged,
    comments = comments,
    ticketUrl = ticketUrl,
)

private fun TicketRow.toContract(): MetricsTicketRow = MetricsTicketRow(
    key = key.value,
    summary = summary,
    type = type,
    status = status,
    points = points,
    cycleTimeSeconds = cycleTime?.duration?.seconds(),
    estimated = estimated,
    url = url,
    mergeRequests = mergeRequests.map { it.toContract() },
    comments = comments.map { MetricsTicketComment(it.author, it.createdAt, it.excerpt, it.url) },
    related = related.map { MetricsRelatedTicket(it.key.value, it.relation, it.summary, it.url) },
)

private fun LinkedMergeRequest.toContract() = MetricsLinkedMergeRequest(
    reference = reference,
    title = title,
    state = state,
    source = source,
    url = url,
    filesChanged = filesChanged,
    commentsCount = commentsCount,
    comments = comments.map { it.toContract() },
    files = files,
)

private fun CodeComment.toContract() = MetricsCodeComment(id.value, author, createdAt, excerpt, path, url)

private fun ReviewRow.toContract() = MetricsReviewRow(
    mergeRequest = MetricsMergeRequestRef(mergeRequest.repository.toContract(), mergeRequest.number),
    title = title,
    counterpart = counterpart.value,
    outcome = outcome,
    comments = comments,
    firstResponseSeconds = firstResponse.seconds(),
    submittedAt = submittedAt,
    url = url,
)

private fun Duration.seconds(): Int = inWholeSeconds.toInt()

private fun Double.finite(): Double? = takeIf { it.isFinite() }
