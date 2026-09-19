package com.perf.core.process

import io.kotest.assertions.arrow.core.shouldBeLeft
import io.kotest.assertions.arrow.core.shouldBeRight
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlin.time.Duration.Companion.milliseconds

// Real processes through a POSIX shell; skipped on Windows.
class ProcessCommandRunnerSpec : BehaviorSpec({
    val runner = ProcessCommandRunner()
    val posix = !System.getProperty("os.name").lowercase().contains("win")

    if (posix) {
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

        Given("a command that does not exist") {
            Then("it is reported as NotFound") {
                runner.run(listOf("definitely-not-a-command-xyz")).shouldBeLeft().shouldBeInstanceOf<CommandFailure.NotFound>()
            }
        }

        Given("a command slower than the timeout") {
            Then("it is killed and reported as TimedOut") {
                runner.run(listOf("sleep", "5"), timeout = 200.milliseconds).shouldBeLeft().shouldBeInstanceOf<CommandFailure.TimedOut>()
            }
        }
    }
})
