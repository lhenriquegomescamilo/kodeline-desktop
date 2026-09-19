package com.perf.application.usecase

import arrow.core.Either
import arrow.core.raise.either
import arrow.core.raise.ensureNotNull
import com.perf.application.AppClock
import com.perf.core.logging.perfLogger
import com.perf.domain.error.DomainError
import com.perf.domain.error.SystemError
import com.perf.domain.event.DomainEvent.IntegrationEvent.CliDetected
import com.perf.domain.model.CliTool
import com.perf.domain.model.CliToolName
import com.perf.domain.port.CliLocatorPort
import com.perf.domain.port.CliSetupPort
import com.perf.domain.port.DomainEventBus

// Installs a CLI the user has agreed to install (the UI asks first), then confirms it is on the PATH.
class InstallCliTool(
    private val cliSetup: CliSetupPort,
    private val cliLocator: CliLocatorPort,
    private val bus: DomainEventBus,
    private val clock: AppClock,
) {
    private val log = perfLogger("$LOG_ROOT.InstallCliTool")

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
