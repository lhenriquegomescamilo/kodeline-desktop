package io.kodeline.ui.desktop.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import io.kodeline.ui.desktop.Format
import io.kodeline.ui.desktop.Notification
import io.kodeline.ui.desktop.NotificationKind
import io.kodeline.ui.desktop.NotificationLevel
import io.kodeline.ui.desktop.ShellViewModel
import io.kodeline.ui.desktop.StepTone
import io.kodeline.ui.desktop.Strings
import kotlinx.datetime.TimeZone

// The bell in the top bar: unread count as a badge; opening lists the notifications as cards
// (Info: a completed sync; Error: a communication error), each expandable to its log.
@Composable
fun NotificationBell(shell: ShellViewModel) {
    val centre by shell.notifications.collectAsState()
    var open by remember { mutableStateOf(false) }
    val zone = TimeZone.currentSystemDefault()
    Box {
        BadgedBox(badge = { if (centre.unread > 0) Badge { Text(centre.unread.toString()) } }) {
            IconButton(onClick = { open = true; shell.markNotificationsRead() }, modifier = Modifier.actionCursor()) {
                Icon(if (centre.unread > 0) Icons.Outlined.NotificationsActive else Icons.Outlined.Notifications, contentDescription = Strings.notifications)
            }
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            Column(
                Modifier.width(460.dp).heightIn(max = 560.dp).verticalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(Strings.notifications, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    if (centre.items.isNotEmpty()) TextButton(onClick = shell::clearNotifications, modifier = Modifier.actionCursor()) { Text(Strings.clearNotifications) }
                }
                if (centre.items.isEmpty()) Text(Strings.noNotifications, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                centre.items.forEach { NotificationCard(it, zone) }
            }
        }
    }
}

@Composable
fun notificationTitle(notification: Notification, zone: TimeZone): String = when (val kind = notification.kind) {
    NotificationKind.SyncCompleted -> Strings.notificationSyncCompleted.replace("%s", Format.dateTime(notification.at, zone))
    is NotificationKind.SyncFailed -> Strings.notificationSyncError.replace("%s", Format.source(kind.source))
    is NotificationKind.ActionFailed -> Strings.notificationSyncError.replace("%s", Format.source(kind.source))
    is NotificationKind.SettingsSaved -> Strings.notificationSettingsSaved
    is NotificationKind.CloudPublished -> Strings.notificationCloudPublished
    is NotificationKind.CloudDeferred -> (if (kind.offline) Strings.notificationCloudOffline else Strings.notificationCloudDeferred).replace("%d", Format.int(kind.pending))
    is NotificationKind.CloudRejected -> Strings.notificationCloudRejected
    NotificationKind.CloudSessionExpired -> Strings.notificationCloudSessionExpired
    is NotificationKind.UpdateAvailable -> Strings.notificationUpdateAvailable.replace("%s", kind.version)
    is NotificationKind.UpdateInstalling -> Strings.notificationUpdateInstalling.replace("%s", kind.version)
    is NotificationKind.UpdateFailed -> Strings.notificationUpdateFailed.replace("%s", kind.version)
}

@Composable
private fun NotificationCard(notification: Notification, zone: TimeZone) {
    var expanded by remember(notification.id) { mutableStateOf(false) }
    val kind = notification.kind
    val (container, content) = when (kind.level) {
        NotificationLevel.Info -> MaterialTheme.colorScheme.secondaryContainer to MaterialTheme.colorScheme.onSecondaryContainer
        NotificationLevel.Error -> MaterialTheme.colorScheme.errorContainer to MaterialTheme.colorScheme.onErrorContainer
    }
    val detail: List<Pair<String, StepTone>> = when (kind) {
        NotificationKind.SyncCompleted -> notification.log.map { "${Format.clock(it.at, zone)}  ${it.text}" to it.tone }
        is NotificationKind.SyncFailed -> listOf(kind.message to StepTone.Error) + notification.log.map { "${Format.clock(it.at, zone)}  ${it.text}" to it.tone }
        is NotificationKind.ActionFailed -> listOf(kind.action to StepTone.Info, kind.message to StepTone.Error)
        is NotificationKind.SettingsSaved -> kind.changes.ifEmpty { listOf(Strings.noChanges) }.map { it to StepTone.Info }
        is NotificationKind.CloudPublished -> listOf(Strings.notificationCloudPublishedDetail.replace("%d", Format.int(kind.count)) to StepTone.Success)
        is NotificationKind.CloudRejected -> listOf(Format.module(kind.module) to StepTone.Info, kind.reason to StepTone.Error)
        is NotificationKind.CloudDeferred, NotificationKind.CloudSessionExpired -> emptyList()
        is NotificationKind.UpdateAvailable -> listOf((if (kind.autoInstall) Strings.notificationUpdateAutoDetail else Strings.notificationUpdateManualDetail) to StepTone.Info)
        is NotificationKind.UpdateInstalling -> listOf(Strings.notificationUpdateInstallingDetail to StepTone.Info)
        is NotificationKind.UpdateFailed -> listOf(kind.message to StepTone.Error)
    }
    val uriHandler = LocalUriHandler.current
    Surface(shape = MaterialTheme.shapes.medium, color = container, contentColor = content, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp)) {
            Row(
                Modifier.fillMaxWidth().clickable(enabled = detail.isNotEmpty()) { expanded = !expanded }.let { if (detail.isNotEmpty()) it.actionCursor() else it },
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(if (kind.level == NotificationLevel.Error) Icons.Outlined.ErrorOutline else Icons.Outlined.Info, contentDescription = null, modifier = Modifier.size(20.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        "${if (kind.level == NotificationLevel.Error) Strings.notificationError else Strings.notificationInfo}: ${notificationTitle(notification, zone)}",
                        style = MaterialTheme.typography.titleSmall,
                    )
                    Text(Format.dateTime(notification.at, zone), style = MaterialTheme.typography.labelSmall)
                }
                if (detail.isNotEmpty()) Icon(if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore, contentDescription = if (expanded) Strings.hideLog else Strings.showLog, modifier = Modifier.size(20.dp))
            }
            notification.link?.let { link ->
                TextButton(onClick = { uriHandler.openUri(link) }, modifier = Modifier.actionCursor()) { Text(Strings.updateDownload) }
            }
            if (expanded) {
                VerticalGap(8.dp)
                Surface(shape = MaterialTheme.shapes.small, color = MaterialTheme.colorScheme.surface, contentColor = MaterialTheme.colorScheme.onSurface, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.heightIn(max = 220.dp).verticalScroll(rememberScrollState()).padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        detail.forEach { (line, tone) ->
                            val colour = when (tone) {
                                StepTone.Info -> MaterialTheme.colorScheme.onSurfaceVariant
                                StepTone.Success -> MaterialTheme.colorScheme.primary
                                StepTone.Error -> MaterialTheme.colorScheme.error
                            }
                            Text(line, style = MaterialTheme.typography.bodySmall, color = colour)
                        }
                    }
                }
            }
        }
    }
}
