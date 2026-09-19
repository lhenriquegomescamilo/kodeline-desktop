package com.perf.application.usecase

import arrow.core.Either
import arrow.core.raise.either
import arrow.core.raise.ensure
import com.perf.application.AppClock
import com.perf.application.port.IntegrationPortResolver
import com.perf.core.logging.perfLogger
import com.perf.domain.error.DomainError
import com.perf.domain.error.SyncError
import com.perf.domain.event.DomainEvent.IntegrationEvent.AccessMethodChanged
import com.perf.domain.model.AccessMethod
import com.perf.domain.model.BoardId
import com.perf.domain.model.Developer
import com.perf.domain.model.DeveloperId
import com.perf.domain.model.SecretKey
import com.perf.domain.model.SourceIdentity
import com.perf.domain.model.SourceSystem
import com.perf.domain.port.DeveloperRepository
import com.perf.domain.port.DomainEventBus
import com.perf.domain.port.SecretStore
import com.perf.domain.port.SettingsRepository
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
    private val log = perfLogger("$LOG_ROOT.ConfigureIntegration")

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
