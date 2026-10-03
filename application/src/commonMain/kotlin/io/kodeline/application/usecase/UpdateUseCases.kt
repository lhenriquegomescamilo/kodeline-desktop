package io.kodeline.application.usecase

import arrow.core.Either
import arrow.core.left
import arrow.core.right
import arrow.core.raise.either
import arrow.core.raise.ensureNotNull
import io.kodeline.application.AppClock
import io.kodeline.application.cloud.CloudSessionKeeper
import io.kodeline.application.readmodel.UpdateCheck
import io.kodeline.core.logging.kodelineLogger
import io.kodeline.domain.error.CloudError
import io.kodeline.domain.error.DomainError
import io.kodeline.domain.error.UpdateError
import io.kodeline.domain.event.DomainEvent
import io.kodeline.domain.model.AppVersion
import io.kodeline.domain.model.DesktopPlatform
import io.kodeline.domain.model.DownloadLink
import io.kodeline.domain.model.PendingUpdate
import io.kodeline.domain.port.DomainEventBus
import io.kodeline.domain.port.PendingUpdateRepository
import io.kodeline.domain.port.ReleasePort
import io.kodeline.domain.port.SettingsRepository
import io.kodeline.domain.port.UpdateAgentPort
import io.kodeline.domain.port.UpdateInstallerPort

// Asks the Kodeline server for the newest version for this platform. One newer than this app is
// kept as pending and announced the first time it is seen. With auto-update on and a session on an
// account whose beta request was approved, it is downloaded through a signed link into
// `<downloads>/<version>` and verified; without one it stays announced, and the download page of the
// landing (the invite code) is the way to it. Nothing newer forgets whatever was pending. Run by the
// app at startup and by the update agent (another process) every few hours.
class CheckForUpdate(
    private val releases: ReleasePort,
    private val pending: PendingUpdateRepository,
    private val settingsRepository: SettingsRepository,
    private val keeper: CloudSessionKeeper,
    private val bus: DomainEventBus,
    private val clock: AppClock,
) {
    private val log = kodelineLogger("$LOG_ROOT.CheckForUpdate")

    data class Command(val current: AppVersion, val platform: DesktopPlatform, val downloads: String)

    suspend operator fun invoke(command: Command): Either<DomainError, UpdateCheck> = either {
        val latest = releases.latest(command.platform).bind()
        if (latest == null || latest.version <= command.current) {
            pending.clear().bind()
            return@either UpdateCheck.UpToDate
        }
        val known = pending.load().bind()
        val first = known?.version != latest.version
        var found = known?.takeIf { it.update == latest } ?: PendingUpdate(latest)
        pending.save(found).bind()
        if (first) bus.publish(DomainEvent.UpdateEvent.UpdateAvailable(latest.version, clock.now()))
        if (settingsRepository.load().bind().updates.autoInstall && !found.ready) {
            val link = signedLink(command.platform).bind()
            if (link != null && link.version == latest.version && link.sha256 == latest.sha256) {
                val installer = releases.download(latest, link, "${command.downloads}/${latest.version}")
                    .onLeft { bus.publish(DomainEvent.UpdateEvent.UpdateFailed(latest.version, it, clock.now())) }.bind()
                found = found.downloadedTo(installer)
                pending.save(found).bind()
            }
        }
        log.info {
            what = "new version found"
            where = "updates"
            why = if (found.ready) "downloaded and verified" else "announced"
            metadata("current" to command.current.value, "latest" to latest.version.value, "first" to first)
        }
        UpdateCheck.Available(found, first)
    }

    // A link only for a session on an approved account. No session or an account not approved leave
    // the version announced for now (null), not failed.
    private suspend fun signedLink(platform: DesktopPlatform): Either<DomainError, DownloadLink?> {
        if (keeper.account().fold({ return it.left() }, { it }) == null) return null.right()
        return keeper.authorized { token -> releases.link(platform, token) }.fold(
            { error ->
                when {
                    error == CloudError.NotSignedIn || error == CloudError.SessionExpired -> null.right()
                    error is CloudError.Rejected && error.code == ReleasePort.NOT_ALLOWED -> {
                        log.info { what = "update not downloaded"; where = "updates"; why = "the account's beta request is not approved" }
                        null.right()
                    }
                    else -> error.left()
                }
            },
            { it.right() },
        )
    }
}

// Hands the verified installer to the system, which replaces the app once it quits and opens the
// new version. The caller quits the app right after.
class InstallPendingUpdate(
    private val installer: UpdateInstallerPort,
    private val pending: PendingUpdateRepository,
    private val bus: DomainEventBus,
    private val clock: AppClock,
) {
    private val log = kodelineLogger("$LOG_ROOT.InstallPendingUpdate")

    suspend operator fun invoke(): Either<DomainError, AppVersion> = either {
        val found = pending.load().bind()
        val path = ensureNotNull(found?.installer) { UpdateError.NotSupported("no verified installer to install") }
        val version = found.version
        installer.install(path).onLeft { bus.publish(DomainEvent.UpdateEvent.UpdateFailed(version, it, clock.now())) }.bind()
        bus.publish(DomainEvent.UpdateEvent.UpdateInstalling(version, clock.now()))
        log.info { what = "installing update"; where = path; why = "auto-update on"; metadata("version" to version.value) }
        version
    }
}

// Has the operating system run the update agent (`<executable> --check-updates`) at login and every
// few hours, so a new version is found with the app closed too.
class RegisterUpdateAgent(private val agent: UpdateAgentPort) {
    private val log = kodelineLogger("$LOG_ROOT.RegisterUpdateAgent")

    suspend operator fun invoke(executable: String): Either<DomainError, Unit> = either {
        agent.register(executable).bind()
        log.info { what = "update agent registered"; where = executable; why = "app started" }
    }
}
