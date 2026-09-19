package com.perf.application.usecase

import arrow.core.Either
import arrow.core.getOrElse
import arrow.core.raise.either
import com.perf.application.AppClock
import com.perf.application.readmodel.CliDetection
import com.perf.core.logging.perfLogger
import com.perf.domain.error.PersistenceError
import com.perf.domain.event.DomainEvent.IntegrationEvent.AccessMethodChanged
import com.perf.domain.event.DomainEvent.IntegrationEvent.CliDetected
import com.perf.domain.model.AccessMethod
import com.perf.domain.model.CliAuth
import com.perf.domain.model.CliToolName
import com.perf.domain.model.SourceSystem
import com.perf.domain.port.CliLocatorPort
import com.perf.domain.port.CliSetupPort
import com.perf.domain.port.DomainEventBus
import com.perf.domain.port.SettingsRepository

// Runs at startup: locates gh, glab and jira; when "prefer CLI" is on and a tool is
// authenticated, that source switches to CLI access.
class DetectCliTools(
    private val cliLocator: CliLocatorPort,
    private val cliSetup: CliSetupPort,
    private val settingsRepository: SettingsRepository,
    private val bus: DomainEventBus,
    private val clock: AppClock,
) {
    private val log = perfLogger("$LOG_ROOT.DetectCliTools")

    suspend operator fun invoke(): Either<PersistenceError, List<CliDetection>> = either {
        var settings = settingsRepository.load().bind()
        val switched = mutableListOf<SourceSystem>()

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
                        val current = settings.accessMethod(tool.source)
                        if (settings.sync.preferCli && auth is CliAuth.Authenticated && current != AccessMethod.Cli) {
                            settings = settings.withAccessMethod(tool.source, AccessMethod.Cli)
                            switched += tool.source
                        }
                        CliDetection(tool, installed, auth, inUse = settings.accessMethod(tool.source) == AccessMethod.Cli, error = null)
                    }
                },
            )
        }

        if (switched.isNotEmpty()) {
            settingsRepository.save(settings).bind()
            switched.forEach { bus.publish(AccessMethodChanged(it, AccessMethod.Cli, clock.now())) }
        }

        log.info {
            what = "cli tools detected"
            where = "startup"
            why = "prefer cli = ${settings.sync.preferCli}"
            metadata("installed" to detections.count { it.installed != null }, "switched" to switched.joinToString())
        }
        detections
    }
}
