package com.perf.application.usecase

import com.perf.application.AppClock
import com.perf.application.SprintResolver
import arrow.core.Either
import arrow.core.raise.either
import com.perf.application.readmodel.IntegrationStatus
import com.perf.application.readmodel.SprintOption
import com.perf.core.logging.perfLogger
import com.perf.domain.error.DomainError
import com.perf.domain.error.PersistenceError
import com.perf.domain.event.DomainEvent
import com.perf.domain.model.Appearance
import com.perf.domain.model.Theme
import com.perf.domain.model.Language
import com.perf.domain.model.MetricsSettings
import com.perf.domain.model.SecretKey
import com.perf.domain.model.Settings
import com.perf.domain.model.SourceSystem
import com.perf.domain.model.SyncSettings
import com.perf.domain.port.ContributionRepository
import com.perf.domain.port.DeveloperRepository
import com.perf.domain.port.DomainEventBus
import com.perf.domain.port.SecretStore
import com.perf.domain.port.SettingsRepository
import com.perf.domain.port.SprintRepository
import com.perf.domain.port.SyncLogRepository
import com.perf.domain.port.TicketRepository

class GetIntegrationStatus(
    private val settingsRepository: SettingsRepository,
    private val developers: DeveloperRepository,
    private val syncLog: SyncLogRepository,
    private val detectCliTools: DetectCliTools,
    private val secrets: SecretStore,
) {
    suspend operator fun invoke(): Either<PersistenceError, IntegrationStatus> = either {
        val cli = detectCliTools().bind()
        // A keychain hiccup reads as "no token" rather than failing the whole screen.
        val stored = SourceSystem.entries.filter { source -> secrets.get(SecretKey.token(source)).getOrNull()?.isNotBlank() == true }.toSet()
        IntegrationStatus(
            settings = settingsRepository.load().bind(),
            identities = developers.me().bind()?.identities?.associateBy { it.source }.orEmpty(),
            lastSync = syncLog.latest().bind(),
            cli = cli,
            storedTokens = stored,
        )
    }
}

// Plain read for screens that only need the settings, without CLI detection.
class LoadSettings(private val settingsRepository: SettingsRepository) {
    suspend operator fun invoke(): Either<PersistenceError, Settings> = settingsRepository.load()
}

class SaveSettings(private val settingsRepository: SettingsRepository, private val bus: DomainEventBus, private val clock: AppClock) {
    private val log = perfLogger("$LOG_ROOT.SaveSettings")

    suspend operator fun invoke(metrics: MetricsSettings, sync: SyncSettings, appearance: Appearance, language: Language, theme: Theme, storyPointsField: String): Either<PersistenceError, Settings> = either {
        val current = settingsRepository.load().bind()
        val updated = current.withMetrics(metrics).withSync(sync).withAppearance(appearance).withLanguage(language).withTheme(theme)
            .withIntegration(current.integration(SourceSystem.Jira).withStoryPointsField(storyPointsField))
        settingsRepository.save(updated).bind()
        bus.publish(DomainEvent.SettingsEvent.SettingsSaved(current, updated, clock.now()))
        log.info { what = "settings saved"; where = "settings"; why = "user request"; metadata("sprintLengthDays" to metrics.sprintLengthDays, "frequencyMinutes" to sync.frequencyMinutes, "appearance" to appearance.name, "language" to language.name, "theme" to theme.name) }
        updated
    }
}

class ListSprints(private val resolver: SprintResolver) {
    suspend operator fun invoke(): Either<DomainError, List<SprintOption>> = resolver.options()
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
