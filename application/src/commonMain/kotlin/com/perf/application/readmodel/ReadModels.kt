package com.perf.application.readmodel

import com.perf.domain.error.SystemError
import com.perf.domain.model.CliAuth
import com.perf.domain.model.CliInstaller
import com.perf.domain.model.CliTool
import com.perf.domain.model.CliToolName
import com.perf.domain.model.CodeComment
import com.perf.domain.model.ContributionId
import com.perf.domain.model.ContributionKind
import com.perf.domain.model.CycleTime
import com.perf.domain.model.CycleTimeReport
import com.perf.domain.model.DeveloperId
import com.perf.domain.model.JiraBoard
import com.perf.domain.model.JiraProject
import com.perf.domain.model.MergeRequestRef
import com.perf.domain.model.MergeRequestState
import com.perf.domain.model.RepositoryRef
import com.perf.domain.model.ReviewMetrics
import com.perf.domain.model.ReviewOutcome
import com.perf.domain.model.Settings
import com.perf.domain.model.SourceIdentity
import com.perf.domain.model.SourceSystem
import com.perf.domain.model.SprintId
import com.perf.domain.model.SprintScorecard
import com.perf.domain.model.SprintState
import com.perf.domain.model.SprintWindow
import com.perf.domain.model.SyncLogEntry
import com.perf.domain.model.SyncOutcome
import com.perf.domain.model.TicketKey
import com.perf.domain.model.TicketRole
import com.perf.domain.model.TicketStatus
import com.perf.domain.model.TicketType
import com.perf.domain.model.VelocityReport
import kotlin.time.Duration
import kotlin.time.Instant

// Flat DTOs computed from the domain. The UI never touches entities or adapters.

// url: the sprint in Jira, when it came from there.
data class SprintOption(val id: SprintId, val name: String, val window: SprintWindow, val state: SprintState, val url: String? = null)

enum class ActivityKind { Commit, MergeRequest, Review, Ticket }

data class ActivityRow(val kind: ActivityKind, val title: String, val source: SourceSystem, val context: String, val occurredAt: Instant, val url: String? = null)

// One of my commits in the period, with where to find it.
data class CommitRow(val sha: String, val message: String, val branch: String, val occurredAt: Instant, val url: String?)

data class PerformanceOverview(
    // Oldest first; more than one when the user filtered by several sprints.
    val sprints: List<SprintOption>,
    val scorecard: SprintScorecard?,
    val velocity: VelocityReport,
    val recentActivity: List<ActivityRow>,
    val lastSync: Map<SourceSystem, SyncLogEntry>,
    val configured: Boolean,
    // My commits behind the scorecard's per-repository counts, newest first.
    val commitsByRepository: Map<RepositoryRef, List<CommitRow>> = emptyMap(),
    // Where each sprint of the velocity series lives in Jira.
    val sprintLinks: Map<SprintId, String> = emptyMap(),
)

enum class ContributionStateFilter { Merged, Open, Reviews }

data class ContributionRow(
    val id: ContributionId,
    val kind: ContributionKind,
    val title: String,
    val reference: String,
    val repository: String,
    val source: SourceSystem,
    val state: MergeRequestState?,
    val commits: Int?,
    val linesAdded: Int?,
    val linesRemoved: Int?,
    val linkedTicket: TicketKey?,
    val occurredAt: Instant,
    val url: String?,
    // Merge requests only: files touched, comments by anyone and where the linked ticket lives.
    val filesChanged: Int? = null,
    val comments: Int? = null,
    val ticketUrl: String? = null,
)

data class ContributionKpis(
    val merged: Int,
    val medianTimeToMerge: Duration?,
    val linesAdded: Int,
    val linesRemoved: Int,
    val reviewsGiven: Int,
    val averageFirstResponse: Duration?,
)

// One card per repository I worked in, most rows first; rows newest first.
data class RepositoryGroup(val repository: String, val source: SourceSystem, val rows: List<ContributionRow>) {
    val name: String get() = repository.substringAfterLast('/')
}

// One of my merged merge requests and how long it stayed open.
data class MergeDuration(val reference: String, val title: String, val repository: String, val openedAt: Instant, val mergedAt: Instant, val url: String?) {
    val duration: Duration get() = mergedAt - openedAt
}

// timeToMerge: my merged MRs / PRs of the selection, in merge order, whatever the filters.
data class ContributionsView(val groups: List<RepositoryGroup>, val kpis: ContributionKpis, val timeToMerge: List<MergeDuration> = emptyList()) {
    val total: Int get() = groups.sumOf { it.rows.size }
}

data class StatusTile(val status: TicketStatus, val count: Int, val points: Int)

// A merge request linked to a ticket (by key in its title or branch).
data class LinkedMergeRequest(val reference: String, val title: String, val state: MergeRequestState, val source: SourceSystem, val url: String?, val filesChanged: Int = 0, val commentsCount: Int = 0,
    // The comments and file paths behind the counts, as far as the source listed them.
    val comments: List<CodeComment> = emptyList(),
    val files: List<String> = emptyList(),
)

// A comment on a ticket, linking to it in Jira; a ticket this one is linked to, with the link's wording.
data class TicketCommentRow(val author: String, val createdAt: Instant, val excerpt: String, val url: String?)

