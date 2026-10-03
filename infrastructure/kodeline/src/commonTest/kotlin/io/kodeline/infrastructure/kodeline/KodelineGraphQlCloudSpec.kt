package io.kodeline.infrastructure.kodeline

import io.kodeline.domain.dsl.metricsCapture
import io.kodeline.domain.error.CloudError
import io.kodeline.domain.model.CloudAccountId
import io.kodeline.domain.model.MetricsModule
import io.kodeline.domain.model.RemoteMetricsSummary
import io.kodeline.domain.model.RemoteSnapshotId
import io.kodeline.domain.model.SprintId
import io.kotest.assertions.arrow.core.shouldBeLeft
import io.kotest.assertions.arrow.core.shouldBeRight
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.types.shouldBeInstanceOf
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.toByteArray
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

class KodelineGraphQlCloudSpec : BehaviorSpec({
    val requests = mutableListOf<Pair<String, String>>()
    var lastUrl = ""

    fun cloud(status: HttpStatusCode = HttpStatusCode.OK, body: String, vararg headers: Pair<String, String>, server: String = "https://api-stg.kodeline.io/") = KodelineGraphQlCloud(
        HttpClient(
            MockEngine { request ->
                requests += (request.headers[HttpHeaders.Authorization].orEmpty()) to request.body.toByteArray().decodeToString()
                lastUrl = request.url.toString()
                respond(body, status, headersOf(*headers.map { (k, v) -> k to listOf(v) }.toTypedArray()))
            },
        ),
        apiUrl = { server },
        metricsSelections = SELECTIONS,
    )

    fun error(code: String, retryable: Boolean, extra: String = "") =
        """{"data":{"x":null},"errors":[{"message":"$code happened","extensions":{"code":"$code","retryable":$retryable$extra}}]}"""

    val session = """{"data":{"login":{"accessToken":"a1","accessTokenExpiresAt":"2026-09-10T12:15:00Z","refreshToken":"r1",
        |"refreshTokenExpiresAt":"2026-10-10T12:00:00Z","developer":{"id":"dev-1","email":"luis@example.com","displayName":"Luís"}}}}""".trimMargin()

    Given("the server's answers") {
        Then("login maps the session and the account") {
            val signedIn = cloud(body = session).login("luis@example.com", "correct-horse-battery").shouldBeRight()
            signedIn.account.id shouldBe CloudAccountId("dev-1")
            signedIn.refreshToken shouldBe "r1"
            signedIn.accessTokenExpiresAt shouldBe Instant.parse("2026-09-10T12:15:00Z")
        }
        Then("the endpoint is <server>/graphql") {
            requests.clear()
            cloud(body = session).login("luis@example.com", "x")
            lastUrl shouldBe "https://api-stg.kodeline.io/graphql"
        }
        Then("a push goes to <apiUrl>/graphql with the bearer token and the capture's own key, and answers the snapshot id") {
            requests.clear()
            val capture = metricsCapture { module = MetricsModule.Tickets; key = "desktop-key-000000000001"; payload = """{"tiles":[]}""" }
            cloud(body = """{"data":{"recordTicketMetrics":{"id":"s-9"}}}""").push(capture, "a1").shouldBeRight() shouldBe RemoteSnapshotId("s-9")
            val (authorization, body) = requests.single()
            authorization shouldBe "Bearer a1"
            body shouldContain "recordTicketMetrics"
            body shouldContain "\"idempotencyKey\":\"desktop-key-000000000001\""
            body shouldContain "\"metrics\":{\"tiles\":[]}"
        }
    }

    Given("the account's metrics") {
        Then("latestMetrics maps each capture without its body") {
            val answer = """{"data":{"latestMetrics":[{"id":"s-1","module":"Velocity","sprintIds":["S23","S24"],"capturedAt":"2026-09-10T12:00:00Z"}]}}"""
            cloud(body = answer).latest("a1").shouldBeRight() shouldBe listOf(
                RemoteMetricsSummary(RemoteSnapshotId("s-1"), MetricsModule.Velocity, setOf(SprintId("S23"), SprintId("S24")), Instant.parse("2026-09-10T12:00:00Z")),
            )
        }
        Then("metricsSnapshots asks for the ids with one fragment per module and answers each body as JSON") {
            requests.clear()
            val answer = """{"data":{"metricsSnapshots":[{"id":"s-1","metrics":{"tiles":[{"status":"Done","count":2}]}}]}}"""
            cloud(body = answer).fetch(listOf(RemoteSnapshotId("s-1"), RemoteSnapshotId("s-2")), "a1").shouldBeRight() shouldBe
                mapOf(RemoteSnapshotId("s-1") to """{"tiles":[{"status":"Done","count":2}]}""")
            val (authorization, body) = requests.single()
            authorization shouldBe "Bearer a1"
            body shouldContain "\"variables\":{\"ids\":[\"s-1\",\"s-2\"]}"
            body shouldContain "... on TicketsSnapshotView { metrics { tiles { status count } } }"
            body shouldContain "... on ReviewsSnapshotView { metrics { given { reviewsGiven } } }"
        }
        Then("an answer without the body is malformed, worth another try") {
            cloud(body = """{"data":{"metricsSnapshots":[{"id":"s-1"}]}}""").fetch(listOf(RemoteSnapshotId("s-1")), "a1").shouldBeLeft()
                .shouldBeInstanceOf<CloudError.Retryable>().code shouldBe "MALFORMED_ANSWER"
        }
    }

    Given("the server's refusals") {
        val capture = metricsCapture()
        Then("an HTTP 401 (expired or unknown access token) and NOT_AUTHENTICATED are Unauthenticated") {
            cloud(HttpStatusCode.Unauthorized, "").push(capture, "old").shouldBeLeft() shouldBe CloudError.Unauthenticated
            cloud(body = error("NOT_AUTHENTICATED", false)).push(capture, "old").shouldBeLeft() shouldBe CloudError.Unauthenticated
        }
        Then("a refresh token the server no longer accepts ends the session") {
            listOf("INVALID_REFRESH_TOKEN", "SESSION_EXPIRED", "SESSION_REVOKED").forEach { code ->
                cloud(body = error(code, false)).refresh("r0").shouldBeLeft() shouldBe CloudError.SessionExpired
            }
        }
        Then("429 carries Retry-After, from the header or the extensions") {
            cloud(HttpStatusCode.TooManyRequests, error("TOO_MANY_REQUESTS", false), HttpHeaders.RetryAfter to "42")
                .login("luis@example.com", "x").shouldBeLeft() shouldBe CloudError.RateLimited(42.seconds)
            cloud(body = error("TOO_MANY_REQUESTS", false, ""","retryAfterSeconds":7""")).login("luis@example.com", "x").shouldBeLeft() shouldBe CloudError.RateLimited(7.seconds)
        }
        Then("retryable errors, 5xx and errors without extensions are worth another try") {
            cloud(body = error("PERSISTENCE_FAILURE", true)).push(capture, "a").shouldBeLeft().shouldBeInstanceOf<CloudError.Retryable>().code shouldBe "PERSISTENCE_FAILURE"
            cloud(HttpStatusCode.BadGateway, "<html/>").push(capture, "a").shouldBeLeft().shouldBeInstanceOf<CloudError.Retryable>()
            cloud(body = """{"errors":[{"message":"boom"}]}""").push(capture, "a").shouldBeLeft().shouldBeInstanceOf<CloudError.Retryable>()
        }
        Then("final errors are Rejected with the violations the server listed") {
            val rejected = cloud(body = error("INVALID_METRICS", false, ""","violations":["rows[0].key: bad"]""")).push(capture, "a").shouldBeLeft()
            rejected shouldBe CloudError.Rejected("INVALID_METRICS", "INVALID_METRICS happened", listOf("rows[0].key: bad"))
        }
    }

    Given("no server at all") {
        Then("the call is Offline") {
            val unreachable = KodelineGraphQlCloud(HttpClient(MockEngine { throw IllegalStateException("Connection refused") }), apiUrl = { "https://api-stg.kodeline.io" }, SELECTIONS)
            unreachable.login("luis@example.com", "x").shouldBeLeft().shouldBeInstanceOf<CloudError.Offline>()
        }
    }

    Given("an address that is not a Kodeline server, stored by an older build") {
        Then("nothing is sent: not the password, not the metrics") {
            requests.clear()
            cloud(body = session, server = "http://localhost:28080").login("luis@example.com", "x").shouldBeLeft() shouldBe
                CloudError.ServerNotAllowed("http://localhost:28080")
            cloud(body = "{}", server = "https://api.kodeline.io.evil.com").push(metricsCapture(), "a").shouldBeLeft()
                .shouldBeInstanceOf<CloudError.ServerNotAllowed>()
            requests.size shouldBe 0
        }
    }

    Given("a server that answers with a redirect") {
        Then("it is not followed off to wherever it points") {
            requests.clear()
            cloud(HttpStatusCode.Found, "", HttpHeaders.Location to "https://evil.example.com/graphql").login("luis@example.com", "x")
                .shouldBeLeft().shouldBeInstanceOf<CloudError.Rejected>().code shouldBe "HTTP_302"
            requests.size shouldBe 1
        }
    }
})

internal val SELECTIONS = mapOf(
    MetricsModule.Overview to "sprints { id }",
    MetricsModule.Contributions to "kpis { merged }",
    MetricsModule.Tickets to "tiles { status count }",
    MetricsModule.Velocity to "reviewCorrelation",
    MetricsModule.Reviews to "given { reviewsGiven }",
)
