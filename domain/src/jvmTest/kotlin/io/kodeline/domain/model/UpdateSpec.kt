package io.kodeline.domain.model

import io.kodeline.domain.dsl.appVersion
import io.kodeline.domain.dsl.availableUpdate
import io.kotest.assertions.arrow.core.shouldBeLeft
import io.kotest.assertions.arrow.core.shouldBeRight
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.comparables.shouldBeGreaterThan
import io.kotest.matchers.comparables.shouldBeLessThan
import io.kotest.matchers.shouldBe

class UpdateSpec : BehaviorSpec({
    Given("versions as the installers and the tags carry them") {
        Then("X.Y.Z, with or without the tag's v, without leading zeros") {
            AppVersion.of("1.2.3").shouldBeRight().value shouldBe "1.2.3"
            AppVersion.of(" v1.02.0 ").shouldBeRight().value shouldBe "1.2.0"
        }
        Then("anything else is refused") {
            listOf("", "1.2", "1.2.3.4", "1.2.x", "1.2.3-beta", "-1.0.0").forEach { AppVersion.of(it).shouldBeLeft() }
        }
        Then("they compare part by part, as numbers") {
            appVersion("1.10.0") shouldBeGreaterThan appVersion("1.9.9")
            appVersion("2.0.0") shouldBeGreaterThan appVersion("1.255.65535")
            appVersion("1.0.1") shouldBeLessThan appVersion("1.0.2")
            appVersion("1.2.3").compareTo(appVersion("1.2.3")) shouldBe 0
        }
    }

    Given("a version found on the server") {
        val found = PendingUpdate(availableUpdate { version = "1.1.0"; fileName = "Kodeline-1.1.0.msi" })
        Then("it is not ready until its installer is downloaded") {
            found.ready shouldBe false
            found.downloadedTo("C:/Users/luis/.kodeline/updates/1.1.0/Kodeline-1.1.0.msi").ready shouldBe true
        }
        Then("auto-update starts off") { Settings.Default.updates.autoInstall shouldBe false }
    }

    Given("the landing page of each Kodeline server, where the download page is") {
        Then("the api label goes, the environment stays") {
            KodelineServer.siteOf(KodelineServer.production) shouldBe "https://kodeline.io"
            KodelineServer.siteOf(KodelineServer.of("https://api-stg.kodeline.io").shouldBeRight()) shouldBe "https://stg.kodeline.io"
            KodelineServer.siteOf(KodelineServer.of("https://api-temp-desktop.kodeline.io").shouldBeRight()) shouldBe "https://temp-desktop.kodeline.io"
            KodelineServer.siteOf(KodelineServer.of("https://kodeline.io").shouldBeRight()) shouldBe "https://kodeline.io"
        }
    }
})
