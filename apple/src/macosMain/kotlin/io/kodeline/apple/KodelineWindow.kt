package io.kodeline.apple

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import io.kodeline.ui.desktop.KodelineApp
import io.kodeline.ui.desktop.components.LoadingView
import io.kodeline.ui.desktop.theme.KodelineTheme
import io.kodeline.ui.desktop.theme.WindowGlass
import io.kodeline.ui.desktop.theme.resolveDarkTheme
import io.kodeline.ui.presentation.Strings

// The window of the macOS app: the same Compose UI (Material 3) as Windows and Linux, drawn natively,
// over the system's glass unless turned off (Translucency).
// The graph starts behind a loading screen. version: the bundle's, shown in the settings.
object KodelineMac {
    fun open(version: String) {
        Window(Strings.appTitle, DpSize(1280.dp, 860.dp)) {
            var start by remember { mutableStateOf<AppleStart?>(null) }
            LaunchedEffect(Unit) {
                start = AppleGraph.start(version)
            }
            when (val current = start) {
                null -> Loading()
                is AppleStart.Failed -> Failure(current.message)
                is AppleStart.Started -> {
                    val ui = current.graph.ui
                    val appearance by ui.shell.appearance.collectAsState()
                    val theme by ui.shell.theme.collectAsState()
                    val translucency by ui.shell.translucency.collectAsState()
                    val reduced by Translucency.reduced()
                    val translucent = translucency.enabled && !reduced
                    LaunchedEffect(translucent) { Translucency.apply(window, translucent) }
                    LaunchedEffect(translucent, translucency.blur) { Translucency.blur(window, if (translucent) translucency.blur else 0) }
                    LaunchedEffect(appearance) { Translucency.appearance(window, appearance) }
                    KodelineTheme(theme = theme, darkTheme = resolveDarkTheme(appearance, isSystemInDarkTheme())) { KodelineApp(ui, translucent, if (Translucency.blurAdjustable) WindowGlass.AdjustableBlur else WindowGlass.FixedBlur) }
                    DevSnapshot.runIfAsked(ui)
                }
            }
        }
    }
}

@Composable
private fun Loading() = KodelineTheme(darkTheme = isSystemInDarkTheme()) {
    Surface(Modifier.fillMaxSize()) { LoadingView() }
}

@Composable
private fun Failure(message: String) = KodelineTheme(darkTheme = isSystemInDarkTheme()) {
    Surface(Modifier.fillMaxSize()) {
        Box(contentAlignment = Alignment.Center) { Text(message, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.error) }
    }
}
