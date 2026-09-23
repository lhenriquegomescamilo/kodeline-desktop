package io.kodeline.domain.service

import io.kodeline.domain.model.Sprint
import io.kodeline.domain.model.Ticket
import io.kodeline.domain.model.points
import io.kodeline.domain.model.VelocityPoint
import io.kodeline.domain.model.VelocityReport

// Closed sprints only, ordered by window start, last N. See docs/METRICS.md.
object VelocityCalculator {
    const val DEFAULT_WINDOW = 8
    private const val TREND_GROUP = 4

    // My velocity: each sprint re-scored from my tickets in it (committed = all of them,
    // delivered = the done ones), so the report sums my story points per sprint.
    // ponytail: a ticket moved between sprints counts in the one Jira reports last (its sprintId).
    fun personal(sprints: List<Sprint>, tickets: List<Ticket>, countUnpointedAsOne: Boolean = false): List<Sprint> =
        sprints.map { sprint ->
            val mine = tickets.filter { it.isMine && it.sprintId == sprint.id }
            sprint.scored(committed = mine.points(countUnpointedAsOne), delivered = mine.filter { it.isDone }.points(countUnpointedAsOne))
        }

    // How many sprints each side of the trend compares, for a series of this size.
    fun trendGroup(sprints: Int): Int = minOf(TREND_GROUP, sprints / 2)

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
        // Trend: the mean of the most recent sprints minus the mean of the ones before, in groups
        // of up to four; it needs at least two sprints per group, so four in the series.
        val group = trendGroup(series.size)
        val trend = if (group < 2) null else delivered.takeLast(group).average() - delivered.dropLast(group).takeLast(group).average()

        return VelocityReport(
            series = series.map { VelocityPoint(it, it.committed, it.delivered) },
            average = delivered.average(),
            predictability = predictability,
            trend = trend,
        )
    }
}
