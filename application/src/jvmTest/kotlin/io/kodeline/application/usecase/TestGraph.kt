package io.kodeline.application.usecase

import io.kodeline.application.AppClock
import io.kodeline.application.SprintResolver
import io.kodeline.application.cloud.CloudServer
import io.kodeline.application.cloud.CloudSessionKeeper
import io.kodeline.application.port.IntegrationPortResolver
import io.kodeline.domain.dsl.FixtureTime
import io.kodeline.domain.dsl.developer
import io.kodeline.domain.model.AccessMethod
import io.kodeline.domain.model.BoardId
import io.kodeline.domain.model.IntegrationSettings
import io.kodeline.domain.model.SourceIdentity
import io.kodeline.domain.model.SourceSystem
import io.kodeline.domain.port.IssueTrackerPort
import io.kodeline.domain.port.SourceControlPort
import io.kodeline.domain.port.memory.InMemoryCloudAccountRepository
import io.kodeline.domain.port.memory.InMemoryCloudMetricsRepository
import io.kodeline.domain.port.memory.InMemoryContributionRepository
import io.kodeline.domain.port.memory.InMemoryDeveloperRepository
import io.kodeline.domain.port.memory.InMemoryPendingMetricsRepository
import io.kodeline.domain.port.memory.InMemorySecretStore
import io.kodeline.domain.port.memory.InMemorySettingsRepository
import io.kodeline.domain.port.memory.InMemorySprintRepository
import io.kodeline.domain.port.memory.InMemorySyncLogRepository
import io.kodeline.domain.port.memory.InMemoryTicketRepository
import io.kodeline.domain.port.memory.InMemoryVelocityReportRepository
import io.kodeline.testing.FakeCliLocator
import io.kodeline.testing.FakeCloud
import io.kodeline.testing.FakeCliSetup
import io.kodeline.testing.FakeIssueTracker
import io.kodeline.testing.FakeSourceControl
import io.kodeline.testing.RecordingDomainEventBus
import io.kotest.assertions.arrow.core.shouldBeRight
import kotlin.time.Instant
import kotlinx.datetime.TimeZone

class FakeResolver : IntegrationPortResolver {
    val sourceControls = mutableMapOf<SourceSystem, SourceControlPort>()
    var issueTracker: IssueTrackerPort? = null
    val requested = mutableListOf<Pair<SourceSystem, AccessMethod>>()

    override suspend fun sourceControl(source: SourceSystem, method: AccessMethod): SourceControlPort {
        requested += source to method
        return sourceControls.getValue(source)
    }

    override suspend fun issueTracker(method: AccessMethod): IssueTrackerPort {
        requested += SourceSystem.Jira to method
        return checkNotNull(issueTracker)
    }

    // Settings and secret of every port asked for before anything is saved.
    val candidates = mutableListOf<Pair<IntegrationSettings, String?>>()

    override suspend fun sourceControl(candidate: IntegrationSettings, token: String?): SourceControlPort {
        candidates += candidate to token
        return sourceControls.getValue(candidate.source)
    }

    override suspend fun issueTracker(candidate: IntegrationSettings, credentials: String?): IssueTrackerPort {
        candidates += candidate to credentials
        return checkNotNull(issueTracker)
    }
}

// Everything in-memory, a fixed clock and recorded events: use case specs pin orchestration.
class TestGraph(val now: Instant = FixtureTime.at(2026, 9, 10, 12)) {
    val clock = AppClock({ now }, TimeZone.UTC)
    val settings = InMemorySettingsRepository()
    val developers = InMemoryDeveloperRepository()
    val contributions = InMemoryContributionRepository()
    val tickets = InMemoryTicketRepository()
    val sprints = InMemorySprintRepository()
    val syncLog = InMemorySyncLogRepository()
    val reports = InMemoryVelocityReportRepository()
    val secrets = InMemorySecretStore()
    val bus = RecordingDomainEventBus()
    val cli = FakeCliLocator()
    val cliSetup = FakeCliSetup()
    val resolver = FakeResolver()
    val github = FakeSourceControl(SourceSystem.GitHub, SourceIdentity(SourceSystem.GitHub, "77", "lcamilo"))
    val gitlab = FakeSourceControl(SourceSystem.GitLab, SourceIdentity(SourceSystem.GitLab, "88", "lcamilo-gl"))
    val jira = FakeIssueTracker()

