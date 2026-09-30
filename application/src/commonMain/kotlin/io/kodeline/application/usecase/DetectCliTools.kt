package io.kodeline.application.usecase

import arrow.core.Either
import arrow.core.getOrElse
import arrow.core.raise.either
import io.kodeline.application.AppClock
import io.kodeline.application.readmodel.CliDetection
import io.kodeline.core.logging.kodelineLogger
import io.kodeline.domain.error.PersistenceError
import io.kodeline.domain.event.DomainEvent.IntegrationEvent.CliDetected
import io.kodeline.domain.model.AccessMethod
import io.kodeline.domain.model.CliAuth
import io.kodeline.domain.model.CliToolName
import io.kodeline.domain.port.CliLocatorPort
import io.kodeline.domain.port.CliSetupPort
import io.kodeline.domain.port.DomainEventBus
import io.kodeline.domain.port.SettingsRepository

// Locates gh, glab and jira, who each is signed in as, and who could install a missing one. It
// never changes a source's access method: that is the person's choice when configuring.
class DetectCliTools(
    private val cliLocator: CliLocatorPort,
    private val cliSetup: CliSetupPort,
    private val settingsRepository: SettingsRepository,
    private val bus: DomainEventBus,
    private val clock: AppClock,
) {
    private val log = kodelineLogger("$LOG_ROOT.DetectCliTools")

    suspend operator fun invoke(): Either<PersistenceError, List<CliDetection>> = either {
        val settings = settingsRepository.load().bind()

        val detections = CliToolName.entries.map { tool ->
            val located = cliLocator.locate(tool)
            located.fold(
                { error -> CliDetection(tool, installed = null, auth = null, inUse = false, error = error) },
                { installed ->
                    if (installed == null) {
                        val installer = cliSetup.installer(tool).getOrElse { null }
                        CliDetection(tool, installed = null, auth = null, inUse = false, error = null, installer = installer)
                    } else {
                        bus.publish(CliDetected(installed, clock.now()))
                        val auth = cliLocator.authStatus(installed).getOrElse { CliAuth.NotAuthenticated }
                        CliDetection(tool, installed, auth, inUse = settings.accessMethod(tool.source) == AccessMethod.Cli, error = null)
                    }
                },
            )
        }

        log.debug {
            what = "cli tools detected"
            where = "settings"
            metadata("installed" to detections.count { it.installed != null })
        }
        detections
    }
}
