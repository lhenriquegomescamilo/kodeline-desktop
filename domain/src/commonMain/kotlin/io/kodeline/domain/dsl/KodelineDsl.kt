package io.kodeline.domain.dsl

import arrow.core.Either
import io.kodeline.domain.error.ValidationError
import kotlin.time.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant

@DslMarker
annotation class KodelineDsl

// Builders are the only source of fixtures; a malformed literal is a programming error in the
// fixture, so it fails loudly instead of returning a Left.
internal fun <A> Either<ValidationError, A>.orFail(): A = fold({ throw IllegalArgumentException(it.message) }, { it })

// Fixtures are anchored on a fixed date in UTC so specs never depend on a clock or a zone.
object FixtureTime {
    val zone: TimeZone = TimeZone.UTC
    val date: LocalDate = LocalDate(2026, 9, 1)
    val instant: Instant = at(2026, 9, 1)

    fun at(year: Int, month: Int, day: Int, hour: Int = 9, minute: Int = 0): Instant =
        LocalDateTime(year, month, day, hour, minute).toInstant(zone)
}
