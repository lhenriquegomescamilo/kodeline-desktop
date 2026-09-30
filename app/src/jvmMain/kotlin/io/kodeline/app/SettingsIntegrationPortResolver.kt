package io.kodeline.app

import arrow.core.Either
import arrow.core.getOrElse
import arrow.core.left
import io.kodeline.application.port.IntegrationPortResolver
import io.kodeline.core.process.CommandRunner
import io.kodeline.domain.error.SourceControlError
import io.kodeline.domain.model.AccessMethod
import io.kodeline.domain.model.Contribution
import io.kodeline.domain.model.IntegrationSettings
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

// Picks the API or CLI adapter for a source from the current settings, tokens read from the secret
// store at call time and never held in memory here; or for candidate settings and a secret that
// are not saved yet.
class SettingsIntegrationPortResolver(
    private val settingsRepository: SettingsRepository,
    private val secretStore: SecretStore,
    private val http: HttpClient,
    private val runner: CommandRunner,
) : IntegrationPortResolver {
    override suspend fun sourceControl(source: SourceSystem, method: AccessMethod): SourceControlPort =
        buildSourceControl(settings().integration(source).using(method)) { stored(source) }

    override suspend fun issueTracker(method: AccessMethod): IssueTrackerPort {
        val settings = settings()
        return buildIssueTracker(settings, settings.integration(SourceSystem.Jira).using(method)) { stored(SourceSystem.Jira) }
    }

    override suspend fun sourceControl(candidate: IntegrationSettings, token: String?): SourceControlPort =
        buildSourceControl(candidate) { token }

    override suspend fun issueTracker(candidate: IntegrationSettings, credentials: String?): IssueTrackerPort =
        buildIssueTracker(settings(), candidate) { credentials }

    private fun buildSourceControl(integration: IntegrationSettings, token: suspend () -> String?): SourceControlPort {
        val port = when (integration.accessMethod) {
            AccessMethod.Api -> when (integration.source) {
                SourceSystem.GitHub -> GitHubGraphqlSourceControl(http, token, integration.organisation)
                SourceSystem.GitLab -> GitLabRestSourceControl(http, token, integration.organisation, integration.instanceUrl.ifBlank { GITLAB_DEFAULT_URL })
                SourceSystem.Jira -> NotSourceControl(integration.source)
            }
            AccessMethod.Cli -> when (integration.source) {
                SourceSystem.GitHub -> GitHubCliSourceControl(runner, integration.organisation)
                SourceSystem.GitLab -> GitLabCliSourceControl(runner, integration.organisation, gitLabHost(integration.instanceUrl))
                SourceSystem.Jira -> NotSourceControl(integration.source)
            }
        }
        return ResilientSourceControl(port)
    }

    private fun buildIssueTracker(settings: Settings, integration: IntegrationSettings, credentials: suspend () -> String?): IssueTrackerPort {
        val unpointed = settings.metrics.countUnpointedAsOne
        val port = when (integration.accessMethod) {
            AccessMethod.Api -> JiraRestIssueTracker(http, credentials, integration.instanceUrl, integration.storyPointsField, unpointedCountsAsOne = unpointed)
            AccessMethod.Cli -> JiraCliIssueTracker(runner, credentials, integration.storyPointsField, unpointedCountsAsOne = unpointed)
        }
        return ResilientIssueTracker(port)
    }

    private suspend fun settings(): Settings = settingsRepository.load().getOrElse { Settings.Default }
    private suspend fun stored(source: SourceSystem): String? = secretStore.get(SecretKey.token(source)).getOrElse { null }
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
