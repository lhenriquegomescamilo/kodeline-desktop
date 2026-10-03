package io.kodeline.infrastructure.system

import io.kodeline.domain.model.CliAuth
import io.kodeline.domain.model.CliTool
import io.kodeline.domain.model.CliToolName
import io.kodeline.testing.ScriptedCommandRunner
import io.kodeline.testing.ScriptedCommandRunner.Companion.failed
import io.kodeline.testing.ScriptedCommandRunner.Companion.ok
import io.kotest.assertions.arrow.core.shouldBeRight
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe

class PathCliLocatorSpec : BehaviorSpec({
    Given("gh on the PATH, glab missing") {
        val runner = ScriptedCommandRunner { command ->
            when (command) {
                listOf("which", "gh") -> ok("/opt/homebrew/bin/gh\n")
                listOf("which", "glab") -> failed(1, "")
                listOf("which", "jira") -> ok("/opt/homebrew/bin/jira\n")
                listOf("/opt/homebrew/bin/gh", "--version") -> ok("gh version 2.60.1 (2026-01-10)\nhttps://github.com/cli/cli/releases/tag/v2.60.1\n")
                listOf("/opt/homebrew/bin/jira", "version") -> ok("(Version=\"1.7.0\", GitCommit=\"79067e2\", GoVersion=\"go1.24.1\", Platform=\"darwin/arm64\")\n")
                else -> failed(127, "unexpected ${command.joinToString(" ")}")
            }
        }
        val locator = PathCliLocator(runner, OperatingSystem.MacOs)

        Then("gh is located with its version and path") {
            locator.locate(CliToolName.Gh).shouldBeRight().shouldNotBeNull() shouldBe CliTool(CliToolName.Gh, "2.60.1", "/opt/homebrew/bin/gh")
        }
        Then("glab is reported as not installed, not as an error") {
            locator.locate(CliToolName.Glab).shouldBeRight().shouldBeNull()
        }
        Then("jira-cli is asked with `jira version`, the only form it accepts") {
            locator.locate(CliToolName.Jira).shouldBeRight().shouldNotBeNull().version shouldBe "1.7.0"
        }
    }

    Given("Windows") {
        val runner = ScriptedCommandRunner { command ->
            when (command) {
                listOf("where", "jira") -> ok("C:\\tools\\jira.exe\r\nC:\\other\\jira.exe\r\n")
                listOf("C:\\tools\\jira.exe", "version") -> ok("(Version=\"1.6.0\")")
                else -> failed(1, "")
            }
        }
        Then("`where` is used and the first match wins") {
            PathCliLocator(runner, OperatingSystem.Windows).locate(CliToolName.Jira).shouldBeRight().shouldNotBeNull().path shouldBe "C:\\tools\\jira.exe"
        }
    }

    Given("auth status output of each tool") {
        val runner = ScriptedCommandRunner { command ->
            when {
                command == listOf("/bin/gh", "auth", "status") -> ok("github.com\n  ✓ Logged in to github.com account lcamilo (keyring)\n  - Active account: true\n")
                command == listOf("/bin/glab", "auth", "status", "--hostname", "gitlab.example.com") -> ok("", "gitlab.com\n  ✓ Logged in to gitlab.com as lcamilo-gl (/Users/x/.config/glab-cli/config.yml)\n")
                command == listOf("/bin/jira", "me") -> ok("luis@example.com\n")
                command == listOf("/bin/gh-out", "auth", "status") -> failed(1, "You are not logged into any GitHub hosts.")
                else -> failed(1, "")
            }
        }
        val locator = PathCliLocator(runner, OperatingSystem.MacOs, glabHost = { "gitlab.example.com" })
        Then("the logged-in account is extracted from stdout or stderr, glab asked about the configured host") {
            locator.authStatus(CliTool(CliToolName.Gh, "2", "/bin/gh")).shouldBeRight() shouldBe CliAuth.Authenticated("lcamilo")
            locator.authStatus(CliTool(CliToolName.Glab, "1", "/bin/glab")).shouldBeRight() shouldBe CliAuth.Authenticated("lcamilo-gl")
            locator.authStatus(CliTool(CliToolName.Jira, "1", "/bin/jira")).shouldBeRight() shouldBe CliAuth.Authenticated("luis@example.com")
        }
        Then("a non-zero exit means not authenticated") {
            locator.authStatus(CliTool(CliToolName.Gh, "2", "/bin/gh-out")).shouldBeRight() shouldBe CliAuth.NotAuthenticated
        }
    }
})
