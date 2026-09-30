package io.kodeline.infrastructure.github

import arrow.core.Either
import arrow.core.left
import arrow.core.raise.either
import arrow.core.right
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
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

// GraphQL v4 documents and the mapping from their JSON envelope onto the domain. Shared by the
// HTTP and the `gh api graphql` transports, which only differ in how the envelope is fetched.
internal object GitHubGraphql {
    val json = Json { ignoreUnknownKeys = true }

    // GraphQL error types for a token that is valid but may not see what it asked for.
    private val REFUSALS = setOf("FORBIDDEN", "INSUFFICIENT_SCOPES")

    const val VIEWER = "query Viewer { viewer { login databaseId } }"

    // Search covers both directions: `author:<me>` for my pull requests, `reviewed-by:<me>` for
    // the ones I reviewed. Same selection set, same parsing.
    const val PULL_REQUESTS = """query PullRequests(${'$'}q: String!) {
  search(type: ISSUE, query: ${'$'}q, first: 100) {
    nodes {
      ... on PullRequest {
        number title headRefName state createdAt mergedAt additions deletions changedFiles
        comments(first: 50) { totalCount nodes { author { login } body createdAt url } }
        files(first: 100) { nodes { path } }
        author { login }
        repository { name owner { login } }
        commits(first: 100) { totalCount nodes { commit { oid committedDate message additions deletions author { user { login } } } } }
        reviews(first: 100) { nodes { author { login } state submittedAt comments(first: 20) { totalCount nodes { author { login } body createdAt url path } } } }
      }
    }
  }
}"""

    fun authoredQuery(organisation: String, login: String, window: SprintWindow) =
        "is:pr org:$organisation author:$login updated:${window.start}..${window.end}"

    fun reviewedQuery(organisation: String, login: String, window: SprintWindow) =
        "is:pr org:$organisation reviewed-by:$login -author:$login updated:${window.start}..${window.end}"

    fun identity(envelope: String): Either<SourceControlError, SourceIdentity> =
        decode<ViewerData>(envelope).map { SourceIdentity(SourceSystem.GitHub, it.viewer.databaseId?.toString().orEmpty(), it.viewer.login) }

    // GitHub answers `org:` of an organisation that does not exist, or that the token cannot
    // see, with "cannot be searched": the organisation in the settings is the one to check.
    fun pullRequests(envelope: String, organisation: String): Either<SourceControlError, List<PullRequestNode>> =
        decode<SearchData>(envelope)
            .map { data -> data.search.nodes.filter { it.number > 0 } }
            .mapLeft { error ->
                if (error is SourceControlError.Parse && error.cause.contains("cannot be searched", ignoreCase = true)) {
                    SourceControlError.NotFound(RepositoryRef(SourceSystem.GitHub, organisation, ""))
                } else error
            }

    // The `message` of a refused request's body, the same shape as a GraphQL error.
    fun refusal(body: String): String? =
        Either.catch { json.decodeFromString<GraphqlMessage>(body).message }.getOrNull()?.takeIf { it.isNotBlank() }

