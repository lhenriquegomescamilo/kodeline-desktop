package io.kodeline.domain.dsl

import io.kodeline.domain.model.AppVersion
import io.kodeline.domain.model.AvailableUpdate
import io.kodeline.domain.model.CloudAccount
import io.kodeline.domain.model.CloudAccountId
import io.kodeline.domain.model.DownloadLink
import io.kodeline.domain.model.CodeComment
import io.kodeline.domain.model.CommentId
import io.kodeline.domain.model.CommitSha
import io.kodeline.domain.model.Contribution
import io.kodeline.domain.model.Developer
import io.kodeline.domain.model.DeveloperId
import io.kodeline.domain.model.LinesChanged
import io.kodeline.domain.model.IdempotencyKey
import io.kodeline.domain.model.MergeRequestRef
import io.kodeline.domain.model.MergeRequestState
import io.kodeline.domain.model.MetricsCapture
import io.kodeline.domain.model.MetricsModule
import io.kodeline.domain.model.RepositoryRef
import io.kodeline.domain.model.ReviewOutcome
import io.kodeline.domain.model.SourceIdentity
import io.kodeline.domain.model.SourceSystem
import io.kodeline.domain.model.Sprint
import io.kodeline.domain.model.SprintId
import io.kodeline.domain.model.SprintState
import io.kodeline.domain.model.SprintWindow
import io.kodeline.domain.model.StoryPoints
import io.kodeline.domain.model.Ticket
import io.kodeline.domain.model.TicketComment
import io.kodeline.domain.model.TicketKey
import io.kodeline.domain.model.TicketLink
import io.kodeline.domain.model.TicketRole
import io.kodeline.domain.model.TicketStatus
import io.kodeline.domain.model.TicketType
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Instant
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus

fun developer(block: DeveloperBuilder.() -> Unit = {}): Developer = DeveloperBuilder().apply(block).build()
fun sprint(block: SprintBuilder.() -> Unit = {}): Sprint = SprintBuilder().apply(block).build()
fun commit(block: CommitBuilder.() -> Unit = {}): Contribution.Commit = CommitBuilder().apply(block).build()
fun mergeRequest(block: MergeRequestBuilder.() -> Unit = {}): Contribution.MergeRequest = MergeRequestBuilder().apply(block).build()
fun review(block: ReviewBuilder.() -> Unit = {}): Contribution.Review = ReviewBuilder().apply(block).build()
fun cloudAccount(block: CloudAccountBuilder.() -> Unit = {}): CloudAccount = CloudAccountBuilder().apply(block).build()
fun metricsCapture(block: MetricsCaptureBuilder.() -> Unit = {}): MetricsCapture = MetricsCaptureBuilder().apply(block).build()
fun ticket(block: TicketBuilder.() -> Unit = {}): Ticket = TicketBuilder().apply(block).build()
fun availableUpdate(block: AvailableUpdateBuilder.() -> Unit = {}): AvailableUpdate = AvailableUpdateBuilder().apply(block).build()

fun repository(source: SourceSystem = SourceSystem.GitLab, namespace: String = "kodeline", name: String = "payments"): RepositoryRef =
    RepositoryRef(source, namespace, name)

fun ticketKey(value: String): TicketKey = TicketKey.of(value).orFail()
fun storyPoints(value: Int): StoryPoints = StoryPoints.of(value).orFail()

@KodelineDsl
class DeveloperBuilder {
    var id: String = "me"
    var displayName: String = "Eu"
    private val identities = LinkedHashSet<SourceIdentity>()

    fun github(login: String, externalId: String = login) = identity(SourceSystem.GitHub, externalId, login)
    fun gitlab(login: String, externalId: String = login) = identity(SourceSystem.GitLab, externalId, login)
    fun jira(accountId: String, login: String = accountId) = identity(SourceSystem.Jira, accountId, login)
    fun identity(source: SourceSystem, externalId: String, login: String) {
        identities += SourceIdentity(source, externalId, login)
    }

    fun build(): Developer = Developer.of(DeveloperId(id), displayName, identities).orFail()
}

@KodelineDsl
class SprintBuilder {
    var id: String = "S24"
    var name: String = "Sprint 24"
    private var start: LocalDate = FixtureTime.date
    private var lengthInDays: Int = 14
    private var committed: StoryPoints = StoryPoints.Zero
    private var delivered: StoryPoints = StoryPoints.Zero
    private var state: SprintState = SprintState.Planned
    private val ticketKeys = LinkedHashSet<TicketKey>()

    fun starts(year: Int, month: Int, day: Int) { start = LocalDate(year, month, day) }
    fun starts(date: LocalDate) { start = date }
    fun lasts(days: Int) { lengthInDays = days }
    fun committed(points: Int) { committed = storyPoints(points) }
    fun delivered(points: Int) { delivered = storyPoints(points) }
    fun planned() { state = SprintState.Planned }
    fun active() { state = SprintState.Active }
    fun closed() { state = SprintState.Closed }
    fun tickets(vararg keys: String) { keys.forEach { ticketKeys += ticketKey(it) } }

