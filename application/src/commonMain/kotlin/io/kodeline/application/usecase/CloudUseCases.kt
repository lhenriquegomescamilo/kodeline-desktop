package io.kodeline.application.usecase

import arrow.core.Either
import arrow.core.getOrElse
import arrow.core.left
import arrow.core.raise.Raise
import arrow.core.raise.either
import arrow.core.raise.ensure
import io.kodeline.application.AppClock
import io.kodeline.application.SprintResolver
import io.kodeline.application.cloud.CloudServer
import io.kodeline.application.cloud.CloudSessionKeeper
import io.kodeline.application.cloud.contractJson
import io.kodeline.application.cloud.fingerprint
import io.kodeline.application.cloud.newIdempotencyKey
import io.kodeline.application.cloud.toContract
import io.kodeline.application.readmodel.CloudStatus
import io.kodeline.application.readmodel.CloudSyncOutcome
import io.kodeline.application.readmodel.PublishReport
import io.kodeline.core.logging.kodelineLogger
import io.kodeline.domain.error.CloudError
import io.kodeline.domain.error.DomainError
import io.kodeline.domain.event.DomainEvent
import io.kodeline.domain.model.CloudAccount
import io.kodeline.domain.model.IdempotencyKey
import io.kodeline.domain.model.MetricsCapture
import io.kodeline.domain.model.MetricsModule
import io.kodeline.domain.model.RemoteSnapshotId
import io.kodeline.domain.port.CloudAccountPort
import io.kodeline.domain.port.DomainEventBus
import io.kodeline.domain.port.MetricsUploadPort
import io.kodeline.domain.port.PendingMetricsRepository
import io.kodeline.domain.port.SettingsRepository
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

// Signing in starts a session; the password is used once and never kept.
class SignInToCloud(
    private val cloud: CloudAccountPort,
    private val keeper: CloudSessionKeeper,
    private val server: CloudServer,
    private val settingsRepository: SettingsRepository,
    private val bus: DomainEventBus,
    private val clock: AppClock,
) {
    private val log = kodelineLogger("$LOG_ROOT.SignInToCloud")

    // apiUrl: the server to sign in to, kept in the settings for every later call. Ignored by a
    // production build, whose server is compiled in.
    data class Command(val apiUrl: String, val email: String, val password: String)

    suspend operator fun invoke(command: Command): Either<DomainError, CloudAccount> = either {
        pointAt(server, settingsRepository, command.apiUrl)
        val account = keeper.begin(cloud.login(command.email.trim(), command.password).bind()).bind()
        bus.publish(DomainEvent.CloudEvent.SignedIn(account.email, clock.now()))
        log.info { what = "signed in to Kodeline"; where = "cloud"; who = account.id.value; why = "user request" }
        account
    }
}

class RegisterCloudAccount(
    private val cloud: CloudAccountPort,
    private val server: CloudServer,
    private val settingsRepository: SettingsRepository,
    private val signIn: SignInToCloud,
) {
    data class Command(val apiUrl: String, val email: String, val displayName: String, val password: String)

    // Creates the account and signs in to it, so a new user ends up where a returning one does.
    suspend operator fun invoke(command: Command): Either<DomainError, CloudAccount> = either {
        pointAt(server, settingsRepository, command.apiUrl)
        cloud.register(command.email.trim(), command.displayName.trim(), command.password).bind()
        signIn(SignInToCloud.Command(command.apiUrl, command.email, command.password)).bind()
    }
}

// Saves the server to sign in to, when the build lets it be chosen; refuses anything that is not a
// Kodeline server before the password goes anywhere.
private suspend fun Raise<DomainError>.pointAt(server: CloudServer, settingsRepository: SettingsRepository, apiUrl: String) {
    if (!server.editable) return
    val settings = settingsRepository.load().bind()
    val cloud = settings.cloud.pointedAt(apiUrl).mapLeft { CloudError.ServerNotAllowed(apiUrl.trim()) }.bind()
    settingsRepository.save(settings.withCloud(cloud)).bind()
}

