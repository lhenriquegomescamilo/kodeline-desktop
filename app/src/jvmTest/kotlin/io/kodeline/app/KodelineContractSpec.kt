package io.kodeline.app

import graphql.ErrorType
import graphql.ExecutionInput
import graphql.GraphQL
import graphql.schema.idl.SchemaParser
import graphql.schema.idl.UnExecutableSchemaGenerator
import io.kodeline.application.AppClock
import io.kodeline.application.SprintResolver
import io.kodeline.application.cloud.metricsSelections
import io.kodeline.application.usecase.CaptureMetrics
import io.kodeline.application.usecase.GetPerformanceOverview
import io.kodeline.application.usecase.GetReviewMetrics
import io.kodeline.application.usecase.GetVelocityHistory
import io.kodeline.application.usecase.ListContributions
import io.kodeline.application.usecase.ListTickets
import io.kodeline.domain.dsl.FixtureTime
import io.kodeline.domain.dsl.commit
import io.kodeline.domain.dsl.developer
import io.kodeline.domain.dsl.mergeRequest
import io.kodeline.domain.dsl.review
import io.kodeline.domain.dsl.sprint
import io.kodeline.domain.dsl.ticket
import io.kodeline.domain.model.DesktopPlatform
import io.kodeline.domain.model.MetricsCapture
import io.kodeline.domain.model.MetricsModule
import io.kodeline.domain.model.RemoteSnapshotId
import io.kodeline.domain.port.memory.InMemoryCloudMetricsRepository
import io.kodeline.domain.port.memory.InMemoryContributionRepository
import io.kodeline.domain.port.memory.InMemoryDeveloperRepository
import io.kodeline.domain.port.memory.InMemoryPendingMetricsRepository
import io.kodeline.domain.port.memory.InMemorySettingsRepository
import io.kodeline.domain.port.memory.InMemorySprintRepository
import io.kodeline.domain.port.memory.InMemorySyncLogRepository
import io.kodeline.domain.port.memory.InMemoryTicketRepository
import io.kodeline.infrastructure.kodeline.KodelineGraphQlCloud
import io.kodeline.infrastructure.kodeline.KodelineReleases
import io.kotest.assertions.arrow.core.shouldBeRight
import io.kotest.assertions.withClue
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.shouldBe
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.toByteArray
import kotlinx.datetime.TimeZone
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull

// Every request the Kodeline client sends, checked against resources/kodeline.graphqls: a copy of
// kodeline-api's schemas/kodeline.graphqls. The captures come from the real use cases over real
// data, so a drift of the contract copy (application/cloud), of the mapping or of the documents
// fails here. When the server's SDL changes, copy it over and see what breaks.
class KodelineContractSpec : BehaviorSpec({
    val schema = UnExecutableSchemaGenerator.makeUnExecutableSchema(
        SchemaParser().parse(checkNotNull(KodelineContractSpec::class.java.getResource("/kodeline.graphqls")).readText()),
    )
    val engine = GraphQL.newGraphQL(schema).build()

    fun violations(request: String): List<String> {
        val body = Json.parseToJsonElement(request).jsonObject
        @Suppress("UNCHECKED_CAST")
        val variables = (body["variables"]?.plain() as Map<String, Any?>?).orEmpty()
        val input = ExecutionInput.newExecutionInput(body.getValue("query").jsonPrimitive.content).variables(variables).build()
        // The schema has no resolvers: what execution then says about null data is not the point,
        // only what the document and the variables break is.
        return engine.execute(input).errors.filter { it.errorType == ErrorType.ValidationError }.map { it.message }
    }

    Given("a request the server would refuse") {
        Then("the check catches a field the schema does not have") {
            val request = """{"query":"mutation Logout { logout }","variables":{}}"""
            violations(request).shouldBeEmpty()
            violations(request.replace("{ logout }", "{ logout signOut }")).size shouldBe 1
            val login = """{"query":"mutation Login(${'$'}input: LoginInput!) { login(input: ${'$'}input) { accessToken } }","variables":{"input":{"email":"a@b.c","password":"x","remember":true}}}"""
            violations(login).size shouldBe 1
        }
    }

    Given("the requests the client makes, with a capture of every module over a sprint of real work") {
        val requests = mutableListOf<String>()
        val client = HttpClient(MockEngine { request -> requests += String(request.body.toByteArray()); respond("""{"data":null}""") })
        val cloud = KodelineGraphQlCloud(client, apiUrl = { "https://api-stg.kodeline.io" }, metricsSelections)
        val captures = captures()
        cloud.register("luis@example.com", "Luís", "correct-horse-battery")
        cloud.login("luis@example.com", "correct-horse-battery")
        cloud.refresh("refresh-token")
        cloud.logout("access-token")
        captures.forEach { cloud.push(it, "access-token") }
        cloud.latest("access-token")
        cloud.fetch(listOf(RemoteSnapshotId("00000000-0000-0000-0000-000000000001")), "access-token")
        val releases = KodelineReleases(cloud, client, { "https://api-stg.kodeline.io" }) { _, _ -> false }
        releases.latest(DesktopPlatform.MacOs)
        releases.link(DesktopPlatform.MacOs, "access-token")

        Then("every module was captured, with its optional values present") {
            captures.map { it.module } shouldBe MetricsModule.entries
            Json.parseToJsonElement(captures.first().payload).jsonObject.containsKey("scorecard") shouldBe true
        }
        Then("each request is valid against the server's schema, the download asking for every field of every module") {
            requests.size shouldBe 13
            requests.forEach { request -> withClue(request.take(300)) { violations(request).shouldBeEmpty() } }
        }
    }
})

