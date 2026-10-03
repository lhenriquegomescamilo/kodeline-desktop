package io.kodeline.apple

import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.types.shouldBeInstanceOf
import platform.Foundation.NSFileManager
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSUUID

// The graph the macOS app boots with must resolve every view model it binds.
class AppleGraphSpec : BehaviorSpec({
    Given("a fresh data directory") {
        val dir = "${NSTemporaryDirectory()}kodeline-apple-${NSUUID().UUIDString}"
        afterSpec { NSFileManager.defaultManager.removeItemAtPath(dir, error = null) }

        When("the graph starts") {
            val start = AppleGraph.start(AppleApp("2.0.0", production = false, executable = null), { _, _ -> false }, {}, dir)
            Then("every view model resolves") {
                val graph = start.shouldBeInstanceOf<AppleStart.Started>().graph
                graph.ui.shell.shouldNotBeNull()
                graph.ui.settings.shouldNotBeNull()
                graph.close()
            }
        }
    }
})
