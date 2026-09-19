package com.perf.application.usecase

import com.perf.domain.error.SystemError
import com.perf.domain.event.DomainEvent.IntegrationEvent.CliDetected
import com.perf.domain.model.AccessMethod
import com.perf.domain.model.BoardId
import com.perf.domain.model.CliAuth
import com.perf.domain.model.CliInstaller
import com.perf.domain.model.CliTool
import com.perf.domain.model.CliToolName
import com.perf.domain.model.JiraCliSetup
import com.perf.domain.model.SecretKey
import com.perf.domain.model.SourceSystem
import io.kotest.assertions.arrow.core.shouldBeLeft
import io.kotest.assertions.arrow.core.shouldBeRight
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf

class CliSetupSpec : BehaviorSpec({
    val brew = CliInstaller("Homebrew", listOf("brew", "install", "jira-cli"))
    val jira = CliTool(CliToolName.Jira, "1.7.0", "/opt/homebrew/bin/jira")

    Given("jira-cli missing but installable") {
        val graph = TestGraph()
        graph.cliSetup.installers = mapOf(CliToolName.Jira to brew)
        graph.cliSetup.onInstall = { graph.cli.installed = graph.cli.installed + (CliToolName.Jira to jira) }

        Then("detection offers the installer") {
            val detection = graph.detectCliTools().shouldBeRight().first { it.tool == CliToolName.Jira }
            detection.installed.shouldBeNull()
            detection.installer shouldBe brew
        }
        When("the user accepts the installation") {
            val installed = graph.installCliTool(CliToolName.Jira).shouldBeRight()
            Then("the tool is installed, located and announced") {
                installed shouldBe jira
                graph.cliSetup.installed shouldBe listOf(CliToolName.Jira)
                graph.bus.of<CliDetected>().single().tool shouldBe jira
            }
        }
    }

    Given("no installer on this machine") {
        val graph = TestGraph()
        Then("installation is refused as not supported without touching anything") {
            graph.installCliTool(CliToolName.Gh).shouldBeLeft().shouldBeInstanceOf<SystemError.NotSupported>()
            graph.cliSetup.installed shouldHaveSize 0
        }
    }

    Given("jira-cli installed and a complete setup") {
        val graph = TestGraph()
        graph.cli.installed = mapOf(CliToolName.Jira to jira)
        graph.cli.auth = mapOf(CliToolName.Jira to CliAuth.Authenticated("luis@example.com"))
        graph.cliSetup.boardId = BoardId("42")
        val setup = JiraCliSetup("https://x.atlassian.net/", "luis@example.com", "tok", "cus", "CUS board")

        When("configured through the app") {
            val identity = graph.setUpJiraCli(setup).shouldBeRight()
            Then("credentials are stored, jira init receives normalised values, and the integration is enabled by CLI with the resolved board") {
                graph.secrets.get(SecretKey.token(SourceSystem.Jira)).shouldBeRight() shouldBe "luis@example.com:tok"
                graph.cliSetup.configured.single() shouldBe JiraCliSetup("https://x.atlassian.net", "luis@example.com", "tok", "CUS", "CUS board")
                val integration = graph.settings.load().shouldBeRight().integration(SourceSystem.Jira)
                integration.enabled shouldBe true
                integration.accessMethod shouldBe AccessMethod.Cli
                integration.boardId shouldBe BoardId("42")
                integration.instanceUrl shouldBe "https://x.atlassian.net"
                integration.organisation shouldBe "CUS"
                identity.login shouldBe "luis@example.com"
                graph.developers.me().shouldBeRight().shouldNotBeNull().identity(SourceSystem.Jira).shouldNotBeNull()
            }
        }
    }

    Given("an incomplete setup") {
        val graph = TestGraph()
        Then("it is refused before storing anything") {
            graph.setUpJiraCli(JiraCliSetup("", "a", "b", "c", "d")).shouldBeLeft()
            graph.secrets.get(SecretKey.token(SourceSystem.Jira)).shouldBeRight().shouldBeNull()
            graph.cliSetup.configured shouldHaveSize 0
        }
    }
})
