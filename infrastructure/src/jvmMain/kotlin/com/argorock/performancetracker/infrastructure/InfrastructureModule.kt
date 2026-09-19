package com.kodeline.performancetracker.infrastructure

import arrow.core.Either
import com.kodeline.performancetracker.domain.error.DomainError
import com.kodeline.performancetracker.domain.repository.SessionRepository
import com.kodeline.performancetracker.infrastructure.persistence.ExposedSessionRepository
import com.kodeline.performancetracker.infrastructure.persistence.openDatabase
import org.koin.core.module.Module
import org.koin.dsl.module

// The database is opened here, before the graph exists, so nothing inside a single { } can
// throw. The composition root reports a Left in words a person can act on.
fun infrastructureModule(jdbcUrl: String): Either<DomainError, Module> =
    openDatabase(jdbcUrl).map { db ->
        module {
            single<SessionRepository> { ExposedSessionRepository(db) }
        }
    }
