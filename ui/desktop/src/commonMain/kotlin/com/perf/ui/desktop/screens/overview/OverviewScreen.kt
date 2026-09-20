package com.perf.ui.desktop.screens.overview

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CloudDone
import androidx.compose.material.icons.outlined.Commit
import androidx.compose.material.icons.outlined.Merge
import androidx.compose.material.icons.outlined.RateReview
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.TaskAlt
import androidx.compose.material.icons.automirrored.outlined.TrendingDown
import androidx.compose.material.icons.automirrored.outlined.TrendingUp
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.perf.ui.desktop.components.ChartDetail
import com.perf.ui.desktop.components.ChartDetailDialog
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.perf.application.readmodel.ActivityKind
import com.perf.application.readmodel.PerformanceOverview
import com.perf.domain.model.SyncOutcome
import com.perf.ui.desktop.Format
import com.perf.ui.desktop.ShellViewModel
import com.perf.ui.desktop.Strings
import com.perf.ui.desktop.UiState
import com.perf.ui.desktop.charts.LineChart
import com.perf.ui.desktop.components.EmptyView
import com.perf.ui.desktop.components.ErrorBanner
import com.perf.ui.desktop.components.KpiTile
import com.perf.ui.desktop.components.LegendDot
import com.perf.ui.desktop.components.LinkText
import com.perf.ui.desktop.components.LoadingView
import com.perf.ui.desktop.components.NoDataView
import com.perf.ui.desktop.components.PerfCard
import com.perf.ui.desktop.components.RepositoryCards
import com.perf.ui.desktop.components.ScreenHeader
import com.perf.ui.desktop.components.SkeletonScreen
import com.perf.ui.desktop.components.SprintLinks
import com.perf.ui.desktop.components.SprintSelector
import com.perf.ui.desktop.components.VerticalGap
import com.perf.ui.desktop.navigation.Destination
import com.perf.ui.desktop.theme.PerfSpacing
import kotlin.time.Clock
import kotlinx.datetime.TimeZone

@Composable
fun OverviewScreen(vm: OverviewViewModel, shell: ShellViewModel) {
    val state by vm.state.collectAsState()
    val syncing by shell.syncing.collectAsState()
    Column {
        ScreenHeader(Strings.overviewTitle, Strings.overviewSubtitle) { SprintSelector(shell) }
        VerticalGap(24.dp)
        if (syncing) return@Column SkeletonScreen(shell, kpis = 4)
        when (val s = state) {
            UiState.Loading -> LoadingView()
            UiState.NotConfigured -> EmptyView { shell.navigate(Destination.Settings) }
            is UiState.Failed -> ErrorBanner(s.message) { vm.refresh() }
            is UiState.Ready -> if (!s.data.configured) EmptyView { shell.navigate(Destination.Settings) } else OverviewContent(s.data)
        }
    }
}

