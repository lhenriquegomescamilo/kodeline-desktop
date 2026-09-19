package com.kodeline.performancetracker.domain.repository

import arrow.core.Either
import com.kodeline.performancetracker.domain.error.DomainError
import com.kodeline.performancetracker.domain.model.Session
import com.kodeline.performancetracker.domain.model.SessionId

interface SessionRepository {
    suspend fun find(id: SessionId): Either<DomainError, Session>
    suspend fun save(session: Session): Either<DomainError, Unit>
}
