package io.kodeline.apple

import arrow.core.getOrElse
import io.kodeline.app.shared.AppInstallation
import io.kodeline.app.shared.AppLock
import io.kodeline.app.shared.KodelineModules
import io.kodeline.app.shared.SyncCoordinator
import io.kodeline.app.shared.UpdateAgent
import io.kodeline.app.shared.UpdateCoordinator
import io.kodeline.application.AppClock
import io.kodeline.core.logging.Logging
import io.kodeline.core.logging.LoggingConfig
import io.kodeline.core.logging.kodelineLogger
import io.kodeline.core.process.CommandRunner
import io.kodeline.core.process.PosixCommandRunner
import io.kodeline.domain.port.DesktopNotifierPort
import io.kodeline.domain.port.SecretStore
import io.kodeline.infrastructure.kodeline.ReleaseSignatures
import io.kodeline.infrastructure.persistence.KodelineDatabaseFactory
import io.kodeline.infrastructure.persistence.db.KodelineDatabase
import io.kodeline.infrastructure.system.MacOsKeychainSecretStore
import io.kodeline.infrastructure.system.NativeDesktopNotifier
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

// What the SwiftUI app knows about itself, from its Info.plist. executable: the bundle's executable
// when the build updates itself (the release build sets KodelineUpdates); null in development
// builds, like the JVM app run from the sources. production: the release build's KodelineProfile.
data class AppleApp(val version: String, val production: Boolean, val executable: String?)

sealed interface AppleStart {
    data class Started(val graph: AppleGraph) : AppleStart

    data class Failed(val message: String) : AppleStart
}

// The macOS app's composition root: the shared bindings (KodelineModules) plus the native adapters.
// The same data as the JVM app: ~/.kodeline, the keychain items and the update agent.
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

        // Checked in Swift with CryptoKit (Curve25519): base64 of the key's X.509 SubjectPublicKeyInfo.
        val releasePublicKey: String = AppInstallation.RELEASE_PUBLIC_KEY

        // The window's graph, on the main thread. quit: the auto-update's installer waits for the app to end.
        suspend fun start(app: AppleApp, signatures: ReleaseSignatures, quit: () -> Unit): AppleStart = start(app, signatures, quit, home)

        internal suspend fun start(app: AppleApp, signatures: ReleaseSignatures, quit: () -> Unit, dataDirectory: String): AppleStart {
            Logging.configure(LoggingConfig.fromEnv(environment()))
            AppLock.hold(dataDirectory)
            val database = KodelineDatabaseFactory.open("$dataDirectory/kodeline.db").getOrElse { return AppleStart.Failed(it.message) }
            // The CLIs live where a terminal finds them, not where launchd looks.
            val path = ShellPath.resolve(PosixCommandRunner())
            log.debug { what = "shell path resolved"; where = "environment"; metadata("path" to path) }
            val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
            val installation = installation(app, dataDirectory)
            val koin = koinApplication {
                modules(modules(app, database, dataDirectory, path, installation, signatures) + KodelineModules.ui(scope, installation, quit) + module { single<FileSaver> { SavePanelFileSaver() } })
            }.koin
            koin.get<SyncCoordinator>().start()
            koin.get<UpdateCoordinator>().start()
            koin.get<UiViewModels>().start()
            log.info { what = "application started"; where = dataDirectory; why = "main" }
            return AppleStart.Started(AppleGraph(koin, scope))
        }

        // `Kodeline --check-updates`, run by launchd with no window: the failure, or null.
        suspend fun checkForUpdates(app: AppleApp, signatures: ReleaseSignatures): String? {
            val dataDirectory = home
            Logging.configure(LoggingConfig.fromEnv(environment()))
            val database = KodelineDatabaseFactory.open("$dataDirectory/kodeline.db").getOrElse { return it.message }
            val installation = installation(app, dataDirectory)
            val modules = modules(app, database, dataDirectory, environment()["PATH"].orEmpty(), installation, signatures)
            return UpdateAgent.run(modules, installation, dataDirectory).leftOrNull()?.message
        }

        private fun installation(app: AppleApp, dataDirectory: String) = AppInstallation.of(app.version, app.executable, dataDirectory)

        private fun modules(app: AppleApp, database: KodelineDatabase, dataDirectory: String, path: String, installation: AppInstallation, signatures: ReleaseSignatures): List<Module> = listOf(
            KodelineModules.infrastructure(database, dataDirectory, NSHomeDirectory(), installation, app.production),
            KodelineModules.application(AppClock.system()),
            module {
                single<CommandRunner> { PosixCommandRunner(mapOf("PATH" to path)) }
                single { HttpClient(Darwin) { install(ContentNegotiation) { json(Json { ignoreUnknownKeys = true }) } } }
                single<SecretStore> { MacOsKeychainSecretStore(get()) }
                single { signatures }
                single<DesktopNotifierPort> { NativeDesktopNotifier(get()) }
            },
        )

        private fun environment(): Map<String, String> =
            NSProcessInfo.processInfo.environment.entries.associate { (key, value) -> key.toString() to value.toString() }
    }
}
