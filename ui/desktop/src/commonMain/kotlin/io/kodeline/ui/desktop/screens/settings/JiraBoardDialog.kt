package io.kodeline.ui.desktop.screens.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Dashboard
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.foundation.layout.Spacer
import io.kodeline.ui.desktop.components.LockIcon
import io.kodeline.ui.desktop.components.LockedTip
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.kodeline.application.readmodel.JiraBoardTree
import io.kodeline.application.readmodel.JiraProjectNode
import io.kodeline.domain.model.JiraBoard
import io.kodeline.domain.model.JiraProject
import io.kodeline.ui.desktop.Strings
import io.kodeline.ui.desktop.components.actionCursor

// Tree: project ("space") nodes that expand into their boards; one board is picked.
@Composable
fun JiraBoardDialog(tree: JiraBoardTree, selected: JiraBoard?, onSelect: (JiraBoard) -> Unit, onDismiss: () -> Unit) {
    var filter by remember { mutableStateOf("") }
    var picked by remember { mutableStateOf(selected) }
    val expanded = remember { mutableStateMapOf<String, Boolean>().apply { selected?.projectKey?.let { put(it, true) } } }
    val nodes = remember(tree) {
        tree.projects + if (tree.unassigned.isEmpty()) emptyList() else listOf(JiraProjectNode(JiraProject("", Strings.unassignedBoards), tree.unassigned))
    }
    val query = filter.trim()
    val visible = nodes.mapNotNull { node ->
        val projectMatches = query.isEmpty() || node.project.key.contains(query, ignoreCase = true) || node.project.name.contains(query, ignoreCase = true)
        val boards = if (projectMatches) node.boards else node.boards.filter { it.name.contains(query, ignoreCase = true) }
        if (boards.isEmpty()) null else node.copy(boards = boards)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(Strings.boardDialogTitle) },
        text = {
            Column(Modifier.fillMaxWidth().width(560.dp)) {
                Text(Strings.boardDialogHint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                OutlinedTextField(
                    filter, { filter = it }, singleLine = true, modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                    placeholder = { Text(Strings.filterProjectsBoards) }, leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                )
                if (visible.isEmpty()) Text(Strings.noMatches, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                LazyColumn(Modifier.fillMaxWidth().height(400.dp)) {
                    visible.forEach { node ->
                        val key = node.project.key.ifEmpty { "~unassigned" }
                        val isOpen = query.isNotEmpty() || expanded[key] == true
                        item(key = "project:$key") {
                            Row(
                                Modifier.fillMaxWidth().clickable { expanded[key] = !isOpen }.actionCursor().padding(vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Icon(if (isOpen) Icons.Outlined.ExpandMore else Icons.Outlined.ChevronRight, contentDescription = null, modifier = Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                Icon(if (isOpen) Icons.Outlined.FolderOpen else Icons.Outlined.Folder, contentDescription = null, modifier = Modifier.size(20.dp), tint = MaterialTheme.colorScheme.primary)
                                Text(node.project.label, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                                Text(Strings.boardsInProject.replace("%d", node.boards.size.toString()), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        if (isOpen) {
                            items(node.boards, key = { "board:${it.id.value}" }) { board ->
                                Row(
                                    Modifier.fillMaxWidth().clickable { picked = board }.actionCursor().padding(start = 36.dp, top = 4.dp, bottom = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    RadioButton(selected = picked?.id == board.id, onClick = { picked = board }, modifier = Modifier.actionCursor())
                                    Icon(Icons.Outlined.Dashboard, contentDescription = null, modifier = Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Text(board.name, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                                    Text(board.type, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            LockedTip(if (picked == null) Strings.lockedPickBoard else null) {
                Button(onClick = { picked?.let(onSelect); onDismiss() }, enabled = picked != null, modifier = Modifier.actionCursor()) {
                    if (picked == null) { LockIcon(); Spacer(Modifier.width(8.dp)) }
                    Text(Strings.choose)
                }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss, modifier = Modifier.actionCursor()) { Text(Strings.cancel) } },
    )
}
