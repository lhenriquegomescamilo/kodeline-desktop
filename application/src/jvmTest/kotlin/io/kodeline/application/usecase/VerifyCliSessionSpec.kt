package io.kodeline.application.usecase

import io.kodeline.domain.error.SourceControlError
import io.kodeline.domain.error.SyncError
import io.kodeline.domain.model.AccessMethod
import io.kodeline.domain.model.CliToolName
import io.kodeline.domain.model.SourceSystem
import io.kotest.assertions.arrow.core.shouldBeLeft
import io.kotest.assertions.arrow.core.shouldBeRight
import io.kotest.core.spec.IsolationMode
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf

class VerifyCliSessionSpec : BehaviorSpec({
    isolationMode = IsolationMode.InstancePerLeaf

    Given("glab signed in on a self-hosted instance that is not saved yet") {
        val graph = TestGraph()
        val verify = VerifyCliSession(graph.resolver)

        When("the session is verified for that instance") {
            val identity = verify(SourceSystem.GitLab, " https://gitlab.example.com/ ").shouldBeRight()
            Then("a CLI port for that instance answers who is signed in, and nothing is saved") {
                identity.login shouldBe "lcamilo-gl"
                val (candidate, token) = graph.resolver.candidates.single()
                candidate.accessMethod shouldBe AccessMethod.Cli
                candidate.instanceUrl shouldBe "https://gitlab.example.com"
                token shouldBe null
                graph.settings.load().shouldBeRight().integration(SourceSystem.GitLab).enabled shouldBe false
            }
        }
        When("glab is not signed in there") {
            graph.gitlab.failure = SourceControlError.CliFailed(CliToolName.Glab, 1, "glab: not logged in")
            Then("the CLI's own answer comes back") {
                verify(SourceSystem.GitLab, "https://gitlab.example.com").shouldBeLeft().shouldBeInstanceOf<SyncError.SourceControl>().error
                    .shouldBeInstanceOf<SourceControlError.CliFailed>().stderr shouldBe "glab: not logged in"
            }
        }
    }
})
