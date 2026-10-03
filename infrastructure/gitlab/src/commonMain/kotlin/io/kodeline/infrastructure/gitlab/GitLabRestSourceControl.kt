package io.kodeline.infrastructure.gitlab

import arrow.core.Either
import arrow.core.flatMap
import arrow.core.left
import io.kodeline.domain.error.SourceControlError
import io.kodeline.domain.model.Contribution
import io.kodeline.domain.model.RepositoryRef
import io.kodeline.domain.model.SourceIdentity
import io.kodeline.domain.model.SourceSystem
import io.kodeline.domain.model.SprintWindow
import io.kodeline.domain.port.SourceControlPort
import io.ktor.client.HttpClient
import io.ktor.client.request.accept
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.isSuccess
import kotlin.time.Duration.Companion.seconds

// REST API v4 with a personal access token from the SecretStore. The client (engine, timeouts)
// is built by the composition root.
class GitLabRestSourceControl(
    private val http: HttpClient,
    private val token: suspend () -> String?,
    private val group: String,
    private val baseUrl: String = "https://gitlab.com",
) : SourceControlPort {
    override val source: SourceSystem = SourceSystem.GitLab
    private val api = GitLabApi(group) { path -> fetch(path) }

    override suspend fun whoAmI(): Either<SourceControlError, SourceIdentity> = api.whoAmI()
    override suspend fun mergeRequests(me: SourceIdentity, window: SprintWindow): Either<SourceControlError, List<Contribution.MergeRequest>> = api.mergeRequests(me, window)
    override suspend fun commits(me: SourceIdentity, window: SprintWindow): Either<SourceControlError, List<Contribution.Commit>> = api.commits(me, window)
    override suspend fun reviews(me: SourceIdentity, window: SprintWindow): Either<SourceControlError, List<Contribution.Review>> = api.reviews(me, window)

    private suspend fun fetch(path: String): Either<SourceControlError, String> {
        val secret = token()?.takeIf { it.isNotBlank() } ?: return SourceControlError.Unauthorized.left()
        return Either.catch {
            http.get("${baseUrl.trimEnd('/')}/api/v4/$path") {
                header("PRIVATE-TOKEN", secret)
                accept(ContentType.Application.Json)
            }
        }.mapLeft { SourceControlError.Network(it.message ?: it::class.simpleName.orEmpty()) }.flatMap { response ->
            val status = response.status
            when {
                status.isSuccess() -> Either.catch { response.bodyAsText() }.mapLeft { SourceControlError.Network(it.message ?: "cannot read body") }
                status == HttpStatusCode.Unauthorized -> SourceControlError.Unauthorized.left()
                status == HttpStatusCode.TooManyRequests || (status == HttpStatusCode.Forbidden && response.headers["RateLimit-Remaining"] == "0") ->
                    SourceControlError.RateLimited(response.headers[HttpHeaders.RetryAfter]?.trim()?.toLongOrNull()?.seconds).left()
                status == HttpStatusCode.Forbidden -> SourceControlError.Forbidden(refusal(response) ?: "HTTP 403").left()
                status == HttpStatusCode.NotFound -> SourceControlError.NotFound(RepositoryRef(SourceSystem.GitLab, group, "")).left()
                else -> SourceControlError.Network("HTTP ${status.value}").left()
            }
        }
    }

    private suspend fun refusal(response: HttpResponse): String? = Either.catch { gitLabJson.decodeFromString<RefusalDto>(response.bodyAsText()) }
        .getOrNull()?.reason?.takeIf { it.isNotBlank() }
}
