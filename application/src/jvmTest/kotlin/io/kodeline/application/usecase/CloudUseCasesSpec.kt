package io.kodeline.application.usecase

import io.kodeline.application.cloud.ContributionMetrics
import io.kodeline.application.cloud.OverviewMetrics
import io.kodeline.application.cloud.ReviewMetrics
import io.kodeline.application.cloud.TicketMetrics
import io.kodeline.application.cloud.VelocityMetrics
import io.kodeline.application.cloud.canonicalBody
import io.kodeline.application.readmodel.CloudPullOutcome
import io.kodeline.application.readmodel.CloudSyncOutcome
import io.kodeline.application.readmodel.PublishReport
import io.kodeline.domain.dsl.commit
import io.kodeline.domain.error.CloudError
import io.kodeline.domain.event.DomainEvent
import io.kodeline.application.cloud.CloudServer
import io.kodeline.domain.model.CloudAccountId
import io.kodeline.domain.model.CloudSettings
import io.kodeline.domain.model.IdempotencyKey
import io.kodeline.domain.model.KodelineServer
import io.kodeline.domain.model.MetricsModule
import io.kodeline.domain.model.RemoteSnapshotId
import io.kodeline.domain.model.SecretKey
import io.kodeline.domain.model.SprintId
import io.kotest.assertions.arrow.core.shouldBeLeft
import io.kotest.assertions.arrow.core.shouldBeRight
import io.kotest.core.spec.IsolationMode
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import kotlin.time.Duration.Companion.hours
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject

