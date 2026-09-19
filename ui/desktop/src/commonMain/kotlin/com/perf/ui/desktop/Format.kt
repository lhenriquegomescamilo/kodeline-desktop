package com.perf.ui.desktop

import com.perf.domain.model.SourceSystem
import com.perf.domain.model.SprintWindow
import kotlin.math.abs
import kotlin.math.round
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.number
import kotlinx.datetime.toLocalDateTime

// pt-PT formatting: comma decimals, dot thousands, short month names.
object Format {
    private val months = listOf("jan", "fev", "mar", "abr", "mai", "jun", "jul", "ago", "set", "out", "nov", "dez")

    fun int(value: Int): String {
        val digits = abs(value).toString().reversed().chunked(3).joinToString(".").reversed()
        return if (value < 0) "−$digits" else digits
    }

    fun decimal(value: Double, decimals: Int = 1): String {
        val factor = generateSequence(1.0) { it * 10 }.elementAt(decimals)
        val rounded = round(value * factor) / factor
        val text = if (decimals == 0) rounded.toLong().toString() else rounded.toString()
        val (whole, fraction) = text.split('.').let { it[0] to it.getOrElse(1) { "" } }
        val paddedFraction = fraction.padEnd(decimals, '0').take(decimals)
        return if (decimals == 0) int(whole.toInt()) else "${int(whole.toInt())},$paddedFraction"
    }

    fun signed(value: Double, decimals: Int = 0): String = (if (value >= 0) "+" else "−") + decimal(abs(value), decimals)

    fun percent(value: Double?): String = value?.let { "${decimal(it * 100, 0)}%" } ?: "—"

    fun duration(value: Duration?): String = when {
        value == null -> "—"
        value >= 1.days -> "${decimal(value.inWholeMinutes / (24.0 * 60), 1)} d"
        value >= 1.hours -> "${value.inWholeHours} h"
        else -> "${value.inWholeMinutes} min"
    }

    fun points(value: Int): String = "${int(value)} pts"

    fun day(date: LocalDate): String = "${date.day} ${months[date.month.number - 1]}"

    fun window(window: SprintWindow): String =
        if (window.start.month == window.end.month) "${window.start.day}–${window.end.day} ${months[window.start.month.number - 1]}"
        else "${day(window.start)}–${day(window.end)}"

    fun relative(instant: Instant, now: Instant, zone: TimeZone): String {
        val elapsed = now - instant
        val date = instant.toLocalDateTime(zone).date
        val today = now.toLocalDateTime(zone).date
        return when {
            elapsed < 1.hours -> "há ${elapsed.inWholeMinutes.coerceAtLeast(1)} min"
            date == today -> "há ${elapsed.inWholeHours} h"
            today.toEpochDays() - date.toEpochDays() == 1L -> Strings.yesterday
            else -> day(date)
        }
    }

    fun time(instant: Instant, zone: TimeZone): String {
        val local = instant.toLocalDateTime(zone)
        val date = local.date
        val hhmm = "${local.hour.toString().padStart(2, '0')}:${local.minute.toString().padStart(2, '0')}"
        return "${day(date)}, $hhmm"
    }

    fun source(source: SourceSystem): String = when (source) {
        SourceSystem.GitHub -> Strings.sourceGitHub
        SourceSystem.GitLab -> Strings.sourceGitLab
        SourceSystem.Jira -> Strings.sourceJira
    }
}
