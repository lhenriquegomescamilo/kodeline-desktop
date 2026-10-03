package io.kodeline.ui.presentation.screens.settings

import io.kodeline.application.readmodel.CliDetection
import io.kodeline.application.readmodel.IntegrationStatus
import io.kodeline.application.readmodel.JiraBoardTree
import io.kodeline.domain.error.IssueTrackerError
import io.kodeline.domain.error.SourceControlError
import io.kodeline.domain.error.SyncError
import io.kodeline.domain.model.AccessMethod
import io.kodeline.domain.model.BoardId
import io.kodeline.domain.model.CliAuth
import io.kodeline.domain.model.CliTool
import io.kodeline.domain.model.CliToolName
import io.kodeline.domain.model.IntegrationSettings
import io.kodeline.domain.model.JiraBoard
import io.kodeline.domain.model.RepositoryRef
import io.kodeline.domain.model.Settings
import io.kodeline.domain.model.SourceIdentity
import io.kodeline.domain.model.SourceSystem
import io.kodeline.ui.presentation.Strings
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kodeline.ui.presentation.screens.settings.WizardStep
import io.kodeline.ui.presentation.screens.settings.WizardProblem
import io.kodeline.ui.presentation.screens.settings.WizardState
import io.kodeline.ui.presentation.screens.settings.wizardSteps
import io.kodeline.ui.presentation.screens.settings.wizardFor
import io.kodeline.ui.presentation.screens.settings.nextBlockedBy
import io.kodeline.ui.presentation.screens.settings.tokenLinks
import io.kodeline.ui.presentation.screens.settings.cliLoginCommand
import io.kodeline.ui.presentation.screens.settings.integrationErrorText
import io.kodeline.ui.presentation.screens.settings.integrationSummary

