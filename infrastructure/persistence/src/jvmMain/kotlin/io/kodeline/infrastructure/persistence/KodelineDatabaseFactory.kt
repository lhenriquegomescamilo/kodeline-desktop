package io.kodeline.infrastructure.persistence

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import arrow.core.Either
import io.kodeline.domain.error.PersistenceError
import io.kodeline.infrastructure.persistence.db.KodelineDatabase
import java.nio.file.Path
import java.util.Properties
import kotlin.io.path.absolutePathString
import kotlin.io.path.createDirectories

// Opens (creating or migrating through PRAGMA user_version) the local SQLite database.
object KodelineDatabaseFactory {
    fun open(path: Path): Either<PersistenceError, KodelineDatabase> = catching {
        path.parent?.createDirectories()
        KodelineDatabase(JdbcSqliteDriver("jdbc:sqlite:${path.absolutePathString()}", Properties(), KodelineDatabase.Schema))
    }

    fun inMemory(): Either<PersistenceError, KodelineDatabase> = inMemoryDatabase()
}

internal actual fun inMemoryDatabase(): Either<PersistenceError, KodelineDatabase> = catching {
    KodelineDatabase(JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY, Properties(), KodelineDatabase.Schema))
}
