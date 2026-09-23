package com.perf.app

import arrow.core.Either
import arrow.core.getOrElse
import arrow.core.raise.either
import com.perf.application.AppClock
import com.perf.application.event.InMemoryDomainEventBus
import com.perf.application.port.IntegrationPortResolver
import com.perf.application.usecase.ClearLocalCache
import com.perf.application.usecase.CloseSprint
import com.perf.application.usecase.ComputeSprintVelocity
import com.perf.application.usecase.ConfigureIntegration
import com.perf.application.usecase.DetectCliTools
import com.perf.application.usecase.ExportSprintReport
import com.perf.application.usecase.GetIntegrationStatus
import com.perf.application.usecase.GetPerformanceOverview
import com.perf.application.usecase.GetReviewMetrics
import com.perf.application.usecase.GetWorkNetwork
import com.perf.application.usecase.GetVelocityHistory
import com.perf.application.usecase.InstallCliTool
import com.perf.application.usecase.ListContributions
import com.perf.application.usecase.ListJiraBoards
import com.perf.application.usecase.ListSprints
import com.perf.application.usecase.ListTickets
import com.perf.application.usecase.LoadSettings
import com.perf.application.usecase.SaveSettings
import com.perf.application.usecase.SetUpJira
import com.perf.application.SprintResolver
import com.perf.application.usecase.SyncContributions
import com.perf.core.logging.perfLogger
import com.perf.core.process.CommandRunner
import com.perf.core.process.ProcessCommandRunner
import com.perf.domain.error.DomainError
import com.perf.domain.model.CliToolName
import com.perf.domain.model.SecretKey
import com.perf.domain.model.SourceSystem
import com.perf.domain.port.CliLocatorPort
import com.perf.domain.port.CliSetupPort
import com.perf.domain.port.ContributionRepository
import com.perf.domain.port.DeveloperRepository
import com.perf.domain.port.DomainEventBus
import com.perf.domain.port.SecretStore
import com.perf.domain.port.SettingsRepository
import com.perf.domain.port.SprintRepository
import com.perf.domain.port.SyncLogRepository
import com.perf.domain.port.TicketRepository
import com.perf.domain.port.VelocityReportRepository
import com.perf.domain.port.memory.InMemoryVelocityReportRepository
import com.perf.infrastructure.persistence.PerfDatabaseFactory
import com.perf.infrastructure.persistence.SqlDelightContributionRepository
import com.perf.infrastructure.persistence.SqlDelightDeveloperRepository
import com.perf.infrastructure.persistence.SqlDelightSettingsRepository
import com.perf.infrastructure.persistence.SqlDelightSprintRepository
import com.perf.infrastructure.persistence.SqlDelightSyncLogRepository
import com.perf.infrastructure.persistence.SqlDelightTicketRepository
import com.perf.infrastructure.persistence.db.PerfDatabase
import com.perf.infrastructure.system.HomebrewCliSetup
import com.perf.infrastructure.system.PathCliLocator
import com.perf.infrastructure.system.ShellPath
import com.perf.infrastructure.system.SecretStores
import com.perf.ui.desktop.FileSaver
import com.perf.ui.desktop.ShellViewModel
import com.perf.ui.desktop.SyncTrigger
import com.perf.ui.desktop.UiViewModels
import com.perf.ui.desktop.screens.contributions.ContributionsViewModel
import com.perf.ui.desktop.screens.network.NetworkViewModel
import com.perf.ui.desktop.screens.overview.OverviewViewModel
import com.perf.ui.desktop.screens.reviews.ReviewsViewModel
import com.perf.ui.desktop.screens.settings.SettingsViewModel
import com.perf.ui.desktop.screens.tickets.TicketsViewModel
import com.perf.ui.desktop.screens.velocity.VelocityViewModel
import io.ktor.client.HttpClient
import io.ktor.client.engine.cio.CIO
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.serialization.kotlinx.json.json
import java.nio.file.Path
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.swing.Swing
import kotlinx.serialization.json.Json
import org.koin.core.Koin
import org.koin.core.module.Module
import org.koin.dsl.koinApplication
import org.koin.dsl.module

// jira-cli reads its API token from JIRA_API_TOKEN: the app supplies it from the secret store
// (the "email:token" it keeps for Jira), so nothing depends on the user's shell profile.
private suspend fun jiraEnvironment(secrets: SecretStore): Map<String, String> =
    secrets.get(SecretKey.token(SourceSystem.Jira)).getOrElse { null }
        ?.substringAfter(':')?.takeIf { it.isNotBlank() }
        ?.let { mapOf("JIRA_API_TOKEN" to it) }
        .orEmpty()

