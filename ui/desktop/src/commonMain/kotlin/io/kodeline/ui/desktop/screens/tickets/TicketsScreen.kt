package io.kodeline.ui.desktop.screens.tickets

import androidx.compose.foundation.clickable
import io.kodeline.domain.model.SourceSystem
import io.kodeline.ui.presentation.HeatMetric
import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarHost
import io.kodeline.ui.presentation.TicketHeat
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AssignmentInd
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Comment
import androidx.compose.material.icons.outlined.Flag
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.ui.text.style.TextOverflow
import kotlin.time.Clock
import kotlinx.datetime.TimeZone
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.kodeline.application.readmodel.TicketRow
import io.kodeline.application.readmodel.TicketsView
import io.kodeline.domain.model.MergeRequestState
import io.kodeline.domain.model.TicketRole
import io.kodeline.domain.model.TicketStatus
import io.kodeline.domain.model.TicketType
import io.kodeline.ui.presentation.Format
import io.kodeline.ui.presentation.ShellViewModel
import io.kodeline.ui.presentation.Strings
import io.kodeline.ui.presentation.UiState
import io.kodeline.ui.desktop.charts.HorizontalBars
import io.kodeline.ui.presentation.roleLabel
import io.kodeline.ui.presentation.statusLabel
import io.kodeline.ui.presentation.typeLabel
import io.kodeline.ui.desktop.charts.SegmentedBar
import io.kodeline.ui.desktop.components.Cell
import io.kodeline.ui.desktop.components.CellContent
import io.kodeline.ui.desktop.components.ChipTone
import io.kodeline.ui.desktop.components.EmptyView
import io.kodeline.ui.desktop.components.ErrorBanner
import io.kodeline.ui.desktop.components.HelpTip
import io.kodeline.ui.desktop.components.LegendDot
import io.kodeline.ui.desktop.components.LinkText
import io.kodeline.ui.desktop.components.LoadingView
import io.kodeline.ui.desktop.components.NoDataView
import io.kodeline.ui.desktop.components.PagedTable
import io.kodeline.ui.desktop.components.KodelineCard
import io.kodeline.ui.desktop.components.ScreenHeader
import io.kodeline.ui.desktop.components.SkeletonScreen
import io.kodeline.ui.desktop.components.SprintSelector
import io.kodeline.ui.desktop.components.StatusChip
import io.kodeline.ui.desktop.components.TableColumn
import io.kodeline.ui.desktop.components.TicketListDialog
import io.kodeline.ui.desktop.components.VerticalGap
import io.kodeline.ui.desktop.components.actionCursor
import io.kodeline.ui.desktop.components.statusTone
import io.kodeline.ui.presentation.navigation.Destination
import io.kodeline.ui.desktop.theme.KodelineSpacing
import io.kodeline.ui.presentation.screens.tickets.TicketsViewModel

private val columns get() = listOf(
    TableColumn(Strings.colKey, 1.1f), TableColumn(Strings.colSummary, 2.6f), TableColumn(Strings.colType, 0.7f), TableColumn(Strings.colStatus, 1f),
    TableColumn(Strings.colPoints, 0.5f, numeric = true), TableColumn(Strings.colCycle, 0.7f, numeric = true), TableColumn(Strings.colMrs, 1.6f),
)

@Composable
fun TicketsScreen(vm: TicketsViewModel, shell: ShellViewModel) {
    val state by vm.state.collectAsState()
    val syncing by shell.syncing.collectAsState()
    val configured by shell.configured.collectAsState()
    Column {
        ScreenHeader(Strings.ticketsTitle, Strings.ticketsSubtitle) { SprintSelector(shell) }
        VerticalGap(24.dp)
        if (syncing) return@Column SkeletonScreen(shell, kpis = 4)
        when (val s = state) {
            UiState.Loading -> LoadingView()
            UiState.NotConfigured -> EmptyView { shell.navigate(Destination.Settings) }
            is UiState.Failed -> ErrorBanner(s.message) { vm.refresh() }
            is UiState.Ready -> if (!configured) EmptyView { shell.navigate(Destination.Settings) } else TicketsContent(s.data)
        }
    }
}

// A list of tickets behind a number: the status tiles and the involvement rows open it.
private data class TicketList(val title: String, val rows: List<TicketRow>)

