package io.kodeline.domain.model

import arrow.core.Either
import arrow.core.raise.either
import arrow.core.raise.ensure
import io.kodeline.domain.error.ValidationError
import kotlin.time.Duration
import kotlin.time.Instant

sealed interface Contribution {
    val id: ContributionId
    val developerId: DeveloperId
    val repository: RepositoryRef
    val occurredAt: Instant
    val kind: ContributionKind
    val source: SourceSystem get() = repository.source

    data class Commit(
        override val developerId: DeveloperId,
        override val repository: RepositoryRef,
        override val occurredAt: Instant,
        val sha: CommitSha,
        val message: String,
        val branch: String,
        val linesChanged: LinesChanged,
    ) : Contribution {
        override val id: ContributionId get() = ContributionId.commit(repository, sha)
        override val kind: ContributionKind get() = ContributionKind.Commit

        fun authoredBy(developer: DeveloperId): Commit = copy(developerId = developer)
    }

    @ConsistentCopyVisibility
    data class MergeRequest private constructor(
        override val developerId: DeveloperId,
        override val repository: RepositoryRef,
        val number: Int,
        val title: String,
        val sourceBranch: String,
        val state: MergeRequestState,
        val openedAt: Instant,
        val mergedAt: Instant?,
        val commitsCount: Int,
        val linesChanged: LinesChanged,
        val linkedTicket: TicketKey?,
        val reviewRounds: Int,
        // Size of the change and the discussion it drew: files touched and comments by anyone.
        val filesChanged: Int,
        val commentsCount: Int,
        // What those counts are made of, as far as the source lists them: comments oldest first,
        // file paths in the source's order.
        val comments: List<CodeComment>,
        val files: List<String>,
    ) : Contribution {
        val ref: MergeRequestRef get() = MergeRequestRef(repository, number)
        override val id: ContributionId get() = ContributionId.mergeRequest(ref)
        override val kind: ContributionKind get() = ContributionKind.MergeRequest
        override val occurredAt: Instant get() = mergedAt ?: openedAt
        val isMerged: Boolean get() = state == MergeRequestState.Merged

        // Never overwrites an existing link.
        fun linkTo(ticket: TicketKey): MergeRequest = if (linkedTicket == null) copy(linkedTicket = ticket) else this

        fun authoredBy(developer: DeveloperId): MergeRequest = copy(developerId = developer)

        fun merge(at: Instant): Either<ValidationError, MergeRequest> = either {
            ensure(state == MergeRequestState.Open) { ValidationError.InvalidTransition(state.name, MergeRequestState.Merged.name) }
            ensure(at >= openedAt) { ValidationError.Inconsistent("merged before opened") }
            copy(state = MergeRequestState.Merged, mergedAt = at)
        }

        companion object {
            fun of(
                developerId: DeveloperId,
                repository: RepositoryRef,
                number: Int,
                title: String,
                sourceBranch: String,
                state: MergeRequestState,
                openedAt: Instant,
                mergedAt: Instant? = null,
                commitsCount: Int = 0,
                linesChanged: LinesChanged = LinesChanged.None,
                linkedTicket: TicketKey? = null,
                reviewRounds: Int = 0,
                filesChanged: Int = 0,
                commentsCount: Int = 0,
                comments: List<CodeComment> = emptyList(),
                files: List<String> = emptyList(),
            ): Either<ValidationError, MergeRequest> = either {
                ensure(number > 0) { ValidationError.OutOfRange("number", number.toString()) }
                ensure((state == MergeRequestState.Merged) == (mergedAt != null)) {
                    ValidationError.Inconsistent("mergedAt is required exactly when the merge request is merged")
                }
                ensure(mergedAt == null || mergedAt >= openedAt) { ValidationError.Inconsistent("merged before opened") }
                ensure(commitsCount >= 0) { ValidationError.OutOfRange("commitsCount", commitsCount.toString()) }
                ensure(reviewRounds >= 0) { ValidationError.OutOfRange("reviewRounds", reviewRounds.toString()) }
                ensure(filesChanged >= 0) { ValidationError.OutOfRange("filesChanged", filesChanged.toString()) }
                ensure(commentsCount >= 0) { ValidationError.OutOfRange("commentsCount", commentsCount.toString()) }
                MergeRequest(developerId, repository, number, title, sourceBranch, state, openedAt, mergedAt, commitsCount, linesChanged, linkedTicket, reviewRounds, filesChanged, commentsCount, comments.sortedBy { it.createdAt }, files)
            }
        }
    }

    // Both directions: given (developerId == me) and received (authorOfMergeRequest == me).
    @ConsistentCopyVisibility
    data class Review private constructor(
        override val developerId: DeveloperId,
        val mergeRequest: MergeRequestRef,
        val authorOfMergeRequest: DeveloperId,
        val outcome: ReviewOutcome,
        val commentsCount: Int,
        val requestedAt: Instant,
        val submittedAt: Instant,
    ) : Contribution {
        override val repository: RepositoryRef get() = mergeRequest.repository
        override val id: ContributionId get() = ContributionId.review(mergeRequest, developerId, submittedAt)
        override val kind: ContributionKind get() = ContributionKind.Review
        override val occurredAt: Instant get() = submittedAt
        val firstResponseDelay: Duration get() = submittedAt - requestedAt

        fun reviewedBy(developer: DeveloperId): Review = copy(developerId = developer)
        fun onMergeRequestOf(developer: DeveloperId): Review = copy(authorOfMergeRequest = developer)

        companion object {
            fun of(
                developerId: DeveloperId,
                mergeRequest: MergeRequestRef,
                authorOfMergeRequest: DeveloperId,
                outcome: ReviewOutcome,
                commentsCount: Int,
                requestedAt: Instant,
                submittedAt: Instant,
            ): Either<ValidationError, Review> = either {
                ensure(submittedAt >= requestedAt) { ValidationError.Inconsistent("review submitted before it was requested") }
                ensure(commentsCount >= 0) { ValidationError.OutOfRange("commentsCount", commentsCount.toString()) }
                Review(developerId, mergeRequest, authorOfMergeRequest, outcome, commentsCount, requestedAt, submittedAt)
            }
        }
    }
}

// A comment on a merge request, in the conversation or on a line of `path`, linking to it at the source.
data class CodeComment(val id: CommentId, val author: String, val createdAt: Instant, val excerpt: String, val path: String? = null, val url: String? = null)

// A comment body as one short line: whitespace folded, cut at `max` characters.
fun excerptOf(text: String, max: Int = 240): String =
    text.replace(Regex("\\s+"), " ").trim().let { if (it.length > max) it.take(max - 1).trimEnd() + "…" else it }
