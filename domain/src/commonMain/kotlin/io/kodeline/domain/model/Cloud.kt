package io.kodeline.domain.model

import kotlin.jvm.JvmInline
import kotlin.time.Instant

// Sending the metrics to a Kodeline server is opt-in: off until the user turns it on, and only
// with a signed-in account. apiUrl is the server's base URL; its GraphQL endpoint lives under it.
data class CloudSettings(
    val sendMetrics: Boolean = false,
    val apiUrl: String = DEFAULT_API_URL,
) {
    fun withMetricsSharing(on: Boolean): CloudSettings = copy(sendMetrics = on)

    // A blank address goes back to the default; a trailing slash is dropped.
    fun pointedAt(url: String): CloudSettings = copy(apiUrl = url.trim().trimEnd('/').ifBlank { DEFAULT_API_URL })

    companion object {
        const val DEFAULT_API_URL = "https://api-stg.kodeline.io"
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
