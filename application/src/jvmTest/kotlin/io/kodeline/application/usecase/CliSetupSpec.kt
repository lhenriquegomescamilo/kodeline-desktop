package io.kodeline.application.usecase

import io.kodeline.domain.error.SystemError
import io.kodeline.domain.event.DomainEvent.IntegrationEvent.CliDetected
import io.kodeline.domain.model.AccessMethod
import io.kodeline.domain.model.BoardId
import io.kodeline.domain.model.CliAuth
import io.kodeline.domain.model.CliInstaller
import io.kodeline.domain.model.CliTool
import io.kodeline.domain.model.CliToolName
import io.kodeline.domain.model.JiraBoard
import io.kodeline.domain.model.JiraCliSetup
import io.kodeline.domain.model.JiraProject
import io.kodeline.domain.model.SecretKey
import io.kodeline.domain.model.SourceSystem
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
        val setup = SetUpJira.Command(AccessMethod.Cli, "https://x.atlassian.net/", "luis@example.com", "tok", JiraBoard(BoardId("42"), "CUS board", "scrum", "CUS"))

        When("configured through the app by CLI") {
            val identity = graph.setUpJira(setup).shouldBeRight()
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

    Given("boards listed before anything is saved") {
        val graph = TestGraph()
        graph.jira.projects = listOf(JiraProject("OPS", "Operations"), JiraProject("CUS", "Customer"), JiraProject("EMPTY", "No boards"))
        graph.jira.boards = listOf(
            JiraBoard(BoardId("41"), "OPS kanban", "kanban", "OPS"), JiraBoard(BoardId("42"), "CUS board", "scrum", "CUS"),
            JiraBoard(BoardId("43"), "Archived board", "scrum", "OLD"), JiraBoard(BoardId("7"), "Loose", "kanban"),
        )

        When("the user asks for the boards with a board URL pasted as the site") {
            val tree = graph.listJiraBoards("x.atlassian.net/jira/software/c/projects/CUS/boards/93", " luis@example.com ", "tok").shouldBeRight()
            Then("an API port is built for that site and credentials, nothing saved, and boards come grouped by project") {
                graph.resolver.candidates.map { (settings, credentials) -> Triple(settings.accessMethod, settings.instanceUrl, credentials) } shouldBe
                    listOf(Triple(AccessMethod.Api, "https://x.atlassian.net", "luis@example.com:tok"))
                tree.projects.map { it.project.label to it.boards.map { b -> b.name } } shouldBe listOf(
                    "CUS · Customer" to listOf("CUS board"),
                    "OLD" to listOf("Archived board"),
                    "OPS · Operations" to listOf("OPS kanban"),
                )
                tree.unassigned.map { it.name } shouldBe listOf("Loose")
                tree.boardCount shouldBe 4
                graph.settings.load().shouldBeRight().integration(SourceSystem.Jira).enabled shouldBe false
            }
        }
        When("a board is picked and the setup runs by API") {
            val identity = graph.setUpJira(SetUpJira.Command(AccessMethod.Api, "x.atlassian.net", "luis@example.com", "tok", JiraBoard(BoardId("42"), "CUS board", "scrum", "CUS"))).shouldBeRight()
            Then("the site is normalised, the picked board is stored, and nothing touches jira-cli") {
                identity.login shouldBe "luis@example.com"
                val integration = graph.settings.load().shouldBeRight().integration(SourceSystem.Jira)
                integration.enabled shouldBe true
                integration.accessMethod shouldBe AccessMethod.Api
                integration.instanceUrl shouldBe "https://x.atlassian.net"
                integration.boardId shouldBe BoardId("42")
                integration.organisation shouldBe "CUS"
                graph.cliSetup.configured shouldHaveSize 0
            }
        }
        When("the setup runs by CLI with a board that has no project key") {
            Then("it is refused, because jira init needs the project") {
                graph.setUpJira(SetUpJira.Command(AccessMethod.Cli, "x.atlassian.net", "luis@example.com", "tok", JiraBoard(BoardId("7"), "Loose", "kanban"))).shouldBeLeft()
            }
        }
    }

    Given("an incomplete setup") {
        val graph = TestGraph()
        Then("it is refused before storing anything") {
            graph.setUpJira(SetUpJira.Command(AccessMethod.Cli, "", "a", "b", JiraBoard(BoardId("1"), "x", "scrum", "X"))).shouldBeLeft()
            graph.secrets.get(SecretKey.token(SourceSystem.Jira)).shouldBeRight().shouldBeNull()
            graph.cliSetup.configured shouldHaveSize 0
        }
    }
})
