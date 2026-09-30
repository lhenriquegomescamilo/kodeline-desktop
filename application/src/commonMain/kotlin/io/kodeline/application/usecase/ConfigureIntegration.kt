package io.kodeline.application.usecase

import arrow.core.Either
import arrow.core.raise.either
import arrow.core.raise.ensure
import io.kodeline.application.AppClock
import io.kodeline.application.port.IntegrationPortResolver
import io.kodeline.core.logging.kodelineLogger
import io.kodeline.domain.error.DomainError
import io.kodeline.domain.error.SyncError
import io.kodeline.domain.event.DomainEvent.IntegrationEvent.AccessMethodChanged
import io.kodeline.domain.model.AccessMethod
import io.kodeline.domain.model.BoardId
import io.kodeline.domain.model.Developer
import io.kodeline.domain.model.DeveloperId
import io.kodeline.domain.model.IntegrationSettings
import io.kodeline.domain.model.SecretKey
import io.kodeline.domain.model.SourceIdentity
import io.kodeline.domain.model.SourceSystem
import io.kodeline.domain.model.SprintWindow
import io.kodeline.domain.port.DeveloperRepository
import io.kodeline.domain.port.DomainEventBus
import io.kodeline.domain.port.SecretStore
import io.kodeline.domain.port.SettingsRepository
import kotlin.time.Instant
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.minus

// Validates the source settings and token with the ports a sync would use, and only then saves
// them, enables the integration and links the identity to the developer. A failed validation
// writes nothing, so reconfiguring never breaks an integration that works.
class ConfigureIntegration(
    private val settingsRepository: SettingsRepository,
    private val secretStore: SecretStore,
    private val developerRepository: DeveloperRepository,
    private val resolver: IntegrationPortResolver,
    private val bus: DomainEventBus,
    private val clock: AppClock,
) {
    private val log = kodelineLogger("$LOG_ROOT.ConfigureIntegration")

    data class Command(
        val source: SourceSystem,
        val accessMethod: AccessMethod,
        val organisation: String = "",
        val instanceUrl: String = "",
        val boardId: BoardId? = null,
        // null keeps the field already configured (Jira setup never resets it).
        val storyPointsField: String? = null,
        // null or blank keeps the token already in the keychain.
        val token: String? = null,
        val tokenExpiresAt: Instant? = null,
    )

    suspend operator fun invoke(command: Command): Either<DomainError, SourceIdentity> = either {
        val previous = settingsRepository.load().bind()
        val current = previous.integration(command.source)
        val key = SecretKey.token(command.source)
        val provided = command.token?.trim()?.takeIf { it.isNotEmpty() }
        val token = provided ?: secretStore.get(key).bind()
        ensure(command.accessMethod == AccessMethod.Cli || token != null) { SyncError.NotConfigured("a token is required for API access to ${command.source}") }

        val configured = current
            .configured(command.accessMethod, command.organisation.trim(), command.instanceUrl.trim().trimEnd('/'), command.boardId, command.storyPointsField?.trim() ?: current.storyPointsField, command.tokenExpiresAt)
            .enabled(true)
        val identity = validate(configured, token).bind()

        if (provided != null) secretStore.put(key, provided).bind()
        settingsRepository.save(previous.withIntegration(configured)).bind()
        val me = developerRepository.me().bind() ?: Developer.of(DeveloperId("me"), identity.login).bind()
        developerRepository.save(me.linkIdentity(identity)).bind()
        if (current.accessMethod != command.accessMethod) bus.publish(AccessMethodChanged(command.source, command.accessMethod, clock.now()))

        log.info {
            what = "integration configured"
            where = command.source.name
            who = identity.login
            why = "validated before saving"
            metadata("method" to command.accessMethod.name)
        }
        identity
    }

    // whoAmI accepts any valid token; two days of merge requests also prove the organisation or
    // group exists and the token may read it.
    private suspend fun validate(candidate: IntegrationSettings, token: String?): Either<DomainError, SourceIdentity> = either {
        when (candidate.source) {
            SourceSystem.GitHub, SourceSystem.GitLab -> {
                val port = resolver.sourceControl(candidate, token)
                val identity = port.whoAmI().mapLeft(SyncError::SourceControl).bind()
                val today = clock.today()
                port.mergeRequests(identity, SprintWindow.of(today.minus(1, DateTimeUnit.DAY), today).bind()).mapLeft(SyncError::SourceControl).bind()
                identity
            }
            SourceSystem.Jira -> resolver.issueTracker(candidate, token).whoAmI().mapLeft(SyncError::IssueTracker).bind()
        }
    }
}
