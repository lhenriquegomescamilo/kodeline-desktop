package io.kodeline.ui.desktop.navigation

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import io.kodeline.ui.presentation.Strings
import io.kodeline.ui.desktop.components.SyncProgressCircle
import io.kodeline.ui.desktop.components.actionCursor
import io.kodeline.ui.desktop.theme.KodelineSpacing
import io.kodeline.ui.presentation.navigation.Destination

// 80 dp rail: sync action on top (its progress while a cycle runs), six destinations, settings at
// the bottom. Translucent: no colour of its own (the
// window's glass shows) and room on top for the title bar's buttons, drawn over it.
@Composable
fun KodelineNavigationRail(current: Destination, syncing: Boolean, syncProgress: Float?, translucent: Boolean, onNavigate: (Destination) -> Unit, onSync: () -> Unit) {
    NavigationRail(
        modifier = Modifier.fillMaxHeight().width(KodelineSpacing.rail).padding(top = if (translucent) KodelineSpacing.titleBar else 0.dp),
        containerColor = if (translucent) Color.Transparent else MaterialTheme.colorScheme.surfaceContainerLow,
        contentColor = MaterialTheme.colorScheme.onSurface,
        header = {
            FloatingActionButton(
                onClick = { if (!syncing) onSync() },
                containerColor = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.padding(top = 8.dp).actionCursor(),
            ) {
                if (syncing) SyncProgressCircle(syncProgress) else Icon(Icons.Outlined.Sync, contentDescription = Strings.navSync)
            }
        },
    ) {
        val colors = NavigationRailItemDefaults.colors(indicatorColor = MaterialTheme.colorScheme.secondaryContainer)
        Destination.entries.filter { it != Destination.Settings }.forEach { destination ->
            NavigationRailItem(
                selected = destination == current,
                onClick = { onNavigate(destination) },
                icon = { Icon(if (destination == current) destination.filled else destination.outlined, contentDescription = destination.label) },
                label = { Text(destination.label, style = MaterialTheme.typography.labelMedium) },
                colors = colors,
                modifier = Modifier.actionCursor(),
            )
        }
        Spacer(Modifier.weight(1f))
        NavigationRailItem(
            selected = current == Destination.Settings,
            onClick = { onNavigate(Destination.Settings) },
            icon = { Icon(if (current == Destination.Settings) Destination.Settings.filled else Destination.Settings.outlined, contentDescription = Destination.Settings.label) },
            label = { Text(Destination.Settings.label, style = MaterialTheme.typography.labelMedium) },
            colors = colors,
            modifier = Modifier.actionCursor(),
        )
    }
}
