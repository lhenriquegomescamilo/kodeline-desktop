package io.kodeline.application.port

import io.kodeline.domain.model.AccessMethod
import io.kodeline.domain.model.IntegrationSettings
import io.kodeline.domain.model.SourceSystem
import io.kodeline.domain.port.IssueTrackerPort
import io.kodeline.domain.port.SourceControlPort

// Implemented by the composition root: picks the REST or CLI adapter for a source, reading the
// current settings and secrets. Use cases never name an adapter.
interface IntegrationPortResolver {
    suspend fun sourceControl(source: SourceSystem, method: AccessMethod): SourceControlPort
    suspend fun issueTracker(method: AccessMethod): IssueTrackerPort

    // Ports for settings and a secret not saved yet: the board lookup, and the validation that
    // runs before configuring writes anything.
    suspend fun sourceControl(candidate: IntegrationSettings, token: String?): SourceControlPort
    suspend fun issueTracker(candidate: IntegrationSettings, credentials: String?): IssueTrackerPort
}
