package io.kodeline.domain.port.memory

import arrow.core.Either
import arrow.core.right
import io.kodeline.domain.error.PersistenceError
import io.kodeline.domain.error.SecretStoreError
import io.kodeline.domain.model.Contribution
import io.kodeline.domain.model.ContributionFilter
import io.kodeline.domain.model.ContributionId
import io.kodeline.domain.model.CloudAccount
import io.kodeline.domain.model.CloudMetrics
import io.kodeline.domain.model.Developer
import io.kodeline.domain.model.IdempotencyKey
import io.kodeline.domain.model.MetricsCapture
import io.kodeline.domain.model.MetricsModule
import io.kodeline.domain.model.PendingUpdate
import io.kodeline.domain.model.RemoteSnapshotId
import io.kodeline.domain.model.SecretKey
import io.kodeline.domain.model.Settings
import io.kodeline.domain.model.SourceSystem
import io.kodeline.domain.model.Sprint
import io.kodeline.domain.model.SprintId
import io.kodeline.domain.model.SprintState
import io.kodeline.domain.model.SprintWindow
import io.kodeline.domain.model.SyncLogEntry
import io.kodeline.domain.model.Ticket
import io.kodeline.domain.model.TicketKey
import io.kodeline.domain.model.VelocityReport
import io.kodeline.domain.port.CloudAccountRepository
import io.kodeline.domain.port.CloudMetricsRepository
import io.kodeline.domain.port.ContributionRepository
import io.kodeline.domain.port.DeveloperRepository
import io.kodeline.domain.port.PendingMetricsRepository
import io.kodeline.domain.port.PendingUpdateRepository
import io.kodeline.domain.port.SecretStore
import io.kodeline.domain.port.SettingsRepository
import io.kodeline.domain.port.SprintRepository
import io.kodeline.domain.port.SyncLogRepository
import io.kodeline.domain.port.TicketRepository
import io.kodeline.domain.port.VelocityReportRepository
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.datetime.TimeZone
import kotlin.time.Instant

// Fakes for tests and fallback where no driver exists. Window checks use UTC day boundaries.

class InMemoryContributionRepository : ContributionRepository {
    private val mutex = Mutex()
    private val items = LinkedHashMap<ContributionId, Contribution>()

    override suspend fun upsertAll(items: List<Contribution>): Either<PersistenceError, Int> = mutex.withLock {
        items.forEach { this.items[it.id] = it }
        items.size.right()
    }

    override suspend fun inWindow(window: SprintWindow, filter: ContributionFilter): Either<PersistenceError, List<Contribution>> = mutex.withLock {
        items.values
            .filter { window.contains(it.occurredAt, TimeZone.UTC) && filter.matches(it) }
            .sortedByDescending { it.occurredAt }
            .right()
    }

    override suspend fun recent(limit: Int, filter: ContributionFilter): Either<PersistenceError, List<Contribution>> = mutex.withLock {
        items.values.filter(filter::matches).sortedByDescending { it.occurredAt }.take(limit).right()
    }

    override suspend fun clear(): Either<PersistenceError, Unit> = mutex.withLock { items.clear().right() }
}

class InMemoryTicketRepository : TicketRepository {
    private val mutex = Mutex()
    private val items = LinkedHashMap<TicketKey, Ticket>()

    override suspend fun upsertAll(items: List<Ticket>): Either<PersistenceError, Int> = mutex.withLock {
        items.forEach { this.items[it.key] = it }
        items.size.right()
    }

    override suspend fun find(key: TicketKey): Either<PersistenceError, Ticket?> = mutex.withLock { items[key].right() }

    override suspend fun bySprint(sprintId: SprintId): Either<PersistenceError, List<Ticket>> = mutex.withLock {
        items.values.filter { it.sprintId == sprintId }.right()
    }

    override suspend fun inWindow(window: SprintWindow): Either<PersistenceError, List<Ticket>> = mutex.withLock {
        items.values.filter { ticket ->
            listOfNotNull(ticket.createdAt, ticket.startedAt, ticket.doneAt).any { window.contains(it, TimeZone.UTC) }
        }.right()
    }

    override suspend fun all(): Either<PersistenceError, List<Ticket>> = mutex.withLock { items.values.toList().right() }

    override suspend fun clear(): Either<PersistenceError, Unit> = mutex.withLock { items.clear().right() }
}

class InMemorySprintRepository : SprintRepository {
    private val mutex = Mutex()
    private val items = LinkedHashMap<SprintId, Sprint>()

    override suspend fun upsertAll(items: List<Sprint>): Either<PersistenceError, Int> = mutex.withLock {
        items.forEach { this.items[it.id] = it }
        items.size.right()
    }

    override suspend fun find(id: SprintId): Either<PersistenceError, Sprint?> = mutex.withLock { items[id].right() }

    override suspend fun all(): Either<PersistenceError, List<Sprint>> = mutex.withLock {
        items.values.sortedBy { it.window.start }.right()
    }

    override suspend fun active(): Either<PersistenceError, Sprint?> = mutex.withLock {
        items.values.filter { it.state == SprintState.Active }.maxByOrNull { it.window.start }.right()
    }

    override suspend fun clear(): Either<PersistenceError, Unit> = mutex.withLock { items.clear().right() }
}

class InMemoryDeveloperRepository : DeveloperRepository {
    private val mutex = Mutex()
    private var developer: Developer? = null

    override suspend fun save(developer: Developer): Either<PersistenceError, Unit> = mutex.withLock {
        this.developer = developer
        Unit.right()
    }

    override suspend fun me(): Either<PersistenceError, Developer?> = mutex.withLock { developer.right() }
}

