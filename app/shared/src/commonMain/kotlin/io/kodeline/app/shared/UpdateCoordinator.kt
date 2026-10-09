package io.kodeline.app.shared

import arrow.core.Either
import arrow.core.getOrElse
import io.kodeline.application.usecase.CheckForUpdate
import io.kodeline.application.usecase.InstallPendingUpdate
import io.kodeline.application.usecase.RegisterUpdateAgent
import io.kodeline.core.logging.kodelineLogger
import io.kodeline.domain.error.DomainError
import io.kodeline.domain.model.AppVersion
import io.kodeline.domain.model.DesktopPlatform
import io.kodeline.domain.model.PendingUpdate
import io.kodeline.domain.model.Settings
import io.kodeline.domain.port.PendingUpdateRepository
import io.kodeline.domain.port.SettingsRepository
import io.kodeline.ui.presentation.UpdateStatus
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem

// The auto-update while the app is open; an app run from the sources never updates itself. At
// startup it registers the update agent with the system's scheduler, checks once and forgets older
// downloads. Then, every minute, it reads the newest version found (the agent, another process, may
// have found it), shows it to the UI and, with auto-update on, gets it downloaded and installs it as
// soon as no sync is running, holding the next one off, and quits so the installer can replace the
// app. A version whose download or install failed is not retried until the next start.
// exclusive: runs its block with no sync running (SyncCoordinator.exclusive).
class UpdateCoordinator(
    private val installation: AppInstallation,
    private val checkForUpdate: CheckForUpdate,
    private val installPendingUpdate: InstallPendingUpdate,
    private val registerUpdateAgent: RegisterUpdateAgent,
    private val pending: PendingUpdateRepository,
    private val settingsRepository: SettingsRepository,
    private val exclusive: suspend (suspend () -> Unit) -> Unit,
    private val scope: CoroutineScope,
    private val quit: () -> Unit,
) : UpdateStatus {
    private val log = kodelineLogger("io.kodeline.app.UpdateCoordinator")
    override val current: AppVersion = installation.version
    private val _available = MutableStateFlow<PendingUpdate?>(null)
    override val available: StateFlow<PendingUpdate?> = _available.asStateFlow()

    fun start() {
        val executable = installation.executable ?: return
        val platform = installation.platform ?: return
        scope.launch {
            registerUpdateAgent(executable).onLeft { log.warn { what = "update agent not registered"; why = it.message } }
            check(platform)
            forgetDownloadsBut(newer()?.version)
            var failed: AppVersion? = null
            while (true) {
                val found = newer()
                _available.value = found
                if (found != null && found.version != failed && autoInstall()) {
                    if (!found.ready) check(platform).onLeft { failed = found.version }
                    else exclusive { installPendingUpdate().fold({ failed = found.version }, { quit() }) }
                }
                delay(1.minutes)
            }
        }
    }

    private suspend fun check(platform: DesktopPlatform): Either<DomainError, Unit> =
        checkForUpdate(CheckForUpdate.Command(installation.version, platform, installation.downloads)).map { }
            .onLeft { log.warn { what = "update check failed"; where = "updates"; why = it.message } }

    private suspend fun newer(): PendingUpdate? = pending.load().getOrNull()?.takeIf { it.version > installation.version }

    private suspend fun autoInstall(): Boolean = settingsRepository.load().getOrElse { Settings.Default }.updates.autoInstall

    private fun forgetDownloadsBut(keep: AppVersion?) {
        val downloads = Path(installation.downloads)
        if (!SystemFileSystem.exists(downloads)) return
        Either.catch { SystemFileSystem.list(downloads).filter { it.name != keep?.value }.forEach(::deleteRecursively) }
            .onLeft { log.warn { what = "old downloads not removed"; where = installation.downloads; why = it.message ?: "" } }
    }

    private fun deleteRecursively(path: Path) {
        if (SystemFileSystem.metadataOrNull(path)?.isDirectory == true) SystemFileSystem.list(path).forEach(::deleteRecursively)
        SystemFileSystem.delete(path, mustExist = false)
    }
}
