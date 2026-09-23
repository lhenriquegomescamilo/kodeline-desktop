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
import io.kodeline.domain.model.SecretKey
import io.kodeline.domain.model.SourceIdentity
import io.kodeline.domain.model.SourceSystem
import io.kodeline.domain.port.DeveloperRepository
import io.kodeline.domain.port.DomainEventBus
import io.kodeline.domain.port.SecretStore
import io.kodeline.domain.port.SettingsRepository
import kotlin.time.Instant

// Saves the source settings and its token, then validates them with whoAmI() and links the
// resulting identity to the developer. The integration is only enabled after validation.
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
        val token: String? = null,
        val tokenExpiresAt: Instant? = null,
    )

    suspend operator fun invoke(command: Command): Either<DomainError, SourceIdentity> = either {
        val previous = settingsRepository.load().bind()
        val previousMethod = previous.accessMethod(command.source)

        if (command.accessMethod == AccessMethod.Api) {
            val key = SecretKey.token(command.source)
            val provided = command.token?.trim()?.takeIf { it.isNotEmpty() }
            if (provided != null) secretStore.put(key, provided).bind()
            ensure(provided != null || secretStore.get(key).bind() != null) { SyncError.NotConfigured("a token is required for API access to ${command.source}") }
        }

        val current = previous.integration(command.source)
        val configured = current
            .configured(command.accessMethod, command.organisation.trim(), command.instanceUrl.trim().trimEnd('/'), command.boardId, command.storyPointsField?.trim() ?: current.storyPointsField, command.tokenExpiresAt)
            .enabled(false)
        settingsRepository.save(previous.withIntegration(configured)).bind()

        val identity = when (command.source) {
            SourceSystem.GitHub, SourceSystem.GitLab -> resolver.sourceControl(command.source, command.accessMethod).whoAmI().mapLeft(SyncError::SourceControl)
            SourceSystem.Jira -> resolver.issueTracker(command.accessMethod).whoAmI().mapLeft(SyncError::IssueTracker)
        }.bind()

        settingsRepository.save(previous.withIntegration(configured.enabled(true))).bind()
        val me = developerRepository.me().bind() ?: Developer.of(DeveloperId("me"), identity.login).bind()
        developerRepository.save(me.linkIdentity(identity)).bind()
        if (previousMethod != command.accessMethod) bus.publish(AccessMethodChanged(command.source, command.accessMethod, clock.now()))

        log.info {
            what = "integration configured"
            where = command.source.name
            who = identity.login
            why = "validated with whoAmI"
            metadata("method" to command.accessMethod.name)
        }
        identity
    }
}
