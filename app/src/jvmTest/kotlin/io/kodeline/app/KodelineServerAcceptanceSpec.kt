package io.kodeline.app

import io.kodeline.app.shared.ResilientMetricsUpload
import arrow.core.getOrElse
import io.kodeline.application.AppClock
import io.kodeline.application.SprintResolver
import io.kodeline.application.cloud.CloudServer
import io.kodeline.application.cloud.CloudSessionKeeper
import io.kodeline.application.cloud.metricsSelections
import io.kodeline.application.readmodel.CloudPullOutcome
import io.kodeline.application.readmodel.CloudSyncOutcome
import io.kodeline.application.usecase.CaptureMetrics
import io.kodeline.application.usecase.GetCloudStatus
import io.kodeline.application.usecase.GetPerformanceOverview
import io.kodeline.application.usecase.GetReviewMetrics
import io.kodeline.application.usecase.GetVelocityHistory
import io.kodeline.application.usecase.ListContributions
import io.kodeline.application.usecase.ListTickets
import io.kodeline.application.usecase.PublishPendingMetrics
import io.kodeline.application.usecase.PullMetricsFromCloud
import io.kodeline.application.usecase.RegisterCloudAccount
import io.kodeline.application.usecase.SetMetricsSharing
import io.kodeline.application.usecase.SignOutOfCloud
import io.kodeline.application.usecase.SignInToCloud
import io.kodeline.application.usecase.SyncMetricsToCloud
import io.kodeline.application.event.InMemoryDomainEventBus
import io.kodeline.domain.dsl.commit
import io.kodeline.domain.dsl.developer
import io.kodeline.domain.dsl.sprint
import io.kodeline.domain.dsl.ticket
import io.kodeline.domain.error.CloudError
import io.kodeline.domain.model.MetricsModule
import io.kodeline.domain.port.memory.InMemorySecretStore
import io.kodeline.infrastructure.kodeline.KodelineGraphQlCloud
import io.kodeline.infrastructure.persistence.KodelineDatabaseFactory
import io.kodeline.infrastructure.persistence.SqlDelightCloudAccountRepository
import io.kodeline.infrastructure.persistence.SqlDelightCloudMetricsRepository
import io.kodeline.infrastructure.persistence.SqlDelightContributionRepository
import io.kodeline.infrastructure.persistence.SqlDelightDeveloperRepository
import io.kodeline.infrastructure.persistence.SqlDelightPendingMetricsRepository
import io.kodeline.infrastructure.persistence.SqlDelightSettingsRepository
import io.kodeline.infrastructure.persistence.SqlDelightSprintRepository
import io.kodeline.infrastructure.persistence.SqlDelightSyncLogRepository
import io.kodeline.infrastructure.persistence.SqlDelightTicketRepository
import io.kodeline.infrastructure.persistence.db.KodelineDatabase
import io.kotest.assertions.arrow.core.shouldBeRight
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import io.ktor.client.HttpClient
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.content.TextContent
import java.nio.file.Path
import java.util.UUID
import kotlin.io.path.createTempDirectory
import kotlin.time.Clock
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject

// The acceptance of docs/tasks/desktop-metrics-sync.md (B6) and desktop-metrics-pull.md (B6), in
// kodeline-api, against a real server, with the real
// adapter, SQLite and use cases (the secret store in memory, so the keychain stays untouched):
//   KODELINE_ACCEPTANCE_URL=https://api-stg.kodeline.io ./gradlew :app:jvmTest --tests '*KodelineServerAcceptanceSpec'
// Without the variable it has no tests. It creates an account on that server.
class KodelineServerAcceptanceSpec : BehaviorSpec(spec@{
    val url = System.getenv("KODELINE_ACCEPTANCE_URL") ?: return@spec
    val http = KodelineGraphQlCloud.httpClient()
    afterSpec { http.close() }
    val dir = createTempDirectory("kodeline-acceptance")
    afterSpec { dir.toFile().deleteRecursively() }
    val secrets = InMemorySecretStore()
    val email = "desktop-${UUID.randomUUID()}@kodeline.test"

    Given("a desktop with synced data and no account") {
        val first = Desktop(dir, secrets, http)
        first.seed()

        Then("1. without an account, the sync has nothing to do with the server") {
            first.syncToCloud() shouldBe CloudSyncOutcome.Disabled
        }
        Then("2. after creating an account and turning sending on, a sync sends the five modules") {
            first.register(RegisterCloudAccount.Command(url, email, "Acceptance", "correct-horse-battery")).shouldBeRight()
            first.setSharing(true).shouldBeRight()
            first.syncToCloud().shouldBeInstanceOf<CloudSyncOutcome.Sent>().report.published shouldBe 5
            MetricsModule.entries.forEach { first.history(url, it) shouldBe 1 }
        }
        Then("3. syncing again without changes sends nothing new") {
            first.syncToCloud().shouldBeInstanceOf<CloudSyncOutcome.Sent>().report.published shouldBe 0
        }
        Then("4. with the server unreachable the capture waits in the queue, survives a restart and goes out once, with the same key") {
            // A kodeline.io name with no service behind it: the proxy answers with its default
            // certificate, which the client refuses, so the call never gets through.
            first.database.let { SqlDelightContributionRepository(it).upsertAll(listOf(commit { sha = "cafe0123abcd"; on(2026, 9, 3) })).shouldBeRight() }
            SqlDelightSettingsRepository(first.database).let { settings ->
                val current = settings.load().shouldBeRight()
                settings.save(current.withCloud(current.cloud.pointedAt("https://offline-probe.kodeline.io").shouldBeRight())).shouldBeRight()
            }
            val offline = first.syncToCloud().shouldBeInstanceOf<CloudSyncOutcome.Sent>().report
            offline.stoppedBy.shouldBeInstanceOf<CloudError.Offline>()
            val queued = SqlDelightPendingMetricsRepository(first.database).pending().shouldBeRight()
            queued.size shouldBe offline.remaining

            val restarted = Desktop(dir, secrets, http)
            SqlDelightSettingsRepository(restarted.database).let { settings ->
                val current = settings.load().shouldBeRight()
                settings.save(current.withCloud(current.cloud.pointedAt(url).shouldBeRight())).shouldBeRight()
            }
            restarted.syncToCloud().shouldBeInstanceOf<CloudSyncOutcome.Sent>().report.published shouldBe queued.size
            SqlDelightPendingMetricsRepository(restarted.database).pending().shouldBeRight() shouldBe emptyList()
            restarted.history(url, MetricsModule.Overview) shouldBe 2
        }
        Then("5. a desktop that lost its copy of the account downloads what the account holds and, with nothing changed, sends nothing") {
            val desktop = Desktop(dir, secrets, http)
            desktop.held.clear().shouldBeRight()
            SqlDelightPendingMetricsRepository(desktop.database).clear().shouldBeRight()
            desktop.pull() shouldBe CloudPullOutcome.Downloaded(MetricsModule.entries.size)
            // The server's answer, made canonical, is byte for byte what this desktop captures.
            desktop.syncToCloud().shouldBeInstanceOf<CloudSyncOutcome.Sent>().report.published shouldBe 0
            desktop.pull() shouldBe CloudPullOutcome.UpToDate
        }
        Then("6. signing out turns sending off and forgets the account's metrics") {
            val desktop = Desktop(dir, secrets, http)
            desktop.signOut().shouldBeRight()
            desktop.status().shouldBeRight().let { it.signedIn shouldBe false; it.sharing shouldBe false }
            desktop.held.heldIds().shouldBeRight() shouldBe emptySet()
        }
    }
})

