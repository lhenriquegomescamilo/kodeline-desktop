package io.kodeline.infrastructure.jira

import io.kodeline.domain.error.IssueTrackerError
import io.kodeline.domain.model.BoardId
import io.kodeline.domain.model.CliToolName
import io.kodeline.domain.model.SourceIdentity
import io.kodeline.domain.model.SourceSystem
import io.kodeline.testing.IssueTrackerDataset
import io.kodeline.testing.ScriptedCommandRunner
import io.kodeline.testing.ScriptedCommandRunner.Companion.failed
import io.kotest.assertions.arrow.core.shouldBeLeft
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

class JiraErrorMappingSpec : BehaviorSpec({
    fun client(status: HttpStatusCode, body: String = "{}", headers: Map<String, String> = emptyMap(), calls: MutableList<String> = mutableListOf()) =
        HttpClient(MockEngine { request ->
            calls += request.url.encodedPath
            respond(body, status, headersOf(*(headers + (HttpHeaders.ContentType to "application/json")).map { it.key to listOf(it.value) }.toTypedArray()))
        })
    val me = SourceIdentity(SourceSystem.Jira, IssueTrackerDataset.ACCOUNT_ID, IssueTrackerDataset.LOGIN)
    fun rest(http: HttpClient, credentials: String? = "luis@example.com:token") = JiraRestIssueTracker(http, { credentials }, "https://kodeline.atlassian.net")

    Given("HTTP failures") {
        Then("401 and 403 are Unauthorized") {
            rest(client(HttpStatusCode.Unauthorized)).whoAmI().shouldBeLeft() shouldBe IssueTrackerError.Unauthorized
            rest(client(HttpStatusCode.Forbidden)).sprints(BoardId("12")).shouldBeLeft() shouldBe IssueTrackerError.Unauthorized
        }
        Then("429 carries Retry-After") {
            rest(client(HttpStatusCode.TooManyRequests, headers = mapOf(HttpHeaders.RetryAfter to "30"))).tickets(me, IssueTrackerDataset.window).shouldBeLeft() shouldBe IssueTrackerError.RateLimited(30.seconds)
        }
        Then("404 names what was not found") {
            rest(client(HttpStatusCode.NotFound)).sprints(BoardId("99")).shouldBeLeft() shouldBe IssueTrackerError.NotFound("board 99")
        }
        Then("other statuses are Network") {
            rest(client(HttpStatusCode.BadGateway)).whoAmI().shouldBeLeft() shouldBe IssueTrackerError.Network("HTTP 502")
        }
        Then("malformed JSON is Parse") {
            rest(client(HttpStatusCode.OK, body = "not json")).whoAmI().shouldBeLeft().shouldBeInstanceOf<IssueTrackerError.Parse>()
        }
    }

    Given("no credentials") {
        val calls = mutableListOf<String>()
        Then("it is Unauthorized before any request") {
            rest(client(HttpStatusCode.OK, calls = calls), credentials = " ").whoAmI().shouldBeLeft() shouldBe IssueTrackerError.Unauthorized
            rest(client(HttpStatusCode.OK, calls = calls), credentials = null).whoAmI().shouldBeLeft() shouldBe IssueTrackerError.Unauthorized
            calls shouldBe emptyList()
        }
    }

    Given("the CLI") {
        Then("a missing binary is CliNotInstalled") {
            JiraCliIssueTracker(missingJiraCli()).whoAmI().shouldBeLeft() shouldBe IssueTrackerError.CliNotInstalled(CliToolName.Jira)
        }
        Then("a non-zero exit is CliFailed with the stderr") {
            JiraCliIssueTracker(ScriptedCommandRunner { failed(1, "Error: not logged in\n") }).sprints(BoardId("12")).shouldBeLeft() shouldBe
                IssueTrackerError.CliFailed(CliToolName.Jira, 1, "Error: not logged in")
        }
        Then("unreadable raw JSON is Parse") {
            val runner = ScriptedCommandRunner { command -> if (command.contains("--raw")) ScriptedCommandRunner.ok("<html>") else ScriptedCommandRunner.ok("PT-1\n") }
            JiraCliIssueTracker(runner).tickets(me, IssueTrackerDataset.window).shouldBeLeft().shouldBeInstanceOf<IssueTrackerError.Parse>()
        }
    }

    Given("Jira timestamps") {
        Then("offsets without a colon, with a colon and Z all parse; garbage is null") {
            parseJiraInstant("2026-09-01T08:00:00.000+0000") shouldBe Instant.parse("2026-09-01T08:00:00Z")
            parseJiraInstant("2026-09-01T08:00:00.000+0100") shouldBe Instant.parse("2026-09-01T07:00:00Z")
            parseJiraInstant("2026-09-01T08:00:00+02:00") shouldBe Instant.parse("2026-09-01T06:00:00Z")
            parseJiraInstant("2026-09-01T08:00:00Z") shouldBe Instant.parse("2026-09-01T08:00:00Z")
            parseJiraInstant("yesterday") shouldBe null
        }
    }
})
