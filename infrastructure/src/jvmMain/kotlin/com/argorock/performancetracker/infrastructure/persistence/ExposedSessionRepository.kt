package com.kodeline.performancetracker.infrastructure.persistence

import arrow.core.Either
import arrow.core.flatMap
import arrow.core.left
import arrow.core.right
import com.kodeline.performancetracker.domain.error.DomainError
import com.kodeline.performancetracker.domain.model.Measurement
import com.kodeline.performancetracker.domain.model.Session
import com.kodeline.performancetracker.domain.model.SessionId
import com.kodeline.performancetracker.domain.repository.SessionRepository
import kotlinx.collections.immutable.toPersistentList
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jetbrains.exposed.v1.core.Table
import org.jetbrains.exposed.v1.jdbc.Database
import org.jetbrains.exposed.v1.jdbc.SchemaUtils
import org.jetbrains.exposed.v1.jdbc.batchInsert
import org.jetbrains.exposed.v1.jdbc.deleteWhere
import org.jetbrains.exposed.v1.jdbc.insertIgnore
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.transactions.transaction

internal object Sessions : Table("sessions") {
    val id = varchar("id", 64)
    override val primaryKey = PrimaryKey(id)
}

internal object Measurements : Table("measurements") {
    val session = reference("session_id", Sessions.id)
    val metric = varchar("metric", 128)
    val value = double("value")
}

internal fun openDatabase(jdbcUrl: String): Either<DomainError, Database> =
    Either.catch {
        Database.connect(jdbcUrl, driver = "org.sqlite.JDBC").also { db ->
            transaction(db) { SchemaUtils.create(Sessions, Measurements) }
        }
    }.mapLeft { it.toStorageFailure() }

internal class ExposedSessionRepository(private val db: Database) : SessionRepository {

    override suspend fun find(id: SessionId): Either<DomainError, Session> = withContext(Dispatchers.IO) {
        Either.catch {
            transaction(db) {
                Sessions.selectAll().where { Sessions.id eq id.value }.singleOrNull()?.let {
                    val measurements = Measurements.selectAll().where { Measurements.session eq id.value }
                        .map { row -> Measurement(row[Measurements.metric], row[Measurements.value]) }
                        .toPersistentList()
                    Session(id, measurements)
                }
            }
        }.mapLeft { it.toStorageFailure() }
            .flatMap { it?.right() ?: DomainError.SessionNotFound(id).left() }
    }

    override suspend fun save(session: Session): Either<DomainError, Unit> = withContext(Dispatchers.IO) {
        Either.catch {
            transaction(db) {
                Sessions.insertIgnore { it[id] = session.id.value }
                Measurements.deleteWhere { it.run { Measurements.session eq session.id.value } }
                Measurements.batchInsert(session.measurements) { measurement ->
                    this[Measurements.session] = session.id.value
                    this[Measurements.metric] = measurement.metric
                    this[Measurements.value] = measurement.value
                }
            }
            Unit
        }.mapLeft { it.toStorageFailure() }
    }
}

private fun Throwable.toStorageFailure() =
    DomainError.StorageFailure(message ?: this::class.simpleName.orEmpty())
