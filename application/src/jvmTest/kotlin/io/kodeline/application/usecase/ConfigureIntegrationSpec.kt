package io.kodeline.application.usecase

import io.kodeline.domain.error.SourceControlError
import io.kodeline.domain.error.SyncError
import io.kodeline.domain.event.DomainEvent.IntegrationEvent.AccessMethodChanged
import io.kodeline.domain.model.AccessMethod
import io.kodeline.domain.model.BoardId
import io.kodeline.domain.model.RepositoryRef
import io.kodeline.domain.model.SecretKey
import io.kodeline.domain.model.SourceSystem
import io.kotest.assertions.arrow.core.shouldBeLeft
import io.kotest.assertions.arrow.core.shouldBeRight
import io.kotest.core.spec.IsolationMode
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf

class ConfigureIntegrationSpec : BehaviorSpec({
    isolationMode = IsolationMode.InstancePerLeaf

    Given("GitHub configured through the API with a token") {
        val graph = TestGraph()
        val command = ConfigureIntegration.Command(SourceSystem.GitHub, AccessMethod.Api, organisation = "kodeline", token = " ghp_secret ")

        When("configured") {
            val identity = graph.configureIntegration(command).shouldBeRight()

            Then("the token is in the secret store, never in settings, after whoAmI and a search of the organisation validated it") {
                graph.secrets.get(SecretKey.token(SourceSystem.GitHub)).shouldBeRight() shouldBe "ghp_secret"
                graph.github.calls shouldBe listOf("whoAmI", "mergeRequests")
                graph.resolver.candidates.single().let { (candidate, token) -> candidate.organisation to token } shouldBe ("kodeline" to "ghp_secret")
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
                graph.resolver.candidates.single().first.accessMethod shouldBe AccessMethod.Cli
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

    Given("a GitHub integration that works") {
        val graph = TestGraph()
        graph.configureIntegration(ConfigureIntegration.Command(SourceSystem.GitHub, AccessMethod.Api, organisation = "kodeline", token = "ghp_good")).shouldBeRight()

        When("reconfigured with a token the source rejects") {
            graph.github.failure = SourceControlError.Unauthorized
            val error = graph.configureIntegration(ConfigureIntegration.Command(SourceSystem.GitHub, AccessMethod.Api, organisation = "other", token = "bad")).shouldBeLeft()
            Then("the error surfaces and nothing is written: the working integration and its token stay") {
                error.shouldBeInstanceOf<SyncError.SourceControl>().error shouldBe SourceControlError.Unauthorized
                val integration = graph.settings.load().shouldBeRight().integration(SourceSystem.GitHub)
                integration.enabled shouldBe true
                integration.organisation shouldBe "kodeline"
                graph.secrets.get(SecretKey.token(SourceSystem.GitHub)).shouldBeRight() shouldBe "ghp_good"
            }
        }
        When("reconfigured for an organisation the token cannot see") {
            val unknown = RepositoryRef(SourceSystem.GitHub, "nope", "")
            graph.github.failingCalls = mapOf("mergeRequests" to SourceControlError.NotFound(unknown))
            val error = graph.configureIntegration(ConfigureIntegration.Command(SourceSystem.GitHub, AccessMethod.Api, organisation = "nope")).shouldBeLeft()
            Then("the search refuses it before anything is saved, with the stored token reused") {
                error.shouldBeInstanceOf<SyncError.SourceControl>().error shouldBe SourceControlError.NotFound(unknown)
                graph.resolver.candidates.last().second shouldBe "ghp_good"
                graph.settings.load().shouldBeRight().integration(SourceSystem.GitHub).organisation shouldBe "kodeline"
            }
        }
    }
})
