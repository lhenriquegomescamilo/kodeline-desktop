package com.perf.ui.desktop.screens.velocity

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.automirrored.outlined.TrendingDown
import androidx.compose.material.icons.automirrored.outlined.TrendingFlat
import androidx.compose.material.icons.automirrored.outlined.TrendingUp
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Snackbar
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import com.perf.ui.desktop.components.ChartDetail
import com.perf.ui.desktop.components.ChartDetailDialog
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.foundation.clickable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.perf.application.readmodel.TicketRow
import com.perf.application.readmodel.VelocityHistory
import com.perf.domain.service.VelocityCalculator
import com.perf.ui.desktop.Format
import com.perf.ui.desktop.ShellViewModel
import com.perf.ui.desktop.Strings
import com.perf.ui.desktop.UiState
import com.perf.ui.desktop.charts.GaugeChart
import com.perf.ui.desktop.charts.GroupedBarChart
import com.perf.ui.desktop.charts.ScatterChart
import com.perf.ui.desktop.components.Cell
import com.perf.ui.desktop.components.CellContent
import com.perf.ui.desktop.components.EmptyView
import com.perf.ui.desktop.components.ErrorBanner
import com.perf.ui.desktop.components.KpiTile
import com.perf.ui.desktop.components.LegendDot
import com.perf.ui.desktop.components.LoadingView
import com.perf.ui.desktop.components.NoDataView
import com.perf.ui.desktop.components.PerfCard
import com.perf.ui.desktop.components.PerfTable
import com.perf.ui.desktop.components.ScreenHeader
import com.perf.ui.desktop.components.SkeletonScreen
import com.perf.ui.desktop.components.SprintLink
import com.perf.ui.desktop.components.TableColumn
import com.perf.ui.desktop.components.TicketListDialog
import com.perf.ui.desktop.components.VerticalGap
import com.perf.ui.desktop.components.actionCursor
import com.perf.ui.desktop.navigation.Destination
import com.perf.ui.desktop.theme.PerfSpacing
import kotlin.math.abs

private val columns get() = listOf(
    TableColumn(Strings.colSprint, 2f), TableColumn(Strings.committed, 1f, numeric = true), TableColumn(Strings.delivered, 1f, numeric = true),
    TableColumn(Strings.colTickets, 0.8f, numeric = true), TableColumn(Strings.colMrsMerged, 1f, numeric = true), TableColumn(Strings.colPredictability, 1.2f, numeric = true),
    TableColumn(Strings.colReviews, 0.9f, numeric = true), TableColumn(Strings.colReviewDays, 1.1f, numeric = true),
)

// How strong and in which direction Pearson's r reads, in words.
private fun correlationText(r: Double): String {
    val strength = when {
        abs(r) < 0.3 -> Strings.correlationWeak
        abs(r) < 0.7 -> Strings.correlationModerate
        else -> Strings.correlationStrong
    }
    return Strings.correlationWord.replaceFirst("%s", strength).replaceFirst("%s", if (r >= 0) Strings.correlationPositive else Strings.correlationNegative)
}

