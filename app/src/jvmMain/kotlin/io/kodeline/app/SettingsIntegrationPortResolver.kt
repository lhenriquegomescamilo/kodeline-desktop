package io.kodeline.app

import arrow.core.Either
import arrow.core.getOrElse
import arrow.core.left
import io.kodeline.application.port.IntegrationPortResolver
import io.kodeline.core.process.CommandRunner
import io.kodeline.domain.error.SourceControlError
import io.kodeline.domain.model.AccessMethod
import io.kodeline.domain.model.Contribution
import io.kodeline.domain.model.SecretKey
import io.kodeline.domain.model.Settings
import io.kodeline.domain.model.SourceIdentity
import io.kodeline.domain.model.SourceSystem
import io.kodeline.domain.model.SprintWindow
import io.kodeline.domain.port.IssueTrackerPort
import io.kodeline.domain.port.SecretStore
import io.kodeline.domain.port.SettingsRepository
import io.kodeline.domain.port.SourceControlPort
import io.kodeline.infrastructure.github.GitHubCliSourceControl
import io.kodeline.infrastructure.github.GitHubGraphqlSourceControl
import io.kodeline.infrastructure.gitlab.GitLabCliSourceControl
import io.kodeline.infrastructure.gitlab.GitLabRestSourceControl
import io.kodeline.infrastructure.jira.JiraCliIssueTracker
import io.kodeline.infrastructure.jira.JiraRestIssueTracker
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
                SourceSystem.GitLab -> GitLabRestSourceControl(http, token, integration.organisation, integration.instanceUrl.ifBlank { GITLAB_DEFAULT_URL })
                SourceSystem.Jira -> NotSourceControl(source)
            }
            AccessMethod.Cli -> when (source) {
                SourceSystem.GitHub -> GitHubCliSourceControl(runner, integration.organisation)
                SourceSystem.GitLab -> GitLabCliSourceControl(runner, integration.organisation, gitLabHost(integration.instanceUrl))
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

private const val GITLAB_DEFAULT_URL = "https://gitlab.com"

// glab names an instance by its host (`--hostname gitlab.example.com`), the settings by URL.
internal fun gitLabHost(instanceUrl: String): String =
    instanceUrl.ifBlank { GITLAB_DEFAULT_URL }.substringAfter("://").substringBefore('/')

private class NotSourceControl(override val source: SourceSystem) : SourceControlPort {
    private fun <A> fail(): Either<SourceControlError, A> = SourceControlError.Network("${source.name} is not a source control system").left()
    override suspend fun whoAmI(): Either<SourceControlError, SourceIdentity> = fail()
    override suspend fun mergeRequests(me: SourceIdentity, window: SprintWindow): Either<SourceControlError, List<Contribution.MergeRequest>> = fail()
    override suspend fun commits(me: SourceIdentity, window: SprintWindow): Either<SourceControlError, List<Contribution.Commit>> = fail()
    override suspend fun reviews(me: SourceIdentity, window: SprintWindow): Either<SourceControlError, List<Contribution.Review>> = fail()
}
