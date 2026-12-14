package io.kodeline.app.shared

import arrow.core.getOrElse
import io.kodeline.application.AppClock
import io.kodeline.application.SprintResolver
import io.kodeline.application.event.InMemoryDomainEventBus
import io.kodeline.application.port.IntegrationPortResolver
import io.kodeline.application.usecase.ClearLocalCache
import io.kodeline.application.usecase.CloseSprint
import io.kodeline.application.usecase.ComputeSprintVelocity
import io.kodeline.application.usecase.ConfigureIntegration
import io.kodeline.application.usecase.DetectCliTools
import io.kodeline.application.usecase.ExportSprintReport
import io.kodeline.application.usecase.GetIntegrationStatus
import io.kodeline.application.usecase.GetPerformanceOverview
import io.kodeline.application.usecase.GetReviewMetrics
import io.kodeline.application.usecase.GetVelocityHistory
import io.kodeline.application.usecase.GetWorkNetwork
import io.kodeline.application.usecase.InstallCliTool
import io.kodeline.application.usecase.ListContributions
import io.kodeline.application.usecase.ListJiraBoards
import io.kodeline.application.usecase.ListSprints
import io.kodeline.application.usecase.ListTickets
import io.kodeline.application.usecase.LoadSettings
import io.kodeline.application.usecase.SaveSettings
import io.kodeline.application.usecase.SetUpJira
import io.kodeline.application.usecase.SyncContributions
import io.kodeline.application.usecase.VerifyCliSession
import io.kodeline.domain.model.CliToolName
import io.kodeline.domain.model.IntegrationSettings
import io.kodeline.domain.model.SecretKey
import io.kodeline.domain.model.Settings
import io.kodeline.domain.model.SourceSystem
import io.kodeline.domain.port.CliLocatorPort
import io.kodeline.domain.port.CliSetupPort
import io.kodeline.domain.port.ContributionRepository
import io.kodeline.domain.port.DeveloperRepository
import io.kodeline.domain.port.DomainEventBus
import io.kodeline.domain.port.SecretStore
import io.kodeline.domain.port.SettingsRepository
import io.kodeline.domain.port.SprintRepository
import io.kodeline.domain.port.SyncLogRepository
import io.kodeline.domain.port.TicketRepository
import io.kodeline.domain.port.VelocityReportRepository
import io.kodeline.domain.port.memory.InMemoryVelocityReportRepository
import io.kodeline.infrastructure.persistence.SqlDelightContributionRepository
import io.kodeline.infrastructure.persistence.SqlDelightDeveloperRepository
import io.kodeline.infrastructure.persistence.SqlDelightSettingsRepository
import io.kodeline.infrastructure.persistence.SqlDelightSprintRepository
import io.kodeline.infrastructure.persistence.SqlDelightSyncLogRepository
import io.kodeline.infrastructure.persistence.SqlDelightTicketRepository
import io.kodeline.infrastructure.persistence.db.KodelineDatabase
import io.kodeline.infrastructure.system.HomebrewCliSetup
import io.kodeline.infrastructure.system.PathCliLocator
import io.kodeline.ui.presentation.ShellViewModel
import io.kodeline.ui.presentation.SyncTrigger
import io.kodeline.ui.presentation.UiViewModels
import io.kodeline.ui.presentation.screens.contributions.ContributionsViewModel
import io.kodeline.ui.presentation.screens.network.NetworkViewModel
import io.kodeline.ui.presentation.screens.overview.OverviewViewModel
import io.kodeline.ui.presentation.screens.reviews.ReviewsViewModel
import io.kodeline.ui.presentation.screens.settings.SettingsViewModel
import io.kodeline.ui.presentation.screens.tickets.TicketsViewModel
import io.kodeline.ui.presentation.screens.velocity.VelocityViewModel
import kotlinx.coroutines.CoroutineScope
import org.koin.core.module.Module
import org.koin.dsl.module

// jira-cli reads its API token from JIRA_API_TOKEN: the app supplies it from the secret store
// (the "email:token" it keeps for Jira), so nothing depends on the user's shell profile.
private suspend fun jiraEnvironment(secrets: SecretStore): Map<String, String> =
    secrets.get(SecretKey.token(SourceSystem.Jira)).getOrElse { null }
        ?.substringAfter(':')?.takeIf { it.isNotBlank() }
        ?.let { mapOf("JIRA_API_TOKEN" to it) }
        .orEmpty()

