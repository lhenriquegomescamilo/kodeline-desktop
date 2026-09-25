package io.kodeline.domain.model

import io.kodeline.domain.dsl.metricsCapture
import io.kotest.assertions.arrow.core.shouldBeLeft
import io.kotest.assertions.arrow.core.shouldBeRight
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.shouldBe

class CloudSpec : BehaviorSpec({
    Given("the cloud settings") {
        Then("sending starts off, pointed at the production server") {
            Settings.Default.cloud shouldBe CloudSettings(sendMetrics = false, apiUrl = "https://api.kodeline.io")
        }
        Then("a Kodeline address is kept without its trailing slash, and a blank one falls back to the default") {
            CloudSettings().pointedAt(" https://API-STG.kodeline.io/ ").shouldBeRight().apiUrl shouldBe "https://api-stg.kodeline.io"
            CloudSettings().pointedAt("  ").shouldBeRight().apiUrl shouldBe CloudSettings.DEFAULT_API_URL
        }
        Then("any other address is refused") {
            CloudSettings().pointedAt("http://localhost:28080").shouldBeLeft()
        }
    }

    Given("the servers the desktop may talk to") {
        Then("https on kodeline.io or a subdomain") {
            listOf("https://api.kodeline.io", "https://api-stg.kodeline.io/", "https://api-temp-desktop.kodeline.io", "https://kodeline.io")
                .forEach { KodelineServer.of(it).shouldBeRight() }
        }
        Then("nothing else: plain http, look-alike hosts, credentials, ports, paths") {
            listOf(
                "http://api.kodeline.io",
                "https://api.kodeline.io.evil.com",
                "https://evilkodeline.io",
                "https://api.kodeline.io@evil.com",
                "https://evil.com/?https://api.kodeline.io",
                "https://api.kodeline.io:8443",
                "https://api.kodeline.io/graphql",
                "https://localhost",
                "api.kodeline.io",
            ).forEach { KodelineServer.of(it).shouldBeLeft() }
        }
        Then("a certificate counts only when it names kodeline.io") {
            listOf("kodeline.io", "api.kodeline.io", "*.kodeline.io", "API-STG.KODELINE.IO").forEach { KodelineServer.covers(it) shouldBe true }
            listOf("kodeline.io.evil.com", "evilkodeline.io", "*.evil.com", "TRAEFIK DEFAULT CERT").forEach { KodelineServer.covers(it) shouldBe false }
        }
    }

    Given("a capture for several sprints") {
        Then("its selection is the same whatever the order the sprints came in") {
            metricsCapture { sprints("S24", "S23") }.selection shouldBe "S23,S24"
            metricsCapture { sprints("S23", "S24") }.selection shouldBe "S23,S24"
        }
    }
})
