package io.kodeline.infrastructure.system

import io.kodeline.testing.ScriptedCommandRunner
import io.kodeline.testing.ScriptedCommandRunner.Companion.failed
import io.kodeline.testing.ScriptedCommandRunner.Companion.ok
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldEndWith
import io.kotest.matchers.string.shouldStartWith

class ShellPathSpec : BehaviorSpec({
    Given("the bare PATH a packaged app starts with") {
        val bare = "/usr/bin:/bin:/usr/sbin:/sbin"

        Then("the login shell's entries and the well-known install directories are appended once, current first") {
            val merged = ShellPath.merge(bare, "/opt/homebrew/bin:/usr/bin:/Users/me/.local/bin", "/Users/me", OperatingSystem.MacOs)
            merged shouldStartWith "$bare:/opt/homebrew/bin:/Users/me/.local/bin:/opt/homebrew/sbin:/usr/local/bin"
            merged shouldEndWith "/Users/me/bin:/Users/me/go/bin"
            merged.split(":").distinct().size shouldBe merged.split(":").size
        }
        Then("Windows keeps its PATH untouched") {
            ShellPath.merge("C:\\tools", "ignored", "C:\\Users\\me", OperatingSystem.Windows) shouldBe "C:\\tools"
        }
        Then("the login shell is asked with -l and its last line with a slash is the PATH") {
            val runner = ScriptedCommandRunner { command ->
                if (command == listOf("/bin/zsh", "-l", "-c", "printf %s \"\$PATH\"")) ok("welcome\n/opt/homebrew/bin:/usr/bin") else failed(127, "")
            }
            val resolved = ShellPath.resolve(runner, mapOf("PATH" to bare, "SHELL" to "/bin/zsh"), "/Users/me", OperatingSystem.MacOs)
            resolved shouldStartWith "$bare:/opt/homebrew/bin:"
        }
        Then("a shell that fails still leaves the well-known directories") {
            val resolved = ShellPath.resolve(ScriptedCommandRunner { failed(1, "no") }, mapOf("PATH" to bare), "/Users/me", OperatingSystem.MacOs)
            resolved shouldStartWith "$bare:/opt/homebrew/bin:"
        }
    }
})
