package io.kodeline.application.usecase

import arrow.core.Either
import arrow.core.left
import io.kodeline.application.port.IntegrationPortResolver
import io.kodeline.domain.error.DomainError
import io.kodeline.domain.error.SyncError
import io.kodeline.domain.model.AccessMethod
import io.kodeline.domain.model.IntegrationSettings
import io.kodeline.domain.model.SourceIdentity
import io.kodeline.domain.model.SourceSystem

// Who gh or glab is signed in as, for an instance not saved yet: glab answers per host, and the
// one being configured may not be the one in the settings. Nothing is written.
class VerifyCliSession(private val resolver: IntegrationPortResolver) {
    suspend operator fun invoke(source: SourceSystem, instanceUrl: String): Either<DomainError, SourceIdentity> = when (source) {
        SourceSystem.GitHub, SourceSystem.GitLab -> {
            val candidate = IntegrationSettings(source, accessMethod = AccessMethod.Cli, instanceUrl = instanceUrl.trim().trimEnd('/'))
            resolver.sourceControl(candidate, token = null).whoAmI().mapLeft(SyncError::SourceControl)
        }
        // The app writes jira-cli's configuration itself: there is no session to verify first.
        SourceSystem.Jira -> SyncError.NotConfigured("jira-cli is configured by the app").left()
    }
}
