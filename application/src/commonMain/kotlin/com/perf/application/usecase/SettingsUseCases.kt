package com.perf.application.usecase

import arrow.core.Either
import arrow.core.raise.either
import com.perf.application.readmodel.IntegrationStatus
import com.perf.application.readmodel.SprintOption
import com.perf.core.logging.perfLogger
import com.perf.domain.error.PersistenceError
import com.perf.domain.model.MetricsSettings
import com.perf.domain.model.Settings
import com.perf.domain.model.SyncSettings
import com.perf.domain.port.ContributionRepository
import com.perf.domain.port.DeveloperRepository
import com.perf.domain.port.SettingsRepository
import com.perf.domain.port.SprintRepository
import com.perf.domain.port.SyncLogRepository
import com.perf.domain.port.TicketRepository

class GetIntegrationStatus(
    private val settingsRepository: SettingsRepository,
    private val developers: DeveloperRepository,
    private val syncLog: SyncLogRepository,
    private val detectCliTools: DetectCliTools,
) {
    suspend operator fun invoke(): Either<PersistenceError, IntegrationStatus> = either {
        val cli = detectCliTools().bind()
        IntegrationStatus(
            settings = settingsRepository.load().bind(),
            identities = developers.me().bind()?.identities?.associateBy { it.source }.orEmpty(),
            lastSync = syncLog.latest().bind(),
            cli = cli,
        )
    }
}

// Plain read for screens that only need the settings, without CLI detection.
class LoadSettings(private val settingsRepository: SettingsRepository) {
    suspend operator fun invoke(): Either<PersistenceError, Settings> = settingsRepository.load()
}

class SaveSettings(private val settingsRepository: SettingsRepository) {
    private val log = perfLogger("$LOG_ROOT.SaveSettings")

    suspend operator fun invoke(metrics: MetricsSettings, sync: SyncSettings): Either<PersistenceError, Settings> = either {
        val updated = settingsRepository.load().bind().withMetrics(metrics).withSync(sync)
        settingsRepository.save(updated).bind()
        log.info { what = "settings saved"; where = "settings"; why = "user request"; metadata("sprintLengthDays" to metrics.sprintLengthDays, "frequencyMinutes" to sync.frequencyMinutes) }
        updated
    }
}

class ListSprints(private val sprints: SprintRepository) {
    suspend operator fun invoke(): Either<PersistenceError, List<SprintOption>> = either {
        sprints.all().bind().sortedByDescending { it.window.start }.map { it.toOption() }
    }
}

class ClearLocalCache(
    private val contributions: ContributionRepository,
    private val tickets: TicketRepository,
    private val sprints: SprintRepository,
    private val syncLog: SyncLogRepository,
) {
    private val log = perfLogger("$LOG_ROOT.ClearLocalCache")

    suspend operator fun invoke(): Either<PersistenceError, Unit> = either {
        contributions.clear().bind()
        tickets.clear().bind()
        sprints.clear().bind()
        syncLog.clear().bind()
        log.info { what = "local cache cleared"; where = "persistence"; why = "user request" }
    }
}
