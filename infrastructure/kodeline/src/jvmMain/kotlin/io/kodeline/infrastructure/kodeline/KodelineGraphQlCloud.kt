package io.kodeline.infrastructure.kodeline

import arrow.core.Either
import arrow.core.raise.Raise
import arrow.core.raise.either
import arrow.core.raise.ensureNotNull
import io.kodeline.core.logging.kodelineLogger
import io.kodeline.domain.error.CloudError
import io.kodeline.domain.model.CloudAccount
import io.kodeline.domain.model.CloudAccountId
import io.kodeline.domain.model.CloudSession
import io.kodeline.domain.model.KodelineServer
import io.kodeline.domain.model.MetricsCapture
import io.kodeline.domain.model.MetricsModule
import io.kodeline.domain.model.RemoteMetricsSummary
import io.kodeline.domain.model.RemoteSnapshotId
import io.kodeline.domain.model.SprintId
import io.kodeline.domain.port.CloudAccountPort
import io.kodeline.domain.port.MetricsDownloadPort
import io.kodeline.domain.port.MetricsUploadPort
import io.ktor.client.HttpClient
import io.ktor.client.engine.cio.CIO
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.content.TextContent
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray

// The network ports over the server's GraphQL endpoint (<apiUrl>/graphql), asked for on every call
// so a new address applies at once. Only a Kodeline server is ever called (checked here too, not
// only when the address is typed), redirects are not followed, and in production the client comes
// from httpClient(), which accepts only kodeline.io certificates. The server's answer decides the
// CloudError: `extensions.code` for sessions and the rate limit, `extensions.retryable` for the rest.
//
// metricsSelections: per module, the fields of `metrics` a download asks for. They come from the
// contract the application decodes (this module cannot see it), so a download asks for exactly that.
class KodelineGraphQlCloud(
    client: HttpClient,
    private val apiUrl: suspend () -> String,
    metricsSelections: Map<MetricsModule, String>,
) : CloudAccountPort, MetricsUploadPort, MetricsDownloadPort {
    private val log = kodelineLogger("io.kodeline.infrastructure.kodeline.KodelineGraphQlCloud")
    private val snapshotsDocument = snapshots(metricsSelections)

    // A slow server must not hold a sync: 5 s to connect, 15 s for the whole call. A redirect could
    // lead off kodeline.io, so it is an answer like any other, not a hop.
    private val http = client.config {
        followRedirects = false
        install(HttpTimeout) {
            connectTimeoutMillis = 5_000
            requestTimeoutMillis = 15_000
        }
    }

    @OptIn(ExperimentalUuidApi::class)
    override suspend fun register(email: String, displayName: String, password: String): Either<CloudError, CloudAccount> = either {
        val input = buildJsonObject {
            put("idempotencyKey", "desktop-register-${Uuid.random()}")
            put("email", email)
            put("displayName", displayName)
            put("password", password)
        }
        developer(obj(call(REGISTER, input(input), bearer = null), "registerDeveloper"))
    }

    override suspend fun login(email: String, password: String): Either<CloudError, CloudSession> = either {
        session(obj(call(LOGIN, input(buildJsonObject { put("email", email); put("password", password) }), bearer = null), "login"))
    }

    override suspend fun refresh(refreshToken: String): Either<CloudError, CloudSession> = either {
        session(obj(call(REFRESH, input(buildJsonObject { put("refreshToken", refreshToken) }), bearer = null), "refreshSession"))
    }

    override suspend fun logout(accessToken: String): Either<CloudError, Unit> = either {
        call(LOGOUT, variables = null, bearer = accessToken)
    }

    override suspend fun push(capture: MetricsCapture, accessToken: String): Either<CloudError, RemoteSnapshotId> = either {
        val mutation = RECORD.getValue(capture.module)
        val metrics = Either.catch { Json.parseToJsonElement(capture.payload) }
            .mapLeft { CloudError.Rejected("INVALID_CAPTURE", "the queued capture is not JSON: ${it.message}") }.bind()
        val input = buildJsonObject {
            put("idempotencyKey", capture.idempotencyKey.value)
            put("capturedAt", capture.capturedAt.toString())
            putJsonArray("sprintIds") { capture.sprintIds.map { it.value }.sorted().forEach { add(JsonPrimitive(it)) } }
            put("metrics", metrics)
        }
        RemoteSnapshotId(text(obj(call(mutation.document, input(input), bearer = accessToken), mutation.field), "id"))
    }

    override suspend fun latest(accessToken: String): Either<CloudError, List<RemoteMetricsSummary>> = either {
        array(call(LATEST, variables = null, bearer = accessToken), "latestMetrics").map { element ->
            val node = element as? JsonObject ?: malformed("latestMetrics")
            RemoteMetricsSummary(
                id = RemoteSnapshotId(text(node, "id")),
                module = MetricsModule.entries.firstOrNull { it.name == text(node, "module") } ?: malformed("module"),
                sprintIds = array(node, "sprintIds").map { SprintId((it as? JsonPrimitive)?.contentOrNull ?: malformed("sprintIds")) }.toSet(),
                capturedAt = instant(node, "capturedAt"),
            )
        }
    }

    override suspend fun fetch(ids: List<RemoteSnapshotId>, accessToken: String): Either<CloudError, Map<RemoteSnapshotId, String>> = either {
        val variables = buildJsonObject { putJsonArray("ids") { ids.forEach { add(JsonPrimitive(it.value)) } } }
        array(call(snapshotsDocument, variables, bearer = accessToken), "metricsSnapshots").associate { element ->
            val node = element as? JsonObject ?: malformed("metricsSnapshots")
            RemoteSnapshotId(text(node, "id")) to obj(node, "metrics").toString()
        }
    }

    // Calls for the other adapters of this server (KodelineReleases): with or without a session.
    internal suspend fun graphQl(document: String, variables: JsonObject?, accessToken: String? = null): Either<CloudError, JsonObject> =
        either { call(document, variables, bearer = accessToken) }

    // One POST. The HTTP status covers what happens before GraphQL (an expired token, the rate
    // limit, a proxy error); a 200 can still carry a GraphQL error, whose extensions decide.
    private suspend fun Raise<CloudError>.call(document: String, variables: JsonObject?, bearer: String?): JsonObject {
        val configured = apiUrl()
        val server = KodelineServer.of(configured).getOrNull() ?: raise(CloudError.ServerNotAllowed(configured))
        val endpoint = server.url + "/graphql"
        val body = buildJsonObject {
            put("query", document)
            if (variables != null) put("variables", variables)
        }.toString()
        val response = Either.catch {
            http.post(endpoint) {
                bearer?.let { header(HttpHeaders.Authorization, "Bearer $it") }
                setBody(TextContent(body, ContentType.Application.Json))
            }
        }.mapLeft { CloudError.Offline(it.message ?: it::class.simpleName.orEmpty()) }.bind()
        val text = Either.catch { response.bodyAsText() }.mapLeft { CloudError.Offline(it.message ?: "cannot read the answer") }.bind()
        val status = response.status.value
        log.debug { what = "kodeline call"; where = endpoint; metadata("status" to status) }
        when {
            status == 401 -> raise(CloudError.Unauthenticated)
            status == 429 -> raise(CloudError.RateLimited(response.headers[HttpHeaders.RetryAfter]?.toLongOrNull()?.seconds))
            status >= 500 -> raise(CloudError.Retryable("HTTP_$status", "the Kodeline server answered HTTP $status"))
            status !in 200..299 -> raise(CloudError.Rejected("HTTP_$status", text.take(200)))
        }
        val envelope = Either.catch { Json.parseToJsonElement(text).jsonObject }
            .mapLeft { CloudError.Retryable("MALFORMED_ANSWER", "the Kodeline server answered something that is not GraphQL") }.bind()
        envelope["errors"]?.jsonArray?.firstOrNull()?.jsonObject?.let { raise(it.toCloudError()) }
        return ensureNotNull(envelope["data"] as? JsonObject) { CloudError.Retryable("MALFORMED_ANSWER", "the answer has no data") }
    }

    private fun Raise<CloudError>.developer(node: JsonObject) = CloudAccount(CloudAccountId(text(node, "id")), text(node, "email"), text(node, "displayName"))

    private fun Raise<CloudError>.session(node: JsonObject) = CloudSession(
        account = developer(obj(node, "developer")),
        accessToken = text(node, "accessToken"),
        accessTokenExpiresAt = instant(node, "accessTokenExpiresAt"),
        refreshToken = text(node, "refreshToken"),
        refreshTokenExpiresAt = instant(node, "refreshTokenExpiresAt"),
    )

    private data class Record(val field: String, val document: String)

    companion object {
        private const val SESSION_FIELDS = "accessToken accessTokenExpiresAt refreshToken refreshTokenExpiresAt developer { id email displayName }"
        private const val REGISTER = "mutation Register(\$input: RegisterDeveloperInput!) { registerDeveloper(input: \$input) { id email displayName } }"
        private const val LOGIN = "mutation Login(\$input: LoginInput!) { login(input: \$input) { $SESSION_FIELDS } }"
        private const val REFRESH = "mutation Refresh(\$input: RefreshSessionInput!) { refreshSession(input: \$input) { $SESSION_FIELDS } }"
        private const val LOGOUT = "mutation Logout { logout }"

        private const val LATEST = "query Latest { latestMetrics { id module sprintIds capturedAt } }"

        // One fragment per module: the answer's type says which body each capture carries.
        private fun snapshots(selections: Map<MetricsModule, String>): String {
            val fragments = MetricsModule.entries.joinToString(" ") { module -> "... on ${view(module)} { metrics { ${selections.getValue(module)} } }" }
            return "query Snapshots(\$ids: [ID!]!) { metricsSnapshots(ids: \$ids) { id $fragments } }"
        }

        private fun view(module: MetricsModule): String = when (module) {
            MetricsModule.Overview -> "OverviewSnapshotView"
            MetricsModule.Contributions -> "ContributionsSnapshotView"
            MetricsModule.Tickets -> "TicketsSnapshotView"
            MetricsModule.Velocity -> "VelocitySnapshotView"
            MetricsModule.Reviews -> "ReviewsSnapshotView"
        }

        private fun input(value: JsonObject): JsonObject = buildJsonObject { put("input", value) }

        private fun record(field: String, input: String) = Record(field, "mutation Record(\$input: $input!) { $field(input: \$input) { id } }")

        private val RECORD: Map<MetricsModule, Record> = mapOf(
            MetricsModule.Overview to record("recordOverviewMetrics", "RecordOverviewMetricsInput"),
            MetricsModule.Contributions to record("recordContributionMetrics", "RecordContributionMetricsInput"),
            MetricsModule.Tickets to record("recordTicketMetrics", "RecordTicketMetricsInput"),
            MetricsModule.Velocity to record("recordVelocityMetrics", "RecordVelocityMetricsInput"),
            MetricsModule.Reviews to record("recordReviewMetrics", "RecordReviewMetricsInput"),
        )

        private val SESSION_ENDED = setOf("INVALID_REFRESH_TOKEN", "SESSION_EXPIRED", "SESSION_REVOKED")

        // The client the app talks to the server with: CIO, trusting only kodeline.io certificates.
        fun httpClient(): HttpClient = HttpClient(CIO) {
            engine { https { trustManager = KodelineTrustManager() } }
        }
    }

    // An error without extensions is an unexpected server failure: worth another try.
    private fun JsonObject.toCloudError(): CloudError {
        val message = this["message"]?.jsonPrimitive?.contentOrNull ?: "Kodeline server error"
        val extensions = this["extensions"] as? JsonObject ?: return CloudError.Retryable("UNEXPECTED", message)
        val code = extensions["code"]?.jsonPrimitive?.contentOrNull ?: "UNEXPECTED"
        return when {
            code == "NOT_AUTHENTICATED" -> CloudError.Unauthenticated
            code in SESSION_ENDED -> CloudError.SessionExpired
            code == "TOO_MANY_REQUESTS" -> CloudError.RateLimited(extensions["retryAfterSeconds"]?.jsonPrimitive?.longOrNull?.seconds)
            extensions["retryable"]?.jsonPrimitive?.booleanOrNull != false -> CloudError.Retryable(code, message)
            else -> CloudError.Rejected(code, message, (extensions["violations"] as? JsonArray)?.map { it.jsonPrimitive.content }.orEmpty())
        }
    }

    private fun Raise<CloudError>.malformed(what: String): Nothing = raise(CloudError.Retryable("MALFORMED_ANSWER", "the answer has no $what"))

    private fun Raise<CloudError>.obj(node: JsonObject, name: String): JsonObject = node[name] as? JsonObject ?: malformed(name)

    private fun Raise<CloudError>.array(node: JsonObject, name: String): JsonArray = node[name] as? JsonArray ?: malformed(name)

    private fun Raise<CloudError>.text(node: JsonObject, name: String): String = (node[name] as? JsonPrimitive)?.contentOrNull ?: malformed(name)

    private fun Raise<CloudError>.instant(node: JsonObject, name: String): Instant {
        val text = text(node, name)
        return Either.catch { Instant.parse(text) }.getOrNull() ?: malformed(name)
    }
}
