package io.kodeline.ui.desktop.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.kodeline.application.readmodel.TicketRow
import io.kodeline.domain.model.TicketStatus
import io.kodeline.ui.presentation.Format
import io.kodeline.ui.presentation.Strings
import io.kodeline.ui.presentation.statusLabel
import io.kodeline.ui.presentation.typeLabel

fun statusTone(status: TicketStatus) = when (status) {
    TicketStatus.Done -> ChipTone.Success
    TicketStatus.InReview, TicketStatus.InProgress -> ChipTone.Info
    TicketStatus.ToDo -> ChipTone.Neutral
}

// The tickets behind a count (a status tile, an involvement row, a velocity cell), each linking to Jira.
@Composable
fun TicketListDialog(title: String, rows: List<TicketRow>, onDismiss: () -> Unit) {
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
