package io.kodeline.infrastructure.system

import io.kodeline.domain.error.SystemError
import io.kodeline.domain.model.BoardId
import io.kodeline.domain.model.CliInstaller
import io.kodeline.domain.model.CliToolName
import io.kodeline.domain.model.JiraCliSetup
import io.kodeline.testing.ScriptedCommandRunner
import io.kodeline.testing.ScriptedCommandRunner.Companion.failed
import io.kodeline.testing.ScriptedCommandRunner.Companion.ok
import io.kotest.assertions.arrow.core.shouldBeLeft
import io.kotest.assertions.arrow.core.shouldBeRight
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlin.io.path.createTempDirectory
import kotlin.io.path.readText
import kotlin.io.path.writeText

class HomebrewCliSetupSpec : BehaviorSpec({
    val setup = JiraCliSetup("https://x.atlassian.net", "luis@example.com", "tok-123", "CUS", "CUS board")

    Given("a Mac with Homebrew") {
        val dir = createTempDirectory("jira-config")
        afterSpec { dir.toFile().deleteRecursively() }
        val config = dir.resolve(".config.yml")
        val runner = ScriptedCommandRunner { command ->
            when {
                command == listOf("which", "brew") -> ok("/opt/homebrew/bin/brew\n")
                command.take(2) == listOf("brew", "install") -> ok("==> Installing jira-cli\n")
                command.take(2) == listOf("jira", "init") -> { config.writeText("installation: Cloud\nserver: https://x.atlassian.net\nlogin: luis@example.com\nproject:\n    key: CUS\n    type: classic\nboard:\n    id: 42\n    name: CUS board\n    type: scrum\n"); ok("Configuration generated\n") }
                else -> failed(1, "unexpected ${command.joinToString(" ")}")
            }
        }
        val cliSetup = HomebrewCliSetup(runner, OperatingSystem.MacOs, config.toString())

        Then("the installer is Homebrew with the right formula") {
            cliSetup.installer(CliToolName.Jira).shouldBeRight() shouldBe CliInstaller("Homebrew", listOf("brew", "install", "jira-cli"))
            cliSetup.installer(CliToolName.Gh).shouldBeRight()?.commandLine shouldBe "brew install gh"
        }
        Then("install runs the formula") {
            cliSetup.install(CliToolName.Jira).shouldBeRight()
            runner.calls.last() shouldBe listOf("brew", "install", "jira-cli")
        }
        Then("configureJira runs a non-interactive init with the token in the environment and reads the board id from the config") {
            cliSetup.configureJira(setup).shouldBeRight() shouldBe BoardId("42")
            val init = runner.calls.last()
            init.take(2) shouldBe listOf("jira", "init")
            init.contains("--server") shouldBe true
            init.contains("tok-123") shouldBe false
            runner.environments.last() shouldBe mapOf("JIRA_API_TOKEN" to "tok-123")
        }
    }

    Given("a jira-cli configuration the user already had") {
        val dir = createTempDirectory("jira-config")
        afterSpec { dir.toFile().deleteRecursively() }
        val config = dir.resolve(".config.yml")
        config.writeText("server: https://mine.atlassian.net\n")
        val runner = ScriptedCommandRunner { config.writeText("board:\n    id: 42\n"); ok("") }
        val cliSetup = HomebrewCliSetup(runner, OperatingSystem.MacOs, config.toString())

        When("jira-cli is configured twice") {
            cliSetup.configureJira(setup).shouldBeRight()
            cliSetup.configureJira(setup).shouldBeRight()
            Then("the user's own configuration is kept next to it, not the app's first one") {
                dir.resolve(".config.yml.kodeline-bak").readText() shouldBe "server: https://mine.atlassian.net\n"
            }
        }
    }

    Given("no Homebrew, or Windows") {
        val noBrew = ScriptedCommandRunner { failed(1, "") }
        Then("there is no installer and install is refused") {
            HomebrewCliSetup(noBrew, OperatingSystem.MacOs, createTempDirectory().resolve("c.yml").toString()).installer(CliToolName.Jira).shouldBeRight().shouldBeNull()
            HomebrewCliSetup(ScriptedCommandRunner { ok("brew") }, OperatingSystem.Windows, createTempDirectory().resolve("c.yml").toString()).installer(CliToolName.Jira).shouldBeRight().shouldBeNull()
            HomebrewCliSetup(noBrew, OperatingSystem.MacOs, createTempDirectory().resolve("c.yml").toString()).install(CliToolName.Jira).shouldBeLeft().shouldBeInstanceOf<SystemError.NotSupported>()
        }
    }

    Given("jira init that fails or writes no board") {
        Then("the failure carries the exit code and output") {
            val failing = ScriptedCommandRunner { failed(1, "Error: 401 Unauthorized") }
            HomebrewCliSetup(failing, OperatingSystem.MacOs, createTempDirectory().resolve("c.yml").toString()).configureJira(setup).shouldBeLeft().shouldBeInstanceOf<SystemError.ProcessFailed>().stderr shouldBe "Error: 401 Unauthorized"
        }
        Then("a config without a board block is an Io failure, not a crash") {
            val dir = createTempDirectory("jira-config")
            val config = dir.resolve(".config.yml")
            val runner = ScriptedCommandRunner { config.writeText("project:\n    key: CUS\n"); ok("") }
            HomebrewCliSetup(runner, OperatingSystem.MacOs, config.toString()).configureJira(setup).shouldBeLeft().shouldBeInstanceOf<SystemError.Io>()
        }
        Then("board id parsing is tolerant of tabs and other keys") {
            HomebrewCliSetup.boardIdIn(listOf("board:", "\tname: X", "\tid: 7", "epic:", "    id: 99")) shouldBe BoardId("7")
            HomebrewCliSetup.boardIdIn(listOf("epic:", "    id: 99")).shouldBeNull()
        }
    }
})
