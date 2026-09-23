package io.kodeline.application.usecase

import io.kodeline.domain.error.SourceControlError
import io.kodeline.domain.error.SyncError
import io.kodeline.domain.event.DomainEvent.IntegrationEvent.AccessMethodChanged
import io.kodeline.domain.model.AccessMethod
import io.kodeline.domain.model.BoardId
import io.kodeline.domain.model.SecretKey
import io.kodeline.domain.model.SourceSystem
import io.kotest.assertions.arrow.core.shouldBeLeft
import io.kotest.assertions.arrow.core.shouldBeRight
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf

class ConfigureIntegrationSpec : BehaviorSpec({
    Given("GitHub configured through the API with a token") {
        val graph = TestGraph()
        val command = ConfigureIntegration.Command(SourceSystem.GitHub, AccessMethod.Api, organisation = "kodeline", token = " ghp_secret ")

        When("configured") {
            val identity = graph.configureIntegration(command).shouldBeRight()

            Then("the token is in the secret store, never in settings, and whoAmI validated it") {
                graph.secrets.get(SecretKey.token(SourceSystem.GitHub)).shouldBeRight() shouldBe "ghp_secret"
                graph.github.calls shouldBe listOf("whoAmI")
                identity.login shouldBe "lcamilo"
            }
            Then("the integration is enabled and the identity linked to the developer") {
                val integration = graph.settings.load().shouldBeRight().integration(SourceSystem.GitHub)
                integration.enabled shouldBe true
                integration.organisation shouldBe "kodeline"
                graph.developers.me().shouldBeRight().shouldNotBeNull().identity(SourceSystem.GitHub) shouldBe identity
            }
            Then("no access method change is published because API was already the method") {
                graph.bus.of<AccessMethodChanged>() shouldHaveSize 0
            }
        }
    }

    Given("Jira configured through the CLI") {
        val graph = TestGraph()
        When("configured with a board") {
            graph.configureIntegration(ConfigureIntegration.Command(SourceSystem.Jira, AccessMethod.Cli, instanceUrl = "https://x.atlassian.net/", boardId = BoardId("12"))).shouldBeRight()
            Then("no token is needed, the URL is normalised and the method change is published") {
                val integration = graph.settings.load().shouldBeRight().integration(SourceSystem.Jira)
                integration.instanceUrl shouldBe "https://x.atlassian.net"
                integration.boardId shouldBe BoardId("12")
                graph.resolver.requested shouldBe listOf(SourceSystem.Jira to AccessMethod.Cli)
                graph.bus.of<AccessMethodChanged>() shouldBe listOf(AccessMethodChanged(SourceSystem.Jira, AccessMethod.Cli, graph.now))
            }
        }
    }

    Given("API access without any token") {
        val graph = TestGraph()
        Then("it is refused before touching the source") {
            graph.configureIntegration(ConfigureIntegration.Command(SourceSystem.GitLab, AccessMethod.Api)).shouldBeLeft().shouldBeInstanceOf<SyncError.NotConfigured>()
            graph.gitlab.calls shouldHaveSize 0
        }
    }

    Given("a source that rejects the credentials") {
        val graph = TestGraph()
        graph.github.failure = SourceControlError.Unauthorized
        When("configured") {
            val error = graph.configureIntegration(ConfigureIntegration.Command(SourceSystem.GitHub, AccessMethod.Api, organisation = "kodeline", token = "bad")).shouldBeLeft()
            Then("the error surfaces, the values are kept but the integration stays disabled") {
                error.shouldBeInstanceOf<SyncError.SourceControl>().error shouldBe SourceControlError.Unauthorized
                val integration = graph.settings.load().shouldBeRight().integration(SourceSystem.GitHub)
                integration.enabled shouldBe false
                integration.organisation shouldBe "kodeline"
            }
        }
    }
})
