package io.kodeline.infrastructure.system

import io.kodeline.testing.ScriptedCommandRunner
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.shouldBe
import kotlin.io.path.createDirectories
import kotlin.io.path.createTempDirectory
import kotlin.io.path.exists
import kotlin.io.path.writeText

class RetiredUpdateAgentSpec : BehaviorSpec({
    val home = createTempDirectory("kodeline-retired-agent")
    afterSpec { home.toFile().deleteRecursively() }
    fun runner() = ScriptedCommandRunner { command -> ScriptedCommandRunner.ok(if (command.first() == "id") "501\n" else "") }

    Given("a Mac where an older release registered the update agent") {
        val plist = home.resolve("Library/LaunchAgents/io.kodeline.updater.plist")
        plist.parent.createDirectories()
        plist.writeText("<plist/>")
        val runner = runner()
        Then("its LaunchAgent is deleted and the job booted out of launchd") {
            RetiredUpdateAgent.remove(runner, home.toString(), "$home/.kodeline", OperatingSystem.MacOs)
            plist.exists() shouldBe false
            runner.calls.last() shouldBe listOf("launchctl", "bootout", "gui/501/io.kodeline.updater")
        }
    }

    Given("a Linux machine with the timer of an older release") {
        val units = home.resolve(".config/systemd/user").createDirectories()
        listOf("kodeline-updater.timer", "kodeline-updater.service").forEach { units.resolve(it).writeText("[Unit]") }
        val runner = runner()
        Then("the timer is disabled before its units are deleted, and systemd reloaded after") {
            RetiredUpdateAgent.remove(runner, home.toString(), "$home/.kodeline", OperatingSystem.Linux)
            units.toFile().list().orEmpty().toList() shouldBe emptyList()
            runner.calls shouldBe listOf(listOf("systemctl", "--user", "disable", "--now", "kodeline-updater.timer"), listOf("systemctl", "--user", "daemon-reload"))
        }
    }

    Given("a machine that never had the update agent") {
        val runner = runner()
        Then("nothing is run, on any system") {
            OperatingSystem.entries.forEach { RetiredUpdateAgent.remove(runner, "$home/nobody", "$home/nobody/.kodeline", it) }
            runner.calls shouldBe emptyList()
        }
    }
})
