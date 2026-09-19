package com.perf.domain.port.memory

import arrow.core.Either
import arrow.core.right
import com.perf.domain.error.PersistenceError
import com.perf.domain.error.SecretStoreError
import com.perf.domain.model.Contribution
import com.perf.domain.model.ContributionFilter
import com.perf.domain.model.ContributionId
import com.perf.domain.model.Developer
import com.perf.domain.model.SecretKey
import com.perf.domain.model.Settings
import com.perf.domain.model.SourceSystem
import com.perf.domain.model.Sprint
import com.perf.domain.model.SprintId
import com.perf.domain.model.SprintState
import com.perf.domain.model.SprintWindow
import com.perf.domain.model.SyncLogEntry
import com.perf.domain.model.Ticket
import com.perf.domain.model.TicketKey
import com.perf.domain.model.VelocityReport
import com.perf.domain.port.ContributionRepository
import com.perf.domain.port.DeveloperRepository
import com.perf.domain.port.SecretStore
import com.perf.domain.port.SettingsRepository
import com.perf.domain.port.SprintRepository
import com.perf.domain.port.SyncLogRepository
import com.perf.domain.port.TicketRepository
import com.perf.domain.port.VelocityReportRepository
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.datetime.TimeZone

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
