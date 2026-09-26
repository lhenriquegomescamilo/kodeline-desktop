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
import io.kodeline.application.cloud.canonicalBody
import io.kodeline.application.cloud.contractJson
import io.kodeline.application.cloud.fingerprint
import io.kodeline.application.cloud.newIdempotencyKey
import io.kodeline.application.cloud.toContract
import io.kodeline.application.readmodel.CloudPullOutcome
import io.kodeline.application.readmodel.CloudStatus
import io.kodeline.application.readmodel.CloudSyncOutcome
import io.kodeline.application.readmodel.PublishReport
import io.kodeline.core.logging.KodelineLogger
import io.kodeline.core.logging.kodelineLogger
import io.kodeline.domain.error.CloudError
import io.kodeline.domain.error.DomainError
import io.kodeline.domain.event.DomainEvent
import io.kodeline.domain.model.CloudAccount
import io.kodeline.domain.model.CloudMetrics
import io.kodeline.domain.model.IdempotencyKey
import io.kodeline.domain.model.MetricsCapture
import io.kodeline.domain.model.MetricsModule
import io.kodeline.domain.model.RemoteSnapshotId
import io.kodeline.domain.port.CloudAccountPort
import io.kodeline.domain.port.CloudMetricsRepository
import io.kodeline.domain.port.DomainEventBus
import io.kodeline.domain.port.MetricsDownloadPort
import io.kodeline.domain.port.MetricsUploadPort
import io.kodeline.domain.port.PendingMetricsRepository
import io.kodeline.domain.port.SettingsRepository
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

// Signing in starts a session; the password is used once and never kept. A new session starts
// with no queue, no last pushes and no copy of an account: after a session that expired they may
// belong to another account or server, and nothing tells them apart. Nothing is lost: the first
// download brings back what the account holds, and the queue is recaptured from the local data.
class SignInToCloud(
    private val cloud: CloudAccountPort,
    private val keeper: CloudSessionKeeper,
    private val pending: PendingMetricsRepository,
    private val held: CloudMetricsRepository,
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
        val session = cloud.login(command.email.trim(), command.password).bind()
        pending.clear().bind()
        held.clear().bind()
        val account = keeper.begin(session).bind()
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

// Ends the session here whatever the server says; turns sending off and empties the queue and the
// copy of the account's metrics, so nothing of this account goes out or counts under another.
class SignOutOfCloud(
    private val cloud: CloudAccountPort,
    private val keeper: CloudSessionKeeper,
    private val pending: PendingMetricsRepository,
    private val held: CloudMetricsRepository,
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
        held.clear().bind()
        val settings = settingsRepository.load().bind()
        settingsRepository.save(settings.withCloud(settings.cloud.withMetricsSharing(false))).bind()
        bus.publish(DomainEvent.CloudEvent.SignedOut(clock.now()))
        log.info { what = "signed out of Kodeline"; where = "cloud"; why = "user request" }
    }
}

// The switch "Sincronizar métricas com a conta": it can only be turned on with a session.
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
// the last eight for Velocity) and queues the ones that changed. Unchanged means equal to the last
// capture queued for the same selection or, with none queued, to the last one this desktop sent or
// the newest the account holds. Both count: two desktops whose data differ would otherwise send
// their own version on every sync, each undoing the other. Each queued capture gets its
// idempotency key now, once.
class CaptureMetrics(
    private val overview: GetPerformanceOverview,
    private val contributions: ListContributions,
    private val tickets: ListTickets,
    private val velocity: GetVelocityHistory,
    private val reviews: GetReviewMetrics,
    private val resolver: SprintResolver,
    private val pending: PendingMetricsRepository,
    private val held: CloudMetricsRepository,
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
            val queued = queue.lastOrNull { it.module == module && it.selection == selection }?.bodyHash
            val known = if (queued != null) setOf(queued) else setOfNotNull(pending.lastPushedHash(module, selection).bind(), held.held(module, selection).bind()?.bodyHash)
            (hash !in known).also { changed -> if (changed) pending.enqueue(MetricsCapture(newKey(), module, sprintIds, now, payload, hash)).bind() }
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
    private val held: CloudMetricsRepository,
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
                // What the account now holds is kept too, so the next download skips it.
                val error = push(capture).fold({ it }) { id ->
                    pending.markPushed(capture, clock.now()).bind()
                    held.keep(CloudMetrics.sent(capture, id)).bind()
                    pending.remove(capture.idempotencyKey).bind()
                    published++
                    null
                } ?: continue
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

    private suspend fun push(capture: MetricsCapture): Either<DomainError, RemoteSnapshotId> = keeper.authorized { upload.push(capture, it) }
}

