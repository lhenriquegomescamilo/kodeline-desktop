package com.kodeline.performancetracker.domain.error

import com.kodeline.performancetracker.domain.model.SessionId

sealed interface DomainError {
    data class SessionNotFound(val id: SessionId) : DomainError
    data class InvalidMeasurement(val metric: String) : DomainError
    data class StorageFailure(val reason: String) : DomainError
}
