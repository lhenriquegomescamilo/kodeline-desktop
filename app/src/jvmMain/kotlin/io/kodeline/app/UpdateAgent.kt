package io.kodeline.app

import arrow.core.Either
import arrow.core.raise.either
import io.kodeline.application.AppClock
import io.kodeline.application.readmodel.UpdateCheck
import io.kodeline.application.usecase.CheckForUpdate
import io.kodeline.core.logging.kodelineLogger
import io.kodeline.domain.error.DomainError
import io.kodeline.domain.port.DesktopNotifierPort
import io.kodeline.domain.port.SettingsRepository
import io.kodeline.infrastructure.persistence.KodelineDatabaseFactory
import io.kodeline.ui.presentation.Strings
import io.kodeline.ui.presentation.resolveLanguage
import java.nio.file.Path
import java.util.Locale
import org.koin.dsl.koinApplication

// `Kodeline --check-updates`: what the system's scheduler runs at login and every 6 hours (see
// OsUpdateAgent), with or without the app open. It checks as the app does at startup, downloading
// with auto-update on, and the first time it finds a version with the app closed it says so through
// the system; with the app open, the app shows it within a minute. Installing is left to the app.
object UpdateAgent {
    private val log = kodelineLogger("io.kodeline.app.UpdateAgent")

    suspend fun run(dataDirectory: Path): Either<DomainError, Unit> = either {
        val installation = AppInstallation.current(dataDirectory)
        val platform = installation.platform ?: return@either
        val database = KodelineDatabaseFactory.open(dataDirectory.resolve(DataDirectory.DATABASE)).bind()
        val koin = koinApplication {
            modules(
                AppGraph.infrastructureModule(database, dataDirectory, System.getenv("PATH").orEmpty(), installation),
                AppGraph.applicationModule(AppClock.system()),
            )
        }.koin
        try {
            val check = koin.get<CheckForUpdate>()(CheckForUpdate.Command(installation.version, platform, installation.downloads.toString())).bind()
            if (check is UpdateCheck.Available && check.first && !AppLock.heldByTheApp(dataDirectory)) {
                Strings.language = resolveLanguage(koin.get<SettingsRepository>().load().bind().language, Locale.getDefault().language)
                val found = check.pending
                val downloadPage = found.update.site + Strings.downloadPagePath
                koin.get<DesktopNotifierPort>().notify(
                    Strings.agentUpdateTitle.replace("%s", found.version.value),
                    if (found.ready) Strings.agentUpdateAuto else Strings.agentUpdateManual.replace("%s", downloadPage.removePrefix("https://")),
                    downloadPage,
                ).onLeft { log.warn { what = "new version not notified"; why = it.message } }
            }
        } finally {
            koin.close()
        }
    }
}
