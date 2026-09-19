package com.perf.infrastructure.gitlab

import arrow.core.Either
import arrow.core.flatMap
import arrow.core.flatten
import arrow.core.raise.Raise
import arrow.core.raise.either
import com.perf.core.logging.perfLogger
import com.perf.domain.error.SourceControlError
import com.perf.domain.model.CommitSha
import com.perf.domain.model.Contribution
import com.perf.domain.model.DeveloperId
import com.perf.domain.model.LinesChanged
import com.perf.domain.model.MergeRequestRef
import com.perf.domain.model.MergeRequestState
import com.perf.domain.model.RepositoryRef
import com.perf.domain.model.ReviewOutcome
import com.perf.domain.model.SourceIdentity
import com.perf.domain.model.SourceSystem
import com.perf.domain.model.SprintWindow
import kotlin.time.Instant
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.plus

// Fetches a REST v4 path (relative to /api/v4/) and returns the JSON body.
internal typealias GitLabFetch = suspend (path: String) -> Either<SourceControlError, String>

// Everything GitLab-specific that is not transport: paths, JSON and the mapping onto the domain.
// The REST adapter and the CLI adapter differ only in how a path becomes a body.
internal class GitLabApi(private val group: String, private val fetch: GitLabFetch) {
    private val log = perfLogger("com.perf.infrastructure.gitlab.GitLabApi")

    suspend fun whoAmI(): Either<SourceControlError, SourceIdentity> = parsing {
        val user = get<UserDto>("user").bind()
        SourceIdentity(SourceSystem.GitLab, user.id.toString(), user.username)
    }

    suspend fun mergeRequests(me: SourceIdentity, window: SprintWindow): Either<SourceControlError, List<Contribution.MergeRequest>> = parsing {
        val loaded = authored(me, window)
        log.debug { what = "merge requests fetched"; where = group; who = me.login; metadata("count" to loaded.size) }
        loaded.map { it.toMergeRequest() }
    }

    suspend fun commits(me: SourceIdentity, window: SprintWindow): Either<SourceControlError, List<Contribution.Commit>> = parsing {
        val from = window.start.atStart()
        val to = window.end.plus(1, DateTimeUnit.DAY).atStart()
        authored(me, window)
            .flatMap { mr -> mr.commits.filter { it.isBy(me) }.map { mr.toCommit(it) } }
            .distinctBy { it.sha }
            .filter { it.occurredAt >= from && it.occurredAt < to }
    }

    suspend fun reviews(me: SourceIdentity, window: SprintWindow): Either<SourceControlError, List<Contribution.Review>> = parsing {
        val received = authored(me, window).flatMap { mr ->
            mr.reviewers.filter { it.user.username != me.login }.mapNotNull { reviewer -> mr.toReview(reviewer, reviewer.user.username) }
        }
        val given = get<List<MergeRequestDto>>(Paths.mergeRequests(group, window, "reviewer_username" to me.login)).bind()
            .filter { it.author.username != me.login }
            .mapNotNull { dto ->
                val reviewers = get<List<ReviewerDto>>(Paths.reviewers(dto)).bind()
                val notes = get<List<NoteDto>>(Paths.notes(dto)).bind()
                reviewers.firstOrNull { it.user.username == me.login }?.let { mine ->
                    LoadedMergeRequest(dto, emptyList(), emptyMap(), reviewers, notes).toReview(mine, me.login)
                }
            }
        received + given
    }

    private suspend fun Raise<SourceControlError>.authored(me: SourceIdentity, window: SprintWindow): List<LoadedMergeRequest> {
        // ponytail: every port call refetches its merge requests; cache across calls if the API quota bites.
        val statsBySha = HashMap<String, StatsDto>()
        return get<List<MergeRequestDto>>(Paths.mergeRequests(group, window, "author_username" to me.login)).bind().map { dto ->
            val commits = get<List<CommitDto>>(Paths.commits(dto)).bind()
            commits.forEach { commit ->
                statsBySha.getOrPut(commit.id) { get<CommitDto>(Paths.commit(dto, commit.id)).bind().stats ?: StatsDto(0, 0) }
            }
            val reviewers = get<List<ReviewerDto>>(Paths.reviewers(dto)).bind()
            val notes = if (reviewers.isEmpty()) emptyList() else get<List<NoteDto>>(Paths.notes(dto)).bind()
            LoadedMergeRequest(dto, commits, statsBySha.filterKeys { sha -> commits.any { it.id == sha } }, reviewers, notes)
        }
    }

    private suspend inline fun <reified T> get(path: String): Either<SourceControlError, T> =
        fetch(path).flatMap { body ->
            Either.catch { gitLabJson.decodeFromString<T>(body) }.mapLeft { SourceControlError.Parse(it.message ?: "invalid JSON") }
        }

