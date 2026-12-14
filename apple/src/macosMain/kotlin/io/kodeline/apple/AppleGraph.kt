package io.kodeline.apple

import arrow.core.getOrElse
import io.kodeline.app.shared.KodelineModules
import io.kodeline.app.shared.SyncCoordinator
import io.kodeline.application.AppClock
import io.kodeline.core.logging.Logging
import io.kodeline.core.logging.LoggingConfig
import io.kodeline.core.logging.kodelineLogger
import io.kodeline.core.process.CommandRunner
import io.kodeline.core.process.PosixCommandRunner
import io.kodeline.domain.port.SecretStore
import io.kodeline.infrastructure.persistence.KodelineDatabaseFactory
import io.kodeline.infrastructure.persistence.db.KodelineDatabase
import io.kodeline.infrastructure.system.MacOsKeychainSecretStore
import io.kodeline.infrastructure.system.RetiredUpdateAgent
import io.kodeline.infrastructure.system.ShellPath
import io.kodeline.ui.presentation.FileSaver
import io.kodeline.ui.presentation.UiViewModels
import io.ktor.client.HttpClient
import io.ktor.client.engine.darwin.Darwin
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.serialization.json.Json
import org.koin.core.Koin
import org.koin.core.module.Module
import org.koin.dsl.koinApplication
import org.koin.dsl.module
import platform.Foundation.NSHomeDirectory
import platform.Foundation.NSProcessInfo


sealed interface AppleStart {
    data class Started(val graph: AppleGraph) : AppleStart

    data class Failed(val message: String) : AppleStart
}

// The macOS app's composition root: the shared bindings (KodelineModules) plus the native adapters.
// The same data as the JVM app: ~/.kodeline and the keychain items.
class AppleGraph private constructor(private val koin: Koin, private val scope: CoroutineScope) {
    val ui: UiViewModels get() = koin.get()

    fun close() {
        scope.cancel()
        koin.get<HttpClient>().close()
        koin.close()
    }

    companion object {
        private val log = kodelineLogger("io.kodeline.apple.AppleGraph")
        private val home: String get() = "${NSHomeDirectory()}/.kodeline"

        // The window's graph, on the main thread. version: the bundle's, shown in the settings.
        suspend fun start(version: String): AppleStart {
            retireUpdateAgent()
            return start(version, home)
        }

        internal suspend fun start(version: String, dataDirectory: String): AppleStart {
            Logging.configure(LoggingConfig.fromEnv(environment()))
            val database = KodelineDatabaseFactory.open("$dataDirectory/kodeline.db").getOrElse { return AppleStart.Failed(it.message) }
            // The CLIs live where a terminal finds them, not where launchd looks.
            val path = ShellPath.resolve(PosixCommandRunner())
            log.debug { what = "shell path resolved"; where = "environment"; metadata("path" to path) }
            val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
            val koin = koinApplication {
                modules(modules(database, path) + KodelineModules.ui(scope, version) + module { single<FileSaver> { SavePanelFileSaver() } })
            }.koin
            koin.get<SyncCoordinator>().start()
            koin.get<UiViewModels>().start()
            log.info { what = "application started"; where = dataDirectory; why = "main" }
            return AppleStart.Started(AppleGraph(koin, scope))
        }

        // Older releases had launchd run `Kodeline --check-updates`: takes that away. Swift calls it
        // alone, with no window, when it is launchd asking.
        suspend fun retireUpdateAgent() = RetiredUpdateAgent.remove(PosixCommandRunner(), NSHomeDirectory(), home)

        private fun modules(database: KodelineDatabase, path: String): List<Module> = listOf(
            KodelineModules.infrastructure(database),
            KodelineModules.application(AppClock.system()),
            module {
                single<CommandRunner> { PosixCommandRunner(mapOf("PATH" to path)) }
                single { HttpClient(Darwin) { install(ContentNegotiation) { json(Json { ignoreUnknownKeys = true }) } } }
                single<SecretStore> { MacOsKeychainSecretStore(get()) }
            },
        )

        private fun environment(): Map<String, String> =
            NSProcessInfo.processInfo.environment.entries.associate { (key, value) -> key.toString() to value.toString() }
    }
}
