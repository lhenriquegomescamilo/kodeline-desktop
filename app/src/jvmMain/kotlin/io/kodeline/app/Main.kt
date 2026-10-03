package io.kodeline.app

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import arrow.core.flatMap
import arrow.core.getOrElse
import io.kodeline.app.shared.AppLock
import io.kodeline.app.shared.UpdateAgent
import io.kodeline.application.AppClock
import io.kodeline.core.logging.Logging
import io.kodeline.core.logging.LoggingConfig
import io.kodeline.infrastructure.persistence.KodelineDatabaseFactory
import io.kodeline.infrastructure.system.OsUpdateAgent
import io.kodeline.ui.desktop.KodelineApp
import io.kodeline.ui.presentation.Strings
import io.kodeline.ui.desktop.theme.KodelineTheme
import io.kodeline.ui.desktop.theme.resolveDarkTheme
import kotlin.system.exitProcess
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking

fun main(args: Array<String>) {
    // Logging first, then the graph (database, adapters, CLI detection, scheduler), then the window.
    Logging.configure(LoggingConfig.fromEnv(System.getenv()))
    val dataDirectory = DataDirectory.resolve()
    // The update agent, run by the system's scheduler: no window, no lock, out as soon as it checked.
    if (OsUpdateAgent.ARGUMENT in args) {
        val installation = AppGraph.installation(dataDirectory)
        val failure = runBlocking {
            KodelineDatabaseFactory.open(dataDirectory.resolve(DataDirectory.DATABASE)).flatMap { database ->
                val modules = AppGraph.modules(database, dataDirectory, System.getenv("PATH").orEmpty(), installation, AppClock.system())
                UpdateAgent.run(modules, installation, dataDirectory.toString())
            }
        }.leftOrNull()
        failure?.let { System.err.println("Kodeline --check-updates: ${it.message}") }
        exitProcess(if (failure == null) 0 else 1)
    }
    AppLock.hold(dataDirectory.toString())
    // The auto-update asks to quit once its installer is waiting for the app to end.
    val quitRequested = MutableStateFlow(false)
    val graph = runBlocking { AppGraph.start(dataDirectory, quit = { quitRequested.value = true }) }.getOrElse { error ->
        System.err.println("Não foi possível iniciar o Kodeline: ${error.message}")
        exitProcess(1)
    }
    application {
        val quitting by quitRequested.collectAsState()
        LaunchedEffect(quitting) { if (quitting) { graph.close(); exitApplication() } }
        Window(
            onCloseRequest = { graph.close(); exitApplication() },
            title = Strings.appTitle,
            state = rememberWindowState(width = 1280.dp, height = 860.dp),
        ) {
            val appearance by graph.ui.shell.appearance.collectAsState()
            val theme by graph.ui.shell.theme.collectAsState()
            KodelineTheme(theme = theme, darkTheme = resolveDarkTheme(appearance, isSystemInDarkTheme())) { KodelineApp(graph.ui) }
        }
    }
}
