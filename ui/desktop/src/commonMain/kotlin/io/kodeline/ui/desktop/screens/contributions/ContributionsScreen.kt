package io.kodeline.ui.desktop.screens.contributions

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Merge
import androidx.compose.material.icons.outlined.RateReview
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import io.kodeline.ui.desktop.components.ChartDetail
import io.kodeline.ui.desktop.components.ChartDetailDialog
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.kodeline.application.readmodel.ContributionRow
import io.kodeline.application.readmodel.MergeDuration
import io.kodeline.application.readmodel.ContributionStateFilter
import io.kodeline.application.readmodel.ContributionsView
import io.kodeline.domain.model.ContributionKind
import io.kodeline.domain.model.MergeRequestState
import io.kodeline.domain.model.SourceSystem
import io.kodeline.ui.presentation.Format
import io.kodeline.ui.presentation.ShellViewModel
import io.kodeline.ui.presentation.Strings
import io.kodeline.ui.presentation.UiState
import io.kodeline.ui.desktop.charts.BubbleChart
import io.kodeline.ui.desktop.charts.SimpleBarChart
import io.kodeline.ui.desktop.components.Cell
import io.kodeline.ui.desktop.components.CellContent
import io.kodeline.ui.desktop.components.ChipTone
import io.kodeline.ui.desktop.components.EmptyView
import io.kodeline.ui.desktop.components.ErrorBanner
import io.kodeline.ui.desktop.components.HelpTip
import io.kodeline.ui.desktop.components.KpiTile
import io.kodeline.ui.desktop.components.LegendDot
import io.kodeline.ui.desktop.components.LoadingView
import io.kodeline.ui.desktop.components.NoDataView
import io.kodeline.ui.desktop.components.LinkText
import io.kodeline.ui.desktop.components.PagedTable
import io.kodeline.ui.desktop.components.KodelineCard
import io.kodeline.ui.desktop.components.ScreenHeader
import io.kodeline.ui.desktop.components.SkeletonScreen
import io.kodeline.ui.desktop.components.SprintSelector
import io.kodeline.ui.desktop.components.StatusChip
import io.kodeline.ui.desktop.components.TableColumn
import io.kodeline.ui.desktop.components.VerticalGap
import io.kodeline.ui.desktop.components.actionCursor
import io.kodeline.ui.presentation.navigation.Destination
import io.kodeline.ui.desktop.theme.KodelineSpacing
import io.kodeline.domain.service.average
import io.kodeline.domain.service.median
import kotlin.time.Clock
import kotlin.time.Duration.Companion.hours
import kotlinx.datetime.TimeZone
import io.kodeline.ui.presentation.screens.contributions.ContributionsViewModel

// Inside a repository card the repository and source are the card's own title.
private val columns get() = listOf(
    TableColumn(Strings.colTitle, 3.4f), TableColumn(Strings.colState, 1f),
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
                    modifier = Modifier.actionCursor(),
                )
            }
            listOf(ContributionStateFilter.Merged to Strings.filterMerged, ContributionStateFilter.Open to Strings.filterOpen, ContributionStateFilter.Reviews to Strings.filterReviews).forEach { (filter, label) ->
                FilterChip(selected = query.state == filter, onClick = { vm.setState(filter) }, label = { Text(label) }, modifier = Modifier.actionCursor())
            }
            OutlinedTextField(
                value = query.text.orEmpty(), onValueChange = vm::setText, singleLine = true, modifier = Modifier.weight(1f),
                placeholder = { Text(Strings.searchPlaceholder) }, leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
            )
        }
        VerticalGap()
        if (syncing) return@Column SkeletonScreen(shell, kpis = 3)
        when (val s = state) {
            UiState.Loading -> LoadingView()
            UiState.NotConfigured -> EmptyView { shell.navigate(Destination.Settings) }
            is UiState.Failed -> ErrorBanner(s.message) { vm.refresh() }
            is UiState.Ready -> if (!configured) EmptyView { shell.navigate(Destination.Settings) } else ContributionsContent(s.data, query.state)
        }
    }
}

// Bars past this many would be unreadable: the chart keeps the most recently merged ones.
private const val MAX_MERGE_BARS = 30

