package io.kodeline.application.readmodel

import io.kodeline.domain.error.CloudError
import io.kodeline.domain.model.CloudAccount
import io.kodeline.domain.model.CloudSettings
import kotlin.time.Instant

// The "Kodeline Cloud" card in Ajustes and the rail's indicator.
data class CloudStatus(val account: CloudAccount?, val settings: CloudSettings, val pending: Int, val lastPushedAt: Instant?) {
    val signedIn: Boolean get() = account != null

    // Sending is on only with both the switch and a session: what the rail shows and what makes
    // "Sincronizar agora" ask first.
    val sharing: Boolean get() = signedIn && settings.sendMetrics
}

// One pass over the queue. stoppedBy: why captures stayed in it; null when it emptied.
data class PublishReport(val published: Int, val rejected: Int, val remaining: Int, val stoppedBy: CloudError?)