data class RelatedTicket(val key: TicketKey, val relation: String, val summary: String, val url: String?)

data class TicketRow(
    val key: TicketKey,
    val summary: String,
    val type: TicketType,
    val status: TicketStatus,
    val points: Int?,
    val cycleTime: CycleTime?,
    val estimated: Boolean,
    val url: String? = null,
    val mergeRequests: List<LinkedMergeRequest> = emptyList(),
    val comments: List<TicketCommentRow> = emptyList(),
    val related: List<RelatedTicket> = emptyList(),
) {
    val filesChanged: Int get() = mergeRequests.sumOf { it.filesChanged }
    val mergeRequestComments: Int get() = mergeRequests.sumOf { it.commentsCount }
}

// tiles, rows, cycleTime and the by-type maps cover the tickets assigned to me; byRole lists,
// per role, every ticket of the selected sprints I take part in (assigned, reported, commented).
data class TicketsView(
    val tiles: List<StatusTile>,
    val rows: List<TicketRow>,
    val cycleTime: CycleTimeReport,
    val pointsByType: Map<TicketType, Int>,
    val ticketsByType: Map<TicketType, Int> = emptyMap(),
    val byRole: Map<TicketRole, List<TicketRow>> = emptyMap(),
)

// reviewsGiven / reviewDays: my code reviews inside the sprint and on how many distinct days,
// the proxy for the time the sprint took in reviewing.
data class VelocityRow(
    val sprint: SprintOption,
    val committed: Int,
    val delivered: Int,
    val tickets: Int,
    val mergeRequestsMerged: Int,
    val predictability: Double?,
    val reviewsGiven: Int = 0,
    val reviewDays: Int = 0,
    // My tickets in the sprint, behind the "tickets" and "delivered" counts.
    val ticketRows: List<TicketRow> = emptyList(),
) {
    val reviewShare: Double get() = reviewDays.toDouble() / sprint.window.lengthInDays
    val deliveredRows: List<TicketRow> get() = ticketRows.filter { it.status == TicketStatus.Done }
}

// reviewCorrelation: Pearson's r between the share of days spent reviewing and the points
// delivered, over the rows; null with fewer than three sprints or without variation.
data class VelocityHistory(val report: VelocityReport, val rows: List<VelocityRow>, val reviewCorrelation: Double? = null, val sprintLinks: Map<SprintId, String> = emptyMap())

data class ReviewRow(
    val mergeRequest: MergeRequestRef,
    val title: String?,
    val counterpart: DeveloperId,
    val outcome: ReviewOutcome,
    val comments: Int,
    val firstResponse: Duration,
    val submittedAt: Instant,
    val url: String? = null,
)

// Reviews grouped by the project (repository) they happened in, busiest first.
data class ReviewGroup(val repository: RepositoryRef, val rows: List<ReviewRow>)

fun List<ReviewRow>.byRepository(): List<ReviewGroup> =
    groupBy { it.mergeRequest.repository }.map { (repository, rows) -> ReviewGroup(repository, rows) }
        .sortedWith(compareByDescending<ReviewGroup> { it.rows.size }.thenBy { it.repository.fullName })

// Reviews I gave inside one sprint's window.
data class SprintReviews(val sprint: SprintOption, val count: Int)

data class ReviewMetricsView(
    val metrics: ReviewMetrics,
    val given: List<ReviewRow>,
    val received: List<ReviewRow>,
    val firstResponseTarget: Duration,
    // Oldest first: the selected sprints, or the last eight up to the selected one.
    val reviewsPerSprint: List<SprintReviews> = emptyList(),
)

enum class CliState { NotFound, DetectedInUse, DetectedNotChosen }

data class CliDetection(
    val tool: CliToolName,
    val installed: CliTool?,
    val auth: CliAuth?,
    val inUse: Boolean,
    val error: SystemError?,
    // Present only when the tool is missing and the machine can install it for us.
    val installer: CliInstaller? = null,
) {
    val state: CliState get() = when {
        installed == null -> CliState.NotFound
        inUse -> CliState.DetectedInUse
        else -> CliState.DetectedNotChosen
    }
}

data class IntegrationStatus(
    val settings: Settings,
    val identities: Map<SourceSystem, SourceIdentity>,
    val lastSync: Map<SourceSystem, SyncLogEntry>,
    val cli: List<CliDetection>,
    // Sources with a token in the keychain; the token itself never leaves the store.
    val storedTokens: Set<SourceSystem> = emptySet(),
)

// Jira boards grouped by project ("space"), for the picker tree.
data class JiraProjectNode(val project: JiraProject, val boards: List<JiraBoard>)

data class JiraBoardTree(val projects: List<JiraProjectNode>, val unassigned: List<JiraBoard>) {
    val boardCount: Int get() = projects.sumOf { it.boards.size } + unassigned.size
    val allBoards: List<JiraBoard> get() = projects.flatMap { it.boards } + unassigned
}

data class SyncReport(val outcomes: Map<SourceSystem, SyncOutcome>) {
    val failures: Map<SourceSystem, SyncOutcome.Failed> get() = outcomes.filterValues { it is SyncOutcome.Failed }.mapValues { it.value as SyncOutcome.Failed }
    val allSucceeded: Boolean get() = failures.isEmpty()
}