// A compact card per repository with its count; the table of one repository shows on demand.
@Composable
private fun ContributionsContent(view: ContributionsView, state: ContributionStateFilter) {
    val now = Clock.System.now()
    val zone = TimeZone.currentSystemDefault()
    var selected by remember { mutableStateOf<String?>(null) }
    var detail by remember { mutableStateOf<ChartDetail?>(null) }
    detail?.let { ChartDetailDialog(it) { detail = null } }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(KodelineSpacing.gap)) {
        KpiTile(Icons.Outlined.Merge, Strings.kpiMergedPrs, Format.int(view.kpis.merged), "${Strings.kpiMedianToMerge}: ${Format.duration(view.kpis.medianTimeToMerge)}", Modifier.weight(1f), help = Strings.helpCodeKpiMerged)
        KpiTile(Icons.Outlined.Check, Strings.kpiLinesChanged, "+${Format.int(view.kpis.linesAdded)} / −${Format.int(view.kpis.linesRemoved)}", "", Modifier.weight(1f), help = Strings.helpCodeKpiLines)
        KpiTile(Icons.Outlined.RateReview, Strings.kpiReviewsToColleagues, Format.int(view.kpis.reviewsGiven), "${Strings.kpiAverageResponse}: ${Format.duration(view.kpis.averageFirstResponse)}", Modifier.weight(1f), help = Strings.helpCodeKpiReviews)
    }
    VerticalGap()
    // How long my merged MRs / PRs stayed open, one bar each (hours), newest merge last.
    KodelineCard(title = Strings.timeToMergeTitle, subtitle = Strings.timeToMergeSubtitle, help = Strings.helpTimeToMerge, actions = {
        LegendDot(MaterialTheme.colorScheme.primary, Strings.legendTimeToMerge)
    }) {
        val merged = view.timeToMerge.takeLast(MAX_MERGE_BARS)
        if (merged.isEmpty()) NoDataView() else {
            val durations = merged.map { it.duration }
            Text(
                Strings.medianAndAverage.replaceFirst("%s", Format.duration(durations.median())).replaceFirst("%s", Format.duration(durations.average())),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            fun lines(item: MergeDuration) = listOf(
                item.repository,
                Strings.detailOpened.replace("%s", Format.time(item.openedAt, zone)),
                Strings.detailMerged.replace("%s", Format.time(item.mergedAt, zone)),
                Strings.detailDuration.replace("%s", Format.duration(item.duration)),
            )
            SimpleBarChart(
                values = merged.map { (it.duration.inWholeMinutes / 60f) },
                labels = merged.map { it.reference },
                format = { hours -> Format.duration(hours.toDouble().hours) },
                onClick = { i ->
                    val item = merged[i]
                    detail = ChartDetail("${item.reference} ${item.title}", lines(item), listOfNotNull(item.url?.let { Strings.openMergeRequest to it }))
                },
                details = { i -> listOf("${merged[i].reference} ${merged[i].title}") + lines(merged[i]) },
            )
        }
    }
    VerticalGap()
    if (state != ContributionStateFilter.Reviews) {
        DensityCard(view.groups.flatMap { it.rows }.filter { it.kind == ContributionKind.MergeRequest })
        VerticalGap()
    }
    if (view.groups.isEmpty()) KodelineCard { NoDataView() }
    Column(verticalArrangement = Arrangement.spacedBy(KodelineSpacing.tableGap)) {
        view.groups.chunked(3).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(KodelineSpacing.tableGap)) {
                row.forEach { group ->
                    val open = selected == group.repository
                    Surface(
                        Modifier.weight(1f), shape = MaterialTheme.shapes.medium,
                        color = if (open) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerLow,
                    ) {
                        Column(Modifier.padding(KodelineSpacing.card)) {
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(group.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text("${group.repository} · ${Format.source(group.source)}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                HelpTip(Strings.helpRepositoryCard)
                            }
                            Spacer(Modifier.padding(4.dp))
                            TextButton(onClick = { selected = if (open) null else group.repository }, modifier = Modifier.actionCursor()) {
                                Text(Format.int(group.rows.size), style = MaterialTheme.typography.displaySmall)
                                Spacer(Modifier.width(8.dp))
                                Text(Strings.contributionsWord, style = MaterialTheme.typography.bodyMedium)
                                Spacer(Modifier.width(4.dp))
                                Icon(if (open) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore, contentDescription = null)
                            }
                        }
                    }
                }
                repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
    view.groups.firstOrNull { it.repository == selected }?.let { group ->
        VerticalGap()
        KodelineCard(
            title = group.name, subtitle = "${group.repository} · ${Format.source(group.source)} · ${Strings.nContributions.replace("%d", Format.int(group.rows.size))}",
            help = Strings.helpContributionTable, actions = { TextButton(onClick = { selected = null }, modifier = Modifier.actionCursor()) { Text(Strings.hide) } },
        ) {
            PagedTable(group.rows, columns) { item, column ->
                when (column) {
                    0 -> CellContent(columns[0]) { LinkText("${item.reference} ${item.title}", item.url, emphasis = true) }
                    1 -> CellContent(columns[1]) {
                        when {
                            item.kind == ContributionKind.Review -> StatusChip(Strings.filterReviews, ChipTone.Info, Icons.Outlined.RateReview)
                            item.state == MergeRequestState.Merged -> StatusChip(Strings.stateMerged, ChipTone.Success, Icons.Outlined.Merge)
                            item.state == MergeRequestState.Open -> StatusChip(Strings.stateInReview, ChipTone.Info, Icons.Outlined.RateReview)
                            else -> StatusChip(Strings.stateClosed, ChipTone.Neutral)
                        }
                    }
                    2 -> Cell(item.commits?.let { Format.int(it) } ?: "—", columns[2])
                    3 -> {
                        val added = item.linesAdded
                        Cell(if (added != null) "+${Format.int(added)} / −${Format.int(item.linesRemoved ?: 0)}" else "—", columns[3])
                    }
                    4 -> Cell(item.linkedTicket?.value ?: Strings.noTicket, columns[4])
                    else -> Cell(if (item.state == MergeRequestState.Merged || item.kind == ContributionKind.Review) Format.relative(item.occurredAt, now, zone) else "—", columns[5])
                }
            }
        }
    }
}

// How dense each MR / PR of the current filters is: files touched against lines changed, the
// bubble growing with the comments it drew.
@Composable
private fun DensityCard(rows: List<ContributionRow>) {
    var detail by remember { mutableStateOf<ChartDetail?>(null) }
    detail?.let { ChartDetailDialog(it) { detail = null } }
    val now = Clock.System.now()
    val zone = TimeZone.currentSystemDefault()
    KodelineCard(title = Strings.densityTitle, subtitle = Strings.densitySubtitle, help = Strings.helpDensity, actions = {
        LegendDot(MaterialTheme.colorScheme.primary, Strings.legendDensity)
    }) {
        if (rows.isEmpty()) return@KodelineCard NoDataView()
        fun ContributionRow.lines() = (linesAdded ?: 0) + (linesRemoved ?: 0)
        fun median(values: List<Int>) = Format.decimal(values.median() ?: 0.0, 0)
        Text(
            Strings.densitySummary.replaceFirst("%s", Format.int(rows.size))
                .replaceFirst("%s", median(rows.map { it.lines() }))
                .replaceFirst("%s", median(rows.map { it.filesChanged ?: 0 }))
                .replaceFirst("%s", median(rows.map { it.comments ?: 0 })),
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        BubbleChart(
            points = rows.map { (it.filesChanged ?: 0).toFloat() to it.lines().toFloat() },
            sizes = rows.map { (it.comments ?: 0).toFloat() },
            xAxis = Strings.axisFilesChanged, yAxis = Strings.axisLinesChanged,
            // The dialog adds what the tooltip leaves out: state, commits, ticket, dates and the links.
            onClick = { i ->
                val item = rows[i]
                val state = when {
                    item.state == MergeRequestState.Merged -> Strings.stateMerged
                    item.state == MergeRequestState.Open -> Strings.stateInReview
                    else -> Strings.stateClosed
                }
                detail = ChartDetail(
                    title = "${item.reference} ${item.title}",
                    lines = listOf(
                        "${item.repository} · ${Format.source(item.source)}",
                        Strings.detailState.replace("%s", state),
                        Strings.detailCommits.replace("%s", item.commits?.let { Format.int(it) } ?: "—"),
                        Strings.detailFiles.replace("%s", Format.int(item.filesChanged ?: 0)),
                        Strings.detailLines.replaceFirst("%s", Format.int(item.linesAdded ?: 0)).replaceFirst("%s", Format.int(item.linesRemoved ?: 0)),
                        Strings.detailComments.replace("%s", Format.int(item.comments ?: 0)),
                        Strings.detailTicket.replace("%s", item.linkedTicket?.value ?: Strings.noTicket),
                        (if (item.state == MergeRequestState.Merged) Strings.detailMerged else Strings.detailOpened).replace("%s", "${Format.time(item.occurredAt, zone)} · ${Format.relative(item.occurredAt, now, zone)}"),
                    ),
                    links = listOfNotNull(
                        item.url?.let { Strings.openMergeRequest to it },
                        item.ticketUrl?.let { url -> Strings.openTicket.replace("%s", item.linkedTicket?.value.orEmpty()) to url },
                    ),
                )
            },
            details = { i ->
                val item = rows[i]
                listOf(
                    "${item.reference} ${item.title}",
                    item.repository,
                    Strings.detailFiles.replace("%s", Format.int(item.filesChanged ?: 0)),
                    Strings.detailLines.replaceFirst("%s", Format.int(item.linesAdded ?: 0)).replaceFirst("%s", Format.int(item.linesRemoved ?: 0)),
                    Strings.detailComments.replace("%s", Format.int(item.comments ?: 0)),
                )
            },
        )
    }
}
