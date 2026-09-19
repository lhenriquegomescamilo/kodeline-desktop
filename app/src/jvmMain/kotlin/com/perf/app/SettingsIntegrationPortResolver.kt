package com.perf.app

import arrow.core.Either
import arrow.core.getOrElse
import arrow.core.left
import com.perf.application.port.IntegrationPortResolver
import com.perf.core.process.CommandRunner
import com.perf.domain.error.SourceControlError
import com.perf.domain.model.AccessMethod
import com.perf.domain.model.Contribution
import com.perf.domain.model.SecretKey
import com.perf.domain.model.Settings
import com.perf.domain.model.SourceIdentity
import com.perf.domain.model.SourceSystem
import com.perf.domain.model.SprintWindow
import com.perf.domain.port.IssueTrackerPort
import com.perf.domain.port.SecretStore
import com.perf.domain.port.SettingsRepository
import com.perf.domain.port.SourceControlPort
import com.perf.infrastructure.github.GitHubCliSourceControl
import com.perf.infrastructure.github.GitHubGraphqlSourceControl
import com.perf.infrastructure.gitlab.GitLabCliSourceControl
import com.perf.infrastructure.gitlab.GitLabRestSourceControl
import com.perf.infrastructure.jira.JiraCliIssueTracker
import com.perf.infrastructure.jira.JiraRestIssueTracker
import io.ktor.client.HttpClient

// Picks the API or CLI adapter for a source from the current settings; tokens are read from the
// secret store at call time, never held in memory here.
class SettingsIntegrationPortResolver(
    private val settingsRepository: SettingsRepository,
    private val secretStore: SecretStore,
    private val http: HttpClient,
    private val runner: CommandRunner,
) : IntegrationPortResolver {
    override suspend fun sourceControl(source: SourceSystem, method: AccessMethod): SourceControlPort {
        val settings = settingsRepository.load().getOrElse { Settings.Default }
        val integration = settings.integration(source)
        val token: suspend () -> String? = { secretStore.get(SecretKey.token(source)).getOrElse { null } }
        val port = when (method) {
            AccessMethod.Api -> when (source) {
                SourceSystem.GitHub -> GitHubGraphqlSourceControl(http, token, integration.organisation)
                SourceSystem.GitLab -> GitLabRestSourceControl(http, token, integration.organisation, integration.instanceUrl.ifBlank { "https://gitlab.com" })
                SourceSystem.Jira -> NotSourceControl(source)
            }
            AccessMethod.Cli -> when (source) {
                SourceSystem.GitHub -> GitHubCliSourceControl(runner, integration.organisation)
                SourceSystem.GitLab -> GitLabCliSourceControl(runner, integration.organisation)
                SourceSystem.Jira -> NotSourceControl(source)
            }
        }
        return ResilientSourceControl(port)
    }

    override suspend fun issueTracker(method: AccessMethod): IssueTrackerPort {
        val settings = settingsRepository.load().getOrElse { Settings.Default }
        val integration = settings.integration(SourceSystem.Jira)
        val credentials: suspend () -> String? = { secretStore.get(SecretKey.token(SourceSystem.Jira)).getOrElse { null } }
        val port = when (method) {
            AccessMethod.Api -> JiraRestIssueTracker(http, credentials, integration.instanceUrl, integration.storyPointsField, unpointedCountsAsOne = settings.metrics.countUnpointedAsOne)
            AccessMethod.Cli -> JiraCliIssueTracker(runner, credentials, integration.storyPointsField, unpointedCountsAsOne = settings.metrics.countUnpointedAsOne)
        }
        return ResilientIssueTracker(port)
    }

    override suspend fun issueTrackerApi(server: String, credentials: String): IssueTrackerPort {
        val settings = settingsRepository.load().getOrElse { Settings.Default }
        return ResilientIssueTracker(JiraRestIssueTracker(http, { credentials }, server, settings.integration(SourceSystem.Jira).storyPointsField, unpointedCountsAsOne = settings.metrics.countUnpointedAsOne))
    }
}

private class NotSourceControl(override val source: SourceSystem) : SourceControlPort {
    private fun <A> fail(): Either<SourceControlError, A> = SourceControlError.Network("${source.name} is not a source control system").left()
    override suspend fun whoAmI(): Either<SourceControlError, SourceIdentity> = fail()
    override suspend fun mergeRequests(me: SourceIdentity, window: SprintWindow): Either<SourceControlError, List<Contribution.MergeRequest>> = fail()
    override suspend fun commits(me: SourceIdentity, window: SprintWindow): Either<SourceControlError, List<Contribution.Commit>> = fail()
    override suspend fun reviews(me: SourceIdentity, window: SprintWindow): Either<SourceControlError, List<Contribution.Review>> = fail()
}
