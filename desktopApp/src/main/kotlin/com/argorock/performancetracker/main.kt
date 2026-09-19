package com.kodeline.performancetracker

import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import arrow.core.getOrElse
import com.kodeline.performancetracker.infrastructure.infrastructureModule
import kotlin.io.path.Path
import kotlin.io.path.createDirectories
import kotlin.system.exitProcess
import org.koin.core.context.startKoin

fun main() {
    // Config the graph needs while it is being assembled is read here and passed in, never
    // resolved through the graph.
    val dataDir = Path(System.getProperty("user.home"), ".performancetracker").createDirectories()
    val infrastructure = infrastructureModule("jdbc:sqlite:${dataDir.resolve("performancetracker.db")}")
        .getOrElse { error ->
            System.err.println("Cannot open the database: $error")
            exitProcess(1)
        }
    startKoin { modules(appModules(infrastructure)) }

    application {
        Window(
            onCloseRequest = ::exitApplication,
            title = "PerformanceTracker",
        ) {
            App()
        }
    }
}