    fun build(): Sprint = Sprint(
        id = SprintId(id),
        name = name,
        window = SprintWindow.of(start, start.plus(lengthInDays - 1, DateTimeUnit.DAY)).orFail(),
        committed = committed,
        delivered = delivered,
        ticketKeys = ticketKeys,
        state = state,
    )
}

@KodelineDsl
class CommitBuilder {
    var sha: String = "a1b2c3d4e5f6"
    var message: String = "feat: change"
    var branch: String = "main"
    var author: String = "me"
    var repository: RepositoryRef = repository()
    private var occurredAt: Instant = FixtureTime.instant
    private var lines: LinesChanged = LinesChanged.None

    fun on(year: Int, month: Int, day: Int, hour: Int = 9, minute: Int = 0) { occurredAt = FixtureTime.at(year, month, day, hour, minute) }
    fun at(instant: Instant) { occurredAt = instant }
    fun repository(source: SourceSystem, namespace: String, name: String) { repository = RepositoryRef(source, namespace, name) }
    fun lines(added: Int, removed: Int = 0) { lines = LinesChanged.of(added, removed).orFail() }

    fun build(): Contribution.Commit = Contribution.Commit(
        developerId = DeveloperId(author),
        repository = repository,
        occurredAt = occurredAt,
        sha = CommitSha.of(sha).orFail(),
        message = message,
        branch = branch,
        linesChanged = lines,
    )
}

@KodelineDsl
class MergeRequestBuilder {
    var number: Int = 1
    var title: String = "Change"
    var sourceBranch: String = "feature/change"
    var author: String = "me"
    var repository: RepositoryRef = repository()
    var commits: Int = 1
    var rounds: Int = 1
    var files: Int = 0
    var comments: Int = 0
    private var openedAt: Instant = FixtureTime.instant
    private var mergedAt: Instant? = null
    private var state: MergeRequestState = MergeRequestState.Open
    private var lines: LinesChanged = LinesChanged.None
    private var linked: TicketKey? = null
    private val commentList = mutableListOf<CodeComment>()
    private val paths = mutableListOf<String>()

    fun opened(year: Int, month: Int, day: Int, hour: Int = 9, minute: Int = 0) { openedAt = FixtureTime.at(year, month, day, hour, minute) }
    fun opened(instant: Instant) { openedAt = instant }
    fun merged(after: Duration = 2.days) { state = MergeRequestState.Merged; mergedAt = openedAt + after }
    fun merged(at: Instant) { state = MergeRequestState.Merged; mergedAt = at }
    fun open() { state = MergeRequestState.Open; mergedAt = null }
    fun closed() { state = MergeRequestState.Closed; mergedAt = null }
    fun repository(source: SourceSystem, namespace: String, name: String) { repository = RepositoryRef(source, namespace, name) }
    fun lines(added: Int, removed: Int = 0) { lines = LinesChanged.of(added, removed).orFail() }
    fun linked(key: String) { linked = ticketKey(key) }
    fun branch(name: String) { sourceBranch = name }
    // Relative to opening; the counts grow to cover what is listed.
    fun comment(by: String = "bob", text: String = "Comment", path: String? = null, url: String? = null, after: Duration = 1.hours) {
        commentList += CodeComment(CommentId("${commentList.size + 1}"), by, openedAt + after, text, path, url)
    }
    fun changed(vararg path: String) { paths += path }

    fun build(): Contribution.MergeRequest = Contribution.MergeRequest.of(
        developerId = DeveloperId(author),
        repository = repository,
        number = number,
        title = title,
        sourceBranch = sourceBranch,
        state = state,
        openedAt = openedAt,
        mergedAt = mergedAt,
        commitsCount = commits,
        linesChanged = lines,
        linkedTicket = linked,
        reviewRounds = rounds,
        filesChanged = maxOf(files, paths.size),
        commentsCount = maxOf(comments, commentList.size),
        comments = commentList.toList(),
        files = paths.toList(),
    ).orFail()
}

@KodelineDsl
class ReviewBuilder {
    var reviewer: String = "me"
    var author: String = "alice"
    var repository: RepositoryRef = repository()
    var number: Int = 1
    var comments: Int = 0
    private var outcome: ReviewOutcome = ReviewOutcome.Approved
    private var requestedAt: Instant = FixtureTime.instant
    private var submittedAt: Instant? = null

    fun of(mergeRequest: Contribution.MergeRequest) {
        repository = mergeRequest.repository
        number = mergeRequest.number
        author = mergeRequest.developerId.value
        requestedAt = mergeRequest.openedAt
    }
    fun approved() { outcome = ReviewOutcome.Approved }
    fun changesRequested() { outcome = ReviewOutcome.ChangesRequested }
    fun commented() { outcome = ReviewOutcome.Commented }
    fun requested(year: Int, month: Int, day: Int, hour: Int = 9, minute: Int = 0) { requestedAt = FixtureTime.at(year, month, day, hour, minute) }
    fun requested(instant: Instant) { requestedAt = instant }
    fun submitted(after: Duration = 4.hours) { submittedAt = requestedAt + after }
    fun submitted(at: Instant) { submittedAt = at }

