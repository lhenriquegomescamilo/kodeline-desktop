package io.kodeline.app

import arrow.core.Either
import arrow.core.raise.either
import io.kodeline.app.shared.KodelineModules
import io.kodeline.app.shared.SyncCoordinator
import io.kodeline.application.AppClock
import io.kodeline.core.logging.kodelineLogger
import io.kodeline.core.process.CommandRunner
import io.kodeline.core.process.ProcessCommandRunner
import io.kodeline.domain.error.DomainError
import io.kodeline.domain.port.SecretStore
import io.kodeline.infrastructure.persistence.KodelineDatabaseFactory
import io.kodeline.infrastructure.persistence.db.KodelineDatabase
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
// database, graph, scheduler.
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
        ): Either<DomainError, AppGraph> = either {
            val database = KodelineDatabaseFactory.open(dataDirectory.resolve(DataDirectory.DATABASE)).bind()
            // The CLIs live where a terminal finds them, not where the desktop launcher looks.
            val path = ShellPath.resolve(ProcessCommandRunner())
            log.debug { what = "shell path resolved"; where = "environment"; metadata("path" to path) }
            val scope = CoroutineScope(SupervisorJob() + Dispatchers.Swing)
            val koin = koinApplication {
                modules(modules(database, dataDirectory, path, clock) + KodelineModules.ui(scope, BuildProfile.VERSION) + module { single { fileSaver } })
            }.koin
            val graph = AppGraph(koin, scope)
            koin.get<SyncCoordinator>().start()
            koin.get<UiViewModels>().start()
            log.info { what = "application started"; where = dataDirectory.toString(); why = "main" }
            graph
        }

        // Everything but the window's.
        private fun modules(database: KodelineDatabase, dataDirectory: Path, path: String, clock: AppClock): List<Module> = listOf(
            KodelineModules.infrastructure(database),
            KodelineModules.application(clock),
            module {
                single<CommandRunner> { ProcessCommandRunner(mapOf("PATH" to path)) }
                single { HttpClient(CIO) { install(ContentNegotiation) { json(Json { ignoreUnknownKeys = true }) } } }
                single<SecretStore> { SecretStores.forCurrentOs(get(), dataDirectory) }
            },
        )
    }
}