@Composable
private fun OverviewContent(overview: PerformanceOverview) {
    val card = overview.scorecard
    val now = Clock.System.now()
    val zone = TimeZone.currentSystemDefault()
    var detail by remember { mutableStateOf<ChartDetail?>(null) }
    detail?.let { ChartDetailDialog(it) { detail = null } }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(PerfSpacing.gap)) {
        val delta = card?.deltaCommitsVsPreviousSprint
        KpiTile(
            Icons.Outlined.Commit, Strings.kpiCommits, Format.int(card?.commits ?: 0),
            hint = delta?.let { "${Format.signed(it)}% ${Strings.kpiVsPreviousSprint}" } ?: "—",
            hintIcon = delta?.let { if (it >= 0) Icons.AutoMirrored.Outlined.TrendingUp else Icons.AutoMirrored.Outlined.TrendingDown },
            modifier = Modifier.weight(1f), help = Strings.helpKpiCommits,
        )
        KpiTile(Icons.Outlined.Merge, Strings.kpiMergedPrs, Format.int(card?.mergeRequestsMerged ?: 0), "${card?.reviewsGiven ?: 0} ${Strings.kpiReviewsGiven}", Modifier.weight(1f), help = Strings.helpKpiMergedPrs)
        KpiTile(Icons.Outlined.TaskAlt, Strings.kpiTicketsDone, Format.int(card?.ticketsDone ?: 0), "${Strings.kpiAverageCycle} ${Format.duration(card?.averageCycleTime?.duration)}", Modifier.weight(1f), help = Strings.helpKpiTicketsDone)
        KpiTile(
            Icons.Outlined.Speed, Strings.kpiVelocity, Format.points(card?.pointsDelivered?.value ?: 0),
            "${Strings.kpiAverage8}: ${Format.points(overview.velocity.average.toInt())}", Modifier.weight(1f), highlighted = true, help = Strings.helpKpiVelocity,
        )
    }
    VerticalGap()
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(PerfSpacing.gap)) {
        Column(Modifier.weight(1.4f), verticalArrangement = Arrangement.spacedBy(PerfSpacing.gap)) {
            PerfCard(title = Strings.velocityBySprint, subtitle = Strings.velocityBySprintSubtitle, help = Strings.helpVelocityBySprint, actions = {
                LegendDot(MaterialTheme.colorScheme.primary, Strings.legendDeliveredPoints)
            }) {
                val series = overview.velocity.series
                if (series.isEmpty()) NoDataView() else LineChart(
                    values = series.map { it.delivered.value.toFloat() },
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
                            links = listOfNotNull(overview.sprintLinks[point.sprint.id]?.let { Strings.openSprint to it }),
                        )
                    },
                    details = { i ->
                        val point = series[i]
                        listOf(
                            "${point.sprint.name} · ${Format.window(point.sprint.window)}",
                            Strings.detailDelivered.replace("%s", Format.points(point.delivered.value)),
                            Strings.detailCommitted.replace("%s", Format.points(point.committed.value)),
                        )
                    },
                )
            }
            PerfCard(title = Strings.contributionsByRepository, help = Strings.helpContributionsByRepository) {
                SprintLinks(overview.sprints)
                VerticalGap(8.dp)
                val items = card?.contributionsByRepository.orEmpty()
                if (items.isEmpty()) NoDataView() else RepositoryCards(items, perRow = 2) { repository -> overview.commitsByRepository[repository].orEmpty() }
            }
        }
        PerfCard(Modifier.weight(1f), title = Strings.recentActivity, help = Strings.helpRecentActivity) {
            if (overview.recentActivity.isEmpty()) NoDataView()
            overview.recentActivity.forEach { activity ->
                Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    val icon = when (activity.kind) {
                        ActivityKind.Commit -> Icons.Outlined.Commit
                        ActivityKind.MergeRequest -> Icons.Outlined.Merge
                        ActivityKind.Review -> Icons.Outlined.RateReview
                        ActivityKind.Ticket -> Icons.Outlined.TaskAlt
                    }
                    Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp), tint = MaterialTheme.colorScheme.primary)
                    Box(Modifier.weight(1f)) {
                        LinkText(activity.title, activity.url, secondary = "${Format.source(activity.source)} · ${activity.context} · ${Format.relative(activity.occurredAt, now, zone)}")
                    }
                }
            }
            VerticalGap(8.dp)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Outlined.CloudDone, contentDescription = null, modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                val last = overview.lastSync.values.filter { it.outcome is SyncOutcome.Completed }.maxByOrNull { it.finishedAt }
                val sources = overview.lastSync.filterValues { it.outcome is SyncOutcome.Completed }.keys.joinToString(", ") { Format.source(it) }
                Text(
                    "${Strings.lastSync}: ${last?.let { Format.time(it.finishedAt, zone) } ?: Strings.never}${if (sources.isNotEmpty()) " · $sources" else ""}",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
