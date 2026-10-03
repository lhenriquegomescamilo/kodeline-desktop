package io.kodeline.core.process

import io.kotest.assertions.arrow.core.shouldBeLeft
import io.kotest.assertions.arrow.core.shouldBeRight
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlin.time.Duration.Companion.milliseconds

// The platform's runner (ProcessCommandRunner on the JVM, PosixCommandRunner on macOS) against real
// processes through a POSIX shell; skipped on Windows.
expect fun platformRunner(environment: Map<String, String> = emptyMap()): CommandRunner

expect val posixShell: Boolean

class CommandRunnerSpec : BehaviorSpec({
    val runner = platformRunner()

    if (posixShell) {
        Given("a shell command that writes to both streams and exits 3") {
            Then("exit code and both outputs are captured, and a non-zero exit is still a result") {
                val result = runner.run(listOf("sh", "-c", "echo out; echo err 1>&2; exit 3")).shouldBeRight()
                result.exitCode shouldBe 3
                result.stdout.trim() shouldBe "out"
                result.stderr.trim() shouldBe "err"
                result.succeeded shouldBe false
            }
        }

        Given("stdin and a per-call environment") {
            Then("both reach the process") {
                runner.run(listOf("cat"), stdin = "hello").shouldBeRight().stdout shouldBe "hello"
                runner.run(listOf("sh", "-c", "echo \"\$PERF_TOKEN\""), environment = mapOf("PERF_TOKEN" to "secret")).shouldBeRight().stdout.trim() shouldBe "secret"
            }
        }

        Given("an output far larger than a pipe's buffer on both streams") {
            Then("everything is read, without the child blocking on a full pipe") {
                val result = runner.run(listOf("sh", "-c", "head -c 300000 /dev/zero | tr '\\\\0' a; head -c 200000 /dev/zero | tr '\\\\0' b 1>&2")).shouldBeRight()
                result.stdout.length shouldBe 300_000
                result.stderr.length shouldBe 200_000
            }
        }

        Given("a command that does not exist") {
            Then("it is reported as NotFound") {
                runner.run(listOf("definitely-not-a-command-xyz")).shouldBeLeft().shouldBeInstanceOf<CommandFailure.NotFound>()
            }
        }

        Given("a runner whose PATH holds a directory the app's own PATH does not") {
            val dir = runner.run(listOf("mktemp", "-d")).shouldBeRight().stdout.trim()
            afterSpec { runner.run(listOf("rm", "-rf", dir)) }
            runner.run(listOf("sh", "-c", "printf '#!/bin/sh\\necho found\\n' > '$dir/kodeline-fake-tool' && chmod +x '$dir/kodeline-fake-tool'")).shouldBeRight()
            Then("a bare command name is resolved there, and stays unknown to a runner without that PATH") {
                platformRunner(mapOf("PATH" to "$dir:/usr/bin:/bin")).run(listOf("kodeline-fake-tool")).shouldBeRight().stdout.trim() shouldBe "found"
                runner.run(listOf("kodeline-fake-tool")).shouldBeLeft().shouldBeInstanceOf<CommandFailure.NotFound>()
            }
        }

        Given("a helper started detached") {
            val dir = runner.run(listOf("mktemp", "-d")).shouldBeRight().stdout.trim()
            afterSpec { runner.run(listOf("rm", "-rf", dir)) }
            Then("start returns at once and the helper writes both streams to the log, in a directory it creates") {
                runner.start(listOf("sh", "-c", "sleep 0.3; echo started; echo oops 1>&2"), "$dir/logs/helper.log").shouldBeRight()
                runner.run(listOf("sh", "-c", "for i in 1 2 3 4 5 6 7 8 9 10 11 12 13 14 15 16 17 18 19 20; do grep -q oops '$dir/logs/helper.log' 2>/dev/null && break; sleep 0.2; done; cat '$dir/logs/helper.log'"))
                    .shouldBeRight().stdout.lines().filter { it.isNotBlank() } shouldBe listOf("started", "oops")
            }
        }

        Given("a command slower than the timeout") {
            Then("it is killed and reported as TimedOut") {
                runner.run(listOf("sleep", "5"), timeout = 200.milliseconds).shouldBeLeft().shouldBeInstanceOf<CommandFailure.TimedOut>()
            }
        }
    }
})
