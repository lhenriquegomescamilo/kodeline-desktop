package io.kodeline.infrastructure.github

import arrow.core.left
import arrow.core.right
import io.kodeline.core.process.CommandFailure
import io.kodeline.core.process.CommandResult
import io.kodeline.domain.error.SourceControlError
import io.kodeline.domain.model.CliToolName
import io.kodeline.domain.model.RepositoryRef
import io.kodeline.domain.model.SourceSystem
import io.kodeline.testing.ScriptedCommandRunner
import io.kodeline.testing.SourceControlDataset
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

class GitHubErrorMappingSpec : BehaviorSpec({
    fun http(status: HttpStatusCode, body: String = "{}", vararg headers: Pair<String, String>): HttpClient = HttpClient(
        MockEngine { respond(body, status, headersOf(*headers.map { (k, v) -> k to listOf(v) }.toTypedArray())) },
    )
    val me = io.kodeline.domain.model.SourceIdentity(SourceSystem.GitHub, "77", SourceControlDataset.LOGIN)

    Given("HTTP responses from the GraphQL endpoint") {
        Then("401 is Unauthorized") {
            GitHubGraphqlSourceControl(http(HttpStatusCode.Unauthorized), { "t" }, "kodeline").whoAmI().shouldBeLeft() shouldBe SourceControlError.Unauthorized
        }
        Then("403 with the rate limit exhausted carries Retry-After") {
            GitHubGraphqlSourceControl(http(HttpStatusCode.Forbidden, "{}", "X-RateLimit-Remaining" to "0", HttpHeaders.RetryAfter to "30"), { "t" }, "kodeline")
                .whoAmI().shouldBeLeft() shouldBe SourceControlError.RateLimited(30.seconds)
        }
        Then("429 is RateLimited without a delay when no header is given") {
            GitHubGraphqlSourceControl(http(HttpStatusCode.TooManyRequests), { "t" }, "kodeline").whoAmI().shouldBeLeft() shouldBe SourceControlError.RateLimited(null)
        }
        Then("404 is NotFound for the organisation") {
            GitHubGraphqlSourceControl(http(HttpStatusCode.NotFound), { "t" }, "kodeline").mergeRequests(me, SourceControlDataset.window).shouldBeLeft() shouldBe
                SourceControlError.NotFound(RepositoryRef(SourceSystem.GitHub, "kodeline", ""))
        }
        Then("other failures are Network") {
            GitHubGraphqlSourceControl(http(HttpStatusCode.BadGateway), { "t" }, "kodeline").whoAmI().shouldBeLeft() shouldBe SourceControlError.Network("HTTP 502")
        }
        Then("malformed JSON is Parse") {
            GitHubGraphqlSourceControl(http(HttpStatusCode.OK, "<html>"), { "t" }, "kodeline").whoAmI().shouldBeLeft().shouldBeInstanceOf<SourceControlError.Parse>()
        }
        Then("a GraphQL errors array with bad credentials is Unauthorized, otherwise Parse") {
            GitHubGraphqlSourceControl(http(HttpStatusCode.OK, """{"errors":[{"message":"Bad credentials"}]}"""), { "t" }, "kodeline").whoAmI().shouldBeLeft() shouldBe SourceControlError.Unauthorized
            GitHubGraphqlSourceControl(http(HttpStatusCode.OK, """{"errors":[{"message":"Field 'x' doesn't exist"}]}"""), { "t" }, "kodeline").whoAmI().shouldBeLeft() shouldBe
                SourceControlError.Parse("Field 'x' doesn't exist")
        }
    }

    Given("no token") {
        var requests = 0
        val client = HttpClient(MockEngine { requests++; respond("{}", HttpStatusCode.OK) })
        Then("Unauthorized is returned without touching the network") {
            GitHubGraphqlSourceControl(client, { "  " }, "kodeline").whoAmI().shouldBeLeft() shouldBe SourceControlError.Unauthorized
            requests shouldBe 0
        }
    }

    Given("the gh CLI") {
        Then("a missing binary is CliNotInstalled") {
            GitHubCliSourceControl(ScriptedCommandRunner { CommandFailure.NotFound("gh").left() }, "kodeline").whoAmI().shouldBeLeft() shouldBe
                SourceControlError.CliNotInstalled(CliToolName.Gh)
        }
        Then("a non-zero exit is CliFailed with the exit code and stderr") {
            GitHubCliSourceControl(ScriptedCommandRunner { CommandResult(1, "", "gh: Not logged in\n").right() }, "kodeline").whoAmI().shouldBeLeft() shouldBe
                SourceControlError.CliFailed(CliToolName.Gh, 1, "gh: Not logged in")
        }
        Then("the invocation passes the document and variables as gh fields") {
            val runner = Fixtures.scriptedGh()
            GitHubCliSourceControl(runner, "kodeline").mergeRequests(me, SourceControlDataset.window)
            val call = runner.calls.single()
            call.take(3) shouldBe listOf("gh", "api", "graphql")
            call.contains("q=is:pr org:kodeline author:lcamilo updated:2026-09-01..2026-09-14") shouldBe true
            call.last().startsWith("query=query PullRequests") shouldBe true
        }
    }
})
