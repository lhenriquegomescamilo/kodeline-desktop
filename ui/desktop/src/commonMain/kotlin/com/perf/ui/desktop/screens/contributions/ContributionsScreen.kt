package com.perf.ui.desktop.screens.contributions

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Merge
import androidx.compose.material.icons.outlined.RateReview
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.perf.application.readmodel.ContributionStateFilter
import com.perf.application.readmodel.ContributionsPage
import com.perf.domain.model.ContributionKind
import com.perf.domain.model.MergeRequestState
import com.perf.domain.model.SourceSystem
import com.perf.ui.desktop.Format
import com.perf.ui.desktop.ShellViewModel
import com.perf.ui.desktop.Strings
import com.perf.ui.desktop.UiState
import com.perf.ui.desktop.components.Cell
import com.perf.ui.desktop.components.CellContent
import com.perf.ui.desktop.components.ChipTone
import com.perf.ui.desktop.components.EmptyView
import com.perf.ui.desktop.components.ErrorBanner
import com.perf.ui.desktop.components.KpiTile
import com.perf.ui.desktop.components.LoadingView
import com.perf.ui.desktop.components.NoDataView
import com.perf.ui.desktop.components.Pager
import com.perf.ui.desktop.components.PerfCard
import com.perf.ui.desktop.components.PerfTable
import com.perf.ui.desktop.components.ScreenHeader
import com.perf.ui.desktop.components.SkeletonScreen
import com.perf.ui.desktop.components.SprintSelector
import com.perf.ui.desktop.components.StatusChip
import com.perf.ui.desktop.components.TableColumn
import com.perf.ui.desktop.components.VerticalGap
import com.perf.ui.desktop.navigation.Destination
import com.perf.ui.desktop.theme.PerfSpacing
import kotlin.time.Clock
import kotlinx.datetime.TimeZone

private val columns = listOf(
    TableColumn(Strings.colTitle, 3f), TableColumn(Strings.colRepository, 1.4f), TableColumn(Strings.colSource, 0.8f), TableColumn(Strings.colState, 1f),
    TableColumn(Strings.colCommits, 0.7f, numeric = true), TableColumn(Strings.colLines, 1.1f, numeric = true), TableColumn(Strings.colTicket, 1f), TableColumn(Strings.colMerged, 0.9f),
)

@Composable
fun ContributionsScreen(vm: ContributionsViewModel, shell: ShellViewModel) {
    val state by vm.state.collectAsState()
    val syncing by shell.syncing.collectAsState()
    val query by vm.query.collectAsState()
    val configured by shell.configured.collectAsState()
    Column {
        ScreenHeader(Strings.contributionsTitle, Strings.contributionsSubtitle) { SprintSelector(shell) }
        VerticalGap()
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(SourceSystem.GitLab, SourceSystem.GitHub).forEach { source ->
                FilterChip(
                    selected = source in query.sources, onClick = { vm.toggleSource(source) }, label = { Text(Format.source(source)) },
                    leadingIcon = if (source in query.sources) ({ Icon(Icons.Outlined.Check, contentDescription = null, Modifier.width(16.dp)) }) else null,
                )
            }
            listOf(ContributionStateFilter.Merged to Strings.filterMerged, ContributionStateFilter.Open to Strings.filterOpen, ContributionStateFilter.Reviews to Strings.filterReviews).forEach { (filter, label) ->
                FilterChip(selected = query.state == filter, onClick = { vm.setState(filter) }, label = { Text(label) })
            }
            OutlinedTextField(
                value = query.text.orEmpty(), onValueChange = vm::setText, singleLine = true, modifier = Modifier.weight(1f),
                placeholder = { Text(Strings.searchPlaceholder) }, leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
            )
        }
        VerticalGap()
        if (syncing) return@Column SkeletonScreen(kpis = 3)
        when (val s = state) {
            UiState.Loading -> LoadingView()
            UiState.NotConfigured -> EmptyView { shell.navigate(Destination.Settings) }
            is UiState.Failed -> ErrorBanner(s.message) { vm.refresh() }
            is UiState.Ready -> if (!configured) EmptyView { shell.navigate(Destination.Settings) } else ContributionsContent(s.data, vm)
        }
    }
}

@Composable
private fun ContributionsContent(page: ContributionsPage, vm: ContributionsViewModel) {
    val now = Clock.System.now()
    val zone = TimeZone.currentSystemDefault()
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(PerfSpacing.gap)) {
        KpiTile(Icons.Outlined.Merge, Strings.kpiMergedPrs, Format.int(page.kpis.merged), "${Strings.kpiMedianToMerge}: ${Format.duration(page.kpis.medianTimeToMerge)}", Modifier.weight(1f))
        KpiTile(Icons.Outlined.Check, Strings.kpiLinesChanged, "+${Format.int(page.kpis.linesAdded)} / −${Format.int(page.kpis.linesRemoved)}", "", Modifier.weight(1f))
        KpiTile(Icons.Outlined.RateReview, Strings.kpiReviewsToColleagues, Format.int(page.kpis.reviewsGiven), "${Strings.kpiAverageResponse}: ${Format.duration(page.kpis.averageFirstResponse)}", Modifier.weight(1f))
    }
    VerticalGap()
    PerfCard {
        if (page.rows.isEmpty()) {
            NoDataView()
        } else {
            PerfTable(columns, page.rows.size) { row, column ->
                val item = page.rows[row]
                when (column) {
                    0 -> Cell("${item.reference} ${item.title}", columns[0], emphasis = true)
                    1 -> Cell(item.repository.substringAfter('/'), columns[1])
                    2 -> Cell(Format.source(item.source), columns[2])
                    3 -> CellContent(columns[3]) {
                        when {
                            item.kind == ContributionKind.Review -> StatusChip(Strings.filterReviews, ChipTone.Info, Icons.Outlined.RateReview)
                            item.state == MergeRequestState.Merged -> StatusChip(Strings.stateMerged, ChipTone.Success, Icons.Outlined.Merge)
                            item.state == MergeRequestState.Open -> StatusChip(Strings.stateInReview, ChipTone.Info, Icons.Outlined.RateReview)
                            else -> StatusChip(Strings.stateClosed, ChipTone.Neutral)
                        }
                    }
                    4 -> Cell(item.commits?.let { Format.int(it) } ?: "—", columns[4])
                    5 -> {
                        val added = item.linesAdded
                        Cell(if (added != null) "+${Format.int(added)} / −${Format.int(item.linesRemoved ?: 0)}" else "—", columns[5])
                    }
                    6 -> Cell(item.linkedTicket?.value ?: Strings.noTicket, columns[6])
                    else -> Cell(if (item.state == MergeRequestState.Merged || item.kind == ContributionKind.Review) Format.relative(item.occurredAt, now, zone) else "—", columns[7])
                }
            }
            VerticalGap(8.dp)
            val from = (page.page - 1) * page.pageSize + 1
            val to = from + page.rows.size - 1
            Pager(page.page, page.pageCount, from, to, page.total, vm::previousPage, vm::nextPage)
        }
    }
    Text("", style = MaterialTheme.typography.bodySmall)
}
