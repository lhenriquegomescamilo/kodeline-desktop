package io.kodeline.application.usecase

import arrow.core.Either
import arrow.core.raise.either
import arrow.core.raise.ensureNotNull
import io.kodeline.application.AppClock
import io.kodeline.core.logging.kodelineLogger
import io.kodeline.domain.error.DomainError
import io.kodeline.domain.error.SystemError
import io.kodeline.domain.event.DomainEvent.IntegrationEvent.CliDetected
import io.kodeline.domain.model.CliTool
import io.kodeline.domain.model.CliToolName
import io.kodeline.domain.port.CliLocatorPort
import io.kodeline.domain.port.CliSetupPort
import io.kodeline.domain.port.DomainEventBus

// Installs a CLI the user has agreed to install (the UI asks first), then confirms it is on the PATH.
class InstallCliTool(
    private val cliSetup: CliSetupPort,
    private val cliLocator: CliLocatorPort,
    private val bus: DomainEventBus,
    private val clock: AppClock,
) {
    private val log = kodelineLogger("$LOG_ROOT.InstallCliTool")

    suspend operator fun invoke(tool: CliToolName): Either<DomainError, CliTool> = either {
        val installer = ensureNotNull(cliSetup.installer(tool).bind()) { SystemError.NotSupported("nothing on this machine can install ${tool.command}") }
        cliSetup.install(tool).bind()
        val installed = ensureNotNull(cliLocator.locate(tool).bind()) { SystemError.NotSupported("${tool.command} is still not on the PATH after ${installer.name}") }
        bus.publish(CliDetected(installed, clock.now()))
        log.info {
            what = "cli installed"
            where = installed.path
            why = "user accepted ${installer.commandLine}"
            metadata("tool" to tool.command, "version" to installed.version)
        }
        installed
    }
}
