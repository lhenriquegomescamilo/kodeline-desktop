package io.kodeline.domain.model

import io.kodeline.domain.dsl.metricsCapture
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.shouldBe

class CloudSpec : BehaviorSpec({
    Given("the cloud settings") {
        Then("sending starts off, pointed at the default server") {
            Settings.Default.cloud shouldBe CloudSettings(sendMetrics = false, apiUrl = CloudSettings.DEFAULT_API_URL)
        }
        Then("a server address loses its trailing slash, and a blank one falls back to the default") {
            CloudSettings().pointedAt(" http://localhost:28080/ ").apiUrl shouldBe "http://localhost:28080"
            CloudSettings().pointedAt("  ").apiUrl shouldBe CloudSettings.DEFAULT_API_URL
        }
    }

    Given("a capture for several sprints") {
        Then("its selection is the same whatever the order the sprints came in") {
            metricsCapture { sprints("S24", "S23") }.selection shouldBe "S23,S24"
            metricsCapture { sprints("S23", "S24") }.selection shouldBe "S23,S24"
        }
    }
})
