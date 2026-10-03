package io.kodeline.app.shared

import arrow.core.Either
import arrow.core.raise.either
import io.kodeline.application.readmodel.UpdateCheck
import io.kodeline.application.usecase.CheckForUpdate
import io.kodeline.core.logging.kodelineLogger
import io.kodeline.domain.error.DomainError
import io.kodeline.domain.port.DesktopNotifierPort
import io.kodeline.domain.port.SettingsRepository
import io.kodeline.ui.presentation.Strings
import io.kodeline.ui.presentation.resolveLanguage
import io.kodeline.ui.presentation.systemLanguage
import org.koin.core.module.Module
import org.koin.dsl.koinApplication

// `Kodeline --check-updates`: what the system's scheduler runs at login and every 6 hours (see
// OsUpdateAgent), with or without the app open. It checks as the app does at startup, downloading
// with auto-update on, and the first time it finds a version with the app closed it says so through
// the system; with the app open, the app shows it within a minute. Installing is left to the app.
// modules: the composition root's, without the window's (KodelineModules.ui).
object UpdateAgent {
    private val log = kodelineLogger("io.kodeline.app.shared.UpdateAgent")

    suspend fun run(modules: List<Module>, installation: AppInstallation, dataDirectory: String): Either<DomainError, Unit> = either {
        val platform = installation.platform ?: return@either
        val koin = koinApplication { modules(modules) }.koin
        try {
            val check = koin.get<CheckForUpdate>()(CheckForUpdate.Command(installation.version, platform, installation.downloads)).bind()
            if (check is UpdateCheck.Available && check.first && !AppLock.heldByTheApp(dataDirectory)) {
                Strings.language = resolveLanguage(koin.get<SettingsRepository>().load().bind().language, systemLanguage())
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