class InMemorySettingsRepository(initial: Settings = Settings.Default) : SettingsRepository {
    private val mutex = Mutex()
    private var settings = initial

    override suspend fun load(): Either<PersistenceError, Settings> = mutex.withLock { settings.right() }

    override suspend fun save(settings: Settings): Either<PersistenceError, Unit> = mutex.withLock {
        this.settings = settings
        Unit.right()
    }
}

class InMemorySyncLogRepository : SyncLogRepository {
    private val mutex = Mutex()
    private val latest = LinkedHashMap<SourceSystem, SyncLogEntry>()

    override suspend fun record(entry: SyncLogEntry): Either<PersistenceError, Unit> = mutex.withLock {
        latest[entry.source] = entry
        Unit.right()
    }

    override suspend fun latest(): Either<PersistenceError, Map<SourceSystem, SyncLogEntry>> = mutex.withLock { latest.toMap().right() }

    override suspend fun clear(): Either<PersistenceError, Unit> = mutex.withLock { latest.clear().right() }
}

class InMemoryVelocityReportRepository : VelocityReportRepository {
    private val mutex = Mutex()
    private var report: VelocityReport? = null

    override suspend fun save(report: VelocityReport): Either<PersistenceError, Unit> = mutex.withLock {
        this.report = report
        Unit.right()
    }

    override suspend fun latest(): Either<PersistenceError, VelocityReport?> = mutex.withLock { report.right() }
}

class InMemorySecretStore : SecretStore {
    private val mutex = Mutex()
    private val secrets = HashMap<SecretKey, String>()

    override suspend fun get(key: SecretKey): Either<SecretStoreError, String?> = mutex.withLock { secrets[key].right() }

    override suspend fun put(key: SecretKey, value: String): Either<SecretStoreError, Unit> = mutex.withLock {
        secrets[key] = value
        Unit.right()
    }

    override suspend fun delete(key: SecretKey): Either<SecretStoreError, Unit> = mutex.withLock {
        secrets.remove(key)
        Unit.right()
    }
}

class InMemoryPendingMetricsRepository : PendingMetricsRepository {
    private val mutex = Mutex()
    private val queue = LinkedHashMap<IdempotencyKey, MetricsCapture>()
    private val pushed = HashMap<Pair<MetricsModule, String>, String>()
    private var lastPushedAt: Instant? = null

    override suspend fun enqueue(capture: MetricsCapture): Either<PersistenceError, Unit> = mutex.withLock {
        queue.getOrPut(capture.idempotencyKey) { capture }
        Unit.right()
    }

    override suspend fun pending(): Either<PersistenceError, List<MetricsCapture>> = mutex.withLock { queue.values.toList().right() }

    override suspend fun remove(key: IdempotencyKey): Either<PersistenceError, Unit> = mutex.withLock { queue.remove(key); Unit.right() }

    override suspend fun lastPushedHash(module: MetricsModule, selection: String): Either<PersistenceError, String?> =
        mutex.withLock { pushed[module to selection].right() }

    override suspend fun markPushed(capture: MetricsCapture, at: Instant): Either<PersistenceError, Unit> = mutex.withLock {
        pushed[capture.module to capture.selection] = capture.bodyHash
        lastPushedAt = listOfNotNull(lastPushedAt, at).max()
        Unit.right()
    }

    override suspend fun lastPushedAt(): Either<PersistenceError, Instant?> = mutex.withLock { lastPushedAt.right() }

    override suspend fun clear(): Either<PersistenceError, Unit> = mutex.withLock {
        queue.clear()
        pushed.clear()
        lastPushedAt = null
        Unit.right()
    }
}

class InMemoryCloudMetricsRepository : CloudMetricsRepository {
    private val mutex = Mutex()
    private val held = HashMap<Pair<MetricsModule, String>, CloudMetrics>()

    override suspend fun keep(metrics: CloudMetrics): Either<PersistenceError, Unit> = mutex.withLock {
        val current = held[metrics.module to metrics.selection]
        if (current == null || current.capturedAt <= metrics.capturedAt) held[metrics.module to metrics.selection] = metrics
        Unit.right()
    }

    override suspend fun held(module: MetricsModule, selection: String): Either<PersistenceError, CloudMetrics?> =
        mutex.withLock { held[module to selection].right() }

    override suspend fun heldIds(): Either<PersistenceError, Set<RemoteSnapshotId>> = mutex.withLock { held.values.map { it.id }.toSet().right() }

    override suspend fun clear(): Either<PersistenceError, Unit> = mutex.withLock { held.clear(); Unit.right() }
}

class InMemoryCloudAccountRepository(private var account: CloudAccount? = null) : CloudAccountRepository {
    private val mutex = Mutex()

    override suspend fun load(): Either<PersistenceError, CloudAccount?> = mutex.withLock { account.right() }
    override suspend fun save(account: CloudAccount): Either<PersistenceError, Unit> = mutex.withLock { this.account = account; Unit.right() }
    override suspend fun clear(): Either<PersistenceError, Unit> = mutex.withLock { account = null; Unit.right() }
}

class InMemoryPendingUpdateRepository(private var update: PendingUpdate? = null) : PendingUpdateRepository {
    private val mutex = Mutex()

    override suspend fun load(): Either<PersistenceError, PendingUpdate?> = mutex.withLock { update.right() }
    override suspend fun save(update: PendingUpdate): Either<PersistenceError, Unit> = mutex.withLock { this.update = update; Unit.right() }
    override suspend fun clear(): Either<PersistenceError, Unit> = mutex.withLock { update = null; Unit.right() }
}