    // Only the commits I authored count for the pull request: co-workers' commits and merges from
    // the base branch are not my contribution.
    fun mergeRequests(nodes: List<PullRequestNode>, me: SourceIdentity, window: SprintWindow): Either<SourceControlError, List<Contribution.MergeRequest>> = either {
        nodes.mapNotNull { node ->
            val openedAt = instant(node.createdAt).bind()
            val mergedAt = node.mergedAt?.let { instant(it).bind() }
            if (!window.contains(mergedAt ?: openedAt)) return@mapNotNull null
            val mine = node.commits.nodes.map { it.commit }.filter { it.author?.user?.login == me.login }
            Contribution.MergeRequest.of(
                developerId = DeveloperId(node.author?.login.orEmpty()),
                repository = node.repositoryRef(),
                number = node.number,
                title = node.title,
                sourceBranch = node.headRefName,
                state = when (node.state) {
                    "MERGED" -> MergeRequestState.Merged
                    "CLOSED" -> MergeRequestState.Closed
                    else -> MergeRequestState.Open
                },
                openedAt = openedAt,
                mergedAt = mergedAt,
                commitsCount = mine.size,
                linesChanged = lines(mine.sumOf { it.additions }, mine.sumOf { it.deletions }).bind(),
                reviewRounds = 1 + node.reviews.nodes.count { it.state == "CHANGES_REQUESTED" },
                filesChanged = node.changedFiles,
                // Conversation comments plus every review's inline comments. The lists stop at the
                // query's page sizes (50 conversation, 20 per review, 100 files); the counts do not.
                commentsCount = node.comments.totalCount + node.reviews.nodes.sumOf { it.comments.totalCount },
                comments = (node.comments.nodes + node.reviews.nodes.flatMap { it.comments.nodes }).map { comment ->
                    CodeComment(CommentId(comment.url), comment.author?.login.orEmpty(), instant(comment.createdAt).bind(), excerptOf(comment.body), comment.path, comment.url)
                },
                files = node.files.nodes.map { it.path },
            ).mapLeft { SourceControlError.Parse("pull request #${node.number}: ${it.message}") }.bind()
        }.distinctBy { it.id }
    }

    fun commits(nodes: List<PullRequestNode>, me: SourceIdentity, window: SprintWindow): Either<SourceControlError, List<Contribution.Commit>> = either {
        nodes.flatMap { node ->
            node.commits.nodes.map { it.commit }
                .filter { it.author?.user?.login == me.login }
                .mapNotNull { commit ->
                    val at = instant(commit.committedDate).bind()
                    if (!window.contains(at)) return@mapNotNull null
                    Contribution.Commit(
                        developerId = DeveloperId(me.login),
                        repository = node.repositoryRef(),
                        occurredAt = at,
                        sha = CommitSha.of(commit.oid).mapLeft { SourceControlError.Parse("commit ${commit.oid}: ${it.message}") }.bind(),
                        message = commit.message.lineSequence().firstOrNull().orEmpty(),
                        branch = node.headRefName,
                        linesChanged = lines(commit.additions, commit.deletions).bind(),
                    )
                }
        }.distinctBy { it.id }
    }

    // Received: reviews by others on the given (my) pull requests. Given: my reviews on the
    // given (others') pull requests. requestedAt is the pull request's creation.
    fun reviews(nodes: List<PullRequestNode>, me: SourceIdentity, window: SprintWindow, given: Boolean): Either<SourceControlError, List<Contribution.Review>> = either {
        nodes.flatMap { node ->
            val requestedAt = instant(node.createdAt).bind()
            node.reviews.nodes
                .filter { review -> if (given) review.author?.login == me.login else review.author?.login != me.login }
                .filter { it.state != "PENDING" && it.submittedAt != null }
                .mapNotNull { review ->
                    val submittedAt = instant(review.submittedAt.orEmpty()).bind()
                    if (!window.contains(submittedAt)) return@mapNotNull null
                    Contribution.Review.of(
                        developerId = DeveloperId(review.author?.login.orEmpty()),
                        mergeRequest = MergeRequestRef(node.repositoryRef(), node.number),
                        authorOfMergeRequest = DeveloperId(node.author?.login.orEmpty()),
                        outcome = when (review.state) {
                            "APPROVED" -> ReviewOutcome.Approved
                            "CHANGES_REQUESTED" -> ReviewOutcome.ChangesRequested
                            else -> ReviewOutcome.Commented
                        },
                        commentsCount = review.comments.totalCount,
                        requestedAt = requestedAt,
                        submittedAt = submittedAt,
                    ).mapLeft { SourceControlError.Parse("review on #${node.number}: ${it.message}") }.bind()
                }
        }.distinctBy { it.id }
    }

