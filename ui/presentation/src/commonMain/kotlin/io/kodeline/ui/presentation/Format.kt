package io.kodeline.ui.presentation

import io.kodeline.application.readmodel.SprintOption
import io.kodeline.domain.model.CycleTime
import io.kodeline.domain.model.MetricsModule
import io.kodeline.domain.model.SourceSystem
import io.kodeline.domain.model.SprintState
import io.kodeline.domain.model.SprintWindow
import kotlin.math.abs
import kotlin.math.round
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.number
import kotlinx.datetime.toLocalDateTime

// Comma decimals and dot thousands (pt-PT), short month names in the UI language.
object Format {
    private val monthsPt = listOf("jan", "fev", "mar", "abr", "mai", "jun", "jul", "ago", "set", "out", "nov", "dez")
    private val monthsEn = listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")
    private val months: List<String> get() = if (Strings.language == UiLanguage.Pt) monthsPt else monthsEn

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

    // Swift receives a nullable value class as an opaque object, so it formats it here.
    fun cycleTime(value: CycleTime?): String = duration(value?.duration)

    fun points(value: Int): String = "${int(value)} pts"

    // Wall-clock elapsed time: "45 s", "1 min 32 s", "1 h 05 min".
    fun elapsed(value: Duration): String = when {
        value >= 1.hours -> "${value.inWholeHours} h ${(value.inWholeMinutes % 60).toString().padStart(2, '0')} min"
        value >= 1.minutes -> "${value.inWholeMinutes} min ${value.inWholeSeconds % 60} s"
        else -> "${value.inWholeSeconds} s"
    }

    // A countdown: "29:59", or "1:05:00" from an hour up.
    fun countdown(value: Duration): String {
        val total = value.inWholeSeconds.coerceAtLeast(0)
        val minutes = ((total % 3600) / 60).toString().padStart(2, '0')
        val seconds = (total % 60).toString().padStart(2, '0')
        return if (total >= 3600) "${total / 3600}:$minutes:$seconds" else "$minutes:$seconds"
    }

    fun day(date: LocalDate): String = "${date.day} ${months[date.month.number - 1]}"

    fun window(window: SprintWindow): String =
        if (window.start.month == window.end.month) "${window.start.day}–${window.end.day} ${months[window.start.month.number - 1]}"
        else "${day(window.start)}–${day(window.end)}"

    // "Sprint 58 · 17–29 set" for one, "3 sprints · 21 ago–29 set" for several (oldest first).
    fun sprints(options: List<SprintOption>): String = when (options.size) {
        0 -> Strings.sprintSelector
        1 -> "${options.single().name} · ${window(options.single().window)}"
        else -> "${options.size} ${Strings.sprintsPlural} · ${day(options.minOf { it.window.start })}–${day(options.maxOf { it.window.end })}"
    }

    // Chart label: "CUS Sprint 57" -> "S57"; names without a number are cut short.
    fun sprintShort(name: String): String = Regex("""(\d+)\s*$""").find(name)?.let { "S${it.groupValues[1]}" } ?: name.take(6)

    fun sprintState(state: SprintState): String = when (state) {
        SprintState.Active -> Strings.sprintActive
        SprintState.Closed -> Strings.sprintClosed
        SprintState.Planned -> Strings.sprintPlanned
    }

    fun relative(instant: Instant, now: Instant, zone: TimeZone): String {
        val elapsed = now - instant
        val date = instant.toLocalDateTime(zone).date
        val today = now.toLocalDateTime(zone).date
        return when {
            elapsed < 1.hours -> Strings.minutesAgo.replace("%d", elapsed.inWholeMinutes.coerceAtLeast(1).toString())
            date == today -> Strings.hoursAgo.replace("%d", elapsed.inWholeHours.toString())
            today.toEpochDays() - date.toEpochDays() == 1L -> Strings.yesterday
            else -> day(date)
        }
    }

    fun clock(instant: Instant, zone: TimeZone): String {
        val local = instant.toLocalDateTime(zone)
        return "${local.hour.toString().padStart(2, '0')}:${local.minute.toString().padStart(2, '0')}:${local.second.toString().padStart(2, '0')}"
    }

    // "20/09/2026 14:05".
    fun dateTime(instant: Instant, zone: TimeZone): String {
        val local = instant.toLocalDateTime(zone)
        val date = "${local.day.toString().padStart(2, '0')}/${local.month.number.toString().padStart(2, '0')}/${local.year}"
        return "$date ${local.hour.toString().padStart(2, '0')}:${local.minute.toString().padStart(2, '0')}"
    }

    fun time(instant: Instant, zone: TimeZone): String {
        val local = instant.toLocalDateTime(zone)
        val date = local.date
        val hhmm = "${local.hour.toString().padStart(2, '0')}:${local.minute.toString().padStart(2, '0')}"
        return "${day(date)}, $hhmm"
    }

    // A module by the name of its screen.
    fun module(module: MetricsModule): String = when (module) {
        MetricsModule.Overview -> Strings.navOverview
        MetricsModule.Contributions -> Strings.navCode
        MetricsModule.Tickets -> Strings.navTickets
        MetricsModule.Velocity -> Strings.navVelocity
        MetricsModule.Reviews -> Strings.navReviews
    }

    fun source(source: SourceSystem): String = when (source) {
        SourceSystem.GitHub -> Strings.sourceGitHub
        SourceSystem.GitLab -> Strings.sourceGitLab
        SourceSystem.Jira -> Strings.sourceJira
    }
}