    fun build(): Contribution.Review = Contribution.Review.of(
        developerId = DeveloperId(reviewer),
        mergeRequest = MergeRequestRef(repository, number),
        authorOfMergeRequest = DeveloperId(author),
        outcome = outcome,
        commentsCount = comments,
        requestedAt = requestedAt,
        submittedAt = submittedAt ?: (requestedAt + 4.hours),
    ).orFail()
}

@KodelineDsl
class TicketBuilder {
    var summary: String = "Change"
    var assignee: String? = "me"
    private var roles: Set<TicketRole> = setOf(TicketRole.Assignee)
    private var key: TicketKey = ticketKey("PT-1")
    private var type: TicketType = TicketType.Story
    private var status: TicketStatus = TicketStatus.ToDo
    private var storyPoints: StoryPoints? = null
    private var sprintId: SprintId? = null
    private var createdAt: Instant = FixtureTime.instant
    private var startedAt: Instant? = null
    private var doneAt: Instant? = null
    private val comments = mutableListOf<TicketComment>()
    private val links = mutableListOf<TicketLink>()

    fun key(value: String) { key = ticketKey(value) }
    fun story() { type = TicketType.Story }
    fun task() { type = TicketType.Task }
    fun bug() { type = TicketType.Bug }
    fun points(value: Int) { storyPoints = storyPoints(value) }
    fun unpointed() { storyPoints = null }
    fun sprint(id: String) { sprintId = SprintId(id) }
    fun created(year: Int, month: Int, day: Int, hour: Int = 9, minute: Int = 0) { createdAt = FixtureTime.at(year, month, day, hour, minute) }
    fun created(instant: Instant) { createdAt = instant }
    fun started(after: Duration = 1.days) { startedAt = createdAt + after; if (status == TicketStatus.ToDo) status = TicketStatus.InProgress }
    fun inReview() { if (startedAt == null) startedAt = createdAt + 1.days; status = TicketStatus.InReview }
    // Relative to the start (or creation when it went straight to Done).
    fun done(after: Duration = 2.days) { doneAt = (startedAt ?: createdAt) + after; status = TicketStatus.Done }
    fun done(at: Instant) { doneAt = at; status = TicketStatus.Done }
    // My part in the ticket; none = a ticket of someone else's.
    fun involvement(vararg value: TicketRole) { roles = value.toSet() }
    fun unassigned() { assignee = null }
    // Relative to creation; ids follow the order they are added in.
    fun comment(by: String = "Eu", text: String = "Comment", after: Duration = 1.hours) {
        comments += TicketComment(CommentId("${comments.size + 1}"), by, createdAt + after, text)
    }
    fun linkedTo(key: String, relation: String = "relates to", summary: String = "Related") { links += TicketLink(ticketKey(key), relation, summary) }

    fun build(): Ticket = Ticket.of(
        key = key,
        summary = summary,
        type = type,
        status = status,
        assignee = assignee?.let(::DeveloperId),
        createdAt = createdAt,
        storyPoints = storyPoints,
        sprintId = sprintId,
        startedAt = startedAt,
        doneAt = doneAt,
        roles = roles,
        comments = comments.toList(),
        links = links.toList(),
    ).orFail()
}

@KodelineDsl
class CloudAccountBuilder {
    var id: String = "00000000-0000-0000-0000-00000000000a"
    var email: String = "luis@example.com"
    var displayName: String = "Luís"

    fun build(): CloudAccount = CloudAccount(CloudAccountId(id), email, displayName)
}

@KodelineDsl
class MetricsCaptureBuilder {
    var key: String = "desktop-00000000-0000-0000-0000-000000000001"
    var module: MetricsModule = MetricsModule.Overview
    var capturedAt: Instant = FixtureTime.instant
    var payload: String = "{}"
    var bodyHash: String = "hash-1"
    private var sprintIds: Set<SprintId> = setOf(SprintId("S24"))

    fun sprints(vararg ids: String) { sprintIds = ids.map(::SprintId).toSet() }

    fun build(): MetricsCapture = MetricsCapture(IdempotencyKey(key), module, sprintIds, capturedAt, payload, bodyHash)
}

@KodelineDsl
class AvailableUpdateBuilder {
    var version: String = "1.1.0"
    var site: String = "https://kodeline.io"
    var fileName: String = "Kodeline-1.1.0.dmg"
    var sizeBytes: Long = 3
    var sha256: String = "0".repeat(64)
    var signature: String = "c2lnbmF0dXJl"

    fun build(): AvailableUpdate = AvailableUpdate(appVersion(version), fileName, site, sizeBytes, sha256, signature)
}

// The signed link the server would hand an approved account for `update`.
fun downloadLink(update: AvailableUpdate, server: String = "https://api.kodeline.io", expiresAt: Instant = FixtureTime.instant): DownloadLink =
    DownloadLink("$server/downloads/${update.version}/${update.fileName}?expires=1&signature=s", expiresAt, update.version, update.fileName, update.sizeBytes, update.sha256)

fun appVersion(value: String): AppVersion = AppVersion.of(value).orFail()