    private inline fun <reified T> decode(envelope: String): Either<SourceControlError, T> =
        Either.catch { json.decodeFromString<Envelope<T>>(envelope) }
            .mapLeft { SourceControlError.Parse(it.message ?: "invalid JSON") }
            .flatMap { parsed ->
                val failure = parsed.errors?.firstOrNull()
                when {
                    failure != null && failure.message.contains("Bad credentials", ignoreCase = true) -> SourceControlError.Unauthorized.left()
                    failure != null && (failure.type in REFUSALS || failure.message.contains("SAML", ignoreCase = true)) ->
                        SourceControlError.Forbidden(failure.message).left()
                    failure != null -> SourceControlError.Parse(failure.message).left()
                    parsed.data == null -> SourceControlError.Parse("response without data").left()
                    else -> parsed.data.right()
                }
            }

    private fun instant(text: String): Either<SourceControlError, Instant> =
        Either.catch { Instant.parse(text) }.mapLeft { SourceControlError.Parse("invalid timestamp '$text'") }

    private fun lines(added: Int, removed: Int): Either<SourceControlError, LinesChanged> =
        LinesChanged.of(added, removed).mapLeft { SourceControlError.Parse(it.message) }

    private fun PullRequestNode.repositoryRef() = RepositoryRef(SourceSystem.GitHub, repository?.owner?.login.orEmpty(), repository?.name.orEmpty())

    private fun <E, A, B> Either<E, A>.flatMap(f: (A) -> Either<E, B>): Either<E, B> = fold({ it.left() }, f)
}

@Serializable
internal data class GraphqlRequest(val query: String, val variables: Map<String, String> = emptyMap())

@Serializable
internal data class Envelope<T>(val data: T? = null, val errors: List<GraphqlMessage>? = null)

@Serializable
internal data class GraphqlMessage(val message: String = "", val type: String? = null)

@Serializable
internal data class ViewerData(val viewer: Viewer)

@Serializable
internal data class Viewer(val login: String, val databaseId: Long? = null)

@Serializable
internal data class SearchData(val search: SearchResult = SearchResult())

@Serializable
internal data class SearchResult(val nodes: List<PullRequestNode> = emptyList())

@Serializable
internal data class PullRequestNode(
    val number: Int = 0,
    val title: String = "",
    val headRefName: String = "",
    val state: String = "",
    val createdAt: String = "",
    val mergedAt: String? = null,
    val additions: Int = 0,
    val deletions: Int = 0,
    val changedFiles: Int = 0,
    val comments: CommentConnection = CommentConnection(),
    val files: FileConnection = FileConnection(),
    val author: Actor? = null,
    val repository: RepositoryNode? = null,
    val commits: CommitConnection = CommitConnection(),
    val reviews: ReviewConnection = ReviewConnection(),
)

@Serializable
internal data class Actor(val login: String = "")

@Serializable
internal data class RepositoryNode(val name: String = "", val owner: Actor = Actor())

@Serializable
internal data class CommitConnection(val totalCount: Int = 0, val nodes: List<CommitEdge> = emptyList())

@Serializable
internal data class CommitEdge(val commit: CommitNode = CommitNode())

@Serializable
internal data class CommitNode(
    val oid: String = "",
    val committedDate: String = "",
    val message: String = "",
    val additions: Int = 0,
    val deletions: Int = 0,
    val author: CommitAuthor? = null,
)

@Serializable
internal data class CommitAuthor(val user: Actor? = null)

@Serializable
internal data class ReviewConnection(val nodes: List<ReviewNode> = emptyList())

@Serializable
internal data class ReviewNode(val author: Actor? = null, val state: String = "", val submittedAt: String? = null, val comments: CommentConnection = CommentConnection())

@Serializable
internal data class CommentConnection(val totalCount: Int = 0, val nodes: List<CommentNode> = emptyList())

// `path` only on a review's inline comments.
@Serializable
internal data class CommentNode(val author: Actor? = null, val body: String = "", val createdAt: String = "", val url: String = "", val path: String? = null)

@Serializable
internal data class FileConnection(val nodes: List<FileNode> = emptyList())

@Serializable
internal data class FileNode(val path: String = "")
