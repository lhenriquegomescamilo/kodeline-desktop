package io.kodeline.application.cloud

import io.kodeline.application.readmodel.ActivityKind
import io.kodeline.domain.model.ContributionKind
import io.kodeline.domain.model.MergeRequestState
import io.kodeline.domain.model.ReviewOutcome
import io.kodeline.domain.model.SprintState
import io.kodeline.domain.model.TicketRole
import io.kodeline.domain.model.TicketStatus
import io.kodeline.domain.model.TicketType
import io.kodeline.domain.model.SourceSystem
import kotlinx.serialization.Serializable
import kotlin.time.Instant

// A copy of the server's metrics contract (kodeline-api, adapter/metrics-contract
// MetricsContract.kt): the bodies of the record<Module>Metrics mutations. Keep it identical; the
// SDL test of :infrastructure:kodeline fails when the two drift apart. The enums are the desktop's
// own, whose names are the server's.
//
// Conventions of the wire format:
//  - durations are whole seconds (`…Seconds`), dates ISO `yyyy-MM-dd`, instants ISO-8601 UTC;
//  - maps are lists of entries, so GraphQL can type them;
//  - no computed properties: every property is both an input field and an output field;
//  - only nullable fields are optional. Kotlin defaults do not become GraphQL defaults, so a
//    non-null field with a default would still be required by the schema — send `[]`, not nothing.
// Names carry a `Metrics` prefix (bodies end in `Metrics`) to stay unique in the merged schema.

@Serializable
data class OverviewMetrics(
    val sprints: List<MetricsSprint>,
    val scorecard: MetricsScorecard? = null,
    val velocity: MetricsVelocityReport,
    val recentActivity: List<MetricsActivity>,
    val commitsByRepository: List<MetricsRepositoryCommits>,
)

@Serializable
data class ContributionMetrics(
    val kpis: MetricsContributionKpis,
    val groups: List<MetricsRepositoryGroup>,
    val timeToMerge: List<MetricsMergeDuration>,
)

@Serializable
data class TicketMetrics(
    val tiles: List<MetricsStatusTile>,
    val rows: List<MetricsTicketRow>,
    val cycleTime: MetricsCycleTime,
    val pointsByType: List<MetricsTypeCount>,
    val ticketsByType: List<MetricsTypeCount>,
    val byRole: List<MetricsRoleTickets>,
)

@Serializable
data class VelocityMetrics(
    val report: MetricsVelocityReport,
    val rows: List<MetricsVelocityRow>,
    val reviewCorrelation: Double? = null,
)

@Serializable
data class ReviewMetrics(
    val given: MetricsGivenReviews,
    val received: MetricsReceivedReviews,
    val givenRows: List<MetricsReviewRow>,
    val receivedRows: List<MetricsReviewRow>,
    val firstResponseTargetSeconds: Int,
    val reviewsPerSprint: List<MetricsSprintReviews>,
)

// ── Shared ───────────────────────────────────────────────────────────────────

@Serializable
data class MetricsSprint(val id: String, val name: String, val start: String, val end: String, val state: SprintState, val url: String? = null)

@Serializable
data class MetricsRepository(val source: SourceSystem, val namespace: String, val name: String)

@Serializable
data class MetricsMergeRequestRef(val repository: MetricsRepository, val number: Int)

@Serializable
data class MetricsCodeComment(val id: String, val author: String, val createdAt: Instant, val excerpt: String, val path: String? = null, val url: String? = null)

// ── Overview ─────────────────────────────────────────────────────────────────

@Serializable
data class MetricsScorecard(
    val commits: Int,
    val mergeRequestsMerged: Int,
    val reviewsGiven: Int,
    val ticketsDone: Int,
    val pointsDelivered: Int,
    val averageCycleTimeSeconds: Int? = null,
    val contributionsByRepository: List<MetricsRepositoryContributions>,
    val deltaCommitsVsPreviousSprint: Double? = null,
)

@Serializable
data class MetricsRepositoryContributions(val repository: MetricsRepository, val count: Int, val commits: Int, val mergeRequests: Int)

@Serializable
data class MetricsActivity(val kind: ActivityKind, val title: String, val source: SourceSystem, val context: String, val occurredAt: Instant, val url: String? = null)

@Serializable
data class MetricsCommit(val sha: String, val message: String, val branch: String, val occurredAt: Instant, val url: String? = null)

@Serializable
data class MetricsRepositoryCommits(val repository: MetricsRepository, val commits: List<MetricsCommit>)

// ── Velocity ─────────────────────────────────────────────────────────────────

