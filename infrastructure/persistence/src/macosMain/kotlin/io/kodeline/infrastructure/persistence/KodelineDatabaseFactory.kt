package io.kodeline.infrastructure.persistence

import app.cash.sqldelight.driver.native.NativeSqliteDriver
import app.cash.sqldelight.driver.native.inMemoryDriver
import arrow.core.Either
import co.touchlab.sqliter.DatabaseConfiguration
import co.touchlab.sqliter.JournalMode
import io.kodeline.domain.error.PersistenceError
import io.kodeline.infrastructure.persistence.db.KodelineDatabase
import platform.Foundation.NSFileManager

// Opens (creating or migrating through PRAGMA user_version, as the JVM's JdbcSqliteDriver does) the
// local SQLite database: the same file and schema as the JVM app, so either opens what the other left.
// Journal in DELETE mode, as the JVM driver leaves it, never SQLiter's default WAL.
object KodelineDatabaseFactory {
    fun open(path: String): Either<PersistenceError, KodelineDatabase> = catching {
        val directory = path.substringBeforeLast('/')
        NSFileManager.defaultManager.createDirectoryAtPath(directory, withIntermediateDirectories = true, attributes = null, error = null)
        val driver = NativeSqliteDriver(KodelineDatabase.Schema, path.substringAfterLast('/'), onConfiguration = { configuration ->
            configuration.copy(
                journalMode = JournalMode.DELETE,
                extendedConfig = DatabaseConfiguration.Extended(basePath = directory),
            )
        })
        KodelineDatabase(driver)
    }

    fun inMemory(): Either<PersistenceError, KodelineDatabase> = inMemoryDatabase()
}

internal actual fun inMemoryDatabase(): Either<PersistenceError, KodelineDatabase> = catching { KodelineDatabase(inMemoryDriver(KodelineDatabase.Schema)) }