class CloudUseCasesSpec : BehaviorSpec({
    isolationMode = IsolationMode.InstancePerLeaf

    val refreshToken = SecretKey.kodelineRefreshToken()

    Given("a desktop without a Kodeline account") {
        val graph = TestGraph()

        When("the developer signs in") {
            val account = graph.signIn(SignInToCloud.Command("https://api-stg.kodeline.io/", "luis@example.com", "correct-horse-battery")).shouldBeRight()

            Then("the refresh token goes to the SecretStore, the password nowhere, and the server address is kept") {
                graph.secrets.get(refreshToken).shouldBeRight() shouldBe "refresh-1"
                graph.cloudAccounts.load().shouldBeRight() shouldBe account
                graph.settings.load().shouldBeRight().cloud.apiUrl shouldBe "https://api-stg.kodeline.io"
                graph.bus.of<DomainEvent.CloudEvent.SignedIn>().single().email shouldBe "luis@example.com"
                graph.cloudStatus().shouldBeRight().signedIn shouldBe true
            }
        }

        When("the server is not a Kodeline server") {
            val result = graph.signIn(SignInToCloud.Command("https://api.kodeline.io.evil.com", "luis@example.com", "correct-horse-battery"))

            Then("the password never leaves and the address is not kept") {
                result.shouldBeLeft() shouldBe CloudError.ServerNotAllowed("https://api.kodeline.io.evil.com")
                graph.cloud.logins.shouldBeEmpty()
                graph.settings.load().shouldBeRight().cloud.apiUrl shouldBe CloudSettings.DEFAULT_API_URL
            }
        }

        When("the build is a production one, with the server compiled in") {
            val production = CloudServer(fixed = KodelineServer.production, graph.settings)
            val signIn = SignInToCloud(graph.cloud, graph.keeper, graph.pendingMetrics, graph.cloudMetrics, production, graph.settings, graph.bus, graph.clock)
            signIn(SignInToCloud.Command("https://api-stg.kodeline.io", "luis@example.com", "correct-horse-battery")).shouldBeRight()
            graph.settings.save(graph.settings.load().shouldBeRight().let { it.withCloud(it.cloud.copy(apiUrl = "https://api-stg.kodeline.io")) }).shouldBeRight()

            Then("whatever was typed or stored, the calls go to production and the field is not offered") {
                production.url() shouldBe "https://api.kodeline.io"
                val status = GetCloudStatus(graph.keeper, graph.pendingMetrics, production, graph.settings)().shouldBeRight()
                status.serverUrl shouldBe "https://api.kodeline.io"
                status.serverEditable shouldBe false
            }
        }

        When("the password is wrong") {
            graph.cloud.loginErrors += CloudError.Rejected("INVALID_CREDENTIALS", "e-mail or password is incorrect")
            val result = graph.signIn(SignInToCloud.Command(CloudSettings.DEFAULT_API_URL, "luis@example.com", "wrong"))

            Then("nothing is stored") {
                result.shouldBeLeft()
                graph.secrets.get(refreshToken).shouldBeRight().shouldBeNull()
                graph.cloudAccounts.load().shouldBeRight().shouldBeNull()
            }
        }

        When("a new developer creates an account") {
            graph.registerCloudAccount(RegisterCloudAccount.Command(CloudSettings.DEFAULT_API_URL, "ana@example.com", "Ana", "correct-horse-battery")).shouldBeRight()

            Then("the account is created and signed in") {
                graph.cloud.registered shouldBe listOf("ana@example.com")
                graph.cloud.logins shouldBe listOf("ana@example.com")
                graph.cloudStatus().shouldBeRight().account?.email shouldBe "ana@example.com"
            }
        }

        When("the developer tries to turn sending on") {
            Then("it is refused without a session") {
                graph.setMetricsSharing(true).shouldBeLeft() shouldBe CloudError.NotSignedIn
                graph.settings.load().shouldBeRight().cloud.sendMetrics shouldBe false
            }
        }
    }

    Given("a signed-in developer with synced data") {
        val graph = TestGraph()
        graph.withDeveloper()
        graph.signIn(SignInToCloud.Command(CloudSettings.DEFAULT_API_URL, "luis@example.com", "correct-horse-battery")).shouldBeRight()
        graph.setMetricsSharing(true).shouldBeRight()

        When("the metrics are captured") {
            graph.captureMetrics().shouldBeRight() shouldBe 5
            val queued = graph.pendingMetrics.pending().shouldBeRight()

            Then("one capture per module is queued, each with its own key and a body in the contract") {
                queued.map { it.module } shouldBe MetricsModule.entries
                queued.map { it.idempotencyKey }.toSet() shouldHaveSize 5
                Json.parseToJsonElement(queued.first().payload).jsonObject.keys shouldContain "velocity"
            }

            And("they are captured again with nothing changed") {
                Then("nothing new is queued") { graph.captureMetrics().shouldBeRight() shouldBe 0 }
            }

            And("a commit arrives before the next capture") {
                graph.contributions.upsertAll(listOf(commit { sha = "f00dcafe1234" })).shouldBeRight()
                Then("only the modules whose body changed are queued again") {
                    graph.captureMetrics().shouldBeRight() shouldBe 1
                    graph.pendingMetrics.pending().shouldBeRight().last().module shouldBe MetricsModule.Overview
                }
            }

            And("the server is unreachable") {
                graph.cloud.offline = true
                val report = graph.publishMetrics().shouldBeRight()

                Then("the queue stays whole and the developer is told it waits for the next sync") {
                    report.remaining shouldBe 5
                    report.stoppedBy shouldBe CloudError.Offline("connection refused")
                    graph.bus.of<DomainEvent.CloudEvent.MetricsDeferred>().single().offline shouldBe true
                }

                And("it comes back and the next sync publishes") {
                    graph.cloud.offline = false
                    graph.captureMetrics().shouldBeRight() shouldBe 0
                    val second = graph.publishMetrics().shouldBeRight()

                    Then("every capture goes out once, with the key it got when it was queued") {
                        second.published shouldBe 5
                        graph.cloud.pushes.map { it.first.idempotencyKey } shouldBe queued.map { it.idempotencyKey }
                        graph.pendingMetrics.pending().shouldBeRight().shouldBeEmpty()
                        graph.captureMetrics().shouldBeRight() shouldBe 0
                    }
                }
            }

            And("the server refuses the access token") {
                graph.cloud.pushErrors += CloudError.Unauthenticated
                graph.publishMetrics().shouldBeRight().published shouldBe 5

                Then("the session is refreshed once and the push retried with the new token") {
                    graph.cloud.refreshes shouldBe listOf("refresh-1")
                    graph.cloud.pushes.first().second shouldBe "access-2"
                    graph.secrets.get(refreshToken).shouldBeRight() shouldBe "refresh-2"
                }
            }

            And("the new token is refused too") {
                graph.cloud.pushErrors += listOf(CloudError.Unauthenticated, CloudError.Unauthenticated)
                val report = graph.publishMetrics().shouldBeRight()

                Then("it refreshes only once and leaves the queue for the next sync") {
                    graph.cloud.refreshes shouldHaveSize 1
                    report.remaining shouldBe 5
                }
            }

            And("the refresh token no longer works") {
                graph.cloud.pushErrors += CloudError.Unauthenticated
                graph.cloud.refreshErrors += CloudError.SessionExpired
                val report = graph.publishMetrics().shouldBeRight()

                Then("the session ends here, the queue is kept and the developer is asked to sign in again") {
                    report.stoppedBy shouldBe CloudError.SessionExpired
                    report.remaining shouldBe 5
                    graph.cloudStatus().shouldBeRight().signedIn shouldBe false
                    graph.secrets.get(refreshToken).shouldBeRight().shouldBeNull()
                    graph.bus.of<DomainEvent.CloudEvent.SessionExpired>() shouldHaveSize 1
                }
            }

            And("the server refuses one capture for good") {
                graph.cloud.pushErrors += CloudError.Rejected("INVALID_METRICS", "1 metric value(s) failed validation", listOf("rows[0].key"))
                val report = graph.publishMetrics().shouldBeRight()

                Then("that capture leaves the queue and the others still go") {
                    report.rejected shouldBe 1
                    report.published shouldBe 4
                    graph.bus.of<DomainEvent.CloudEvent.MetricsRejected>().single().module shouldBe MetricsModule.Overview
                    graph.pendingMetrics.pending().shouldBeRight().shouldBeEmpty()
                }
            }

            And("the developer signs out") {
                graph.signOut().shouldBeRight()

                Then("the server is told, sending is off, the queue is empty and no token is left") {
                    graph.cloud.logouts shouldBe listOf("access-1")
                    graph.settings.load().shouldBeRight().cloud.sendMetrics shouldBe false
                    graph.pendingMetrics.pending().shouldBeRight().shouldBeEmpty()
                    graph.secrets.get(refreshToken).shouldBeRight().shouldBeNull()
                    graph.cloudStatus().shouldBeRight().signedIn shouldBe false
                }
            }
        }
    }

    Given("the download before a sync recalculates") {
        val graph = TestGraph()
        graph.withDeveloper()

        Then("with sending off it asks the server nothing") {
            graph.pullMetricsFromCloud() shouldBe CloudPullOutcome.Disabled
            graph.cloud.latestCalls.shouldBeEmpty()
        }
        Then("with sending on but no session it says so and asks nothing") {
            graph.settings.save(graph.settings.load().shouldBeRight().let { it.withCloud(it.cloud.withMetricsSharing(true)) }).shouldBeRight()
            graph.pullMetricsFromCloud() shouldBe CloudPullOutcome.NotSignedIn
            graph.cloud.latestCalls.shouldBeEmpty()
        }
        Then("signed in and sending, with nothing in the account yet, there is nothing to download") {
            graph.signIn(SignInToCloud.Command(CloudSettings.DEFAULT_API_URL, "luis@example.com", "correct-horse-battery")).shouldBeRight()
            graph.setMetricsSharing(true).shouldBeRight()
            graph.pullMetricsFromCloud() shouldBe CloudPullOutcome.UpToDate
            graph.cloud.latestCalls shouldBe listOf("access-1")
            graph.cloud.fetches.shouldBeEmpty()
        }
    }

    Given("an account holding the five modules this desktop sent") {
        val graph = TestGraph()
        graph.withDeveloper()
        graph.signIn(SignInToCloud.Command(CloudSettings.DEFAULT_API_URL, "luis@example.com", "correct-horse-battery")).shouldBeRight()
        graph.setMetricsSharing(true).shouldBeRight()
        graph.captureMetrics().shouldBeRight() shouldBe 5
        val sent = graph.pendingMetrics.pending().shouldBeRight()
        graph.publishMetrics().shouldBeRight().published shouldBe 5

        Then("what this desktop sent counts as held: nothing is downloaded") {
            graph.pullMetricsFromCloud() shouldBe CloudPullOutcome.UpToDate
            graph.cloud.fetches.shouldBeEmpty()
        }
        Then("a body answered with every field, nulls included, as the server answers, is the capture's own") {
            val verbose = Json { encodeDefaults = true }
            sent.forEach { capture ->
                val answered = when (capture.module) {
                    MetricsModule.Overview -> verbose.encodeToString(verbose.decodeFromString<OverviewMetrics>(capture.payload))
                    MetricsModule.Contributions -> verbose.encodeToString(verbose.decodeFromString<ContributionMetrics>(capture.payload))
                    MetricsModule.Tickets -> verbose.encodeToString(verbose.decodeFromString<TicketMetrics>(capture.payload))
                    MetricsModule.Velocity -> verbose.encodeToString(verbose.decodeFromString<VelocityMetrics>(capture.payload))
                    MetricsModule.Reviews -> verbose.encodeToString(verbose.decodeFromString<ReviewMetrics>(capture.payload))
                }
                canonicalBody(capture.module, answered) shouldBe capture.payload
            }
        }

        When("the desktop's copy and queue are gone, as on a new computer") {
            graph.cloudMetrics.clear().shouldBeRight()
            graph.pendingMetrics.clear().shouldBeRight()
            val outcome = graph.pullMetricsFromCloud()

            Then("everything the account holds is downloaded, and recalculated metrics equal to it are not sent again") {
                outcome shouldBe CloudPullOutcome.Downloaded(5)
                graph.cloud.fetches.single() shouldHaveSize 5
                graph.captureMetrics().shouldBeRight() shouldBe 0
            }
            And("the next sync asks the account again") {
                Then("there is nothing new to download") {
                    graph.pullMetricsFromCloud() shouldBe CloudPullOutcome.UpToDate
                    graph.cloud.fetches shouldHaveSize 1
                }
            }
        }

        When("another desktop sent a different overview of the same sprint since") {
            val mine = sent.first { it.module == MetricsModule.Overview }
            val theirPayload = JsonObject(Json.parseToJsonElement(mine.payload).jsonObject + ("recentActivity" to JsonArray(emptyList()))).toString()
            val theirs = graph.cloud.pushFromAnotherDesktop(
                mine.copy(idempotencyKey = IdempotencyKey("desktop-other-000000000001"), capturedAt = mine.capturedAt + 1.hours, payload = theirPayload),
            )
            val outcome = graph.pullMetricsFromCloud()

            Then("it is downloaded and becomes the account's latest here") {
                outcome shouldBe CloudPullOutcome.Downloaded(1)
                graph.cloudMetrics.held(MetricsModule.Overview, mine.selection).shouldBeRight()?.id shouldBe theirs
            }
            Then("this desktop, whose own data did not change, does not send its version back") {
                graph.captureMetrics().shouldBeRight() shouldBe 0
            }
        }

        When("the server refuses the access token") {
            graph.cloud.latestErrors += CloudError.Unauthenticated
            graph.pullMetricsFromCloud() shouldBe CloudPullOutcome.UpToDate

            Then("the session is refreshed once and the call retried with the new token") {
                graph.cloud.refreshes shouldBe listOf("refresh-1")
                graph.cloud.latestCalls shouldBe listOf("access-1", "access-2")
            }
        }

        When("the refresh token no longer works") {
            graph.cloud.latestErrors += CloudError.Unauthenticated
            graph.cloud.refreshErrors += CloudError.SessionExpired
            val outcome = graph.pullMetricsFromCloud()

            Then("the download is deferred and the developer is asked to sign in again") {
                outcome shouldBe CloudPullOutcome.Deferred(CloudError.SessionExpired)
                graph.bus.of<DomainEvent.CloudEvent.SessionExpired>() shouldHaveSize 1
                graph.cloudStatus().shouldBeRight().signedIn shouldBe false
            }
        }

        When("the server is unreachable") {
            graph.cloud.offline = true
            val outcome = graph.pullMetricsFromCloud()

            Then("the download waits for the next sync and recalculating still works") {
                outcome shouldBe CloudPullOutcome.Deferred(CloudError.Offline("connection refused"))
                graph.captureMetrics().shouldBeRight() shouldBe 0
            }
        }

        When("a capture waits in the queue, the session expires and the developer signs in to another account") {
            graph.contributions.upsertAll(listOf(commit { sha = "f00dcafe1234" })).shouldBeRight()
            graph.captureMetrics().shouldBeRight() shouldBe 1
            graph.cloud.latestErrors += CloudError.Unauthenticated
            graph.cloud.refreshErrors += CloudError.SessionExpired
            graph.pullMetricsFromCloud() shouldBe CloudPullOutcome.Deferred(CloudError.SessionExpired)
            graph.cloud.account = graph.cloud.account.copy(id = CloudAccountId("dev-2"), email = "ana@example.com")
            graph.cloud.snapshots.clear()
            graph.signIn(SignInToCloud.Command(CloudSettings.DEFAULT_API_URL, "ana@example.com", "correct-horse-battery")).shouldBeRight()

            Then("nothing of the previous session is left to send or to compare with, so the new account gets every module") {
                graph.pendingMetrics.pending().shouldBeRight().shouldBeEmpty()
                graph.cloudMetrics.heldIds().shouldBeRight().shouldBeEmpty()
                graph.pullMetricsFromCloud() shouldBe CloudPullOutcome.UpToDate
                graph.captureMetrics().shouldBeRight() shouldBe 5
            }
        }

        When("the developer signs out") {
            graph.signOut().shouldBeRight()

            Then("the copy of the account's metrics is forgotten with the session") {
                graph.cloudMetrics.heldIds().shouldBeRight().shouldBeEmpty()
            }
        }
    }

    Given("an account holding more captures than one download asks for, one of them unreadable") {
        val graph = TestGraph()
        graph.withDeveloper()
        graph.signIn(SignInToCloud.Command(CloudSettings.DEFAULT_API_URL, "luis@example.com", "correct-horse-battery")).shouldBeRight()
        graph.setMetricsSharing(true).shouldBeRight()
        graph.captureMetrics().shouldBeRight()
        val overview = graph.pendingMetrics.pending().shouldBeRight().first { it.module == MetricsModule.Overview }
        (1..45).forEach { sprint ->
            graph.cloud.pushFromAnotherDesktop(overview.copy(idempotencyKey = IdempotencyKey("desktop-other-%015d".format(sprint)), sprintIds = setOf(SprintId("S$sprint"))))
        }
        graph.cloud.answeredBodies[RemoteSnapshotId("snapshot-7")] = "{}"
        val outcome = graph.pullMetricsFromCloud()

        Then("it asks in batches of 20 and keeps every capture that fits the contract") {
            graph.cloud.fetches.map { it.size } shouldBe listOf(20, 20, 5)
            outcome shouldBe CloudPullOutcome.Downloaded(44)
            graph.cloudMetrics.heldIds().shouldBeRight() shouldHaveSize 44
        }
    }

    Given("the sync cycle's cloud step") {
        val graph = TestGraph()
        graph.withDeveloper()

        Then("with sending off it does nothing") {
            graph.syncMetricsToCloud() shouldBe CloudSyncOutcome.Disabled
            graph.pendingMetrics.pending().shouldBeRight().shouldBeEmpty()
        }
        Then("with sending on but no session it says so and sends nothing") {
            graph.settings.save(graph.settings.load().shouldBeRight().let { it.withCloud(it.cloud.withMetricsSharing(true)) }).shouldBeRight()
            graph.syncMetricsToCloud() shouldBe CloudSyncOutcome.NotSignedIn
            graph.cloud.pushes.shouldBeEmpty()
        }
        Then("signed in and sending, it captures and sends; offline, it keeps the queue and still answers") {
            graph.signIn(SignInToCloud.Command(CloudSettings.DEFAULT_API_URL, "luis@example.com", "correct-horse-battery")).shouldBeRight()
            graph.setMetricsSharing(true).shouldBeRight()
            graph.syncMetricsToCloud() shouldBe CloudSyncOutcome.Sent(PublishReport(published = 5, rejected = 0, remaining = 0, stoppedBy = null))
            graph.contributions.upsertAll(listOf(commit { sha = "f00dcafe1234" })).shouldBeRight()
            graph.cloud.offline = true
            graph.syncMetricsToCloud() shouldBe CloudSyncOutcome.Sent(PublishReport(0, 0, 1, CloudError.Offline("connection refused")))
        }
    }
})