// The sync cycle's first steps, before it recalculates: ask what the account holds and download
// what this desktop lacks into its copy of the account's metrics. Answers an outcome instead of
// failing: the sync goes on whatever happens here.
class PullMetricsFromCloud(
    private val status: GetCloudStatus,
    private val download: MetricsDownloadPort,
    private val keeper: CloudSessionKeeper,
    private val held: CloudMetricsRepository,
    private val bus: DomainEventBus,
    private val clock: AppClock,
) {
    private val log = kodelineLogger("$LOG_ROOT.PullMetricsFromCloud")

    suspend operator fun invoke(): CloudPullOutcome {
        val current = status().getOrElse { return CloudPullOutcome.Failed(it) }
        return when {
            !current.settings.sendMetrics -> CloudPullOutcome.Disabled.also { log.skipped("metrics download skipped", "sending off") }
            !current.signedIn -> CloudPullOutcome.NotSignedIn.also { log.skipped("metrics download skipped", "no account") }
            else -> pull().getOrElse { deferred(it) }
        }
    }

    private suspend fun pull(): Either<DomainError, CloudPullOutcome> = either {
        val latest = keeper.authorized { download.latest(it) }.bind()
        val known = held.heldIds().bind()
        val missing = latest.filter { it.id !in known }
        if (missing.isEmpty()) {
            log.info { what = "no metrics to download"; where = "cloud"; why = "this desktop has what the account holds"; metadata("account" to latest.size) }
            return@either CloudPullOutcome.UpToDate
        }
        var downloaded = 0
        for (batch in missing.chunked(MetricsDownloadPort.MAX_IDS)) {
            val bodies = keeper.authorized { download.fetch(batch.map { it.id }, it) }.bind()
            for (summary in batch) {
                val raw = bodies[summary.id] ?: continue
                // A body that no longer fits the contract is left out; the others still count.
                val payload = Either.catch { canonicalBody(summary.module, raw) }
                    .onLeft { log.warn { what = "downloaded capture unreadable"; where = "cloud"; why = it.message ?: "contract drift"; metadata("module" to summary.module.name, "id" to summary.id.value) } }
                    .getOrNull() ?: continue
                held.keep(CloudMetrics(summary.id, summary.module, summary.sprintIds, summary.capturedAt, payload, fingerprint(payload))).bind()
                downloaded++
            }
        }
        log.info { what = "metrics downloaded"; where = "cloud"; why = "sync"; metadata("downloaded" to downloaded, "missing" to missing.size, "account" to latest.size) }
        CloudPullOutcome.Downloaded(downloaded)
    }

    private suspend fun deferred(error: DomainError): CloudPullOutcome {
        if (error !is CloudError) {
            log.warn { what = "metrics download failed"; where = "cloud"; why = error.message }
            return CloudPullOutcome.Failed(error)
        }
        if (error == CloudError.SessionExpired || error == CloudError.NotSignedIn) bus.publish(DomainEvent.CloudEvent.SessionExpired(clock.now()))
        log.info { what = "metrics download deferred"; where = "cloud"; why = error.message }
        return CloudPullOutcome.Deferred(error)
    }
}

// The sync cycle's last step: with sending on and a session, capture what changed and send the
// queue. Answers an outcome instead of failing: the local sync already happened and stands.
class SyncMetricsToCloud(private val status: GetCloudStatus, private val capture: CaptureMetrics, private val publish: PublishPendingMetrics) {
    private val log = kodelineLogger("$LOG_ROOT.SyncMetricsToCloud")

    suspend operator fun invoke(): CloudSyncOutcome {
        val current = status().getOrElse { return CloudSyncOutcome.Failed(it) }
        return when {
            !current.settings.sendMetrics -> CloudSyncOutcome.Disabled.also { log.skipped("metrics upload skipped", "sending off") }
            !current.signedIn -> CloudSyncOutcome.NotSignedIn.also { log.skipped("metrics upload skipped", "no account") }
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

// A cloud step that did not run: no account, or sending off. Logged, never an error.
private fun KodelineLogger.skipped(step: String, reason: String) = info { what = step; where = "cloud"; why = reason }
