package io.kodeline.application.usecase

import io.kodeline.application.AppClock
import io.kodeline.application.SprintResolver
import arrow.core.Either
import arrow.core.raise.either
import io.kodeline.application.readmodel.IntegrationStatus
import io.kodeline.application.readmodel.SprintOption
import io.kodeline.core.logging.kodelineLogger
import io.kodeline.domain.error.DomainError
import io.kodeline.domain.error.PersistenceError
import io.kodeline.domain.event.DomainEvent
import io.kodeline.domain.model.Appearance
import io.kodeline.domain.model.Theme
import io.kodeline.domain.model.TranslucencySettings
import io.kodeline.domain.model.Language
import io.kodeline.domain.model.MetricsSettings
import io.kodeline.domain.model.SecretKey
import io.kodeline.domain.model.Settings
import io.kodeline.domain.model.SourceSystem
import io.kodeline.domain.model.SyncSettings
import io.kodeline.domain.model.UpdateSettings
import io.kodeline.domain.port.ContributionRepository
import io.kodeline.domain.port.DeveloperRepository
import io.kodeline.domain.port.DomainEventBus
import io.kodeline.domain.port.SecretStore
import io.kodeline.domain.port.SettingsRepository
import io.kodeline.domain.port.SprintRepository
import io.kodeline.domain.port.SyncLogRepository
import io.kodeline.domain.port.TicketRepository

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
    private val log = kodelineLogger("$LOG_ROOT.SaveSettings")

    suspend operator fun invoke(metrics: MetricsSettings, sync: SyncSettings, appearance: Appearance, translucency: TranslucencySettings, language: Language, theme: Theme, storyPointsField: String, updates: UpdateSettings): Either<PersistenceError, Settings> = either {
        val current = settingsRepository.load().bind()
        val updated = current.withMetrics(metrics).withSync(sync).withAppearance(appearance).withTranslucency(translucency).withLanguage(language).withTheme(theme).withUpdates(updates)
            .withIntegration(current.integration(SourceSystem.Jira).withStoryPointsField(storyPointsField))
        settingsRepository.save(updated).bind()
        bus.publish(DomainEvent.SettingsEvent.SettingsSaved(current, updated, clock.now()))
        log.info { what = "settings saved"; where = "settings"; why = "user request"; metadata("sprintLengthDays" to metrics.sprintLengthDays, "frequencyMinutes" to sync.frequencyMinutes, "appearance" to appearance.name, "translucency" to translucency.enabled, "transparency" to translucency.transparency, "blur" to translucency.blur, "language" to language.name, "theme" to theme.name, "autoUpdate" to updates.autoInstall) }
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
    private val log = kodelineLogger("$LOG_ROOT.ClearLocalCache")

    suspend operator fun invoke(): Either<PersistenceError, Unit> = either {
        contributions.clear().bind()
        tickets.clear().bind()
        sprints.clear().bind()
        syncLog.clear().bind()
        log.info { what = "local cache cleared"; where = "persistence"; why = "user request" }
    }
}
