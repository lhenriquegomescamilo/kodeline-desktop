package io.kodeline.infrastructure.github

import arrow.core.Either
import arrow.core.raise.either
import io.kodeline.core.logging.kodelineLogger
import io.kodeline.domain.error.SourceControlError
import io.kodeline.domain.model.Contribution
import io.kodeline.domain.model.SourceIdentity
import io.kodeline.domain.model.SourceSystem
import io.kodeline.domain.model.SprintWindow
import io.kodeline.domain.port.SourceControlPort

// Fetches a GraphQL envelope (raw JSON text) for a document and its variables.
internal fun interface GraphqlTransport {
    suspend fun execute(document: String, variables: Map<String, String>): Either<SourceControlError, String>
}

// The port logic, independent of transport: both public adapters delegate here.
internal class GraphqlSourceControl(private val organisation: String, private val transport: GraphqlTransport) : SourceControlPort {
    private val log = kodelineLogger("io.kodeline.infrastructure.github.GraphqlSourceControl")
    override val source: SourceSystem = SourceSystem.GitHub

    override suspend fun whoAmI(): Either<SourceControlError, SourceIdentity> = either {
        val identity = GitHubGraphql.identity(transport.execute(GitHubGraphql.VIEWER, emptyMap()).bind()).bind()
        log.debug { what = "identity resolved"; where = "github"; who = identity.login }
        identity
    }

    override suspend fun mergeRequests(me: SourceIdentity, window: SprintWindow): Either<SourceControlError, List<Contribution.MergeRequest>> = either {
        val result = GitHubGraphql.mergeRequests(authored(me, window).bind(), me, window).bind()
        log.debug { what = "merge requests fetched"; where = organisation; who = me.login; metadata("count" to result.size) }
        result
    }

    override suspend fun commits(me: SourceIdentity, window: SprintWindow): Either<SourceControlError, List<Contribution.Commit>> = either {
        val result = GitHubGraphql.commits(authored(me, window).bind(), me, window).bind()
        log.debug { what = "commits fetched"; where = organisation; who = me.login; metadata("count" to result.size) }
        result
    }

    override suspend fun reviews(me: SourceIdentity, window: SprintWindow): Either<SourceControlError, List<Contribution.Review>> = either {
        val received = GitHubGraphql.reviews(authored(me, window).bind(), me, window, given = false).bind()
        val reviewed = search(GitHubGraphql.reviewedQuery(organisation, me.login, window)).bind()
        val given = GitHubGraphql.reviews(reviewed, me, window, given = true).bind()
        log.debug { what = "reviews fetched"; where = organisation; who = me.login; metadata("received" to received.size, "given" to given.size) }
        received + given
    }

    private suspend fun authored(me: SourceIdentity, window: SprintWindow) = search(GitHubGraphql.authoredQuery(organisation, me.login, window))

    private suspend fun search(query: String): Either<SourceControlError, List<PullRequestNode>> = either {
        GitHubGraphql.pullRequests(transport.execute(GitHubGraphql.PULL_REQUESTS, mapOf("q" to query)).bind(), organisation).bind()
    }
}
