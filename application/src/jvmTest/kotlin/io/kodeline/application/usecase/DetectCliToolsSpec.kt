package io.kodeline.application.usecase

import io.kodeline.application.readmodel.CliState
import io.kodeline.domain.event.DomainEvent.IntegrationEvent.AccessMethodChanged
import io.kodeline.domain.event.DomainEvent.IntegrationEvent.CliDetected
import io.kodeline.domain.model.AccessMethod
import io.kodeline.domain.model.CliAuth
import io.kodeline.domain.model.CliTool
import io.kodeline.domain.model.CliToolName
import io.kodeline.domain.model.SourceSystem
import io.kotest.assertions.arrow.core.shouldBeRight
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe

class DetectCliToolsSpec : BehaviorSpec({
    val gh = CliTool(CliToolName.Gh, "2.60.0", "/opt/homebrew/bin/gh")
    val glab = CliTool(CliToolName.Glab, "1.50.0", "/opt/homebrew/bin/glab")

    Given("gh authenticated, glab installed but not authenticated, jira absent, every source on API") {
        val graph = TestGraph()
        graph.cli.installed = mapOf(CliToolName.Gh to gh, CliToolName.Glab to glab)
        graph.cli.auth = mapOf(CliToolName.Gh to CliAuth.Authenticated("lcamilo"))

        When("tools are detected") {
            val detections = graph.detectCliTools().shouldBeRight()

            Then("each tool shows what was found, and no source changes its access method") {
                detections.map { it.tool to it.state } shouldBe listOf(
                    CliToolName.Gh to CliState.DetectedNotChosen,
                    CliToolName.Glab to CliState.DetectedNotChosen,
                    CliToolName.Jira to CliState.NotFound,
                )
                detections.first().auth shouldBe CliAuth.Authenticated("lcamilo")
                graph.settings.load().shouldBeRight().accessMethod(SourceSystem.GitHub) shouldBe AccessMethod.Api
                graph.bus.of<AccessMethodChanged>() shouldHaveSize 0
            }
            Then("CliDetected is published per installed tool") {
                graph.bus.of<CliDetected>().map { it.tool } shouldBe listOf(gh, glab)
            }
        }
    }

    Given("GitHub configured by CLI") {
        val graph = TestGraph()
        graph.settings.save(graph.settings.load().shouldBeRight().withAccessMethod(SourceSystem.GitHub, AccessMethod.Cli)).shouldBeRight()
        graph.cli.installed = mapOf(CliToolName.Gh to gh)
        Then("gh shows as in use") {
            graph.detectCliTools().shouldBeRight().first().state shouldBe CliState.DetectedInUse
        }
    }

    Given("a locator that fails for one tool") {
        val graph = TestGraph()
        graph.cli.failing = setOf(CliToolName.Jira)
        Then("the failure is reported on that detection and the others still run") {
            val detections = graph.detectCliTools().shouldBeRight()
            detections shouldHaveSize 3
            detections.last().error.shouldNotBeNull()
            detections.last().state shouldBe CliState.NotFound
        }
    }
})