@Serializable
data class MetricsVelocityPoint(val sprint: MetricsSprint, val committed: Int, val delivered: Int, val predictability: Double? = null)

@Serializable
data class MetricsVelocityReport(val series: List<MetricsVelocityPoint>, val average: Double, val predictability: Double, val trend: Double? = null)

@Serializable
data class MetricsVelocityRow(
    val sprint: MetricsSprint,
    val committed: Int,
    val delivered: Int,
    val tickets: Int,
    val mergeRequestsMerged: Int,
    val predictability: Double? = null,
    val reviewsGiven: Int,
    val reviewDays: Int,
    val ticketRows: List<MetricsTicketRow>,
)

// ── Contributions ────────────────────────────────────────────────────────────

@Serializable
data class MetricsContributionKpis(
    val merged: Int,
    val medianTimeToMergeSeconds: Int? = null,
    val linesAdded: Int,
    val linesRemoved: Int,
    val reviewsGiven: Int,
    val averageFirstResponseSeconds: Int? = null,
)

@Serializable
data class MetricsContributionRow(
    val id: String,
    val kind: ContributionKind,
    val title: String,
    val reference: String,
    val repository: String,
    val source: SourceSystem,
    val state: MergeRequestState? = null,
    val commits: Int? = null,
    val linesAdded: Int? = null,
    val linesRemoved: Int? = null,
    val linkedTicket: String? = null,
    val occurredAt: Instant,
    val url: String? = null,
    val filesChanged: Int? = null,
    val comments: Int? = null,
    val ticketUrl: String? = null,
)

@Serializable
data class MetricsRepositoryGroup(val repository: String, val source: SourceSystem, val rows: List<MetricsContributionRow>)

@Serializable
data class MetricsMergeDuration(val reference: String, val title: String, val repository: String, val openedAt: Instant, val mergedAt: Instant, val url: String? = null)

// ── Tickets ──────────────────────────────────────────────────────────────────

@Serializable
data class MetricsStatusTile(val status: TicketStatus, val count: Int, val points: Int)

@Serializable
data class MetricsTypeCount(val type: TicketType, val count: Int)

@Serializable
data class MetricsTypeDuration(val type: TicketType, val seconds: Int)

@Serializable
data class MetricsCycleTime(val ticketsDone: Int, val averageSeconds: Int? = null, val medianByType: List<MetricsTypeDuration>)

@Serializable
data class MetricsLinkedMergeRequest(
    val reference: String,
    val title: String,
    val state: MergeRequestState,
    val source: SourceSystem,
    val url: String? = null,
    val filesChanged: Int,
    val commentsCount: Int,
    val comments: List<MetricsCodeComment>,
    val files: List<String>,
)

@Serializable
data class MetricsTicketComment(val author: String, val createdAt: Instant, val excerpt: String, val url: String? = null)

@Serializable
data class MetricsRelatedTicket(val key: String, val relation: String, val summary: String, val url: String? = null)

@Serializable
data class MetricsTicketRow(
    val key: String,
    val summary: String,
    val type: TicketType,
    val status: TicketStatus,
    val points: Int? = null,
    val cycleTimeSeconds: Int? = null,
    val estimated: Boolean,
    val url: String? = null,
    val mergeRequests: List<MetricsLinkedMergeRequest>,
    val comments: List<MetricsTicketComment>,
    val related: List<MetricsRelatedTicket>,
)

@Serializable
data class MetricsRoleTickets(val role: TicketRole, val rows: List<MetricsTicketRow>)

// ── Reviews ──────────────────────────────────────────────────────────────────

@Serializable
data class MetricsSprintCount(val sprintId: String, val count: Int)

@Serializable
data class MetricsGivenReviews(
    val reviewsGiven: Int,
    val medianFirstResponseSeconds: Int? = null,
    val commentsPerReview: Double,
    val approved: Int,
    val changesRequested: Int,
    val reviewsPerSprint: List<MetricsSprintCount>,
)

@Serializable
data class MetricsReceivedReviews(
    val mergeRequests: Int,
    val commentsReceived: Int,
    val medianTimeToFirstReviewSeconds: Int? = null,
    val approvedFirstTime: Int,
    val distinctReviewers: Int,
    val averageIterations: Double? = null,
)

@Serializable
data class MetricsReviewRow(
    val mergeRequest: MetricsMergeRequestRef,
    val title: String? = null,
    val counterpart: String,
    val outcome: ReviewOutcome,
    val comments: Int,
    val firstResponseSeconds: Int,
    val submittedAt: Instant,
    val url: String? = null,
)

@Serializable
data class MetricsSprintReviews(val sprint: MetricsSprint, val count: Int)
