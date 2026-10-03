package io.kodeline.app

import arrow.core.getOrElse
import io.kodeline.app.shared.SettingsIntegrationPortResolver
import io.kodeline.application.AppClock
import io.kodeline.application.event.InMemoryDomainEventBus
import io.kodeline.application.usecase.ConfigureIntegration
import io.kodeline.core.logging.Logging
import io.kodeline.core.logging.LoggingConfig
import io.kodeline.core.process.ProcessCommandRunner
import io.kodeline.domain.model.AccessMethod
import io.kodeline.domain.model.BoardId
import io.kodeline.domain.model.SourceSystem
import io.kodeline.infrastructure.persistence.KodelineDatabaseFactory
import io.kodeline.infrastructure.persistence.SqlDelightDeveloperRepository
import io.kodeline.infrastructure.persistence.SqlDelightSettingsRepository
import io.kodeline.infrastructure.system.SecretStores
import io.ktor.client.HttpClient
import io.ktor.client.engine.cio.CIO
import kotlin.system.exitProcess
import kotlinx.coroutines.runBlocking

// Headless configuration of one source, the same use case the Ajustes screen calls:
//   --source github|gitlab|jira --method api|cli [--organisation X] [--url U] [--board B]
//   [--story-points-field F] [--token T]
fun main(args: Array<String>) {
    Logging.configure(LoggingConfig.fromEnv(System.getenv()))
    val options = args.toList().windowed(2, 2, partialWindows = false).filter { it[0].startsWith("--") }.associate { it[0].removePrefix("--") to it[1] }
    val source = options["source"]?.let { name -> SourceSystem.entries.firstOrNull { it.name.equals(name, ignoreCase = true) } }
    val method = options["method"]?.let { name -> AccessMethod.entries.firstOrNull { it.name.equals(name, ignoreCase = true) } }
    if (source == null || method == null) {
        System.err.println("uso: --source github|gitlab|jira --method api|cli [--organisation X] [--url U] [--board B] [--story-points-field F] [--token T]")
        exitProcess(64)
    }

    val dataDirectory = DataDirectory.resolve()
    val database = KodelineDatabaseFactory.open(dataDirectory.resolve(DataDirectory.DATABASE)).getOrElse { error ->
        System.err.println("Não foi possível abrir a base: ${error.message}")
        exitProcess(1)
    }
    val runner = ProcessCommandRunner()
    val http = HttpClient(CIO)
    val settings = SqlDelightSettingsRepository(database)
    val secrets = SecretStores.forCurrentOs(runner, dataDirectory)
    val configure = ConfigureIntegration(
        settings, secrets, SqlDelightDeveloperRepository(database),
        SettingsIntegrationPortResolver(settings, secrets, http, runner), InMemoryDomainEventBus(), AppClock.system(),
    )
    val command = ConfigureIntegration.Command(
        source = source,
        accessMethod = method,
        organisation = options["organisation"].orEmpty(),
        instanceUrl = options["url"].orEmpty(),
        boardId = options["board"]?.let(::BoardId),
        storyPointsField = options["story-points-field"],
        token = options["token"],
    )
    val exitCode = runBlocking {
        configure(command).fold(
            { error -> System.err.println("${source.name}: falhou · ${error.message}"); 2 },
            { identity -> println("${source.name}: configurado por ${method.name} como ${identity.login} (${identity.externalId})"); 0 },
        )
    }
    http.close()
    exitProcess(exitCode)
}
