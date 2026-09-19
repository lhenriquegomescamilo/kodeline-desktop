package com.perf.app

import com.perf.application.AppClock
import com.perf.domain.dsl.FixtureTime
import com.perf.ui.desktop.FileSaver
import io.kotest.assertions.arrow.core.shouldBeRight
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.nulls.shouldNotBeNull
import kotlin.io.path.createTempDirectory

// The graph the desktop app boots with must resolve every view model it binds.
class AppGraphSpec : BehaviorSpec({
    Given("a fresh data directory") {
        val dir = createTempDirectory("perf-app")
        afterSpec { dir.toFile().deleteRecursively() }

        When("the graph starts") {
            val graph = AppGraph.start(dir, AppClock({ FixtureTime.instant }), FileSaver { _, _ -> false }).shouldBeRight()
            Then("every view model resolves") {
                graph.ui.shell.shouldNotBeNull()
                graph.ui.settings.shouldNotBeNull()
                graph.close()
            }
        }
    }
})
