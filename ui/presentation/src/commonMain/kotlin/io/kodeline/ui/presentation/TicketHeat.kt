package io.kodeline.ui.presentation

import io.kodeline.application.readmodel.TicketRow
import kotlin.math.sqrt

// What the ticket heat map measures, one column each.
enum class HeatMetric(val of: (TicketRow) -> Int) {
    JiraComments({ it.comments.size }),
    MergeRequests({ it.mergeRequests.size }),
    MergeRequestComments({ it.mergeRequestComments }),
    FilesChanged({ it.filesChanged }),
    LinkedTickets({ it.related.size }),
}

// `heat` per metric in 0..1 against the busiest ticket in that column; `activity` is their mean
// relative to the most active ticket (1 = the top one).
data class HeatRow(val row: TicketRow, val values: List<Int>, val heat: List<Float>, val activity: Float)

object TicketHeat {
    // Every ticket of the table, most active first (the idle ones last). The square root keeps one
    // outlier (a 50-comment MR) from washing every other cell out.
    fun of(rows: List<TicketRow>): List<HeatRow> {
        val values = rows.map { row -> HeatMetric.entries.map { it.of(row) } }
        val max = HeatMetric.entries.indices.map { i -> values.maxOfOrNull { it[i] }?.takeIf { it > 0 } ?: 1 }
        val heats = values.map { row -> row.mapIndexed { i, v -> sqrt(v.toFloat() / max[i]) } }
        val scores = heats.map { it.average().toFloat() }
        val top = scores.maxOrNull()?.takeIf { it > 0f } ?: 1f
        return rows.indices
            .map { HeatRow(rows[it], values[it], heats[it], scores[it] / top) }
            .sortedWith(compareByDescending<HeatRow> { it.activity }.thenBy { it.row.key.value })
    }

    // Why a cell (or, with no metric, the whole row) has nothing to open; null when it has.
    // Counts can come ahead of their lists: the MR comments and files are listed only from the
    // first sync that fetches them.
    fun whyEmpty(row: TicketRow, metric: HeatMetric?): String? {
        val key = row.key.value
        return when (metric) {
            null -> if (HeatMetric.entries.all { it.of(row) == 0 }) Strings.heatNoActivity.replace("%s", key) else null
            HeatMetric.JiraComments -> if (row.comments.isEmpty()) Strings.heatNoJiraComments.replace("%s", key) else null
            HeatMetric.MergeRequests -> if (row.mergeRequests.isEmpty()) Strings.heatNoMergeRequests.replace("%s", key) else null
            HeatMetric.MergeRequestComments -> when {
                row.mergeRequests.isEmpty() -> Strings.heatNoMergeRequests.replace("%s", key)
                row.mergeRequestComments == 0 -> Strings.heatNoMergeRequestComments.replace("%s", key)
                row.mergeRequests.all { it.comments.isEmpty() } -> Strings.heatNotSyncedYet.replace("%s", key)
                else -> null
            }
            HeatMetric.FilesChanged -> when {
                row.mergeRequests.isEmpty() -> Strings.heatNoMergeRequests.replace("%s", key)
                row.mergeRequests.all { it.files.isEmpty() } -> if (row.filesChanged == 0) Strings.heatNoFiles.replace("%s", key) else Strings.heatNotSyncedYet.replace("%s", key)
                else -> null
            }
            HeatMetric.LinkedTickets -> if (row.related.isEmpty()) Strings.heatNoLinked.replace("%s", key) else null
        }
    }
}