@Composable
private fun TicketsContent(view: TicketsView) {
    var showing by remember { mutableStateOf<TicketList?>(null) }
    showing?.let { list -> TicketListDialog(list.title, list.rows) { showing = null } }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(KodelineSpacing.gap)) {
        view.tiles.forEach { tile ->
            val highlighted = tile.status == TicketStatus.Done
            Surface(
                onClick = { showing = TicketList(Strings.ticketsInStatus.replace("%s", statusLabel(tile.status)), view.rows.filter { it.status == tile.status }) },
                modifier = Modifier.weight(1f).actionCursor(), shape = MaterialTheme.shapes.medium,
                color = if (highlighted) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer,
                contentColor = if (highlighted) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
            ) {
                Column(Modifier.padding(KodelineSpacing.card)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(statusLabel(tile.status), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                        HelpTip(Strings.helpStatusTile)
                    }
                    Text(Format.int(tile.count), style = MaterialTheme.typography.displaySmall)
                    Text(Format.points(tile.points), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
    VerticalGap()
    // The three summaries side by side above the table, which gets the whole width: next to them,
    // at 1280 dp, the key and status columns were too narrow and the status chip broke into lines.
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(KodelineSpacing.gap)) {
        // How I take part: assigned, reported, commented. Each row opens its list.
        KodelineCard(Modifier.weight(1f).fillMaxHeight(), title = Strings.involvementTitle, subtitle = Strings.involvementSubtitle, help = Strings.helpInvolvement) {
            TicketRole.entries.forEach { role ->
                val rows = view.byRole[role].orEmpty()
                val icon = when (role) {
                    TicketRole.Assignee -> Icons.Outlined.AssignmentInd
                    TicketRole.Reporter -> Icons.Outlined.Flag
                    TicketRole.Commenter -> Icons.Outlined.Comment
                }
                Row(
                    Modifier.fillMaxWidth().clickable { showing = TicketList(roleLabel(role), rows) }.actionCursor().padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp), tint = MaterialTheme.colorScheme.primary)
                    Column(Modifier.weight(1f)) {
                        Text(roleLabel(role), style = MaterialTheme.typography.bodyMedium)
                        Text(Format.points(rows.sumOf { it.points ?: 0 }), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text(Format.int(rows.size), style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.primary)
                    Icon(Icons.Outlined.ChevronRight, contentDescription = null, modifier = Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        // Story points against ticket type: how many tickets of each type, their points and the average.
        KodelineCard(Modifier.weight(1f).fillMaxHeight(), title = Strings.byTypeTitle, subtitle = Strings.byTypeSubtitle, help = Strings.helpByType, actions = {
            LegendDot(MaterialTheme.colorScheme.primary, Strings.legendTicketsByType)
        }) {
            val byType = TicketType.entries.map { type ->
                val tickets = view.ticketsByType[type] ?: 0
                val points = view.pointsByType[type] ?: 0
                val average = if (tickets == 0) "—" else Format.decimal(points.toDouble() / tickets)
                Triple(typeLabel(type), tickets.toFloat(), Strings.typeSummary.replaceFirst("%d", Format.int(tickets)).replaceFirst("%s", Format.points(points)).replaceFirst("%s", average))
            }
            val ofType = { type: TicketType -> showing = TicketList(typeLabel(type), view.rows.filter { it.type == type }) }
            if (view.rows.isEmpty()) NoDataView() else HorizontalBars(byType, onClick = { i -> ofType(TicketType.entries[i]) }) { i ->
                val type = TicketType.entries[i]
                val tickets = view.ticketsByType[type] ?: 0
                val points = view.pointsByType[type] ?: 0
                listOf(
                    typeLabel(type),
                    Strings.detailTickets.replace("%s", Format.int(tickets)),
                    Strings.detailPoints.replace("%s", Format.points(points)),
                    Strings.detailAveragePerTicket.replace("%s", if (tickets == 0) "—" else Format.decimal(points.toDouble() / tickets)),
                )
            }
        }
        KodelineCard(Modifier.weight(1f).fillMaxHeight(), title = Strings.pointsByType, subtitle = "${Format.int(view.tiles.firstOrNull { it.status == TicketStatus.Done }?.points ?: 0)} ${Strings.pointsDone}", help = Strings.helpPointsByType) {
            val colors = mapOf(TicketType.Story to MaterialTheme.colorScheme.primary, TicketType.Task to MaterialTheme.colorScheme.tertiary, TicketType.Bug to MaterialTheme.colorScheme.outlineVariant)
            val totalPoints = view.pointsByType.values.sum().takeIf { it > 0 } ?: 1
            SegmentedBar(TicketType.entries.map { Triple(typeLabel(it), (view.pointsByType[it] ?: 0).toFloat(), colors.getValue(it)) }, onClick = { i -> showing = TicketList(typeLabel(TicketType.entries[i]), view.rows.filter { it.type == TicketType.entries[i] }) }) { i ->
                val type = TicketType.entries[i]
                val points = view.pointsByType[type] ?: 0
                listOf(
                    typeLabel(type),
                    Strings.detailPoints.replace("%s", Format.points(points)),
                    Strings.detailTickets.replace("%s", Format.int(view.ticketsByType[type] ?: 0)),
                    Strings.detailShare.replace("%s", Format.percent(points.toDouble() / totalPoints)),
                )
            }
            VerticalGap(8.dp)
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                TicketType.entries.forEach { LegendDot(colors.getValue(it), "${typeLabel(it)} ${Format.points(view.pointsByType[it] ?: 0)} · ${view.ticketsByType[it] ?: 0}") }
            }
        }
    }
    VerticalGap()
    KodelineCard(Modifier.fillMaxWidth(), help = Strings.helpTicketsTable) {
        if (view.rows.isEmpty()) NoDataView() else PagedTable(view.rows, columns, pageSize = 10) { item, column ->
            when (column) {
                0 -> CellContent(columns[0]) { LinkText(item.key.value, item.url, emphasis = true) }
                1 -> Cell(item.summary, columns[1])
                2 -> Cell(typeLabel(item.type), columns[2])
                3 -> CellContent(columns[3]) { StatusChip(statusLabel(item.status), statusTone(item.status)) }
                4 -> Cell(item.points?.let { Format.int(it) } ?: "—", columns[4], emphasis = item.points != null)
                5 -> Cell(item.cycleTime?.let { Format.duration(it.duration) + if (item.estimated) "*" else "" } ?: "—", columns[5])
                else -> CellContent(columns[6]) {
                    if (item.mergeRequests.isEmpty()) Text(Strings.noMergeRequest, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    else Column {
                        item.mergeRequests.take(3).forEach { mr ->
                            LinkText("${mr.reference} ${mr.title}", mr.url, secondary = if (mr.state == MergeRequestState.Merged) Strings.stateMerged else Strings.stateInReview)
                        }
                        if (item.mergeRequests.size > 3) Text("+${item.mergeRequests.size - 3}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
    VerticalGap()
    TicketDensityCard(view.rows)
}

private val heatColumns get() = listOf(
    TableColumn(Strings.colKey, 2.6f),
    TableColumn(Strings.heatJiraComments, 0.8f, numeric = true), TableColumn(Strings.heatMergeRequests, 0.8f, numeric = true),
    TableColumn(Strings.heatMergeRequestComments, 0.8f, numeric = true), TableColumn(Strings.heatFiles, 0.8f, numeric = true),
    TableColumn(Strings.heatLinked, 0.8f, numeric = true), TableColumn(Strings.heatActivity, 0.8f, numeric = true),
)

// Which tickets drew the most activity, as a heat map: one row per ticket, busiest first. A cell
// opens its own list, the key and the activity open them all; an empty one says why in a snackbar.
private data class DensityOpen(val row: TicketRow, val metric: HeatMetric?)

@Composable
private fun TicketDensityCard(rows: List<TicketRow>) {
    var open by remember { mutableStateOf<DensityOpen?>(null) }
    open?.let { TicketDensityDialog(it.row, it.metric) { open = null } }
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    fun tryOpen(row: TicketRow, metric: HeatMetric?) {
        val why = TicketHeat.whyEmpty(row, metric)
        if (why == null) open = DensityOpen(row, metric)
        else scope.launch { snackbar.currentSnackbarData?.dismiss(); snackbar.showSnackbar(why, withDismissAction = true) }
    }
    val heat = remember(rows) { TicketHeat.of(rows) }
    val columns = heatColumns
    Box {
        KodelineCard(title = Strings.ticketDensityTitle, subtitle = Strings.ticketDensitySubtitle, help = Strings.helpTicketDensity, actions = { HeatLegend() }) {
            if (heat.isEmpty()) return@KodelineCard NoDataView()
            PagedTable(heat, columns, pageSize = 10) { item, column ->
                when (column) {
                    0 -> CellContent(columns[0]) {
                        Column(Modifier.clickable { tryOpen(item.row, null) }.actionCursor()) {
                            Text(item.row.key.value, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.primary)
                            Text(item.row.summary, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    columns.lastIndex -> CellContent(columns[column]) { HeatCell(Format.percent(item.activity.toDouble()), item.activity) { tryOpen(item.row, null) } }
                    else -> CellContent(columns[column]) { HeatCell(Format.int(item.values[column - 1]), item.heat[column - 1]) { tryOpen(item.row, HeatMetric.entries[column - 1]) } }
                }
            }
        }
        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).padding(KodelineSpacing.card))
    }
}

@Composable
private fun HeatCell(text: String, heat: Float, onClick: () -> Unit) {
    val hot = heat > 0.55f
    Surface(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth().height(32.dp).actionCursor(), shape = MaterialTheme.shapes.extraSmall,
        color = if (heat <= 0f) Color.Transparent else MaterialTheme.colorScheme.primary.copy(alpha = 0.1f + 0.8f * heat),
        contentColor = if (hot) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
    ) {
        Box(contentAlignment = Alignment.Center) { Text(text, style = MaterialTheme.typography.bodyMedium, fontWeight = if (hot) FontWeight.Medium else FontWeight.Normal) }
    }
}

// Less → more, the same ramp as the cells.
@Composable
private fun HeatLegend() {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(Strings.heatLegendLow, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        listOf(0.1f, 0.3f, 0.55f, 0.8f, 1f).forEach { heat ->
            Box(Modifier.size(14.dp).background(MaterialTheme.colorScheme.primary.copy(alpha = 0.1f + 0.8f * heat), MaterialTheme.shapes.extraSmall))
        }
        Text(Strings.heatLegendHigh, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

// One section per kind of link, each item a card: the Jira comments, the MRs / PRs, their comments,
// the files they changed and the related tickets. `metric` narrows it to one section.
@Composable
private fun TicketDensityDialog(row: TicketRow, metric: HeatMetric?, onDismiss: () -> Unit) {
    val now = Clock.System.now()
    val zone = TimeZone.currentSystemDefault()
    fun shows(section: HeatMetric) = metric == null || metric == section
    val mrComments = row.mergeRequests.flatMap { mr -> mr.comments.map { mr to it } }.sortedBy { it.second.createdAt }
    val files = row.mergeRequests.flatMap { mr -> mr.files.map { mr to it } }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { LinkText("${row.key.value} ${row.summary}", row.url, emphasis = true) },
        text = {
            Column(Modifier.width(560.dp).heightIn(max = 560.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (shows(HeatMetric.JiraComments)) DensitySection(Strings.sectionComments.replace("%s", Format.int(row.comments.size)), row.comments, Strings.noComments) { comment ->
                    LinkText("${comment.author.ifBlank { "—" }} · ${Format.relative(comment.createdAt, now, zone)}", comment.url, emphasis = true)
                    if (comment.excerpt.isNotBlank()) Text(comment.excerpt, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 4, overflow = TextOverflow.Ellipsis)
                }
                if (shows(HeatMetric.MergeRequests)) DensitySection(Strings.sectionMergeRequests.replace("%s", Format.int(row.mergeRequests.size)), row.mergeRequests, Strings.noLinkedMergeRequests) { mr ->
                    val state = when (mr.state) {
                        MergeRequestState.Merged -> Strings.stateMerged
                        MergeRequestState.Open -> Strings.stateInReview
                        MergeRequestState.Closed -> Strings.stateClosed
                    }
                    LinkText("${mr.reference} ${mr.title}", mr.url, emphasis = true, secondary = "${Format.source(mr.source)} · $state · ${Strings.filesCount.replace("%s", Format.int(mr.filesChanged))} · ${Strings.commentsCount.replace("%s", Format.int(mr.commentsCount))}")
                }
                if (shows(HeatMetric.MergeRequestComments)) DensitySection(Strings.sectionMergeRequestComments.replace("%s", Format.int(mrComments.size)), mrComments, Strings.noComments) { (mr, comment) ->
                    LinkText("${comment.author.ifBlank { "—" }} · ${Format.relative(comment.createdAt, now, zone)}", comment.url, emphasis = true, secondary = listOfNotNull(mr.reference, comment.path).joinToString(" · "))
                    if (comment.excerpt.isNotBlank()) Text(comment.excerpt, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 4, overflow = TextOverflow.Ellipsis)
                }
                if (shows(HeatMetric.FilesChanged)) DensitySection(Strings.sectionFiles.replace("%s", Format.int(files.size)), files, Strings.noLinkedMergeRequests) { (mr, path) ->
                    // The MR's own diff view: GitHub calls it /files, GitLab /diffs.
                    val diff = mr.url?.let { if (mr.source == SourceSystem.GitHub) "$it/files" else "$it/diffs" }
                    LinkText(path, diff, secondary = "${mr.reference} ${mr.title}")
                }
                if (shows(HeatMetric.LinkedTickets)) DensitySection(Strings.sectionRelated.replace("%s", Format.int(row.related.size)), row.related, Strings.noRelatedTickets) { related ->
                    LinkText("${related.key.value} ${related.summary}", related.url, emphasis = true, secondary = related.relation)
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss, modifier = Modifier.actionCursor()) { Text(Strings.close) } },
    )
}

@Composable
private fun <T> DensitySection(title: String, items: List<T>, empty: String, card: @Composable (T) -> Unit) {
    Text(title, style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 8.dp))
    if (items.isEmpty()) Text(empty, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    items.forEach { item ->
        Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.small, color = MaterialTheme.colorScheme.surfaceContainer) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) { card(item) }
        }
    }
}
