package com.perf.app

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import arrow.core.getOrElse
import com.perf.core.logging.Logging
import com.perf.core.logging.LoggingConfig
import com.perf.ui.desktop.PerformanceTrackerApp
import com.perf.ui.desktop.Strings
import com.perf.ui.desktop.theme.PerfTheme
import com.perf.ui.desktop.theme.resolveDarkTheme
import kotlin.io.path.Path
import kotlin.system.exitProcess
import kotlinx.coroutines.runBlocking

fun main() {
    // Logging first, then the graph (database, adapters, CLI detection, scheduler), then the window.
    Logging.configure(LoggingConfig.fromEnv(System.getenv()))
    val dataDirectory = Path(System.getProperty("user.home"), ".performance-tracker")
    val graph = runBlocking { AppGraph.start(dataDirectory) }.getOrElse { error ->
        System.err.println("Não foi possível iniciar o Performance Tracker: ${error.message}")
        exitProcess(1)
    }
    application {
        Window(
            onCloseRequest = { graph.close(); exitApplication() },
            title = Strings.appTitle,
            state = rememberWindowState(width = 1280.dp, height = 860.dp),
        ) {
            val appearance by graph.ui.shell.appearance.collectAsState()
            val theme by graph.ui.shell.theme.collectAsState()
            PerfTheme(theme = theme, darkTheme = resolveDarkTheme(appearance, isSystemInDarkTheme())) { PerformanceTrackerApp(graph.ui) }
        }
    }
}
