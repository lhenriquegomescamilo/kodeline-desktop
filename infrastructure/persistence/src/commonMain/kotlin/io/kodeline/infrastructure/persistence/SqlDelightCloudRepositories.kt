package io.kodeline.infrastructure.persistence

import arrow.core.Either
import io.kodeline.domain.error.PersistenceError
import io.kodeline.domain.model.CloudAccount
import io.kodeline.domain.model.CloudAccountId
import io.kodeline.domain.model.CloudMetrics
import io.kodeline.domain.model.IdempotencyKey
import io.kodeline.domain.model.MetricsCapture
import io.kodeline.domain.model.MetricsModule
import io.kodeline.domain.model.RemoteSnapshotId
import io.kodeline.domain.model.SprintId
import io.kodeline.domain.port.CloudAccountRepository
import io.kodeline.domain.port.CloudMetricsRepository
import io.kodeline.domain.port.PendingMetricsRepository
import io.kodeline.infrastructure.persistence.db.KodelineDatabase
import kotlin.time.Instant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.withContext

class SqlDelightPendingMetricsRepository(private val db: KodelineDatabase) : PendingMetricsRepository {
    private val queries get() = db.cloudQueries

    // A key already queued is left as it is: the queue never holds two captures under one key.
    override suspend fun enqueue(capture: MetricsCapture): Either<PersistenceError, Unit> = io {
        queries.enqueue(capture.idempotencyKey.value, capture.module.name, capture.selection, capture.capturedAt.toEpoch(), capture.payload, capture.bodyHash)
    }

    override suspend fun pending(): Either<PersistenceError, List<MetricsCapture>> = io {
        queries.selectPending().executeAsList().map { row ->
            MetricsCapture(
                idempotencyKey = IdempotencyKey(row.idempotency_key),
                module = row.module.toEnum<MetricsModule>(),
                sprintIds = sprintIdsOf(row.selection),
                capturedAt = row.captured_at.toInstant(),
                payload = row.payload,
                bodyHash = row.body_hash,
            )
        }
    }

    override suspend fun remove(key: IdempotencyKey): Either<PersistenceError, Unit> = io { queries.removePending(key.value) }

    override suspend fun lastPushedHash(module: MetricsModule, selection: String): Either<PersistenceError, String?> =
        io { queries.selectPushedHash(module.name, selection).executeAsOneOrNull() }

    override suspend fun markPushed(capture: MetricsCapture, at: Instant): Either<PersistenceError, Unit> =
        io { queries.upsertPushed(capture.module.name, capture.selection, capture.bodyHash, at.toEpoch()) }

    override suspend fun lastPushedAt(): Either<PersistenceError, Instant?> = io { queries.selectLastPushedAt().executeAsOne().last?.toInstant() }

    override suspend fun clear(): Either<PersistenceError, Unit> = io {
        db.transaction {
            queries.clearPending()
            queries.clearPushed()
        }
    }
}

class SqlDelightCloudMetricsRepository(private val db: KodelineDatabase) : CloudMetricsRepository {
    private val queries get() = db.cloudQueries

    override suspend fun keep(metrics: CloudMetrics): Either<PersistenceError, Unit> = io {
        db.transaction {
            val current = queries.selectHeld(metrics.module.name, metrics.selection).executeAsOneOrNull()
            if (current == null || current.captured_at <= metrics.capturedAt.toEpoch()) {
                queries.upsertHeld(metrics.module.name, metrics.selection, metrics.id.value, metrics.capturedAt.toEpoch(), metrics.payload, metrics.bodyHash)
            }
        }
    }

    override suspend fun held(module: MetricsModule, selection: String): Either<PersistenceError, CloudMetrics?> = io {
        queries.selectHeld(module.name, selection).executeAsOneOrNull()?.let { row ->
            CloudMetrics(RemoteSnapshotId(row.snapshot_id), row.module.toEnum<MetricsModule>(), sprintIdsOf(row.selection), row.captured_at.toInstant(), row.payload, row.body_hash)
        }
    }

    override suspend fun heldIds(): Either<PersistenceError, Set<RemoteSnapshotId>> = io { queries.selectHeldIds().executeAsList().map(::RemoteSnapshotId).toSet() }

    override suspend fun clear(): Either<PersistenceError, Unit> = io { queries.clearHeld() }
}

class SqlDelightCloudAccountRepository(private val db: KodelineDatabase) : CloudAccountRepository {
    private val queries get() = db.cloudQueries

    override suspend fun load(): Either<PersistenceError, CloudAccount?> = io {
        queries.selectAccount().executeAsOneOrNull()?.let { CloudAccount(CloudAccountId(it.account_id), it.email, it.display_name) }
    }

    override suspend fun save(account: CloudAccount): Either<PersistenceError, Unit> = io { queries.upsertAccount(account.id.value, account.email, account.displayName) }

    override suspend fun clear(): Either<PersistenceError, Unit> = io { queries.clearAccount() }
}

private fun sprintIdsOf(selection: String): Set<SprintId> = selection.split(',').filter { it.isNotEmpty() }.map(::SprintId).toSet()

private suspend inline fun <A> io(crossinline block: () -> A): Either<PersistenceError, A> = withContext(Dispatchers.IO) { catching { block() } }