// The only place ports are bound to adapters. Order at startup: logging (done by main),
// database, graph, CLI detection, scheduler.
class AppGraph private constructor(private val koin: Koin, private val scope: CoroutineScope) {
    val ui: UiViewModels get() = koin.get()

    fun close() {
        scope.cancel()
        koin.get<HttpClient>().close()
        koin.close()
    }

    companion object {
        private val log = perfLogger("com.perf.app.AppGraph")

        suspend fun start(dataDirectory: Path, clock: AppClock = AppClock.system(), fileSaver: FileSaver = AwtFileSaver()): Either<DomainError, AppGraph> = either {
            val database = PerfDatabaseFactory.open(dataDirectory.resolve(DataDirectory.DATABASE)).bind()
            // The CLIs live where a terminal finds them, not where the desktop launcher looks.
            val path = ShellPath.resolve(ProcessCommandRunner())
            log.debug { what = "shell path resolved"; where = "environment"; metadata("path" to path) }
            val scope = CoroutineScope(SupervisorJob() + Dispatchers.Swing)
            val koin = koinApplication {
                modules(infrastructureModule(database, dataDirectory, path), applicationModule(clock), uiModule(scope, fileSaver))
            }.koin
            val graph = AppGraph(koin, scope)
            koin.get<DetectCliTools>().invoke().bind()
            koin.get<SyncCoordinator>().start()
            koin.get<UiViewModels>().start()
            log.info { what = "application started"; where = dataDirectory.toString(); why = "main" }
            graph
        }

        private fun infrastructureModule(database: PerfDatabase, dataDirectory: Path, path: String): Module = module {
            single<CommandRunner> { ProcessCommandRunner(mapOf("PATH" to path)) }
            single { HttpClient(CIO) { install(ContentNegotiation) { json(Json { ignoreUnknownKeys = true }) } } }
            single<ContributionRepository> { SqlDelightContributionRepository(database) }
            single<TicketRepository> { SqlDelightTicketRepository(database) }
            single<SprintRepository> { SqlDelightSprintRepository(database) }
            single<DeveloperRepository> { SqlDelightDeveloperRepository(database) }
            single<SettingsRepository> { SqlDelightSettingsRepository(database) }
            single<SyncLogRepository> { SqlDelightSyncLogRepository(database) }
            single<VelocityReportRepository> { InMemoryVelocityReportRepository() }
            single<SecretStore> { SecretStores.forCurrentOs(get(), dataDirectory) }
            single<CliLocatorPort> {
                val secrets: SecretStore = get()
                PathCliLocator(get(), environment = { tool -> if (tool == CliToolName.Jira) jiraEnvironment(secrets) else emptyMap() })
            }
            single<CliSetupPort> { HomebrewCliSetup(get()) }
            single<DomainEventBus> { InMemoryDomainEventBus() }
            single<IntegrationPortResolver> { SettingsIntegrationPortResolver(get(), get(), get(), get()) }
        }

        private fun applicationModule(clock: AppClock): Module = module {
            single { clock }
            single { SprintResolver(get(), get(), get()) }
            single { DetectCliTools(get(), get(), get(), get(), get()) }
            single { InstallCliTool(get(), get(), get(), get()) }
            single { SetUpJira(get(), get(), get()) }
            single { ListJiraBoards(get(), get()) }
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

        private fun uiModule(scope: CoroutineScope, fileSaver: FileSaver): Module = module {
            single { scope }
            single { fileSaver }
            single { SyncCoordinator(get(), get(), get(), get(), get(), get()) }
            single<SyncTrigger> { get<SyncCoordinator>() }
            single { ShellViewModel(get(), get(), get(), get(), get()) }
            single { OverviewViewModel(get(), get(), get()) }
            single { ContributionsViewModel(get(), get(), get()) }
            single { TicketsViewModel(get(), get(), get()) }
            single { VelocityViewModel(get(), get(), get(), get(), get()) }
            single { ReviewsViewModel(get(), get(), get()) }
            single { NetworkViewModel(get(), get(), get()) }
            single { SettingsViewModel(get(), get(), get(), get(), get(), get(), get(), get(), get()) }
            single { UiViewModels(get(), get(), get(), get(), get(), get(), get(), get()) }
        }
    }
}