    // Instant.parse and the domain's of() are the only things that can reject a body: both are Parse.
    private suspend fun <A> parsing(block: suspend Raise<SourceControlError>.() -> A): Either<SourceControlError, A> =
        Either.catch { either { block() } }.mapLeft { SourceControlError.Parse(it.message ?: it::class.simpleName.orEmpty()) }.flatten()

    private class LoadedMergeRequest(
        val dto: MergeRequestDto,
        val commits: List<CommitDto>,
        val statsBySha: Map<String, StatsDto>,
        val reviewers: List<ReviewerDto>,
        val notes: List<NoteDto>,
    ) {
        val repository: RepositoryRef get() {
            val full = dto.references?.full?.substringBefore('!')
                ?: dto.web_url.substringAfter("://").substringAfter('/').substringBefore("/-/")
            return RepositoryRef(SourceSystem.GitLab, full.substringBeforeLast('/'), full.substringAfterLast('/'))
        }
        val openedAt: Instant get() = Instant.parse(dto.created_at)

        context(raise: Raise<SourceControlError>)
        fun toMergeRequest(): Contribution.MergeRequest {
            val stats = commits.mapNotNull { statsBySha[it.id] }
            return Contribution.MergeRequest.of(
                developerId = DeveloperId(dto.author.username),
                repository = repository,
                number = dto.iid,
                title = dto.title,
                sourceBranch = dto.source_branch,
                state = when (dto.state) {
                    "merged" -> MergeRequestState.Merged
                    "opened" -> MergeRequestState.Open
                    else -> MergeRequestState.Closed
                },
                openedAt = openedAt,
                mergedAt = dto.merged_at?.let(Instant::parse),
                commitsCount = commits.size,
                linesChanged = LinesChanged.of(stats.sumOf { it.additions }, stats.sumOf { it.deletions }).orParse(),
                reviewRounds = 1 + reviewers.count { it.state == "requested_changes" },
            ).orParse()
        }

        context(raise: Raise<SourceControlError>)
        fun toCommit(commit: CommitDto): Contribution.Commit {
            val stats = statsBySha[commit.id] ?: StatsDto(0, 0)
            return Contribution.Commit(
                developerId = DeveloperId(dto.author.username),
                repository = repository,
                occurredAt = Instant.parse(commit.committed_date),
                sha = CommitSha.of(commit.id).orParse(),
                message = commit.title,
                branch = dto.source_branch,
                linesChanged = LinesChanged.of(stats.additions, stats.deletions).orParse(),
            )
        }

        // requestedAt is the merge request's creation: GitLab keeps no per-reviewer request time.
        context(raise: Raise<SourceControlError>)
        fun toReview(reviewer: ReviewerDto, reviewerLogin: String): Contribution.Review? {
            val outcome = when (reviewer.state) {
                "approved" -> ReviewOutcome.Approved
                "requested_changes" -> ReviewOutcome.ChangesRequested
                "reviewed" -> ReviewOutcome.Commented
                else -> return null
            }
            return Contribution.Review.of(
                developerId = DeveloperId(reviewerLogin),
                mergeRequest = MergeRequestRef(repository, dto.iid),
                authorOfMergeRequest = DeveloperId(dto.author.username),
                outcome = outcome,
                commentsCount = notes.count { !it.system && it.author.username == reviewerLogin },
                requestedAt = openedAt,
                submittedAt = reviewer.updated_at?.let(Instant::parse) ?: openedAt,
            ).orParse()
        }
    }

    private object Paths {
        fun mergeRequests(group: String, window: SprintWindow, filter: Pair<String, String>): String =
            "groups/${group.replace("/", "%2F")}/merge_requests?${filter.first}=${filter.second}" +
                "&updated_after=${window.start}T00:00:00Z&updated_before=${window.end.plus(1, DateTimeUnit.DAY)}T00:00:00Z" +
                "&scope=all&state=all&per_page=100"

        fun commits(mr: MergeRequestDto) = "projects/${mr.project_id}/merge_requests/${mr.iid}/commits"
        fun commit(mr: MergeRequestDto, sha: String) = "projects/${mr.project_id}/repository/commits/$sha"
        fun reviewers(mr: MergeRequestDto) = "projects/${mr.project_id}/merge_requests/${mr.iid}/reviewers"
        fun notes(mr: MergeRequestDto) = "projects/${mr.project_id}/merge_requests/${mr.iid}/notes?per_page=100"
    }

    companion object {
        // A commit is mine when its author name or the local part of its e-mail is my login.
        private fun CommitDto.isBy(me: SourceIdentity) =
            author_name.equals(me.login, ignoreCase = true) || author_email.substringBefore('@').equals(me.login, ignoreCase = true)

        private fun kotlinx.datetime.LocalDate.atStart(): Instant = Instant.parse("${this}T00:00:00Z")

        context(raise: Raise<SourceControlError>)
        private fun <A> Either<com.perf.domain.error.ValidationError, A>.orParse(): A =
            fold({ raise.raise(SourceControlError.Parse(it.message)) }, { it })
    }
}
