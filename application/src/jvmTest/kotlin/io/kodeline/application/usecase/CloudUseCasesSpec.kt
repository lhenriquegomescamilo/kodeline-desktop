package io.kodeline.application.usecase

import io.kodeline.application.readmodel.CloudSyncOutcome
import io.kodeline.application.readmodel.PublishReport
import io.kodeline.domain.dsl.commit
import io.kodeline.domain.error.CloudError
import io.kodeline.domain.event.DomainEvent
import io.kodeline.application.cloud.CloudServer
import io.kodeline.domain.model.CloudSettings
import io.kodeline.domain.model.KodelineServer
import io.kodeline.domain.model.MetricsModule
import io.kodeline.domain.model.SecretKey
import io.kotest.assertions.arrow.core.shouldBeLeft
import io.kotest.assertions.arrow.core.shouldBeRight
import io.kotest.core.spec.IsolationMode
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import kotlinx.serialization.json.Json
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
            val signIn = SignInToCloud(graph.cloud, graph.keeper, production, graph.settings, graph.bus, graph.clock)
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