// The bindings both composition roots share (AppGraph on the JVM, AppleGraph on macOS). Each root
// adds its platform's own: CommandRunner, the HttpClient for the integrations, SecretStore and, for
// the window, FileSaver.
object KodelineModules {
    fun infrastructure(database: KodelineDatabase): Module = module {
        single<ContributionRepository> { SqlDelightContributionRepository(database) }
        single<TicketRepository> { SqlDelightTicketRepository(database) }
        single<SprintRepository> { SqlDelightSprintRepository(database) }
        single<DeveloperRepository> { SqlDelightDeveloperRepository(database) }
        single<SettingsRepository> { SqlDelightSettingsRepository(database) }
        single<SyncLogRepository> { SqlDelightSyncLogRepository(database) }
        single<VelocityReportRepository> { InMemoryVelocityReportRepository() }
        single<CliLocatorPort> {
            val secrets: SecretStore = get()
            val settings: SettingsRepository = get()
            PathCliLocator(
                get(),
                environment = { tool -> if (tool == CliToolName.Jira) jiraEnvironment(secrets) else emptyMap() },
                glabHost = { IntegrationSettings.gitLabHost(settings.load().getOrElse { Settings.Default }.integration(SourceSystem.GitLab).instanceUrl) },
            )
        }
        single<CliSetupPort> { HomebrewCliSetup(get()) }
        single<DomainEventBus> { InMemoryDomainEventBus() }
        single<IntegrationPortResolver> { SettingsIntegrationPortResolver(get(), get(), get(), get()) }
    }

    fun application(clock: AppClock): Module = module {
        single { clock }
        single { SprintResolver(get(), get(), get()) }
        single { DetectCliTools(get(), get(), get(), get(), get()) }
        single { InstallCliTool(get(), get(), get(), get()) }
        single { SetUpJira(get(), get(), get()) }
        single { ListJiraBoards(get(), get()) }
        single { VerifyCliSession(get()) }
        single { ConfigureIntegration(get(), get(), get(), get(), get(), get()) }
        single { SyncContributions(get(), get(), get(), get(), get(), get(), get(), get(), get()) }
        single { ComputeSprintVelocity(get(), get(), get(), get(), get(), get()) }
        single { CloseSprint(get(), get(), get(), get(), get()) }
        single { GetPerformanceOverview(get(), get(), get(), get(), get(), get(), get(), get()) }
        single { ListContributions(get(), get(), get(), get()) }
        single { ListTickets(get(), get(), get(), get()) }
        single { GetVelocityHistory(get(), get(), get(), get(), get()) }
        single { ExportSprintReport(get()) }
        single { GetReviewMetrics(get(), get(), get(), get(), get()) }
        single { GetWorkNetwork(get(), get(), get(), get(), get()) }
        single { GetIntegrationStatus(get(), get(), get(), get(), get()) }
        single { SaveSettings(get(), get(), get()) }
        single { LoadSettings(get()) }
        single { ListSprints(get()) }
        single { ClearLocalCache(get(), get(), get(), get()) }
    }

    // The window's: scheduler and view models. version: this build's, shown in the settings.
    fun ui(scope: CoroutineScope, version: String): Module = module {
        single { scope }
        single { SyncCoordinator(get(), get(), get(), get(), get(), get()) }
        single<SyncTrigger> { get<SyncCoordinator>() }
        single { ShellViewModel(get(), get(), get(), get(), get(), version) }
        single { OverviewViewModel(get(), get(), get()) }
        single { ContributionsViewModel(get(), get(), get()) }
        single { TicketsViewModel(get(), get(), get()) }
        single { VelocityViewModel(get(), get(), get(), get(), get()) }
        single { ReviewsViewModel(get(), get(), get()) }
        single { NetworkViewModel(get(), get(), get()) }
        single { SettingsViewModel(get(), get(), get(), get(), get(), get(), get(), get(), get(), get()) }
        single { UiViewModels(get(), get(), get(), get(), get(), get(), get(), get()) }
    }
}
