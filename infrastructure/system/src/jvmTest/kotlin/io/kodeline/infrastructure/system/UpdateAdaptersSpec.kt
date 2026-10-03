package io.kodeline.infrastructure.system

import io.kodeline.domain.error.UpdateError
import io.kodeline.testing.ScriptedCommandRunner
import io.kodeline.testing.ScriptedCommandRunner.Companion.failed
import io.kodeline.testing.ScriptedCommandRunner.Companion.ok
import io.kotest.assertions.arrow.core.shouldBeLeft
import io.kotest.assertions.arrow.core.shouldBeRight
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.types.shouldBeInstanceOf
import java.nio.file.Path
import java.util.concurrent.TimeUnit
import kotlin.io.path.createDirectories
import kotlin.io.path.createTempDirectory
import kotlin.io.path.exists
import kotlin.io.path.readText
import kotlin.io.path.setPosixFilePermissions
import kotlin.io.path.writeText
import java.nio.file.attribute.PosixFilePermissions

class UpdateAdaptersSpec : BehaviorSpec({
    Given("a verified installer to hand to the system") {
        val runner = ScriptedCommandRunner { ok("") }
        val launched = runner.starts
        fun installer(os: OperatingSystem, app: String?) = NativeUpdateInstaller(app, "update.log", runner, os, pid = 4242)

        Then("on macOS a helper waits for the app, then swaps the .app bundle the launcher lives in") {
            installer(OperatingSystem.MacOs, "/Applications/Kodeline.app/Contents/MacOS/Kodeline").install("/u/Kodeline-1.1.0.dmg").shouldBeRight()
            val command = launched.last().first
            command.take(2) shouldBe listOf("/bin/sh", "-c")
            command.takeLast(3) shouldBe listOf("4242", "/u/Kodeline-1.1.0.dmg", "/Applications/Kodeline.app")
        }
        Then("on Windows msiexec runs quietly once the app is gone, then the app starts again") {
            installer(OperatingSystem.Windows, "C:\\Users\\Luís O'Neil\\AppData\\Local\\Kodeline\\Kodeline.exe").install("C:\\u\\Kodeline-1.1.0.msi").shouldBeRight()
            val script = launched.last().first.last()
            script shouldContain "Wait-Process -Id 4242"
            script shouldContain "'/i \"C:\\u\\Kodeline-1.1.0.msi\" /qn /norestart'"
            script shouldContain "Start-Process -FilePath 'C:\\Users\\Luís O''Neil\\AppData\\Local\\Kodeline\\Kodeline.exe'"
        }
        Then("on Linux dpkg installs the .deb with the system's password prompt") {
            installer(OperatingSystem.Linux, "/opt/kodeline/bin/Kodeline").install("/u/kodeline_1.1.0_amd64.deb").shouldBeRight()
            launched.last().first[2] shouldContain "pkexec dpkg -i"
        }
        Then("nothing runs from the sources or with another system's installer") {
            launched.clear()
            installer(OperatingSystem.MacOs, null).install("/u/Kodeline-1.1.0.dmg").shouldBeLeft().shouldBeInstanceOf<UpdateError.NotSupported>()
            installer(OperatingSystem.MacOs, "/Applications/Kodeline.app/Contents/MacOS/Kodeline").install("/u/Kodeline-1.1.0.msi").shouldBeLeft()
            installer(OperatingSystem.Other, "/x/Kodeline").install("/u/Kodeline-1.1.0.dmg").shouldBeLeft()
            launched.shouldBeEmpty()
        }
    }

    if (OperatingSystem.current() == OperatingSystem.MacOs && Path.of("/usr/bin/hdiutil").exists()) {
        Given("the macOS helper, for real, over a disk image and an installed app") {
            val dir = createTempDirectory("kodeline-swap")
            afterSpec { dir.toFile().deleteRecursively() }
            dir.resolve("image/Kodeline.app/Contents").createDirectories().resolve("version").writeText("1.1.0")
            val app = dir.resolve("Applications/Kodeline.app")
            app.resolve("Contents").createDirectories().resolve("version").writeText("1.0.0")
            val dmg = dir.resolve("Kodeline-1.1.0.dmg")
            ProcessBuilder("hdiutil", "create", "-quiet", "-srcfolder", dir.resolve("image").toString(), "-volname", "Kodeline", "-format", "UDZO", dmg.toString())
                .inheritIO().start().waitFor(60, TimeUnit.SECONDS)
            // `open` is stubbed: the test must not launch anything.
            val bin = dir.resolve("bin").createDirectories()
            bin.resolve("open").apply { writeText("#!/bin/sh\necho \"$@\" > \"${dir.resolve("opened")}\"\n"); setPosixFilePermissions(PosixFilePermissions.fromString("rwxr-xr-x")) }
            val gone = ProcessBuilder("true").start().apply { waitFor() }.pid()
            val command = NativeUpdateInstaller.command(OperatingSystem.MacOs, dmg.toString(), app.resolve("Contents/MacOS/Kodeline").toString(), gone).shouldBeRight()
            val helper = ProcessBuilder(command).redirectErrorStream(true).apply { environment()["PATH"] = "$bin:/usr/bin:/bin:/usr/sbin:/sbin" }.start()
            val finished = helper.waitFor(120, TimeUnit.SECONDS)
            val output = helper.inputStream.bufferedReader().readText()

            Then("the app is the image's one, nothing is left beside it, and it is opened again") {
                finished shouldBe true
                app.resolve("Contents/version").readText() shouldBe "1.1.0"
                dir.resolve("Applications/Kodeline.app.old").exists() shouldBe false
                dir.resolve("Applications/Kodeline.app.new").exists() shouldBe false
                dir.resolve("opened").readText().trim() shouldBe app.toString()
                output shouldContain "installing"
            }
        }
    }

    Given("the scheduler that runs the update agent") {
        val home = createTempDirectory("kodeline-home")
        afterSpec { home.toFile().deleteRecursively() }

        Then("on macOS a LaunchAgent runs the executable at login and every 6 hours, loaded once") {
            val runner = ScriptedCommandRunner { command -> if (command == listOf("id", "-u")) ok("501\n") else ok("") }
            val agent = OsUpdateAgent(runner, home.resolve("mac").toString(), home.resolve("mac/.kodeline").toString(), OperatingSystem.MacOs)
            agent.register("/Applications/Kodeline.app/Contents/MacOS/Kodeline").shouldBeRight()
            val plist = home.resolve("mac/Library/LaunchAgents/io.kodeline.updater.plist").readText()
            plist shouldContain "<string>/Applications/Kodeline.app/Contents/MacOS/Kodeline</string><string>--check-updates</string>"
            plist shouldContain "<key>StartInterval</key><integer>21600</integer>"
            runner.calls.last() shouldBe listOf("launchctl", "bootstrap", "gui/501", home.resolve("mac/Library/LaunchAgents/io.kodeline.updater.plist").toString())
            val calls = runner.calls.size
            agent.register("/Applications/Kodeline.app/Contents/MacOS/Kodeline").shouldBeRight()
            runner.calls.size shouldBe calls
        }
        Then("a registration the scheduler refuses leaves nothing behind, so the next start tries again") {
            val runner = ScriptedCommandRunner { command -> if (command.first() == "systemctl") failed(1, "Failed to connect to bus") else ok("") }
            OsUpdateAgent(runner, home.resolve("linux").toString(), home.resolve("linux/.kodeline").toString(), OperatingSystem.Linux).register("/opt/kodeline/bin/Kodeline").shouldBeLeft()
            home.resolve("linux/.config/systemd/user/kodeline-updater.service").exists() shouldBe false
        }
        Then("on Linux a systemd user timer, enabled now") {
            val runner = ScriptedCommandRunner { ok("") }
            OsUpdateAgent(runner, home.resolve("linux2").toString(), home.resolve("linux2/.kodeline").toString(), OperatingSystem.Linux).register("/opt/kodeline/bin/Kodeline").shouldBeRight()
            home.resolve("linux2/.config/systemd/user/kodeline-updater.service").readText() shouldContain "ExecStart=\"/opt/kodeline/bin/Kodeline\" --check-updates"
            runner.calls.last() shouldBe listOf("systemctl", "--user", "enable", "--now", "kodeline-updater.timer")
        }
        Then("on Windows a scheduled task every 6 hours, with the path quoted") {
            val runner = ScriptedCommandRunner { ok("SUCCESS") }
            OsUpdateAgent(runner, home.resolve("win").toString(), home.resolve("win/.kodeline").toString(), OperatingSystem.Windows).register("C:\\Program Files\\Kodeline\\Kodeline.exe").shouldBeRight()
            runner.calls.single() shouldBe listOf("schtasks", "/Create", "/F", "/TN", "Kodeline\\Updater", "/SC", "HOURLY", "/MO", "6", "/TR", "\\\"C:\\Program Files\\Kodeline\\Kodeline.exe\\\" --check-updates")
        }
    }

    Given("an operating system notification") {
        Then("on macOS the texts are quoted for AppleScript") {
            val runner = ScriptedCommandRunner { ok("") }
            NativeDesktopNotifier(runner, OperatingSystem.MacOs).notify("Kodeline 1.1.0", "Abre a \"Kodeline\" para atualizar", "https://x").shouldBeRight()
            runner.calls.single() shouldBe listOf("osascript", "-e", "display notification \"Abre a \\\"Kodeline\\\" para atualizar\" with title \"Kodeline 1.1.0\"")
        }
        Then("on Linux notify-send") {
            val runner = ScriptedCommandRunner { ok("") }
            NativeDesktopNotifier(runner, OperatingSystem.Linux).notify("Kodeline 1.1.0", "texto", null).shouldBeRight()
            runner.calls.single() shouldBe listOf("notify-send", "--app-name=Kodeline", "Kodeline 1.1.0", "texto")
        }
    }
})
