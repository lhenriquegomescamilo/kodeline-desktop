package io.kodeline.ui.desktop

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import io.kodeline.ui.desktop.components.ErrorBanner
import io.kodeline.ui.desktop.components.NotificationBell
import io.kodeline.ui.desktop.components.SyncCountdownChip
import io.kodeline.ui.desktop.components.VerticalGap
import io.kodeline.ui.presentation.navigation.Destination
import io.kodeline.ui.desktop.navigation.KodelineNavigationRail
import io.kodeline.ui.desktop.screens.contributions.ContributionsScreen
import io.kodeline.ui.desktop.screens.network.NetworkScreen
import io.kodeline.ui.desktop.screens.overview.OverviewScreen
import io.kodeline.ui.desktop.screens.reviews.ReviewsScreen
import io.kodeline.ui.desktop.screens.settings.SettingsScreen
import io.kodeline.ui.desktop.screens.tickets.TicketsScreen
import io.kodeline.ui.desktop.screens.velocity.VelocityScreen
import io.kodeline.ui.desktop.theme.KodelineSpacing
import io.kodeline.ui.desktop.theme.WindowGlass
import io.kodeline.ui.desktop.theme.glassAlpha
import io.kodeline.ui.presentation.UiViewModels
import io.kodeline.ui.presentation.ShellViewModel
import io.kodeline.ui.presentation.Strings

// Every text is read from Strings, outside Compose's state: a new language redraws the window.
// translucent: the host shows its window's glass (macOS) behind the whole window, under a tint of
// the surface as thick as the transparency level asks; cards and charts keep their opaque surfaces.
// glass: what the host can do, for the switch and the levels in Settings.
@Composable
fun KodelineApp(ui: UiViewModels, translucent: Boolean = false, glass: WindowGlass = WindowGlass.None) {
    val language by Strings.languageFlow.collectAsState()
    key(language) { KodelineContent(ui, translucent, glass) }
}

@Composable
private fun KodelineContent(ui: UiViewModels, translucent: Boolean, glass: WindowGlass) {
    val destination by ui.shell.destination.collectAsState()
    val syncing by ui.shell.syncing.collectAsState()
    val syncError by ui.shell.syncError.collectAsState()
    val activity by ui.shell.syncActivity.collectAsState()
    val enabledSources by ui.shell.enabledSources.collectAsState()

    val translucency by ui.shell.translucency.collectAsState()
    val scheme = MaterialTheme.colorScheme
    val tint = scheme.surface.copy(alpha = glassAlpha(scheme, translucency.transparency))
    Surface(if (translucent) Modifier.fillMaxSize().glass(tint) else Modifier.fillMaxSize(), color = if (translucent) Color.Transparent else scheme.surface, contentColor = scheme.onSurface) {
        Row(Modifier.fillMaxSize()) {
            KodelineNavigationRail(destination, syncing, activity.progress(enabledSources), translucent, onNavigate = ui.shell::navigate, onSync = ui.shell::syncNow)
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(KodelineSpacing.content)) {
                TopBar(ui.shell)
                VerticalGap(8.dp)
                if (syncError != null) {
                    ErrorBanner(syncError.orEmpty(), onRetry = { ui.shell.dismissSyncError(); ui.shell.syncNow() })
                    VerticalGap()
                }
                Box(Modifier.fillMaxWidth()) {
                    when (destination) {
                        Destination.Overview -> OverviewScreen(ui.overview, ui.shell)
                        Destination.Code -> ContributionsScreen(ui.contributions, ui.shell)
                        Destination.Tickets -> TicketsScreen(ui.tickets, ui.shell)
                        Destination.Velocity -> VelocityScreen(ui.velocity, ui.shell)
                        Destination.Reviews -> ReviewsScreen(ui.reviews, ui.shell)
                        Destination.Network -> NetworkScreen(ui.network, ui.shell)
                        Destination.Settings -> SettingsScreen(ui.settings, ui.shell, glass)
                    }
                }
            }
        }
    }
}

// Clears what is under it, then lays the tint: Skiko records every frame over white, so a translucent
// colour alone would sit on white. Where the window has glass (macOS), it shows through the tint.
private fun Modifier.glass(tint: Color) = drawBehind {
    drawRect(Color.Black, blendMode = BlendMode.Clear)
    drawRect(tint)
}

// The top menu: when the next sync happens (click to sync now) and the notification centre.
@Composable
private fun TopBar(shell: ShellViewModel) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End), verticalAlignment = Alignment.CenterVertically) {
        SyncCountdownChip(shell)
        NotificationBell(shell)
    }
}
