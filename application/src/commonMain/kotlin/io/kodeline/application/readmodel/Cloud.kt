package io.kodeline.application.readmodel

import io.kodeline.domain.error.CloudError
import io.kodeline.domain.error.DomainError
import io.kodeline.domain.model.CloudAccount
import io.kodeline.domain.model.CloudSettings
import kotlin.time.Instant

// The "Kodeline Cloud" card in Ajustes and the rail's indicator. serverUrl is where the calls go;
// serverEditable is false in a production build, where the server is compiled in.
data class CloudStatus(
    val account: CloudAccount?,
    val settings: CloudSettings,
    val pending: Int,
    val lastPushedAt: Instant?,
    val serverUrl: String = settings.apiUrl,
    val serverEditable: Boolean = true,
) {
    val signedIn: Boolean get() = account != null

    // Sending is on only with both the switch and a session: what the rail shows and what makes
    // "Sincronizar agora" ask first.
    val sharing: Boolean get() = signedIn && settings.sendMetrics
}

// One pass over the queue. stoppedBy: why captures stayed in it; null when it emptied.
data class PublishReport(val published: Int, val rejected: Int, val remaining: Int, val stoppedBy: CloudError?)

// What a sync cycle did with the Kodeline server, after the local sync. Never a reason for the
// cycle itself to fail.
sealed interface CloudSyncOutcome {
    data object Disabled : CloudSyncOutcome
    // Sending is on but there is no session (never signed in, or it expired).
    data object NotSignedIn : CloudSyncOutcome
    data class Sent(val report: PublishReport) : CloudSyncOutcome
    // Something on this machine failed (the database, the keychain); the queue is as it was.
    data class Failed(val error: DomainError) : CloudSyncOutcome
}

// What a sync cycle downloaded from the account before recalculating. Never a reason for the cycle
// to fail either.
sealed interface CloudPullOutcome {
    data object Disabled : CloudPullOutcome
    // Sending is on but there is no session (it expired).
    data object NotSignedIn : CloudPullOutcome
    // This desktop already had every capture the account holds.
    data object UpToDate : CloudPullOutcome
    data class Downloaded(val count: Int) : CloudPullOutcome
    // The server was unreachable, failing or refused the session; the next sync tries again.
    data class Deferred(val error: CloudError) : CloudPullOutcome
    data class Failed(val error: DomainError) : CloudPullOutcome
}