class IntegrationWizardSpec : BehaviorSpec({
    val gh = CliTool(CliToolName.Gh, "2.60.0", "/opt/homebrew/bin/gh")
    val jiraCli = CliTool(CliToolName.Jira, "1.5.0", "/opt/homebrew/bin/jira")
    fun detected(tool: CliTool, auth: CliAuth = CliAuth.NotAuthenticated) = CliDetection(tool.name, tool, auth, inUse = false, error = null)
    fun status(
        settings: Settings = Settings(),
        cli: List<CliDetection> = emptyList(),
        identities: Map<SourceSystem, SourceIdentity> = emptyMap(),
        storedTokens: Set<SourceSystem> = emptySet(),
    ) = IntegrationStatus(settings, identities, emptyMap(), cli, storedTokens)
    val board = JiraBoard(BoardId("42"), "CUS board", "scrum", "CUS")

    Given("the steps of each source") {
        Then("only Jira has the board step") {
            wizardSteps(SourceSystem.Jira) shouldBe listOf(WizardStep.Method, WizardStep.Where, WizardStep.Credentials, WizardStep.Board, WizardStep.Test)
            wizardSteps(SourceSystem.GitHub) shouldBe listOf(WizardStep.Method, WizardStep.Where, WizardStep.Credentials, WizardStep.Test)
        }
        Then("moving stays within them") {
            WizardState(SourceSystem.GitHub, AccessMethod.Api, step = WizardStep.Credentials).moved(1).step shouldBe WizardStep.Test
            WizardState(SourceSystem.Jira, AccessMethod.Api, step = WizardStep.Credentials).moved(1).step shouldBe WizardStep.Board
            WizardState(SourceSystem.GitHub, AccessMethod.Api).moved(-1).step shouldBe WizardStep.Method
        }
    }

    Given("a wizard opened from the saved settings") {
        Then("a source not configured yet comes on CLI only when its tool is signed in") {
            wizardFor(SourceSystem.GitHub, status(cli = listOf(detected(gh, CliAuth.Authenticated("lcamilo"))))).method shouldBe AccessMethod.Cli
            wizardFor(SourceSystem.GitHub, status(cli = listOf(detected(gh)))).method shouldBe AccessMethod.Api
        }
        Then("a configured source keeps its method, whatever the CLI says") {
            val settings = Settings().withIntegration(IntegrationSettings(SourceSystem.GitHub, enabled = true, organisation = "kodeline"))
            val wizard = wizardFor(SourceSystem.GitHub, status(settings, cli = listOf(detected(gh, CliAuth.Authenticated("lcamilo")))))
            wizard.method shouldBe AccessMethod.Api
            wizard.organisation shouldBe "kodeline"
        }
        Then("Jira brings back the site, the e-mail, the stored token and the saved board") {
            val settings = Settings().withIntegration(IntegrationSettings(SourceSystem.Jira, enabled = true, organisation = "CUS", instanceUrl = "https://x.atlassian.net", boardId = BoardId("42")))
            val wizard = wizardFor(
                SourceSystem.Jira,
                status(settings, identities = mapOf(SourceSystem.Jira to SourceIdentity(SourceSystem.Jira, "acc-1", "luis@example.com")), storedTokens = setOf(SourceSystem.Jira)),
            )
            wizard.instanceUrl shouldBe "https://x.atlassian.net"
            wizard.login shouldBe "luis@example.com"
            wizard.tokenStored shouldBe true
            wizard.savedBoard shouldBe BoardId("42")
            wizard.organisation shouldBe ""
        }
    }

    Given("what blocks Seguinte") {
        Then("the organisation, the group or the site on their step") {
            nextBlockedBy(WizardState(SourceSystem.GitHub, AccessMethod.Api, step = WizardStep.Where), status()) shouldBe Strings.lockedFillOrganisation
            nextBlockedBy(WizardState(SourceSystem.GitLab, AccessMethod.Api, step = WizardStep.Where), status()) shouldBe Strings.lockedFillGroup
            nextBlockedBy(WizardState(SourceSystem.Jira, AccessMethod.Api, step = WizardStep.Where), status()) shouldBe Strings.lockedFillSite
            nextBlockedBy(WizardState(SourceSystem.GitHub, AccessMethod.Api, step = WizardStep.Where, organisation = "kodeline"), status()) shouldBe null
        }
        Then("by API, a token typed or already in the keychain") {
            val credentials = WizardState(SourceSystem.GitHub, AccessMethod.Api, step = WizardStep.Credentials)
            nextBlockedBy(credentials, status()) shouldBe Strings.lockedFillToken
            nextBlockedBy(credentials.copy(tokenStored = true), status()) shouldBe null
            nextBlockedBy(credentials.copy(token = "ghp_x"), status()) shouldBe null
        }
        Then("by CLI, the tool installed and its session verified") {
            val credentials = WizardState(SourceSystem.GitHub, AccessMethod.Cli, step = WizardStep.Credentials)
            nextBlockedBy(credentials, status()) shouldBe Strings.lockedCliNotFound.replace("%s", "gh")
            nextBlockedBy(credentials, status(cli = listOf(detected(gh)))) shouldBe Strings.lockedVerifyCli.replace("%s", "gh")
            nextBlockedBy(credentials.copy(verified = SourceIdentity(SourceSystem.GitHub, "77", "lcamilo")), status(cli = listOf(detected(gh)))) shouldBe null
        }
        Then("Jira asks the e-mail and the token by either method, and jira-cli installed by CLI") {
            val credentials = WizardState(SourceSystem.Jira, AccessMethod.Cli, step = WizardStep.Credentials, instanceUrl = "https://x.atlassian.net")
            nextBlockedBy(credentials, status(cli = listOf(detected(jiraCli)))) shouldBe Strings.lockedFillJiraCredentials
            val filled = credentials.copy(login = "luis@example.com", token = "tok")
            nextBlockedBy(filled, status()) shouldBe Strings.lockedCliNotFound.replace("%s", "jira")
            nextBlockedBy(filled, status(cli = listOf(detected(jiraCli)))) shouldBe null
        }
        Then("a board on the board step") {
            val boards = WizardState(SourceSystem.Jira, AccessMethod.Api, step = WizardStep.Board)
            nextBlockedBy(boards, status()) shouldBe Strings.lockedPickBoard
            nextBlockedBy(boards.copy(board = board), status()) shouldBe null
        }
    }

    Given("an edit in the wizard") {
        val verified = SourceIdentity(SourceSystem.GitLab, "88", "lcamilo-gl")
        val wizard = WizardState(
            SourceSystem.GitLab, AccessMethod.Cli, instanceUrl = "https://gitlab.example.com", organisation = "acme", verified = verified,
            tree = JiraBoardTree(emptyList(), listOf(board)), board = board, error = WizardProblem("x", null),
        )
        Then("another instance forgets the verified session and the boards, and the error") {
            val edited = wizard.edited { it.copy(instanceUrl = "https://gitlab.other.com") }
            edited.verified shouldBe null
            edited.tree shouldBe null
            edited.board shouldBe null
            edited.error shouldBe null
        }
        Then("another group keeps them") {
            val edited = wizard.edited { it.copy(organisation = "acme/team") }
            edited.verified shouldBe verified
            edited.board shouldBe board
        }
    }

    Given("where to create the token and how to sign the CLI in") {
        Then("GitHub offers the fine-grained page and the classic one with repo ticked") {
            tokenLinks(SourceSystem.GitHub, "").map { it.url } shouldBe listOf(
                "https://github.com/settings/personal-access-tokens/new",
                "https://github.com/settings/tokens/new?scopes=repo&description=Kodeline",
            )
        }
        Then("GitLab opens on the instance with read_api ticked, gitlab.com when blank") {
            tokenLinks(SourceSystem.GitLab, "https://gitlab.example.com/").single().url shouldBe "https://gitlab.example.com/-/user_settings/personal_access_tokens?name=Kodeline&scopes=read_api"
            tokenLinks(SourceSystem.GitLab, "").single().url shouldBe "https://gitlab.com/-/user_settings/personal_access_tokens?name=Kodeline&scopes=read_api"
        }
        Then("glab signs in on the instance's host; jira-cli is configured by the app") {
            cliLoginCommand(SourceSystem.GitHub, "") shouldBe "gh auth login --web"
            cliLoginCommand(SourceSystem.GitLab, "https://gitlab.example.com") shouldBe "glab auth login --hostname gitlab.example.com"
            cliLoginCommand(SourceSystem.Jira, "https://x.atlassian.net") shouldBe null
        }
    }

    Given("a failed test, verification or board search") {
        Then("each says what to fix and where") {
            integrationErrorText(SyncError.SourceControl(SourceControlError.Unauthorized), SourceSystem.GitHub).review shouldBe WizardStep.Credentials
            integrationErrorText(SyncError.SourceControl(SourceControlError.Forbidden("needs read_api")), SourceSystem.GitLab).let {
                it.review shouldBe WizardStep.Credentials
                it.text shouldContain "needs read_api"
            }
            integrationErrorText(SyncError.SourceControl(SourceControlError.NotFound(RepositoryRef(SourceSystem.GitHub, "kodeline", ""))), SourceSystem.GitHub) shouldBe
                WizardProblem(Strings.errNotFound.replace("%s", "kodeline"), WizardStep.Where)
            integrationErrorText(SyncError.SourceControl(SourceControlError.CliFailed(CliToolName.Glab, 1, "glab: not logged in")), SourceSystem.GitLab).text shouldContain "glab: not logged in"
            integrationErrorText(SyncError.IssueTracker(IssueTrackerError.Unauthorized), SourceSystem.Jira) shouldBe WizardProblem(Strings.errJiraUnauthorized, WizardStep.Credentials)
        }
        Then("a temporary failure has nothing to review: try again") {
            integrationErrorText(SyncError.SourceControl(SourceControlError.Network("timeout")), SourceSystem.GitHub).review shouldBe null
        }
    }

    Given("the card of a source") {
        Then("not configured, it points to the wizard") {
            integrationSummary(IntegrationSettings(SourceSystem.GitHub), null) shouldBe listOf(Strings.notConfiguredYet)
        }
        Then("configured, it says how, where and as whom") {
            val gitlab = IntegrationSettings(SourceSystem.GitLab, enabled = true, accessMethod = AccessMethod.Cli, organisation = "acme", instanceUrl = "https://gitlab.example.com")
            integrationSummary(gitlab, SourceIdentity(SourceSystem.GitLab, "88", "lcamilo-gl")) shouldBe listOf(
                Strings.accessCli.replace("%s", "glab") + " · " + Strings.summaryGroup.replaceFirst("%s", "gitlab.example.com").replaceFirst("%s", "acme"),
                Strings.connectedAs.replace("%s", "lcamilo-gl"),
            )
        }
    }
})
