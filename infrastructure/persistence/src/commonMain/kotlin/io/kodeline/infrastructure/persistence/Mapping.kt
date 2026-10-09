package io.kodeline.infrastructure.persistence

import arrow.core.Either
import arrow.core.raise.Raise
import io.kodeline.domain.error.PersistenceError
import io.kodeline.domain.error.ValidationError
import io.kodeline.domain.model.SprintWindow
import io.kodeline.domain.model.TranslucencySettings
import kotlin.time.Instant
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.plus

// Platform exceptions stop at this boundary and become PersistenceError.Storage.
internal inline fun <A> catching(block: () -> A): Either<PersistenceError, A> =
    Either.catch(block).mapLeft { PersistenceError.Storage(it.message ?: it::class.simpleName.orEmpty()) }

// A row that no longer satisfies a domain invariant is corrupt storage, not a domain failure.
internal fun <A> Raise<PersistenceError>.corruptIfLeft(either: Either<ValidationError, A>, what: String): A =
    either.fold({ raise(PersistenceError.Storage("corrupt $what: ${it.message}")) }, { it })

internal fun Instant.toEpoch(): Long = toEpochMilliseconds()
internal fun Long.toInstant(): Instant = Instant.fromEpochMilliseconds(this)

// Whole days in UTC, both ends inclusive.
internal fun SprintWindow.epochBounds(): Pair<Long, Long> {
    val from = start.atStartOfDayIn(TimeZone.UTC).toEpoch()
    val to = end.plus(1, DateTimeUnit.DAY).atStartOfDayIn(TimeZone.UTC).toEpoch() - 1
    return from to to
}

internal inline fun <reified E : Enum<E>> String.toEnum(): E = enumValueOf(this)

// SQLite has no boolean type: 0/1.
internal fun Boolean.toDb(): Long = if (this) 1L else 0L
internal fun Long.toBoolean(): Boolean = this != 0L

// The glass in the one `translucency` column, without a new migration: 0 and 1 are off and on with
// the default levels (as 2.2.0 writes them); from 2 up, on/off and both levels. 2.2.0 reads any of
// these as "on".
internal fun TranslucencySettings.toDb(): Long = 2L + enabled.toDb() + 2L * (transparency.level() + LEVELS * blur.level())

internal fun Long.toTranslucency(): TranslucencySettings {
    if (this < 2) return TranslucencySettings(enabled = toBoolean())
    val packed = this - 2
    val levels = packed / 2
    return TranslucencySettings(enabled = packed % 2 == 1L, transparency = (levels % LEVELS).toInt(), blur = (levels / LEVELS).toInt().level())
}

private const val LEVELS = 101L
private fun Int.level(): Int = coerceIn(0, 100)