// Ends the session here whatever the server says; turns sending off and empties the queue, so
// nothing captured for this account goes out under another.
class SignOutOfCloud(
    private val cloud: CloudAccountPort,
    private val keeper: CloudSessionKeeper,
    private val pending: PendingMetricsRepository,
    private val settingsRepository: SettingsRepository,
    private val bus: DomainEventBus,
    private val clock: AppClock,
) {
    private val log = kodelineLogger("$LOG_ROOT.SignOutOfCloud")

    suspend operator fun invoke(): Either<DomainError, Unit> = either {
        // Best effort: offline, the refresh token simply stops being used and expires on its own.
        keeper.accessToken().onRight { token -> cloud.logout(token) }
        keeper.end().bind()
        pending.clear().bind()
        val settings = settingsRepository.load().bind()
        settingsRepository.save(settings.withCloud(settings.cloud.withMetricsSharing(false))).bind()
        bus.publish(DomainEvent.CloudEvent.SignedOut(clock.now()))
        log.info { what = "signed out of Kodeline"; where = "cloud"; why = "user request" }
    }
}

// The switch "Enviar métricas ao sincronizar": it can only be turned on with a session.
class SetMetricsSharing(
    private val keeper: CloudSessionKeeper,
    private val settingsRepository: SettingsRepository,
    private val bus: DomainEventBus,
    private val clock: AppClock,
) {
    suspend operator fun invoke(on: Boolean): Either<DomainError, Unit> = either {
        ensure(!on || keeper.account().bind() != null) { CloudError.NotSignedIn }
        val before = settingsRepository.load().bind()
        val after = before.withCloud(before.cloud.withMetricsSharing(on))
        settingsRepository.save(after).bind()
        bus.publish(DomainEvent.SettingsEvent.SettingsSaved(before, after, clock.now()))
    }
}

// Takes each module's metrics as its screen shows them with nothing selected (the active sprint;
// the last eight for Velocity) and queues the ones that changed since the last capture queued or
// sent for the same selection. Each queued capture gets its idempotency key now, once.
class CaptureMetrics(
    private val overview: GetPerformanceOverview,
    private val contributions: ListContributions,
    private val tickets: ListTickets,
    private val velocity: GetVelocityHistory,
    private val reviews: GetReviewMetrics,
    private val resolver: SprintResolver,
    private val pending: PendingMetricsRepository,
    private val clock: AppClock,
    private val newKey: () -> IdempotencyKey = ::newIdempotencyKey,
) {
    private val log = kodelineLogger("$LOG_ROOT.CaptureMetrics")

    // The number of captures queued.
    suspend operator fun invoke(): Either<DomainError, Int> = either {
        val selected = resolver.resolve(emptySet()).bind().ids
        val history = velocity().bind()
        val bodies = listOf(
            Triple(MetricsModule.Overview, selected, contractJson.encodeToString(overview().bind().toContract())),
            Triple(MetricsModule.Contributions, selected, contractJson.encodeToString(contributions().bind().toContract())),
            Triple(MetricsModule.Tickets, selected, contractJson.encodeToString(tickets().bind().toContract())),
            Triple(MetricsModule.Velocity, history.report.series.map { it.sprint.id }.toSet(), contractJson.encodeToString(history.toContract())),
            Triple(MetricsModule.Reviews, selected, contractJson.encodeToString(reviews().bind().toContract())),
        )
        val now = clock.now()
        val queue = pending.pending().bind()
        val queued = bodies.count { (module, sprintIds, payload) ->
            val hash = fingerprint(payload)
            val selection = MetricsCapture.selectionOf(sprintIds)
            val last = queue.lastOrNull { it.module == module && it.selection == selection }?.bodyHash ?: pending.lastPushedHash(module, selection).bind()
            (hash != last).also { changed -> if (changed) pending.enqueue(MetricsCapture(newKey(), module, sprintIds, now, payload, hash)).bind() }
        }
        log.info { what = "metrics captured"; where = "cloud"; why = "sync"; metadata("queued" to queued, "unchanged" to bodies.size - queued) }
        queued
    }
}