    init {
        resolver.sourceControls[SourceSystem.GitHub] = github
        resolver.sourceControls[SourceSystem.GitLab] = gitlab
        resolver.issueTracker = jira
    }

    val detectCliTools = DetectCliTools(cli, cliSetup, settings, bus, clock)
    val installCliTool = InstallCliTool(cliSetup, cli, bus, clock)
    val configureIntegration = ConfigureIntegration(settings, secrets, developers, resolver, bus, clock)
    val setUpJira = SetUpJira(cliSetup, secrets, configureIntegration)
    val listJiraBoards = ListJiraBoards(resolver, secrets)
    val verifyCliSession = VerifyCliSession(resolver)
    val syncContributions = SyncContributions(settings, developers, resolver, contributions, tickets, sprints, syncLog, bus, clock)
    val computeVelocity = ComputeSprintVelocity(sprints, tickets, settings, reports, bus, clock)
    val closeSprint = CloseSprint(sprints, tickets, settings, bus, clock)
    val sprintResolver = SprintResolver(sprints, settings, clock)
    val overview = GetPerformanceOverview(sprints, sprintResolver, contributions, tickets, developers, syncLog, settings, clock)
    val listContributions = ListContributions(contributions, sprintResolver, developers, settings)
    val listTickets = ListTickets(tickets, sprintResolver, contributions, settings)
    val workNetwork = GetWorkNetwork(tickets, contributions, sprintResolver, developers, settings)
    val velocityHistory = GetVelocityHistory(sprints, tickets, contributions, developers, settings)
    val exportSprintReport = ExportSprintReport(velocityHistory)
    val reviewMetrics = GetReviewMetrics(contributions, sprints, sprintResolver, developers, settings)
    val integrationStatus = GetIntegrationStatus(settings, developers, syncLog, detectCliTools, secrets)
    val saveSettings = SaveSettings(settings, bus, clock)
    val loadSettings = LoadSettings(settings)
    val listSprints = ListSprints(sprintResolver)
    val clearLocalCache = ClearLocalCache(contributions, tickets, sprints, syncLog)

    val cloud = FakeCloud(now = { now })
    val cloudAccounts = InMemoryCloudAccountRepository()
    val pendingMetrics = InMemoryPendingMetricsRepository()
    val cloudMetrics = InMemoryCloudMetricsRepository()
    val keeper = CloudSessionKeeper(cloud, cloudAccounts, secrets, clock)
    val cloudServer = CloudServer(fixed = null, settings)
    val signIn = SignInToCloud(cloud, keeper, pendingMetrics, cloudMetrics, cloudServer, settings, bus, clock)
    val registerCloudAccount = RegisterCloudAccount(cloud, cloudServer, settings, signIn)
    val signOut = SignOutOfCloud(cloud, keeper, pendingMetrics, cloudMetrics, settings, bus, clock)
    val setMetricsSharing = SetMetricsSharing(keeper, settings, bus, clock)
    val captureMetrics = CaptureMetrics(overview, listContributions, listTickets, velocityHistory, reviewMetrics, sprintResolver, pendingMetrics, cloudMetrics, clock)
    val publishMetrics = PublishPendingMetrics(cloud, keeper, pendingMetrics, cloudMetrics, bus, clock)
    val cloudStatus = GetCloudStatus(keeper, pendingMetrics, cloudServer, settings)
    val syncMetricsToCloud = SyncMetricsToCloud(cloudStatus, captureMetrics, publishMetrics)
    val pullMetricsFromCloud = PullMetricsFromCloud(cloudStatus, cloud, keeper, cloudMetrics, bus, clock)

    suspend fun withDeveloper() {
        developers.save(developer { github("lcamilo", externalId = "77"); gitlab("lcamilo-gl", externalId = "88"); jira("acc-1", login = "luis@example.com") }).shouldBeRight()
    }

    suspend fun enable(vararg sources: SourceSystem, board: String? = "12") {
        var current = settings.load().shouldBeRight()
        sources.forEach { source ->
            val integration = current.integration(source)
                .configured(AccessMethod.Api, "kodeline", if (source == SourceSystem.Jira) "https://jira.example.com" else "", board?.let(::BoardId), "customfield_10016", null)
                .enabled(true)
            current = current.withIntegration(integration)
        }
        settings.save(current).shouldBeRight()
    }
}
