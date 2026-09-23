package io.kodeline.app

import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.shouldBe
import kotlin.io.path.createDirectories
import kotlin.io.path.createTempDirectory
import kotlin.io.path.exists
import kotlin.io.path.readText
import kotlin.io.path.writeText

class DataDirectorySpec : BehaviorSpec({
    Given("a home with the Performance Tracker data") {
        val home = createTempDirectory("kodeline-home")
        afterSpec { home.toFile().deleteRecursively() }
        home.resolve(".performance-tracker").createDirectories().resolve("perf.db").writeText("db")
        home.resolve(".performance-tracker/secrets.enc").writeText("s")

        When("the data directory is resolved") {
            val dir = DataDirectory.resolve(home)

            Then("everything moves to ~/.kodeline and the database is renamed") {
                dir shouldBe home.resolve(".kodeline")
                dir.resolve(DataDirectory.DATABASE).readText() shouldBe "db"
                dir.resolve("secrets.enc").readText() shouldBe "s"
                home.resolve(".performance-tracker").exists() shouldBe false
            }
            Then("resolving again leaves it where it is") {
                DataDirectory.resolve(home) shouldBe dir
                dir.resolve(DataDirectory.DATABASE).exists() shouldBe true
            }
        }
    }
})
