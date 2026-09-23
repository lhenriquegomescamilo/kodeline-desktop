package io.kodeline.application

import kotlin.time.Clock
import kotlin.time.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime

// Injected time: no use case reads a clock implicitly.
class AppClock(val now: () -> Instant, val timeZone: TimeZone = TimeZone.UTC) {
    fun today(): LocalDate = now().toLocalDateTime(timeZone).date

    companion object {
        fun system(timeZone: TimeZone = TimeZone.currentSystemDefault()) = AppClock({ Clock.System.now() }, timeZone)
    }
}
