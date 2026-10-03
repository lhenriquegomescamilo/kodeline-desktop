package io.kodeline.app

import arrow.core.Either
import arrow.core.getOrElse
import arrow.core.raise.either
import io.kodeline.application.AppClock
import io.kodeline.application.cloud.CloudServer
import io.kodeline.application.cloud.CloudSessionKeeper
import io.kodeline.application.cloud.metricsSelections
import io.kodeline.application.event.InMemoryDomainEventBus
import io.kodeline.application.port.IntegrationPortResolver
import io.kodeline.application.usecase.CaptureMetrics
import io.kodeline.application.usecase.CheckForUpdate
import io.kodeline.application.usecase.InstallPendingUpdate
import io.kodeline.application.usecase.RegisterUpdateAgent
import io.kodeline.application.usecase.ClearLocalCache
import io.kodeline.application.usecase.CloseSprint
import io.kodeline.application.usecase.ComputeSprintVelocity
import io.kodeline.application.usecase.ConfigureIntegration
import io.kodeline.application.usecase.DetectCliTools
import io.kodeline.application.usecase.ExportSprintReport
import io.kodeline.application.usecase.GetCloudStatus
import io.kodeline.application.usecase.GetIntegrationStatus
import io.kodeline.application.usecase.GetPerformanceOverview
import io.kodeline.application.usecase.GetReviewMetrics
import io.kodeline.application.usecase.GetWorkNetwork
import io.kodeline.application.usecase.GetVelocityHistory
import io.kodeline.application.usecase.InstallCliTool
import io.kodeline.application.usecase.ListContributions
import io.kodeline.application.usecase.ListJiraBoards
import io.kodeline.application.usecase.ListSprints
import io.kodeline.application.usecase.ListTickets
import io.kodeline.application.usecase.LoadSettings
import io.kodeline.application.usecase.PublishPendingMetrics
import io.kodeline.application.usecase.PullMetricsFromCloud
import io.kodeline.application.usecase.RegisterCloudAccount
import io.kodeline.application.usecase.SaveSettings
import io.kodeline.application.usecase.SetMetricsSharing
import io.kodeline.application.usecase.SetUpJira
import io.kodeline.application.usecase.VerifyCliSession
import io.kodeline.application.usecase.SignInToCloud
import io.kodeline.application.usecase.SignOutOfCloud
import io.kodeline.application.SprintResolver
import io.kodeline.application.usecase.SyncContributions
import io.kodeline.application.usecase.SyncMetricsToCloud
import io.kodeline.core.logging.kodelineLogger
import io.kodeline.core.process.CommandRunner
import io.kodeline.core.process.ProcessCommandRunner
import io.kodeline.domain.error.DomainError
import io.kodeline.domain.model.CliToolName
import io.kodeline.domain.model.IntegrationSettings
import io.kodeline.domain.model.KodelineServer
import io.kodeline.domain.model.SecretKey
import io.kodeline.domain.model.Settings
import io.kodeline.domain.model.SourceSystem
import io.kodeline.domain.port.CliLocatorPort
import io.kodeline.domain.port.CliSetupPort
import io.kodeline.domain.port.CloudAccountPort
import io.kodeline.domain.port.CloudAccountRepository
import io.kodeline.domain.port.CloudMetricsRepository
import io.kodeline.domain.port.ContributionRepository
import io.kodeline.domain.port.DesktopNotifierPort
import io.kodeline.domain.port.DeveloperRepository
import io.kodeline.domain.port.DomainEventBus
import io.kodeline.domain.port.MetricsDownloadPort
import io.kodeline.domain.port.MetricsUploadPort
import io.kodeline.domain.port.PendingMetricsRepository
import io.kodeline.domain.port.PendingUpdateRepository
import io.kodeline.domain.port.ReleasePort
import io.kodeline.domain.port.SecretStore
import io.kodeline.domain.port.SettingsRepository
import io.kodeline.domain.port.SprintRepository
import io.kodeline.domain.port.SyncLogRepository
import io.kodeline.domain.port.TicketRepository
import io.kodeline.domain.port.UpdateAgentPort
import io.kodeline.domain.port.UpdateInstallerPort
import io.kodeline.domain.port.VelocityReportRepository
import io.kodeline.domain.port.memory.InMemoryVelocityReportRepository
import io.kodeline.infrastructure.kodeline.KodelineGraphQlCloud
import io.kodeline.infrastructure.kodeline.Ed25519ReleaseSignatures
import io.kodeline.infrastructure.kodeline.KodelineReleases
import io.kodeline.infrastructure.persistence.KodelineDatabaseFactory
import io.kodeline.infrastructure.persistence.SqlDelightCloudAccountRepository
import io.kodeline.infrastructure.persistence.SqlDelightCloudMetricsRepository
import io.kodeline.infrastructure.persistence.SqlDelightContributionRepository
import io.kodeline.infrastructure.persistence.SqlDelightDeveloperRepository
import io.kodeline.infrastructure.persistence.SqlDelightPendingMetricsRepository
import io.kodeline.infrastructure.persistence.SqlDelightPendingUpdateRepository
import io.kodeline.infrastructure.persistence.SqlDelightSettingsRepository
import io.kodeline.infrastructure.persistence.SqlDelightSprintRepository
import io.kodeline.infrastructure.persistence.SqlDelightSyncLogRepository
import io.kodeline.infrastructure.persistence.SqlDelightTicketRepository
import io.kodeline.infrastructure.persistence.db.KodelineDatabase
import io.kodeline.infrastructure.system.AwtTrayNotifier
import io.kodeline.infrastructure.system.HomebrewCliSetup
import io.kodeline.infrastructure.system.NativeDesktopNotifier
import io.kodeline.infrastructure.system.NativeUpdateInstaller
import io.kodeline.infrastructure.system.OsUpdateAgent
import io.kodeline.infrastructure.system.PathCliLocator
import io.kodeline.infrastructure.system.ShellPath
import io.kodeline.infrastructure.system.SecretStores
import io.kodeline.ui.presentation.FileSaver
import io.kodeline.ui.presentation.ShellViewModel
import io.kodeline.ui.presentation.SyncTrigger
import io.kodeline.ui.presentation.UiViewModels
import io.kodeline.ui.presentation.UpdateStatus
import io.kodeline.ui.presentation.screens.contributions.ContributionsViewModel
import io.kodeline.ui.presentation.screens.network.NetworkViewModel
import io.kodeline.ui.presentation.screens.overview.OverviewViewModel
import io.kodeline.ui.presentation.screens.reviews.ReviewsViewModel
import io.kodeline.ui.presentation.screens.settings.SettingsViewModel
import io.kodeline.ui.presentation.screens.tickets.TicketsViewModel
import io.kodeline.ui.presentation.screens.velocity.VelocityViewModel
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
import org.koin.core.module.dsl.onClose
import org.koin.core.module.dsl.withOptions
import org.koin.core.qualifier.named
import org.koin.dsl.module