private suspend fun captures(): List<MetricsCapture> {
    val clock = AppClock({ FixtureTime.at(2026, 9, 10, 12) }, TimeZone.UTC)
    val settings = InMemorySettingsRepository()
    val developers = InMemoryDeveloperRepository()
    val contributions = InMemoryContributionRepository()
    val tickets = InMemoryTicketRepository()
    val sprints = InMemorySprintRepository()
    val pending = InMemoryPendingMetricsRepository()
    developers.save(developer { github("me", externalId = "77"); jira("acc-1", login = "luis@example.com") }).shouldBeRight()
    sprints.upsertAll(
        listOf(
            sprint { id = "S23"; name = "Sprint 23"; starts(2026, 8, 18); committed(8); delivered(8); closed() },
            sprint { id = "S24"; name = "Sprint 24"; starts(2026, 9, 1); committed(8); active() },
        ),
    ).shouldBeRight()
    tickets.upsertAll(
        listOf(
            ticket { key("PT-1"); sprint("S24"); points(5); created(2026, 9, 1); started(); done(); comment(); linkedTo("PT-2") },
            ticket { key("PT-2"); sprint("S24"); points(3); bug(); created(2026, 9, 2); started(); inReview() },
            ticket { key("PT-3"); sprint("S23"); points(8); task(); created(2026, 8, 18); started(); done() },
        ),
    ).shouldBeRight()
    val mine = mergeRequest {
        number = 311; title = "PT-1 Retry payments"; opened(2026, 9, 2); merged(); lines(120, 30); linked("PT-1")
        comment(path = "src/Retry.kt", url = "https://gitlab.example.com/x"); changed("src/Retry.kt")
    }
    val theirs = mergeRequest { number = 305; author = "alice"; opened(2026, 9, 5); merged() }
    contributions.upsertAll(
        listOf(
            mine, theirs,
            commit { on(2026, 9, 3); lines(10, 2) },
            review { of(theirs); changesRequested(); comments = 2; submitted() },
            review { of(mine); reviewer = "bob"; approved(); submitted() },
        ),
    ).shouldBeRight()

    val resolver = SprintResolver(sprints, settings, clock)
    CaptureMetrics(
        GetPerformanceOverview(sprints, resolver, contributions, tickets, developers, InMemorySyncLogRepository(), settings, clock),
        ListContributions(contributions, resolver, developers, settings),
        ListTickets(tickets, resolver, contributions, settings),
        GetVelocityHistory(sprints, tickets, contributions, developers, settings),
        GetReviewMetrics(contributions, sprints, resolver, developers, settings),
        resolver, pending, InMemoryCloudMetricsRepository(), clock,
    ).invoke().shouldBeRight()
    return pending.pending().shouldBeRight()
}

private fun JsonElement.plain(): Any? = when (this) {
    JsonNull -> null
    is JsonObject -> mapValues { it.value.plain() }
    is JsonArray -> map { it.plain() }
    is JsonPrimitive -> when {
        isString -> content
        booleanOrNull != null -> booleanOrNull
        longOrNull != null -> longOrNull
        else -> content.toDouble()
    }
}