@Composable
fun VelocityScreen(vm: VelocityViewModel, shell: ShellViewModel) {
    val state by vm.state.collectAsState()
    val syncing by shell.syncing.collectAsState()
    val lastN by vm.lastN.collectAsState()
    val message by vm.message.collectAsState()
    val configured by shell.configured.collectAsState()
    var open by remember { mutableStateOf(false) }
    Column {
        ScreenHeader(Strings.velocityTitle, Strings.velocitySubtitle) {
            Box {
                OutlinedButton(onClick = { open = true }, modifier = Modifier.actionCursor()) {
                    Icon(Icons.Outlined.History, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(Strings.lastNSprints.replace("%d", lastN.toString()))
                }
                DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                    listOf(4, 8, 12, 16).forEach { n -> DropdownMenuItem(text = { Text(Strings.lastNSprints.replace("%d", n.toString())) }, onClick = { vm.setLastN(n); open = false }, modifier = Modifier.actionCursor()) }
                }
            }
            Button(onClick = vm::export, modifier = Modifier.actionCursor()) {
                Icon(Icons.Outlined.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(Strings.exportCsv)
            }
        }
        VerticalGap(24.dp)
        if (message != null) {
            Snackbar(action = { TextButton(onClick = vm::dismissMessage, modifier = Modifier.actionCursor()) { Text("OK") } }) { Text(message.orEmpty()) }
            VerticalGap()
        }
        if (syncing) return@Column SkeletonScreen(shell, kpis = 3)
        when (val s = state) {
            UiState.Loading -> LoadingView()
            UiState.NotConfigured -> EmptyView { shell.navigate(Destination.Settings) }
            is UiState.Failed -> ErrorBanner(s.message) { vm.refresh() }
            is UiState.Ready -> if (!configured) EmptyView { shell.navigate(Destination.Settings) } else VelocityContent(s.data, lastN)
        }
    }
}

@Composable
private fun VelocityContent(history: VelocityHistory, lastN: Int) {
    val report = history.report
    val series = report.series
    var detail by remember { mutableStateOf<ChartDetail?>(null) }
    detail?.let { ChartDetailDialog(it) { detail = null } }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(PerfSpacing.gap)) {
        KpiTile(
            Icons.Outlined.Speed, Strings.kpiAverageVelocity, "${Format.decimal(report.average, 0)} ${Strings.ptsPerSprint}",
            Strings.lastNSprints.replace("%d", series.size.toString()).lowercase(), Modifier.weight(1f), help = Strings.helpAverageVelocity,
        )
        KpiTile(Icons.Outlined.Speed, Strings.kpiPredictability, Format.percent(report.predictability.takeIf { series.isNotEmpty() }), Strings.predictabilityFormula, Modifier.weight(1f), help = Strings.helpPredictability)
        val trend = report.trend
        val group = VelocityCalculator.trendGroup(series.size)
        KpiTile(
            icon = when {
                trend == null -> Icons.AutoMirrored.Outlined.TrendingFlat
                trend >= 0 -> Icons.AutoMirrored.Outlined.TrendingUp
                else -> Icons.AutoMirrored.Outlined.TrendingDown
            },
            label = Strings.kpiTrend,
            value = trend?.let { "${Format.signed(it, 1)} pts" } ?: "—",
            hint = if (trend == null) Strings.trendNeedsSprints else Strings.trendHint.replaceFirst("%d", group.toString()).replaceFirst("%d", group.toString()),
            modifier = Modifier.weight(1f),
            hintIcon = trend?.let { if (it >= 0) Icons.AutoMirrored.Outlined.TrendingUp else Icons.AutoMirrored.Outlined.TrendingDown },
            help = Strings.helpTrend,
        )
    }
    VerticalGap()
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(PerfSpacing.gap)) {
        // Speedometer: my average against my best sprint, the last sprint marked.
        PerfCard(Modifier.weight(1f), title = Strings.gaugeTitle, subtitle = Strings.gaugeSubtitle, help = Strings.helpGauge, actions = {
            LegendDot(MaterialTheme.colorScheme.primary, Strings.legendAverageVelocity)
            LegendDot(MaterialTheme.colorScheme.tertiary, Strings.legendLastSprint)
        }) {
            if (series.isEmpty()) NoDataView() else {
                val best = series.maxBy { it.delivered.value }
                val last = series.last()
                GaugeChart(
                    value = report.average.toFloat(), max = best.delivered.value.toFloat(),
                    centerText = "${Format.decimal(report.average, 0)} ${Strings.ptsPerSprint}", marker = last.delivered.value.toFloat(),
                    details = listOf(
                        Strings.gaugeTitle,
                        Strings.detailAverage.replace("%s", "${Format.decimal(report.average, 1)} ${Strings.ptsPerSprint}"),
                        Strings.detailBestSprint.replaceFirst("%s", best.sprint.name).replaceFirst("%s", Format.points(best.delivered.value)),
                        Strings.detailLastSprint.replaceFirst("%s", last.sprint.name).replaceFirst("%s", Format.points(last.delivered.value)),
                    ),
                )
                // The scale's end and the marker, each on its own labelled line.
                VerticalGap(8.dp)
                listOf(
                    Triple(MaterialTheme.colorScheme.primary, Strings.bestSprintLabel, best),
                    Triple(MaterialTheme.colorScheme.tertiary, Strings.legendLastSprint, last),
                ).forEach { (colour, label, point) ->
                    Row(Modifier.fillMaxWidth(), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                        LegendDot(colour, label)
                        Spacer(Modifier.weight(1f))
                        Text("${Format.sprintShort(point.sprint.name)} · ${Format.points(point.delivered.value)}", style = MaterialTheme.typography.titleSmall)
                    }
                }
            }
        }
        PerfCard(Modifier.weight(2f), title = Strings.committedVsDelivered, help = Strings.helpCommittedVsDelivered, actions = {
            LegendDot(MaterialTheme.colorScheme.outlineVariant, Strings.committed)
            LegendDot(MaterialTheme.colorScheme.primary, Strings.delivered)
        }) {
            if (series.isEmpty()) NoDataView() else GroupedBarChart(
                first = series.map { it.committed.value.toFloat() },
                second = series.map { it.delivered.value.toFloat() },
                labels = series.map { Format.sprintShort(it.sprint.name) },
                onClick = { i ->
                    val point = series[i]
                    detail = ChartDetail(
                        title = point.sprint.name,
                        lines = listOf(
                            Strings.detailWindow.replace("%s", Format.window(point.sprint.window)),
                            Strings.detailSprintState.replace("%s", Format.sprintState(point.sprint.state)),
                            Strings.detailCommitted.replace("%s", Format.points(point.committed.value)),
                            Strings.detailDelivered.replace("%s", Format.points(point.delivered.value)),
                            Strings.detailPredictability.replace("%s", Format.percent(point.predictability)),
                        ),
                        links = listOfNotNull(history.sprintLinks[point.sprint.id]?.let { Strings.openSprint to it }),
                    )
                },
                details = { i ->
                    val point = series[i]
                    listOf(
                        "${point.sprint.name} · ${Format.window(point.sprint.window)}",
                        Strings.detailCommitted.replace("%s", Format.points(point.committed.value)),
                        Strings.detailDelivered.replace("%s", Format.points(point.delivered.value)),
                        Strings.detailPredictability.replace("%s", Format.percent(point.predictability)),
                    )
                },
            )
        }
    }
    VerticalGap()
    // Does the time a sprint took in code reviews go with what I delivered? One dot per sprint.
    PerfCard(title = Strings.reviewCorrelationTitle, subtitle = Strings.reviewCorrelationSubtitle, help = Strings.helpReviewCorrelation, actions = {
        LegendDot(MaterialTheme.colorScheme.primary, Strings.legendSprintDot)
    }) {
        val rows = history.rows
        if (rows.isEmpty()) NoDataView() else Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(PerfSpacing.gap)) {
            ScatterChart(
                points = rows.map { (it.reviewShare * 100).toFloat() to it.delivered.toFloat() },
                labels = rows.map { Format.sprintShort(it.sprint.name) },
                xAxis = Strings.axisReviewShare, yAxis = Strings.axisDelivered,
                modifier = Modifier.weight(1.6f),
                xFormat = { "${it.toInt()}%" },
                onClick = { i ->
                    val item = rows[i]
                    detail = ChartDetail(
                        title = item.sprint.name,
                        lines = listOf(
                            Strings.detailWindow.replace("%s", Format.window(item.sprint.window)),
                            Strings.detailSprintState.replace("%s", Format.sprintState(item.sprint.state)),
                            Strings.detailCommitted.replace("%s", Format.points(item.committed)),
                            Strings.detailDelivered.replace("%s", Format.points(item.delivered)),
                            Strings.detailPredictability.replace("%s", Format.percent(item.predictability)),
                            Strings.detailReviews.replace("%s", Format.int(item.reviewsGiven)),
                            Strings.detailReviewDays.replaceFirst("%s", Format.int(item.reviewDays)).replaceFirst("%s", Format.int(item.sprint.window.lengthInDays)),
                        ),
                        links = listOfNotNull(item.sprint.url?.let { Strings.openSprint to it }),
                    )
                },
                details = { i ->
                    val item = rows[i]
                    listOf(
                        "${item.sprint.name} · ${Format.window(item.sprint.window)}",
                        Strings.detailDelivered.replace("%s", Format.points(item.delivered)),
                        Strings.detailReviews.replace("%s", Format.int(item.reviewsGiven)),
                        Strings.detailReviewDays.replaceFirst("%s", Format.int(item.reviewDays)).replaceFirst("%s", Format.int(item.sprint.window.lengthInDays)),
                    )
                },
            )
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val r = history.reviewCorrelation
                if (r == null) {
                    Text(Strings.correlationNone, style = MaterialTheme.typography.bodyMedium)
                } else {
                    Text(Strings.correlationValue.replace("%s", Format.signed(r, 2)), style = MaterialTheme.typography.displaySmall, color = MaterialTheme.colorScheme.primary)
                    Text(correlationText(r), style = MaterialTheme.typography.titleSmall)
                }
                Text(Strings.correlationHint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
    VerticalGap()
    var showing by remember { mutableStateOf<Pair<String, List<TicketRow>>?>(null) }
    showing?.let { (title, rows) -> TicketListDialog(title, rows) { showing = null } }
    PerfCard(help = Strings.helpVelocityTable) {
        if (history.rows.isEmpty()) NoDataView() else PerfTable(columns, history.rows.size) { row, column ->
            val item = history.rows.reversed()[row]
            when (column) {
                0 -> CellContent(columns[0]) { SprintLink(item.sprint, emphasis = true) }
                1 -> Cell(Format.int(item.committed), columns[1])
                2 -> CellContent(columns[2]) { CountLink(Format.int(item.delivered), item.deliveredRows.isNotEmpty()) { showing = Strings.deliveredIn.replace("%s", item.sprint.name) to item.deliveredRows } }
                3 -> CellContent(columns[3]) { CountLink(Format.int(item.tickets), item.ticketRows.isNotEmpty()) { showing = Strings.ticketsIn.replace("%s", item.sprint.name) to item.ticketRows } }
                4 -> Cell(Format.int(item.mergeRequestsMerged), columns[4])
                5 -> Cell(Format.percent(item.predictability), columns[5])
                6 -> Cell(Format.int(item.reviewsGiven), columns[6])
                else -> Cell(Strings.ofTotal.replaceFirst("%d", Format.int(item.reviewDays)).replaceFirst("%d", Format.int(item.sprint.window.lengthInDays)), columns[7])
            }
        }
    }
}

// A count that opens the list behind it; plain text when there is nothing to list.
@Composable
private fun CountLink(text: String, enabled: Boolean, onClick: () -> Unit) {
    Text(
        text,
        modifier = Modifier.fillMaxWidth().let { if (enabled) it.clickable(onClick = onClick).actionCursor() else it },
        style = MaterialTheme.typography.bodyMedium,
        fontWeight = if (enabled) FontWeight.Medium else FontWeight.Normal,
        color = if (enabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
        textAlign = TextAlign.End,
    )
}