// jira-cli reads its API token from JIRA_API_TOKEN: the app supplies it from the secret store
// (the "email:token" it keeps for Jira), so nothing depends on the user's shell profile.
private suspend fun jiraEnvironment(secrets: SecretStore): Map<String, String> =
    secrets.get(SecretKey.token(SourceSystem.Jira)).getOrElse { null }
        ?.substringAfter(':')?.takeIf { it.isNotBlank() }
        ?.let { mapOf("JIRA_API_TOKEN" to it) }
        .orEmpty()

// The only place ports are bound to adapters. Order at startup: logging (done by main),
// database, graph, scheduler, auto-update. quit: closes the app (the auto-update's installer is
// waiting for it).
class AppGraph private constructor(private val koin: Koin, private val scope: CoroutineScope) {
    val ui: UiViewModels get() = koin.get()

    fun close() {
        scope.cancel()
        koin.get<HttpClient>().close()
        koin.close()
    }

    companion object {
        private val log = kodelineLogger("io.kodeline.app.AppGraph")

        suspend fun start(
            dataDirectory: Path,
            clock: AppClock = AppClock.system(),
            fileSaver: FileSaver = AwtFileSaver(),
            quit: () -> Unit = {},
        ): Either<DomainError, AppGraph> = either {
            val database = KodelineDatabaseFactory.open(dataDirectory.resolve(DataDirectory.DATABASE)).bind()
            // The CLIs live where a terminal finds them, not where the desktop launcher looks.
            val path = ShellPath.resolve(ProcessCommandRunner())
            log.debug { what = "shell path resolved"; where = "environment"; metadata("path" to path) }
            val scope = CoroutineScope(SupervisorJob() + Dispatchers.Swing)
            val installation = AppInstallation.current(dataDirectory)
            val koin = koinApplication {
                modules(infrastructureModule(database, dataDirectory, path, installation), applicationModule(clock), uiModule(scope, fileSaver, installation, quit))
            }.koin
            val graph = AppGraph(koin, scope)
            koin.get<SyncCoordinator>().start()
            koin.get<UpdateCoordinator>().start()
            koin.get<UiViewModels>().start()
            log.info { what = "application started"; where = dataDirectory.toString(); why = "main" }
            graph
        }

        // Also the update agent's graph (UpdateAgent), which has no window.
        internal fun infrastructureModule(database: KodelineDatabase, dataDirectory: Path, path: String, installation: AppInstallation): Module = module {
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
            single<PendingMetricsRepository> { SqlDelightPendingMetricsRepository(database) }
            single<CloudMetricsRepository> { SqlDelightCloudMetricsRepository(database) }
            single<CloudAccountRepository> { SqlDelightCloudAccountRepository(database) }
            single { CloudServer(fixed = if (BuildProfile.PRODUCTION) KodelineServer.production else null, get()) }
            // Its own client: the engine's TLS accepts only kodeline.io certificates.
            single(named("kodeline")) { KodelineGraphQlCloud.httpClient() } withOptions { onClose { it?.close() } }
            single {
                val server: CloudServer = get()
                KodelineGraphQlCloud(get(named("kodeline")), apiUrl = server::url, metricsSelections)
            }
            single<CloudAccountPort> { get<KodelineGraphQlCloud>() }
            single<MetricsUploadPort> { ResilientMetricsUpload(get<KodelineGraphQlCloud>()) }
            single<MetricsDownloadPort> { get<KodelineGraphQlCloud>() }
            single<ReleasePort> {
                val server: CloudServer = get()
                KodelineReleases(get(), get(named("kodeline")), apiUrl = server::url, Ed25519ReleaseSignatures(AppInstallation.RELEASE_PUBLIC_KEY))
            }
            single<PendingUpdateRepository> { SqlDelightPendingUpdateRepository(database) }
            single<UpdateInstallerPort> { NativeUpdateInstaller(installation.executable, installation.log.toString(), get()) }
            single<UpdateAgentPort> { OsUpdateAgent(get(), System.getProperty("user.home"), dataDirectory.toString()) }
            single<DesktopNotifierPort> { NativeDesktopNotifier(get(), windowsTray = AwtTrayNotifier()) }
        }

        internal fun applicationModule(clock: AppClock): Module = module {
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
            single { CloudSessionKeeper(get(), get(), get(), get()) }
            single { SignInToCloud(get(), get(), get(), get(), get(), get()) }
            single { RegisterCloudAccount(get(), get(), get(), get()) }
            single { SignOutOfCloud(get(), get(), get(), get(), get(), get(), get()) }
            single { SetMetricsSharing(get(), get(), get(), get()) }
            single { CaptureMetrics(get(), get(), get(), get(), get(), get(), get(), get(), get()) }
            single { PublishPendingMetrics(get(), get(), get(), get(), get(), get()) }
            single { GetCloudStatus(get(), get(), get(), get()) }
            single { SyncMetricsToCloud(get(), get(), get()) }
            single { PullMetricsFromCloud(get(), get(), get(), get(), get(), get()) }
            single { CheckForUpdate(get(), get(), get(), get(), get(), get()) }
            single { InstallPendingUpdate(get(), get(), get(), get()) }
            single { RegisterUpdateAgent(get()) }
        }

        private fun uiModule(scope: CoroutineScope, fileSaver: FileSaver, installation: AppInstallation, quit: () -> Unit): Module = module {
            single { scope }
            single { fileSaver }
            single { SyncCoordinator(get(), get(), get(), get(), get(), get(), get(), get()) }
            single<SyncTrigger> { get<SyncCoordinator>() }
            single {
                val sync: SyncCoordinator = get()
                UpdateCoordinator(installation, get(), get(), get(), get(), get(), exclusive = { block -> sync.exclusive(block) }, get(), quit)
            }
            single<UpdateStatus> { get<UpdateCoordinator>() }
            single { ShellViewModel(get(), get(), get(), get(), get(), get(), get()) }
            single { OverviewViewModel(get(), get(), get()) }
            single { ContributionsViewModel(get(), get(), get()) }
            single { TicketsViewModel(get(), get(), get()) }
            single { VelocityViewModel(get(), get(), get(), get(), get()) }
            single { ReviewsViewModel(get(), get(), get()) }
            single { NetworkViewModel(get(), get(), get()) }
            single { SettingsViewModel(get(), get(), get(), get(), get(), get(), get(), get(), get(), get(), get(), get(), get(), get()) }
            single { UiViewModels(get(), get(), get(), get(), get(), get(), get(), get()) }
        }
    }
}
