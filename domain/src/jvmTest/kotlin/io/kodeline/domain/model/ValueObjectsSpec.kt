package io.kodeline.domain.model

import io.kodeline.domain.dsl.FixtureTime
import io.kodeline.domain.error.ValidationError
import io.kotest.assertions.arrow.core.shouldBeLeft
import io.kotest.assertions.arrow.core.shouldBeRight
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import io.kotest.property.Arb
import io.kotest.property.arbitrary.int
import io.kotest.property.checkAll
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant

class ValueObjectsSpec : BehaviorSpec({
    Given("ticket keys") {
        When("the value matches PROJECT-123") {
            Then("it is accepted") { TicketKey.of("PAY-1203").shouldBeRight().value shouldBe "PAY-1203" }
        }
        When("the value is lower case, has no number or no dash") {
            Then("each is rejected as a Left") {
                listOf("pay-1203", "PAY", "PAY-", "1-2", "P-1").forEach {
                    TicketKey.of(it).shouldBeLeft().shouldBeInstanceOf<ValidationError.InvalidFormat>()
                }
            }
        }
        When("a key is searched in free text") {
            Then("the first occurrence wins and the branch search ignores case") {
                TicketKey.findIn("PAY-1203 then PAY-9")?.value shouldBe "PAY-1203"
                TicketKey.findIn("feature/pay-1203-retry").shouldBeNull()
                TicketKey.findIn("feature/pay-1203-retry", ignoreCase = true)?.value shouldBe "PAY-1203"
            }
        }
    }

    Given("story points") {
        When("negative") {
            Then("it is a Left") { StoryPoints.of(-1).shouldBeLeft().shouldBeInstanceOf<ValidationError.OutOfRange>() }
        }
        When("summed") {
            Then("the sum of non-negative points is never negative and matches the plain sum") {
                checkAll(Arb.int(0..500), Arb.int(0..500)) { a, b ->
                    (StoryPoints.of(a).shouldBeRight() + StoryPoints.of(b).shouldBeRight()).value shouldBe a + b
                }
            }
        }
    }

    Given("commit shas") {
        Then("7 to 40 hex chars are accepted and normalised to lower case") {
            CommitSha.of("ABCDEF0").shouldBeRight().value shouldBe "abcdef0"
            CommitSha.of("a".repeat(40)).shouldBeRight()
        }
        Then("shorter, longer or non-hex values are rejected") {
            listOf("abcdef", "g".repeat(7), "a".repeat(41)).forEach { CommitSha.of(it).shouldBeLeft() }
        }
    }

    Given("lines changed") {
        Then("negative counts are rejected") { LinesChanged.of(1, -1).shouldBeLeft() }
        Then("totals add up") { (LinesChanged.of(10, 2).shouldBeRight() + LinesChanged.of(5, 5).shouldBeRight()).total shouldBe 22 }
    }

    Given("a sprint window from 1 to 14 September") {
        val window = SprintWindow.of(LocalDate(2026, 9, 1), LocalDate(2026, 9, 14)).shouldBeRight()

        Then("start must be before end") {
            SprintWindow.of(LocalDate(2026, 9, 14), LocalDate(2026, 9, 14)).shouldBeLeft()
        }
        Then("both ends are inclusive and the length counts them") {
            window.contains(LocalDate(2026, 9, 1)) shouldBe true
            window.contains(LocalDate(2026, 9, 14)) shouldBe true
            window.contains(LocalDate(2026, 9, 15)) shouldBe false
            window.lengthInDays shouldBe 14
        }
        Then("an instant is placed by the given zone, never an implicit default") {
            val lateOnThe14th = LocalDateTime(2026, 9, 14, 23, 30).toInstant(TimeZone.UTC)
            window.contains(lateOnThe14th, TimeZone.UTC) shouldBe true
            window.contains(lateOnThe14th, TimeZone.of("Europe/Lisbon")) shouldBe false
        }
        Then("overlap is detected in both directions") {
            val next = SprintWindow.of(LocalDate(2026, 9, 15), LocalDate(2026, 9, 28)).shouldBeRight()
            val overlapping = SprintWindow.of(LocalDate(2026, 9, 10), LocalDate(2026, 9, 20)).shouldBeRight()
            window.overlaps(next) shouldBe false
            window.overlaps(overlapping) shouldBe true
            overlapping.overlaps(window) shouldBe true
        }
        Then("fixture time is anchored in UTC") { FixtureTime.zone shouldBe TimeZone.UTC }
    }

    Given("the GitLab instance in the settings") {
        Then("glab gets its host: gitlab.com when empty, without scheme, path or trailing slash") {
            IntegrationSettings.gitLabHost("") shouldBe "gitlab.com"
            IntegrationSettings.gitLabHost("https://gitlab.example.com/") shouldBe "gitlab.example.com"
            IntegrationSettings.gitLabHost("https://gitlab.example.com:8443/group") shouldBe "gitlab.example.com:8443"
        }
    }
})
