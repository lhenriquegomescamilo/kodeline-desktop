package io.kodeline.ui.desktop.components

import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.kodeline.ui.presentation.Format
import io.kodeline.ui.presentation.ShellViewModel
import io.kodeline.ui.presentation.Strings
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.delay

// "Next sync in mm:ss", ticking every second; manual-only and running states read as such.
@Composable
fun syncCountdownLabel(shell: ShellViewModel): String {
    val syncing by shell.syncing.collectAsState()
    val next by shell.nextSyncAt.collectAsState()
    var now by remember { mutableStateOf(Clock.System.now()) }
    LaunchedEffect(Unit) {
        while (true) {
            now = Clock.System.now()
            delay(1.seconds)
        }
    }
    val due = next
    return when {
        syncing -> Strings.syncing
        due == null -> Strings.nextSyncManual
        due - now <= Duration.ZERO -> Strings.syncStarting
        else -> Strings.nextSyncIn.replace("%s", Format.countdown(due - now))
    }
}

// The countdown as a chip in the top bar; clicking it syncs now.
@Composable
fun SyncCountdownChip(shell: ShellViewModel) {
    val syncing by shell.syncing.collectAsState()
    AssistChip(
        onClick = { if (!syncing) shell.syncNow() },
        label = { Text(syncCountdownLabel(shell)) },
        leadingIcon = { if (syncing) ShortWait(16.dp) else Icon(Icons.Outlined.Schedule, contentDescription = null, modifier = Modifier.size(16.dp)) },
        modifier = Modifier.actionCursor(),
    )
}
