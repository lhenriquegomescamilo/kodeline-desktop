package com.perf.ui.desktop.screens.tickets

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AssignmentInd
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Comment
import androidx.compose.material.icons.outlined.Flag
import androidx.compose.material3.AlertDialog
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
import com.perf.application.readmodel.TicketRow
import com.perf.application.readmodel.TicketsView
import com.perf.domain.model.MergeRequestState
import com.perf.domain.model.TicketRole
import com.perf.domain.model.TicketStatus
import com.perf.domain.model.TicketType
import com.perf.ui.desktop.Format
import com.perf.ui.desktop.ShellViewModel
import com.perf.ui.desktop.Strings
import com.perf.ui.desktop.UiState
import com.perf.ui.desktop.charts.HorizontalBars
import com.perf.ui.desktop.charts.SegmentedBar
import com.perf.ui.desktop.components.Cell
import com.perf.ui.desktop.components.CellContent
import com.perf.ui.desktop.components.ChipTone
import com.perf.ui.desktop.components.EmptyView
import com.perf.ui.desktop.components.ErrorBanner
import com.perf.ui.desktop.components.HelpTip
import com.perf.ui.desktop.components.LegendDot
import com.perf.ui.desktop.components.LinkText
import com.perf.ui.desktop.components.LoadingView
import com.perf.ui.desktop.components.NoDataView
import com.perf.ui.desktop.components.PagedTable
import com.perf.ui.desktop.components.PerfCard
import com.perf.ui.desktop.components.ScreenHeader
import com.perf.ui.desktop.components.SkeletonScreen
import com.perf.ui.desktop.components.SprintSelector
import com.perf.ui.desktop.components.StatusChip
import com.perf.ui.desktop.components.TableColumn
import com.perf.ui.desktop.components.VerticalGap
import com.perf.ui.desktop.components.actionCursor
import com.perf.ui.desktop.navigation.Destination
import com.perf.ui.desktop.theme.PerfSpacing

private val columns get() = listOf(
    TableColumn(Strings.colKey, 1.1f), TableColumn(Strings.colSummary, 2.6f), TableColumn(Strings.colType, 0.7f), TableColumn(Strings.colStatus, 1f),
    TableColumn(Strings.colPoints, 0.5f, numeric = true), TableColumn(Strings.colCycle, 0.7f, numeric = true), TableColumn(Strings.colMrs, 1.6f),
)

fun statusLabel(status: TicketStatus) = when (status) {
    TicketStatus.ToDo -> Strings.statusToDo
    TicketStatus.InProgress -> Strings.statusInProgress
    TicketStatus.InReview -> Strings.statusInReview
    TicketStatus.Done -> Strings.statusDone
}

fun typeLabel(type: TicketType) = when (type) {
    TicketType.Story -> Strings.typeStory
    TicketType.Task -> Strings.typeTask
    TicketType.Bug -> Strings.typeBug
}

fun roleLabel(role: TicketRole) = when (role) {
    TicketRole.Assignee -> Strings.roleAssignee
    TicketRole.Reporter -> Strings.roleReporter
    TicketRole.Commenter -> Strings.roleCommenter
}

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
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(PerfSpacing.gap)) {
        view.tiles.forEach { tile ->
            val highlighted = tile.status == TicketStatus.Done
            Surface(
                onClick = { showing = TicketList(Strings.ticketsInStatus.replace("%s", statusLabel(tile.status)), view.rows.filter { it.status == tile.status }) },
                modifier = Modifier.weight(1f).actionCursor(), shape = MaterialTheme.shapes.medium,
                color = if (highlighted) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer,
                contentColor = if (highlighted) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
            ) {
                Column(Modifier.padding(PerfSpacing.card)) {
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
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(PerfSpacing.gap)) {
        PerfCard(Modifier.weight(1.6f), help = Strings.helpTicketsTable) {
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
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(PerfSpacing.gap)) {
            // How I take part: assigned, reported, commented. Each row opens its list.
            PerfCard(title = Strings.involvementTitle, subtitle = Strings.involvementSubtitle, help = Strings.helpInvolvement) {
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
            PerfCard(title = Strings.byTypeTitle, subtitle = Strings.byTypeSubtitle, help = Strings.helpByType, actions = {
                LegendDot(MaterialTheme.colorScheme.primary, Strings.legendTicketsByType)
            }) {
                val byType = TicketType.entries.map { type ->
                    val tickets = view.ticketsByType[type] ?: 0
                    val points = view.pointsByType[type] ?: 0
                    val average = if (tickets == 0) "—" else Format.decimal(points.toDouble() / tickets)
                    Triple(typeLabel(type), tickets.toFloat(), Strings.typeSummary.replaceFirst("%d", Format.int(tickets)).replaceFirst("%s", Format.points(points)).replaceFirst("%s", average))
                }
                if (view.rows.isEmpty()) NoDataView() else HorizontalBars(byType) { i ->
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
            PerfCard(title = Strings.pointsByType, subtitle = "${Format.int(view.tiles.firstOrNull { it.status == TicketStatus.Done }?.points ?: 0)} ${Strings.pointsDone}", help = Strings.helpPointsByType) {
                val colors = mapOf(TicketType.Story to MaterialTheme.colorScheme.primary, TicketType.Task to MaterialTheme.colorScheme.tertiary, TicketType.Bug to MaterialTheme.colorScheme.outlineVariant)
                val totalPoints = view.pointsByType.values.sum().takeIf { it > 0 } ?: 1
                SegmentedBar(TicketType.entries.map { Triple(typeLabel(it), (view.pointsByType[it] ?: 0).toFloat(), colors.getValue(it)) }) { i ->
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
    }
}

private fun statusTone(status: TicketStatus) = when (status) {
    TicketStatus.Done -> ChipTone.Success
    TicketStatus.InReview, TicketStatus.InProgress -> ChipTone.Info
    TicketStatus.ToDo -> ChipTone.Neutral
}

// The tickets behind a tile or an involvement row, each linking to Jira.
@Composable
private fun TicketListDialog(title: String, rows: List<TicketRow>, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(Modifier.fillMaxWidth().width(560.dp)) {
                Text(
                    "${Strings.nTickets.replace("%d", Format.int(rows.size))} · ${Format.points(rows.sumOf { it.points ?: 0 })}",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                if (rows.isEmpty()) NoDataView()
                LazyColumn(Modifier.fillMaxWidth().heightIn(max = 400.dp)) {
                    items(rows, key = { it.key.value }) { row ->
                        Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Box(Modifier.weight(1f)) {
                                LinkText("${row.key.value} ${row.summary}", row.url, emphasis = true, secondary = "${typeLabel(row.type)} · ${row.points?.let { Format.points(it) } ?: "—"}")
                            }
                            StatusChip(statusLabel(row.status), statusTone(row.status))
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss, modifier = Modifier.actionCursor()) { Text(Strings.close) } },
    )
}
