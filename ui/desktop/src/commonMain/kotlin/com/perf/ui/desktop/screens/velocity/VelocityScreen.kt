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
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.perf.application.readmodel.VelocityHistory
import com.perf.domain.service.VelocityCalculator
import com.perf.ui.desktop.Format
import com.perf.ui.desktop.ShellViewModel
import com.perf.ui.desktop.Strings
import com.perf.ui.desktop.UiState
import com.perf.ui.desktop.charts.GaugeChart
import com.perf.ui.desktop.charts.GroupedBarChart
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
import com.perf.ui.desktop.components.VerticalGap
import com.perf.ui.desktop.components.actionCursor
import com.perf.ui.desktop.navigation.Destination
import com.perf.ui.desktop.theme.PerfSpacing

private val columns get() = listOf(
    TableColumn(Strings.colSprint, 2f), TableColumn(Strings.committed, 1f, numeric = true), TableColumn(Strings.delivered, 1f, numeric = true),
    TableColumn(Strings.colTickets, 0.8f, numeric = true), TableColumn(Strings.colMrsMerged, 1f, numeric = true), TableColumn(Strings.colPredictability, 1.2f, numeric = true),
)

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
                Text(
                    Strings.bestSprint.replaceFirst("%s", Format.points(best.delivered.value)).replaceFirst("%s", Format.sprintShort(best.sprint.name)) + " · " +
                        Strings.lastSprintValue.replaceFirst("%s", Format.points(last.delivered.value)).replaceFirst("%s", Format.sprintShort(last.sprint.name)),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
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
    PerfCard(help = Strings.helpVelocityTable) {
        if (history.rows.isEmpty()) NoDataView() else PerfTable(columns, history.rows.size) { row, column ->
            val item = history.rows.reversed()[row]
            when (column) {
                0 -> CellContent(columns[0]) { SprintLink(item.sprint, emphasis = true) }
                1 -> Cell(Format.int(item.committed), columns[1])
                2 -> Cell(Format.int(item.delivered), columns[2])
                3 -> Cell(Format.int(item.tickets), columns[3])
                4 -> Cell(Format.int(item.mergeRequestsMerged), columns[4])
                else -> Cell(Format.percent(item.predictability), columns[5])
            }
        }
    }
}
