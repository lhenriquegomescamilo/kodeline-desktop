package io.kodeline.infrastructure.gitlab

import arrow.core.left
import io.kodeline.core.process.CommandFailure
import io.kodeline.domain.error.SourceControlError
import io.kodeline.domain.model.CliToolName
import io.kodeline.domain.model.RepositoryRef
import io.kodeline.domain.model.SourceSystem
import io.kodeline.testing.ScriptedCommandRunner
import io.kotest.assertions.arrow.core.shouldBeLeft
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlin.time.Duration.Companion.seconds

class GitLabErrorMappingSpec : BehaviorSpec({
    fun rest(status: HttpStatusCode, body: String = "{}", vararg headers: Pair<String, String>): GitLabRestSourceControl {
        val engine = MockEngine { respond(body, status, headersOf(*headers.map { it.first to listOf(it.second) }.toTypedArray())) }
        return GitLabRestSourceControl(HttpClient(engine), { "glpat-x" }, "kodeline")
    }

    Given("HTTP failures") {
        Then("401 is Unauthorized") { rest(HttpStatusCode.Unauthorized).whoAmI().shouldBeLeft() shouldBe SourceControlError.Unauthorized }
        Then("429 with Retry-After is RateLimited") {
            rest(HttpStatusCode.TooManyRequests, headers = arrayOf(HttpHeaders.RetryAfter to "30")).whoAmI().shouldBeLeft() shouldBe SourceControlError.RateLimited(30.seconds)
        }
        Then("403 with an exhausted quota is RateLimited too") {
            rest(HttpStatusCode.Forbidden, headers = arrayOf("RateLimit-Remaining" to "0")).whoAmI().shouldBeLeft() shouldBe SourceControlError.RateLimited(null)
        }
        Then("any other 403 is Forbidden, naming the scope GitLab asks for") {
            rest(HttpStatusCode.Forbidden, """{"error":"insufficient_scope","error_description":"The request requires higher privileges than provided by the access token.","scope":"api read_api"}""")
                .whoAmI().shouldBeLeft() shouldBe SourceControlError.Forbidden("The request requires higher privileges than provided by the access token. (scope: api read_api)")
            rest(HttpStatusCode.Forbidden, """{"message":"403 Forbidden"}""").whoAmI().shouldBeLeft() shouldBe SourceControlError.Forbidden("403 Forbidden")
            rest(HttpStatusCode.Forbidden, "").whoAmI().shouldBeLeft() shouldBe SourceControlError.Forbidden("HTTP 403")
        }
        Then("404 is NotFound for the group") {
            rest(HttpStatusCode.NotFound).whoAmI().shouldBeLeft() shouldBe SourceControlError.NotFound(RepositoryRef(SourceSystem.GitLab, "kodeline", ""))
        }
        Then("other statuses are Network") { rest(HttpStatusCode.BadGateway).whoAmI().shouldBeLeft() shouldBe SourceControlError.Network("HTTP 502") }
        Then("a malformed body is Parse") { rest(HttpStatusCode.OK, "{not json").whoAmI().shouldBeLeft().shouldBeInstanceOf<SourceControlError.Parse>() }
    }

    Given("no token") {
        val engine = MockEngine { respond("{}", HttpStatusCode.OK) }
        val port = GitLabRestSourceControl(HttpClient(engine), { "  " }, "kodeline")
        Then("it is Unauthorized without any request") {
            port.whoAmI().shouldBeLeft() shouldBe SourceControlError.Unauthorized
            engine.requestHistory shouldHaveSize 0
        }
    }

    Given("the glab CLI") {
        Then("a missing binary is CliNotInstalled") {
            GitLabCliSourceControl(ScriptedCommandRunner { CommandFailure.NotFound("glab").left() }, "kodeline").whoAmI().shouldBeLeft() shouldBe SourceControlError.CliNotInstalled(CliToolName.Glab)
        }
        Then("a non-zero exit is CliFailed with the stderr") {
            GitLabCliSourceControl(ScriptedCommandRunner { ScriptedCommandRunner.failed(1, "glab: not logged in\n") }, "kodeline").whoAmI().shouldBeLeft() shouldBe SourceControlError.CliFailed(CliToolName.Glab, 1, "glab: not logged in")
        }
        Then("the command line is `glab api <path>` for the configured host") {
            val runner = ScriptedCommandRunner { ScriptedCommandRunner.ok(GitLabFixtures.load("user")) }
            GitLabCliSourceControl(runner, "kodeline", "gitlab.example.com").whoAmI()
            runner.calls.single() shouldBe listOf("glab", "api", "user", "--hostname", "gitlab.example.com")
        }
    }
})
