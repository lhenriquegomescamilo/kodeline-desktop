package io.kodeline.infrastructure.github

import arrow.core.Either
import arrow.core.raise.either
import io.kodeline.domain.error.SourceControlError
import io.kodeline.domain.model.RepositoryRef
import io.kodeline.domain.model.SourceSystem
import io.kodeline.domain.port.SourceControlPort
import io.ktor.client.HttpClient
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.content.TextContent
import kotlin.time.Duration.Companion.seconds

// GitHub GraphQL v4 over HTTP with a personal access token read on every call, so a token
// changed in Settings applies immediately. No token means Unauthorized before any request.
class GitHubGraphqlSourceControl(
    http: HttpClient,
    token: suspend () -> String?,
    organisation: String,
    endpoint: String = "https://api.github.com/graphql",
) : SourceControlPort by GraphqlSourceControl(organisation, HttpGraphqlTransport(http, token, organisation, endpoint))

internal class HttpGraphqlTransport(
    private val http: HttpClient,
    private val token: suspend () -> String?,
    private val organisation: String,
    private val endpoint: String,
) : GraphqlTransport {
    override suspend fun execute(document: String, variables: Map<String, String>): Either<SourceControlError, String> = either {
        val bearer = token()?.trim()?.takeIf { it.isNotEmpty() } ?: raise(SourceControlError.Unauthorized)
        val body = GitHubGraphql.json.encodeToString(GraphqlRequest.serializer(), GraphqlRequest(document, variables))
        val response = Either.catch {
            http.post(endpoint) {
                header(HttpHeaders.Authorization, "Bearer $bearer")
                setBody(TextContent(body, ContentType.Application.Json))
            }
        }.mapLeft { SourceControlError.Network(it.message ?: it::class.simpleName.orEmpty()) }.bind()

        val status = response.status.value
        val retryAfter = response.headers[HttpHeaders.RetryAfter]
        when {
            status == 401 -> raise(SourceControlError.Unauthorized)
            // A secondary rate limit is a 403 with Retry-After while requests remain.
            status == 429 || (status == 403 && (response.headers["X-RateLimit-Remaining"] == "0" || retryAfter != null)) ->
                raise(SourceControlError.RateLimited(retryAfter?.toLongOrNull()?.seconds))
            status == 403 -> raise(SourceControlError.Forbidden(GitHubGraphql.refusal(Either.catch { response.bodyAsText() }.getOrNull().orEmpty()) ?: "HTTP 403"))
            status == 404 -> raise(SourceControlError.NotFound(RepositoryRef(SourceSystem.GitHub, organisation, "")))
            status !in 200..299 -> raise(SourceControlError.Network("HTTP $status"))
        }
        Either.catch { response.bodyAsText() }.mapLeft { SourceControlError.Network(it.message ?: "cannot read response") }.bind()
    }
}
