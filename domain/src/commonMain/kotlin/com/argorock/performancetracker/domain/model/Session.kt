package com.kodeline.performancetracker.domain.model

import arrow.core.Either
import arrow.core.raise.either
import arrow.core.raise.ensure
import arrow.optics.optics
import com.kodeline.performancetracker.domain.error.DomainError
// Explicit import: kotlin.jvm is not default-imported in common code compiled for non-JVM targets.
import kotlin.jvm.JvmInline
// The wildcard is load-bearing: without it, `+` resolves to the stdlib overload and silently
// degrades a PersistentList to a List.
import kotlinx.collections.immutable.*

@JvmInline
value class SessionId(val value: String)

data class Measurement(val metric: String, val value: Double)

@optics
data class Session(
    val id: SessionId,
    val measurements: PersistentList<Measurement> = persistentListOf(),
) {
    companion object // required by @optics

    fun record(measurement: Measurement): Either<DomainError, Session> = either {
        ensure(measurement.value.isFinite()) { DomainError.InvalidMeasurement(measurement.metric) }
        Session.measurements.modify(this@Session) { it + measurement }
    }
}