// The graph the app would build for this data directory, minus the UI and the keychain.
private class Desktop(dir: Path, secrets: InMemorySecretStore, private val http: HttpClient) {
    val database: KodelineDatabase = KodelineDatabaseFactory.open(dir.resolve("kodeline.db")).getOrElse { error(it.message) }
    private val clock = AppClock.system()
    private val settings = SqlDelightSettingsRepository(database)
    private val sprints = SqlDelightSprintRepository(database)
    private val tickets = SqlDelightTicketRepository(database)
    private val contributions = SqlDelightContributionRepository(database)
    private val developers = SqlDelightDeveloperRepository(database)
    private val pending = SqlDelightPendingMetricsRepository(database)
    val held = SqlDelightCloudMetricsRepository(database)
    private val bus = InMemoryDomainEventBus()
    private val server = CloudServer(fixed = null, settings)
    private val cloud = KodelineGraphQlCloud(http, apiUrl = server::url, metricsSelections)
    private val keeper = CloudSessionKeeper(cloud, SqlDelightCloudAccountRepository(database), secrets, clock)
    private val resolver = SprintResolver(sprints, settings, clock)
    private val signIn = SignInToCloud(cloud, keeper, pending, held, server, settings, bus, clock)
    val register = RegisterCloudAccount(cloud, server, settings, signIn)
    val setSharing = SetMetricsSharing(keeper, settings, bus, clock)
    val signOut = SignOutOfCloud(cloud, keeper, pending, held, settings, bus, clock)
    val status = GetCloudStatus(keeper, pending, server, settings)
    val pull = PullMetricsFromCloud(status, cloud, keeper, held, bus, clock)
    val syncToCloud = SyncMetricsToCloud(
        status,
        CaptureMetrics(
            GetPerformanceOverview(sprints, resolver, contributions, tickets, developers, SqlDelightSyncLogRepository(database), settings, clock),
            ListContributions(contributions, resolver, developers, settings),
            ListTickets(tickets, resolver, contributions, settings),
            GetVelocityHistory(sprints, tickets, contributions, developers, settings),
            GetReviewMetrics(contributions, sprints, resolver, developers, settings),
            resolver, pending, held, clock,
        ),
        PublishPendingMetrics(ResilientMetricsUpload(cloud), keeper, pending, held, bus, clock),
    )

    suspend fun seed() {
        developers.save(developer { github("me") }).shouldBeRight()
        val today = Clock.System.now()
        sprints.upsertAll(listOf(sprint { id = "ACC-1"; name = "Acceptance"; starts(clock.today()); lasts(14); active() })).shouldBeRight()
        tickets.upsertAll(listOf(ticket { key("ACC-1"); sprint("ACC-1"); points(3); created(today); started() })).shouldBeRight()
    }

    // How many captures of a module the server keeps for this account.
    suspend fun history(url: String, module: MetricsModule): Int {
        val token = keeper.accessToken().getOrElse { error(it.message) }
        val body = """{"query":"query { metricsHistory(module: ${module.name}) { id } }"}"""
        val answer = http.post("$url/graphql") {
            header(HttpHeaders.Authorization, "Bearer $token")
            setBody(TextContent(body, ContentType.Application.Json))
        }.bodyAsText()
        return Json.parseToJsonElement(answer).jsonObject.getValue("data").jsonObject.getValue("metricsHistory").jsonArray.size
    }
}
