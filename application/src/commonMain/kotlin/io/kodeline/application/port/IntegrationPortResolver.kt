package io.kodeline.application.port

import io.kodeline.domain.model.AccessMethod
import io.kodeline.domain.model.SourceSystem
import io.kodeline.domain.port.IssueTrackerPort
import io.kodeline.domain.port.SourceControlPort

// Implemented by the composition root: picks the REST or CLI adapter for a source, reading the
// current settings and secrets. Use cases never name an adapter.
interface IntegrationPortResolver {
    suspend fun sourceControl(source: SourceSystem, method: AccessMethod): SourceControlPort
    suspend fun issueTracker(method: AccessMethod): IssueTrackerPort

    // An API port for a site and credentials not saved yet (board lookup before configuring).
    suspend fun issueTrackerApi(server: String, credentials: String): IssueTrackerPort
}
