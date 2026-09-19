package com.perf.domain.service

import com.perf.domain.model.Sprint
import com.perf.domain.model.Ticket
import com.perf.domain.model.points
import com.perf.domain.model.VelocityPoint
import com.perf.domain.model.VelocityReport

// Closed sprints only, ordered by window start, last N. See docs/METRICS.md.
object VelocityCalculator {
    const val DEFAULT_WINDOW = 8
    private const val TREND_GROUP = 4

    // My velocity: each sprint re-scored from my tickets in it (committed = all of them,
    // delivered = the done ones), so the report sums my story points per sprint.
    // ponytail: a ticket moved between sprints counts in the one Jira reports last (its sprintId).
    fun personal(sprints: List<Sprint>, tickets: List<Ticket>, countUnpointedAsOne: Boolean = false): List<Sprint> =
        sprints.map { sprint ->
            val mine = tickets.filter { it.sprintId == sprint.id }
            sprint.scored(committed = mine.points(countUnpointedAsOne), delivered = mine.filter { it.isDone }.points(countUnpointedAsOne))
        }

    fun calculate(sprints: List<Sprint>, lastN: Int = DEFAULT_WINDOW): VelocityReport =
        of(sprints.filter { it.isClosed }.sortedBy { it.window.start }.takeLast(lastN))

    // The report over exactly these sprints (any state), oldest first: what a user-picked
    // selection shows.
    fun of(sprints: List<Sprint>): VelocityReport {
        val series = sprints.sortedBy { it.window.start }
        if (series.isEmpty()) return VelocityReport.Empty

        val delivered = series.map { it.delivered.value.toDouble() }
        // Sprints with nothing committed have no predictability and leave the aggregate.
        val committedOnes = series.filter { it.committed.value > 0 }
        val sumCommitted = committedOnes.sumOf { it.committed.value }
        val predictability = if (sumCommitted == 0) 0.0 else committedOnes.sumOf { it.delivered.value }.toDouble() / sumCommitted
        val trend = if (series.size < 2 * TREND_GROUP) {
            null
        } else {
            delivered.takeLast(TREND_GROUP).average() - delivered.dropLast(TREND_GROUP).takeLast(TREND_GROUP).average()
        }

        return VelocityReport(
            series = series.map { VelocityPoint(it, it.committed, it.delivered) },
            average = delivered.average(),
            predictability = predictability,
            trend = trend,
        )
    }
}