// Sends the queue oldest first, one pass at a time. A refused access token gets one refresh; an
// unreachable or failing server leaves the rest for the next sync; a refused capture is dropped.
class PublishPendingMetrics(
    private val upload: MetricsUploadPort,
    private val keeper: CloudSessionKeeper,
    private val pending: PendingMetricsRepository,
    private val bus: DomainEventBus,
    private val clock: AppClock,
) {
    private val log = kodelineLogger("$LOG_ROOT.PublishPendingMetrics")
    private val mutex = Mutex()

    suspend operator fun invoke(): Either<DomainError, PublishReport> = mutex.withLock {
        either {
            var published = 0
            var rejected = 0
            var stoppedBy: CloudError? = null
            for (capture in pending.pending().bind()) {
                val error = push(capture).leftOrNull()
                if (error == null) {
                    pending.markPushed(capture, clock.now()).bind()
                    pending.remove(capture.idempotencyKey).bind()
                    published++
                    continue
                }
                // Anything but the server's answer (the keychain, the database) fails the pass.
                if (error !is CloudError) raise(error)
                when (error) {
                    is CloudError.Rejected -> {
                        pending.remove(capture.idempotencyKey).bind()
                        rejected++
                        bus.publish(DomainEvent.CloudEvent.MetricsRejected(capture.module, error.message, clock.now()))
                        log.warn { what = "capture refused by the server"; where = "cloud"; why = error.message; metadata("module" to capture.module.name) }
                    }
                    is CloudError.Offline, is CloudError.Retryable, is CloudError.RateLimited, CloudError.Unauthenticated,
                    CloudError.SessionExpired, CloudError.NotSignedIn, is CloudError.ServerNotAllowed -> {
                        stoppedBy = error
                        break
                    }
                }
            }
            val remaining = pending.pending().bind().size
            val now = clock.now()
            if (published > 0) bus.publish(DomainEvent.CloudEvent.MetricsPublished(published, now))
            when (val stop = stoppedBy) {
                null -> Unit
                CloudError.SessionExpired, CloudError.NotSignedIn -> bus.publish(DomainEvent.CloudEvent.SessionExpired(now))
                is CloudError.Offline, is CloudError.Retryable, is CloudError.RateLimited, CloudError.Unauthenticated, is CloudError.Rejected,
                is CloudError.ServerNotAllowed ->
                    bus.publish(DomainEvent.CloudEvent.MetricsDeferred(remaining, offline = stop is CloudError.Offline, now))
            }
            log.info { what = "metrics published"; where = "cloud"; why = stoppedBy?.message ?: "queue emptied"; metadata("published" to published, "rejected" to rejected, "remaining" to remaining) }
            PublishReport(published, rejected, remaining, stoppedBy)
        }
    }

    private suspend fun push(capture: MetricsCapture): Either<DomainError, RemoteSnapshotId> {
        val token = keeper.accessToken().getOrElse { return it.left() }
        return upload.push(capture, token).fold(
            { error -> if (error == CloudError.Unauthenticated) keeper.renew().fold({ it.left() }, { upload.push(capture, it) }) else error.left() },
            { Either.Right(it) },
        )
    }
}

// The sync cycle's last step: with sending on and a session, capture what changed and send the
// queue. Answers an outcome instead of failing: the local sync already happened and stands.
class SyncMetricsToCloud(private val status: GetCloudStatus, private val capture: CaptureMetrics, private val publish: PublishPendingMetrics) {
    suspend operator fun invoke(): CloudSyncOutcome {
        val current = status().getOrElse { return CloudSyncOutcome.Failed(it) }
        return when {
            !current.settings.sendMetrics -> CloudSyncOutcome.Disabled
            !current.signedIn -> CloudSyncOutcome.NotSignedIn
            else -> capture().fold({ CloudSyncOutcome.Failed(it) }) {
                publish().fold({ CloudSyncOutcome.Failed(it) }) { report ->
                    if (report.stoppedBy == CloudError.SessionExpired || report.stoppedBy == CloudError.NotSignedIn) CloudSyncOutcome.NotSignedIn
                    else CloudSyncOutcome.Sent(report)
                }
            }
        }
    }
}

class GetCloudStatus(
    private val keeper: CloudSessionKeeper,
    private val pending: PendingMetricsRepository,
    private val server: CloudServer,
    private val settingsRepository: SettingsRepository,
) {
    suspend operator fun invoke(): Either<DomainError, CloudStatus> = either {
        CloudStatus(
            account = keeper.account().bind(),
            settings = settingsRepository.load().bind().cloud,
            pending = pending.pending().bind().size,
            lastPushedAt = pending.lastPushedAt().bind(),
            serverUrl = server.url(),
            serverEditable = server.editable,
        )
    }
}
