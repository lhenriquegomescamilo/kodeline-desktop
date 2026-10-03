package io.kodeline.domain.model

import arrow.core.Either
import arrow.core.raise.either
import arrow.core.raise.ensure
import io.kodeline.domain.error.ValidationError
import kotlin.jvm.JvmInline
import kotlin.time.Instant

// Sending the metrics to a Kodeline server is opt-in: off until the user turns it on, and only
// with a signed-in account. apiUrl is the server's base URL; its GraphQL endpoint lives under it.
data class CloudSettings(
    val sendMetrics: Boolean = false,
    val apiUrl: String = DEFAULT_API_URL,
) {
    fun withMetricsSharing(on: Boolean): CloudSettings = copy(sendMetrics = on)

    // Only a Kodeline server (see KodelineServer); a blank address goes back to the default.
    fun pointedAt(url: String): Either<ValidationError, CloudSettings> =
        KodelineServer.of(url.ifBlank { DEFAULT_API_URL }).map { copy(apiUrl = it.url) }

    companion object {
        const val DEFAULT_API_URL = "https://api.kodeline.io"
    }
}

// The only servers the desktop talks to: https on kodeline.io or one of its subdomains, with no
// port, path or credentials in the address, so nothing typed or stored can send the password or the
// metrics anywhere else. The certificate the server presents must be one for kodeline.io too.
@JvmInline
value class KodelineServer private constructor(val url: String) {
    companion object {
        const val DOMAIN = "kodeline.io"

        private val ALLOWED = Regex("^https://(?:[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?\\.)*kodeline\\.io$")

        val production = KodelineServer(CloudSettings.DEFAULT_API_URL)

        // The landing page of the same environment: api.kodeline.io → kodeline.io,
        // api-stg.kodeline.io → stg.kodeline.io; any other host is its own site.
        fun siteOf(server: KodelineServer): String {
            val host = server.url.removePrefix("https://")
            val first = host.substringBefore('.')
            val site = when {
                first == "api" -> host.substringAfter('.')
                first.startsWith("api-") -> first.removePrefix("api-") + "." + host.substringAfter('.')
                else -> host
            }
            return "https://$site"
        }

        fun of(raw: String): Either<ValidationError, KodelineServer> = either {
            val url = raw.trim().trimEnd('/').lowercase()
            ensure(ALLOWED.matches(url)) { ValidationError.InvalidFormat("server", raw.trim()) }
            KodelineServer(url)
        }

        // A DNS name of a certificate (subjectAltName) that belongs to kodeline.io: the apex, a
        // subdomain or a wildcard over one.
        fun covers(dnsName: String): Boolean {
            val name = dnsName.lowercase().removePrefix("*.")
            return name == DOMAIN || name.endsWith(".$DOMAIN")
        }
    }
}

@JvmInline
value class CloudAccountId(val value: String)

// Who the session belongs to on the server. No secret: the refresh token lives in the SecretStore
// and the access token only in memory.
data class CloudAccount(val id: CloudAccountId, val email: String, val displayName: String)

// A session as the server hands it out on login or refresh. The refresh token works once: the
// one in a new session replaces the one that was presented.
data class CloudSession(
    val account: CloudAccount,
    val accessToken: String,
    val accessTokenExpiresAt: Instant,
    val refreshToken: String,
    val refreshTokenExpiresAt: Instant,
)

// The modules whose metrics go to the server. The Network screen is a graph, not a metric.
enum class MetricsModule { Overview, Contributions, Tickets, Velocity, Reviews }

// What the server deduplicates a push by. Generated once, when the capture is queued, so every
// retry, even after a restart, sends the same one.
@JvmInline
value class IdempotencyKey(val value: String)

@JvmInline
value class RemoteSnapshotId(val value: String)

// One module's metrics, ready to send: `payload` is the body in the server's contract (JSON) and
// `bodyHash` decides whether it differs from the last one queued or sent for the same selection.
data class MetricsCapture(
    val idempotencyKey: IdempotencyKey,
    val module: MetricsModule,
    val sprintIds: Set<SprintId>,
    val capturedAt: Instant,
    val payload: String,
    val bodyHash: String,
) {
    // The sprints the capture was taken for, as one stable string ("S23,S24").
    val selection: String get() = selectionOf(sprintIds)

    companion object {
        fun selectionOf(sprintIds: Set<SprintId>): String = sprintIds.map { it.value }.sorted().joinToString(",")
    }
}

// A capture the account holds, as the server lists it: without its body.
data class RemoteMetricsSummary(val id: RemoteSnapshotId, val module: MetricsModule, val sprintIds: Set<SprintId>, val capturedAt: Instant) {
    val selection: String get() = MetricsCapture.selectionOf(sprintIds)
}

// The newest capture the account holds for one module and selection, as this desktop knows it:
// downloaded from the account or sent from here. `payload` is the body in the contract, encoded
// the way this desktop encodes its own captures, so `bodyHash` compares with theirs.
data class CloudMetrics(
    val id: RemoteSnapshotId,
    val module: MetricsModule,
    val sprintIds: Set<SprintId>,
    val capturedAt: Instant,
    val payload: String,
    val bodyHash: String,
) {
    val selection: String get() = MetricsCapture.selectionOf(sprintIds)

    companion object {
        // What the account holds once the server took this capture.
        fun sent(capture: MetricsCapture, id: RemoteSnapshotId): CloudMetrics =
            CloudMetrics(id, capture.module, capture.sprintIds, capture.capturedAt, capture.payload, capture.bodyHash)
    }
}
