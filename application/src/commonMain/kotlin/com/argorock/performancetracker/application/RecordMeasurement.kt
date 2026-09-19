package com.kodeline.performancetracker.application

import arrow.core.Either
import arrow.core.raise.either
import com.kodeline.performancetracker.domain.error.DomainError
import com.kodeline.performancetracker.domain.model.Measurement
import com.kodeline.performancetracker.domain.model.Session
import com.kodeline.performancetracker.domain.model.SessionId
import com.kodeline.performancetracker.domain.repository.SessionRepository

class RecordMeasurement(private val sessions: SessionRepository) {
    suspend operator fun invoke(id: SessionId, measurement: Measurement): Either<DomainError, Session> = either {
        val updated = sessions.find(id).bind().record(measurement).bind()
        sessions.save(updated).bind()
        updated
    }
}
