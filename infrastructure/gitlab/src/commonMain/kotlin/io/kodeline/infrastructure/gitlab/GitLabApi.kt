package io.kodeline.infrastructure.gitlab

import arrow.core.Either
import arrow.core.flatMap
import arrow.core.flatten
import arrow.core.raise.Raise
import arrow.core.raise.either
import io.kodeline.core.logging.kodelineLogger
import io.kodeline.domain.error.SourceControlError
import io.kodeline.domain.model.CodeComment
import io.kodeline.domain.model.CommentId
import io.kodeline.domain.model.CommitSha
import io.kodeline.domain.model.Contribution
import io.kodeline.domain.model.DeveloperId
import io.kodeline.domain.model.LinesChanged
import io.kodeline.domain.model.MergeRequestRef
import io.kodeline.domain.model.MergeRequestState
import io.kodeline.domain.model.RepositoryRef
import io.kodeline.domain.model.ReviewOutcome
import io.kodeline.domain.model.SourceIdentity
import io.kodeline.domain.model.SourceSystem
import io.kodeline.domain.model.SprintWindow
import io.kodeline.domain.model.excerptOf
import kotlin.time.Instant
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.plus

// Fetches a REST v4 path (relative to /api/v4/) and returns the JSON body.
internal typealias GitLabFetch = suspend (path: String) -> Either<SourceControlError, String>

// Everything GitLab-specific that is not transport: paths, JSON and the mapping onto the domain.
// The REST adapter and the CLI adapter differ only in how a path becomes a body.
internal class GitLabApi(private val group: String, private val fetch: GitLabFetch) {
    private val log = kodelineLogger("io.kodeline.infrastructure.gitlab.GitLabApi")

    // mergeRequests(), commits() and reviews() share one load of my merge requests per instance;
    // the composition root builds a fresh adapter per sync, so nothing goes stale.
    private val cacheLock = Mutex()
    private var cachedAuthored: Triple<String, SprintWindow, List<LoadedMergeRequest>>? = null
    private var cachedUser: UserDto? = null

    suspend fun whoAmI(): Either<SourceControlError, SourceIdentity> = parsing {
        val user = user()
        SourceIdentity(SourceSystem.GitLab, user.id.toString(), user.username)
    }

    suspend fun mergeRequests(me: SourceIdentity, window: SprintWindow): Either<SourceControlError, List<Contribution.MergeRequest>> = parsing {
        val user = user()
        val loaded = authored(me, window)
        log.debug { what = "merge requests fetched"; where = group; who = me.login; metadata("count" to loaded.size) }
        loaded.map { it.toMergeRequest(me, user) }
    }

    suspend fun commits(me: SourceIdentity, window: SprintWindow): Either<SourceControlError, List<Contribution.Commit>> = parsing {
        val from = window.start.atStart()
        val to = window.end.plus(1, DateTimeUnit.DAY).atStart()
        val user = user()
        authored(me, window)
            .flatMap { mr -> mr.commits.filter { it.isBy(me, user) }.map { mr.toCommit(it) } }
            .distinctBy { it.sha }
            .filter { it.occurredAt >= from && it.occurredAt < to }
    }

    suspend fun reviews(me: SourceIdentity, window: SprintWindow): Either<SourceControlError, List<Contribution.Review>> = parsing {
        val received = authored(me, window).flatMap { mr ->
            mr.reviewers.filter { it.user.username != me.login }.mapNotNull { reviewer -> mr.toReview(reviewer, reviewer.user.username) }
        }
        val reviewed = pages(Paths.mergeRequests(group, window, "reviewer_username" to me.login)).filter { it.author.username != me.login }
        val given = parallel(reviewed) { dto ->
            either {
                val reviewers = get<List<ReviewerDto>>(Paths.reviewers(dto)).bind()
                val notes = get<List<NoteDto>>(Paths.notes(dto)).bind()
                reviewers.firstOrNull { it.user.username == me.login }?.let { mine ->
                    LoadedMergeRequest(dto, emptyList(), emptyMap(), reviewers, notes).toReview(mine, me.login)
                }
            }
        }.mapNotNull { it.bind() }
        received + given
    }

    private suspend fun Raise<SourceControlError>.user(): UserDto = cacheLock.withLock {
        cachedUser ?: get<UserDto>("user").bind().also { cachedUser = it }
    }

    private suspend fun Raise<SourceControlError>.authored(me: SourceIdentity, window: SprintWindow): List<LoadedMergeRequest> = cacheLock.withLock {
        cachedAuthored?.takeIf { it.first == me.login && it.second == window }?.third
            ?: loadAuthored(me, window).also { cachedAuthored = Triple(me.login, window, it) }
    }

