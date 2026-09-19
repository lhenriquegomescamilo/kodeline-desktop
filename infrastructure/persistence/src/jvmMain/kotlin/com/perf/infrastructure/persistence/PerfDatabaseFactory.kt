package com.perf.infrastructure.persistence

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import arrow.core.Either
import com.perf.domain.error.PersistenceError
import com.perf.infrastructure.persistence.db.PerfDatabase
import java.nio.file.Path
import java.util.Properties
import kotlin.io.path.absolutePathString
import kotlin.io.path.createDirectories

// Opens (creating or migrating through PRAGMA user_version) the local SQLite database.
object PerfDatabaseFactory {
    fun open(path: Path): Either<PersistenceError, PerfDatabase> = catching {
        path.parent?.createDirectories()
        PerfDatabase(JdbcSqliteDriver("jdbc:sqlite:${path.absolutePathString()}", Properties(), PerfDatabase.Schema))
    }

    // One private connection: the whole database lives and dies with the driver. For specs.
    fun inMemory(): Either<PersistenceError, PerfDatabase> = catching {
        PerfDatabase(JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY, Properties(), PerfDatabase.Schema))
    }
}
