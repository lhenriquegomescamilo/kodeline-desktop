package com.perf.application.port

import com.perf.domain.model.AccessMethod
import com.perf.domain.model.SourceSystem
import com.perf.domain.port.IssueTrackerPort
import com.perf.domain.port.SourceControlPort

// Implemented by the composition root: picks the REST or CLI adapter for a source, reading the
// current settings and secrets. Use cases never name an adapter.
interface IntegrationPortResolver {
    suspend fun sourceControl(source: SourceSystem, method: AccessMethod): SourceControlPort
    suspend fun issueTracker(method: AccessMethod): IssueTrackerPort

    // An API port for a site and credentials not saved yet (board lookup before configuring).
    suspend fun issueTrackerApi(server: String, credentials: String): IssueTrackerPort
}
