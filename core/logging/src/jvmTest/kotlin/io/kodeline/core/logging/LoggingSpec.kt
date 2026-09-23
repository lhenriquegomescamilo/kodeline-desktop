package io.kodeline.core.logging

import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldStartWith
import kotlin.time.Instant

class LoggingSpec : BehaviorSpec({
    Given("environment variables") {
        When("parsed") {
            val config = LoggingConfig.fromEnv(
                mapOf(
                    "LOG_LEVEL" to "warn",
                    "LOG_LEVEL_IO_KODELINE_APPLICATION" to "DEBUG",
                    "LOG_LEVEL_IO_KODELINE" to "info",
                    "LOG_LEVEL_BROKEN" to "loud",
                    "LOG_FORMAT" to "clef",
                    "PATH" to "/usr/bin",
                ),
            )
            Then("root level, namespaced levels and format are read; unknown values are ignored") {
                config.rootLevel shouldBe LogLevel.WARN
                config.format shouldBe LogFormat.Clef
                config.namespaceLevels shouldBe mapOf("io.kodeline.application" to LogLevel.DEBUG, "io.kodeline" to LogLevel.INFO)
            }
            Then("the most specific namespace wins and prefixes match whole segments") {
                config.levelFor("io.kodeline.application.SyncContributions") shouldBe LogLevel.DEBUG
                config.levelFor("io.kodeline.domain.X") shouldBe LogLevel.INFO
                config.levelFor("io.kodelines.Other") shouldBe LogLevel.WARN
                config.levelFor("org.other") shouldBe LogLevel.WARN
            }
        }
        When("empty") {
            Then("defaults apply") { LoggingConfig.fromEnv(emptyMap()) shouldBe LoggingConfig() }
        }
    }

    Given("a logger on a capturing sink at INFO") {
        val events = mutableListOf<LogEvent>()
        val runtime = LoggingRuntime(LoggingConfig(rootLevel = LogLevel.INFO), LogSink { events += it }, now = { Instant.fromEpochSeconds(1_800_000_000) })
        val logger = KodelineLogger("io.kodeline.application.SyncContributions", runtime)

        When("events below and above the threshold are logged") {
            logger.debug { what = "hidden" }
            logger.info { what = "synced"; where = "GitHub"; who = "me"; why = "scheduled"; metadata("contributions" to 12) }
            Then("only the enabled ones reach the sink, carrying the 5W") {
                events shouldHaveSize 1
                val event = events.single()
                event.timestamp shouldBe Instant.fromEpochSeconds(1_800_000_000)
                event.level shouldBe LogLevel.INFO
                event.namespace shouldBe "io.kodeline.application.SyncContributions"
                event.what shouldBe "synced"
                event.where shouldBe "GitHub"
                event.who shouldBe "me"
                event.why shouldBe "scheduled"
                event.metadata shouldBe mapOf("contributions" to 12)
            }
        }
    }

    Given("a log event") {
        val event = LogEvent(Instant.fromEpochSeconds(0), LogLevel.WARN, "ns", "token \"expires\" soon", who = "me", metadata = mapOf("days" to 3))
        Then("simple format is one line with key=value fields") {
            LogFormatter.format(event, LogFormat.Simple) shouldBe "1970-01-01T00:00:00Z WARN  ns what=\"token \\\"expires\\\" soon\" who=me days=3"
        }
        Then("ansi format colours the level") {
            LogFormatter.format(event, LogFormat.Ansi) shouldContain "[33mWARN [0m"
        }
        Then("clef format is a JSON object with @t, @l and @m") {
            val line = LogFormatter.format(event, LogFormat.Clef)
            line shouldStartWith "{\"@t\":\"1970-01-01T00:00:00Z\",\"@l\":\"Warning\",\"@m\":\"token \\\"expires\\\" soon\""
            line shouldContain "\"days\":3"
        }
    }
})
