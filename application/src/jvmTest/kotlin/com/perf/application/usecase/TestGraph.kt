package com.perf.application.usecase

import com.perf.application.AppClock
import com.perf.application.SprintResolver
import com.perf.application.port.IntegrationPortResolver
import com.perf.domain.dsl.FixtureTime
import com.perf.domain.dsl.developer
import com.perf.domain.model.AccessMethod
import com.perf.domain.model.BoardId
import com.perf.domain.model.SourceIdentity
import com.perf.domain.model.SourceSystem
import com.perf.domain.port.IssueTrackerPort
import com.perf.domain.port.SourceControlPort
import com.perf.domain.port.memory.InMemoryContributionRepository
import com.perf.domain.port.memory.InMemoryDeveloperRepository
import com.perf.domain.port.memory.InMemorySecretStore
import com.perf.domain.port.memory.InMemorySettingsRepository
import com.perf.domain.port.memory.InMemorySprintRepository
import com.perf.domain.port.memory.InMemorySyncLogRepository
import com.perf.domain.port.memory.InMemoryTicketRepository
import com.perf.domain.port.memory.InMemoryVelocityReportRepository
import com.perf.testing.FakeCliLocator
import com.perf.testing.FakeCliSetup
import com.perf.testing.FakeIssueTracker
import com.perf.testing.FakeSourceControl
import com.perf.testing.RecordingDomainEventBus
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

    val adHoc = mutableListOf<Pair<String, String>>()

    override suspend fun issueTrackerApi(server: String, credentials: String): IssueTrackerPort {
        adHoc += server to credentials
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