    private suspend fun Raise<SourceControlError>.loadAuthored(me: SourceIdentity, window: SprintWindow): List<LoadedMergeRequest> {
        // Shared by the merge requests loaded in parallel; the lock is never held over a request.
        val statsBySha = mutableMapOf<String, StatsDto>()
        val statsLock = Mutex()
        val dtos = pages(Paths.mergeRequests(group, window, "author_username" to me.login))
        return parallel(dtos) { dto ->
            either {
                val commits = get<List<CommitDto>>(Paths.commits(dto)).bind()
                val stats = commits.associate { commit ->
                    val known = statsLock.withLock { statsBySha[commit.id] }
                    commit.id to (known ?: (get<CommitDto>(Paths.commit(dto, commit.id)).bind().stats ?: StatsDto(0, 0)).also { statsLock.withLock { statsBySha[commit.id] = it } })
                }
                val reviewers = get<List<ReviewerDto>>(Paths.reviewers(dto)).bind()
                val notes = get<List<NoteDto>>(Paths.notes(dto)).bind()
                val filesChanged = get<MergeRequestDto>(Paths.detail(dto)).bind().filesChanged
                val files = get<List<DiffDto>>(Paths.diffs(dto)).bind().map { it.new_path }
                LoadedMergeRequest(dto, commits, stats, reviewers, notes, filesChanged, files)
            }
        }.map { it.bind() }
    }

    // Follows `page=` until a short page; the lists are ordered by update time, newest first.
    private suspend fun Raise<SourceControlError>.pages(path: String): List<MergeRequestDto> {
        val all = mutableListOf<MergeRequestDto>()
        for (page in 1..MAX_PAGES) {
            val batch = get<List<MergeRequestDto>>("$path&page=$page").bind()
            all += batch
            if (batch.size < PAGE_SIZE) break
        }
        return all
    }

    // Per-merge-request detail calls run a few at a time; Raise never crosses the async boundary,
    // each item returns its own Either and is bound afterwards.
    private suspend fun <A, B> parallel(items: List<A>, block: suspend (A) -> B): List<B> = coroutineScope {
        val permits = Semaphore(CONCURRENCY)
        items.map { item -> async { permits.withPermit { block(item) } } }.awaitAll()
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
        val filesChanged: Int = 0,
        val files: List<String> = emptyList(),
    ) {
        val repository: RepositoryRef get() {
            val full = dto.references?.full?.substringBefore('!')
                ?: dto.web_url.substringAfter("://").substringAfter('/').substringBefore("/-/")
            return RepositoryRef(SourceSystem.GitLab, full.substringBeforeLast('/'), full.substringAfterLast('/'))
        }
        val openedAt: Instant get() = Instant.parse(dto.created_at)

        // Only the commits I authored count for the merge request: co-workers' commits and merges
        // from the target branch are not my contribution.
        context(raise: Raise<SourceControlError>)
        fun toMergeRequest(me: SourceIdentity, user: UserDto): Contribution.MergeRequest {
            val mine = commits.filter { it.isBy(me, user) }
            val stats = mine.mapNotNull { statsBySha[it.id] }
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
                commitsCount = mine.size,
                linesChanged = LinesChanged.of(stats.sumOf { it.additions }, stats.sumOf { it.deletions }).orParse(),
                reviewRounds = 1 + reviewers.count { it.state == "requested_changes" },
                filesChanged = filesChanged,
                commentsCount = dto.user_notes_count,
                // Discussion and diff notes by anyone, system notes ("requested review") left out.
                // ponytail: one page of 100 notes and 100 diffs; the counts cover the rest.
                comments = notes.filter { !it.system }.map { note ->
                    CodeComment(
                        CommentId(note.id.toString()), note.author.username, Instant.parse(note.created_at), excerptOf(note.body),
                        note.position?.new_path, dto.web_url.takeIf { it.isNotBlank() }?.let { "$it#note_${note.id}" },
                    )
                },
                files = files,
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
                "&scope=all&state=all&per_page=$PAGE_SIZE"

        fun detail(mr: MergeRequestDto) = "projects/${mr.project_id}/merge_requests/${mr.iid}"
        fun commits(mr: MergeRequestDto) = "projects/${mr.project_id}/merge_requests/${mr.iid}/commits"
        fun commit(mr: MergeRequestDto, sha: String) = "projects/${mr.project_id}/repository/commits/$sha"
        fun reviewers(mr: MergeRequestDto) = "projects/${mr.project_id}/merge_requests/${mr.iid}/reviewers"
        fun notes(mr: MergeRequestDto) = "projects/${mr.project_id}/merge_requests/${mr.iid}/notes?per_page=100"
        fun diffs(mr: MergeRequestDto) = "projects/${mr.project_id}/merge_requests/${mr.iid}/diffs?per_page=100"
    }

    companion object {
        private const val PAGE_SIZE = 100
        private const val MAX_PAGES = 10
        private const val CONCURRENCY = 6

        // Git authorship carries a name and an e-mail, not the GitLab login: a commit is mine when
        // its e-mail is one of my account's e-mails or its name is my display name (login as fallback).
        private fun CommitDto.isBy(me: SourceIdentity, user: UserDto): Boolean {
            val emails = listOfNotNull(user.email, user.commit_email, user.public_email).filter { it.isNotBlank() }
            return emails.any { it.equals(author_email, ignoreCase = true) } ||
                (user.name?.isNotBlank() == true && author_name.equals(user.name, ignoreCase = true)) ||
                author_name.equals(me.login, ignoreCase = true) ||
                author_email.substringBefore('@').equals(me.login, ignoreCase = true)
        }

        private fun kotlinx.datetime.LocalDate.atStart(): Instant = Instant.parse("${this}T00:00:00Z")

        context(raise: Raise<SourceControlError>)
        private fun <A> Either<io.kodeline.domain.error.ValidationError, A>.orParse(): A =
            fold({ raise.raise(SourceControlError.Parse(it.message)) }, { it })
    }
}
