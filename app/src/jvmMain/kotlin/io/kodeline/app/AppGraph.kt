package io.kodeline.app

import arrow.core.Either
import arrow.core.raise.either
import io.kodeline.app.shared.AppInstallation
import io.kodeline.app.shared.KodelineModules
import io.kodeline.app.shared.SyncCoordinator
import io.kodeline.app.shared.UpdateCoordinator
import io.kodeline.application.AppClock
import io.kodeline.core.logging.kodelineLogger
import io.kodeline.core.process.CommandRunner
import io.kodeline.core.process.ProcessCommandRunner
import io.kodeline.domain.error.DomainError
import io.kodeline.domain.port.DesktopNotifierPort
import io.kodeline.domain.port.SecretStore
import io.kodeline.infrastructure.kodeline.Ed25519ReleaseSignatures
import io.kodeline.infrastructure.kodeline.ReleaseSignatures
import io.kodeline.infrastructure.persistence.KodelineDatabaseFactory
import io.kodeline.infrastructure.persistence.db.KodelineDatabase
import io.kodeline.infrastructure.system.AwtTrayNotifier
import io.kodeline.infrastructure.system.NativeDesktopNotifier
import io.kodeline.infrastructure.system.SecretStores
import io.kodeline.infrastructure.system.ShellPath
import io.kodeline.ui.presentation.FileSaver
import io.kodeline.ui.presentation.UiViewModels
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

// The JVM app's composition root (Windows, Linux, and macOS until the native app): the shared
// bindings (KodelineModules) plus the JVM's adapters. Order at startup: logging (done by main),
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
            val installation = installation(dataDirectory)
            val koin = koinApplication {
                modules(modules(database, dataDirectory, path, installation, clock) + KodelineModules.ui(scope, installation, quit) + module { single { fileSaver } })
            }.koin
            val graph = AppGraph(koin, scope)
            koin.get<SyncCoordinator>().start()
            koin.get<UpdateCoordinator>().start()
            koin.get<UiViewModels>().start()
            log.info { what = "application started"; where = dataDirectory.toString(); why = "main" }
            graph
        }

        // jpackage.app-path: the installed launcher; absent when run from the sources.
        fun installation(dataDirectory: Path): AppInstallation =
            AppInstallation.of(BuildProfile.VERSION, System.getProperty("jpackage.app-path"), dataDirectory.toString())

        // Everything but the window's: also the update agent's graph, which has no window.
        fun modules(database: KodelineDatabase, dataDirectory: Path, path: String, installation: AppInstallation, clock: AppClock): List<Module> = listOf(
            KodelineModules.infrastructure(database, dataDirectory.toString(), System.getProperty("user.home"), installation, BuildProfile.PRODUCTION),
            KodelineModules.application(clock),
            module {
                single<CommandRunner> { ProcessCommandRunner(mapOf("PATH" to path)) }
                single { HttpClient(CIO) { install(ContentNegotiation) { json(Json { ignoreUnknownKeys = true }) } } }
                single<SecretStore> { SecretStores.forCurrentOs(get(), dataDirectory) }
                single<ReleaseSignatures> { Ed25519ReleaseSignatures(AppInstallation.RELEASE_PUBLIC_KEY) }
                single<DesktopNotifierPort> { NativeDesktopNotifier(get(), windowsTray = AwtTrayNotifier()) }
            },
        )
    }
}
