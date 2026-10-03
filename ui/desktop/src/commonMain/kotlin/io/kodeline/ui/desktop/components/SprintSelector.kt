package io.kodeline.ui.desktop.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TriStateCheckbox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.unit.dp
import io.kodeline.application.readmodel.SprintOption
import io.kodeline.domain.model.SprintId
import io.kodeline.domain.model.SprintState
import io.kodeline.ui.presentation.Format
import io.kodeline.ui.presentation.ShellViewModel
import io.kodeline.ui.presentation.Strings
import io.kodeline.ui.desktop.theme.extended

// Header selector shared by every screen: the sprints ticked in the dialog filter the whole app.
@Composable
fun SprintSelector(shell: ShellViewModel) {
    val sprints by shell.sprints.collectAsState()
    val selected by shell.selectedSprints.collectAsState()
    var open by remember { mutableStateOf(false) }
    val shown = sprints.filter { it.id in selected }.ifEmpty { listOfNotNull(sprints.firstOrNull { it.state == SprintState.Active } ?: sprints.firstOrNull()) }
    val locked = if (sprints.isEmpty()) Strings.lockedNoSprints else null
    LockedTip(locked) {
        // One sprint in the header: green when it is the current one, amber when it is not.
        val current = shown.singleOrNull()?.let { it.state == SprintState.Active }
        val (container, content) = when (current) {
            true -> MaterialTheme.extended.successContainer to MaterialTheme.extended.onSuccessContainer
            false -> MaterialTheme.colorScheme.tertiaryContainer to MaterialTheme.colorScheme.onTertiaryContainer
            null -> Color.Transparent to MaterialTheme.colorScheme.primary
        }
        OutlinedButton(
            onClick = { open = true }, enabled = locked == null, modifier = Modifier.actionCursor(),
            colors = ButtonDefaults.outlinedButtonColors(containerColor = container, contentColor = content),
            border = if (current == null) ButtonDefaults.outlinedButtonBorder(locked == null) else BorderStroke(1.dp, content.copy(alpha = 0.4f)),
        ) {
            if (locked != null) LockIcon() else Icon(Icons.Outlined.CalendarMonth, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(Format.sprints(shown.sortedBy { it.window.start }))
            if (current != null) Text(" · " + if (current) Strings.currentSprint else Strings.notCurrentSprint, style = MaterialTheme.typography.labelMedium)
        }
    }
    // A single sprint named in the header also opens in Jira.
    shown.singleOrNull()?.url?.let { url ->
        val uriHandler = LocalUriHandler.current
        IconButton(onClick = { uriHandler.openUri(url) }, modifier = Modifier.size(32.dp).actionCursor()) {
            Icon(Icons.AutoMirrored.Outlined.OpenInNew, contentDescription = Strings.openSprint, modifier = Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
        }
    }
    if (open) SprintPickerDialog(sprints, selected, onApply = { shell.select(it); open = false }, onDismiss = { open = false })
}

// Table of every known sprint (newest first) with a checkbox each; quick picks for the last N.
@Composable
fun SprintPickerDialog(sprints: List<SprintOption>, selected: Set<SprintId>, onApply: (Set<SprintId>) -> Unit, onDismiss: () -> Unit) {
    var picked by remember { mutableStateOf(selected) }
    val notPlanned = sprints.filter { it.state != SprintState.Planned }
    val all = sprints.map { it.id }.toSet()
    val headerState = when {
        picked.isEmpty() -> ToggleableState.Off
        picked.containsAll(all) -> ToggleableState.On
        else -> ToggleableState.Indeterminate
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(Strings.sprintDialogTitle, modifier = Modifier.weight(1f))
                Text(Strings.nSelected.replace("%d", picked.size.toString()), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        text = {
            Column(Modifier.fillMaxWidth().width(560.dp)) {
                Text(Strings.sprintDialogHint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(Modifier.padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    listOf(2, 4, 8, 12).filter { it <= notPlanned.size }.forEach { n ->
                        AssistChip(onClick = { picked = notPlanned.take(n).map { it.id }.toSet() }, label = { Text(Strings.lastNShort.replace("%d", n.toString())) }, modifier = Modifier.actionCursor())
                    }
                    AssistChip(onClick = { picked = all }, label = { Text(Strings.selectAll) }, modifier = Modifier.actionCursor())
                    AssistChip(onClick = { picked = emptySet() }, label = { Text(Strings.selectNone) }, modifier = Modifier.actionCursor())
                }
                Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TriStateCheckbox(state = headerState, onClick = { picked = if (headerState == ToggleableState.On) emptySet() else all }, modifier = Modifier.actionCursor())
                    HeaderCell(Strings.colSprint, 2f)
                    HeaderCell(Strings.colWindow, 1.4f)
                    HeaderCell(Strings.colState, 0.8f)
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                LazyColumn(Modifier.fillMaxWidth().height(380.dp)) {
                    items(sprints, key = { it.id.value }) { option ->
                        val checked = option.id in picked
                        val toggle = { picked = if (checked) picked - option.id else picked + option.id }
                        Row(
                            Modifier.fillMaxWidth()
                                .background(if (checked) MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.35f) else Color.Transparent, RoundedCornerShape(8.dp))
                                .clickable(onClick = toggle).actionCursor().padding(vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Checkbox(checked = checked, onCheckedChange = { toggle() }, modifier = Modifier.actionCursor())
                            Box(Modifier.weight(2f)) { LinkText(option.name, option.url, emphasis = checked) }
                            Text(Format.window(option.window), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1.4f), maxLines = 1)
                            Box(Modifier.weight(0.8f)) {
                                val tone = when (option.state) {
                                    SprintState.Active -> ChipTone.Success
                                    SprintState.Closed -> ChipTone.Neutral
                                    SprintState.Planned -> ChipTone.Info
                                }
                                StatusChip(Format.sprintState(option.state), tone)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { Button(onClick = { onApply(picked) }, modifier = Modifier.actionCursor()) { Text(Strings.apply) } },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(onClick = { onApply(emptySet()) }, modifier = Modifier.actionCursor()) { Text(Strings.resetToActive) }
                TextButton(onClick = onDismiss, modifier = Modifier.actionCursor()) { Text(Strings.cancel) }
            }
        },
    )
}

@Composable
private fun androidx.compose.foundation.layout.RowScope.HeaderCell(title: String, weight: Float) {
    Text(title, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(weight))
}
