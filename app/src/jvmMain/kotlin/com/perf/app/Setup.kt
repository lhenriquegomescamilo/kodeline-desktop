package com.perf.app

import arrow.core.getOrElse
import com.perf.application.AppClock
import com.perf.application.event.InMemoryDomainEventBus
import com.perf.application.usecase.ConfigureIntegration
import com.perf.core.logging.Logging
import com.perf.core.logging.LoggingConfig
import com.perf.core.process.ProcessCommandRunner
import com.perf.domain.model.AccessMethod
import com.perf.domain.model.BoardId
import com.perf.domain.model.IntegrationSettings
import com.perf.domain.model.SourceSystem
import com.perf.infrastructure.persistence.PerfDatabaseFactory
import com.perf.infrastructure.persistence.SqlDelightDeveloperRepository
import com.perf.infrastructure.persistence.SqlDelightSettingsRepository
import com.perf.infrastructure.system.SecretStores
import io.ktor.client.HttpClient
import io.ktor.client.engine.cio.CIO
import kotlin.io.path.Path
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

    val dataDirectory = Path(System.getProperty("user.home"), ".performance-tracker")
    val database = PerfDatabaseFactory.open(dataDirectory.resolve("perf.db")).getOrElse { error ->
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
        storyPointsField = options["story-points-field"] ?: IntegrationSettings.DEFAULT_STORY_POINTS_FIELD,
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
