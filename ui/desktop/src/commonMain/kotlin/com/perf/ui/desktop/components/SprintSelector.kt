package com.perf.ui.desktop.components

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Spacer
import com.perf.domain.model.SprintState
import com.perf.ui.desktop.Format
import com.perf.ui.desktop.ShellViewModel
import com.perf.ui.desktop.Strings

// Header selector shared by every screen: filters the whole screen by sprint.
@Composable
fun SprintSelector(shell: ShellViewModel) {
    val sprints by shell.sprints.collectAsState()
    val selected by shell.selectedSprint.collectAsState()
    var open by remember { mutableStateOf(false) }
    val current = sprints.firstOrNull { it.id == selected } ?: sprints.firstOrNull { it.state == SprintState.Active } ?: sprints.firstOrNull()
    Box {
        OutlinedButton(onClick = { open = true }, enabled = sprints.isNotEmpty()) {
            Icon(Icons.Outlined.CalendarMonth, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(current?.let { "${it.name} · ${Format.window(it.window)}" } ?: Strings.sprintSelector)
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            sprints.forEach { option ->
                DropdownMenuItem(
                    text = { Text("${option.name} · ${Format.window(option.window)}") },
                    onClick = { shell.select(option.id); open = false },
                )
            }
        }
    }
}
