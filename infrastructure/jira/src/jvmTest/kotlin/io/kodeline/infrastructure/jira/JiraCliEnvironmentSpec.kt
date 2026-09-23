package io.kodeline.infrastructure.jira

import io.kodeline.testing.ScriptedCommandRunner
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.shouldBe

class JiraCliEnvironmentSpec : BehaviorSpec({
    Given("credentials in the secret store") {
        val runner = ScriptedCommandRunner { ScriptedCommandRunner.ok("luis@example.com\n") }
        val tracker = JiraCliIssueTracker(runner, credentials = { "luis@example.com:tok-123" })
        When("jira-cli is invoked") {
            tracker.whoAmI()
            Then("the API token travels as JIRA_API_TOKEN, never as an argument") {
                runner.environments.first() shouldBe mapOf("JIRA_API_TOKEN" to "tok-123")
                runner.calls.first().any { it.contains("tok-123") } shouldBe false
            }
        }
    }
    Given("no credentials") {
        val runner = ScriptedCommandRunner { ScriptedCommandRunner.ok("luis@example.com\n") }
        Then("the process environment stays untouched") {
            JiraCliIssueTracker(runner).whoAmI()
            runner.environments.first() shouldBe emptyMap()
        }
    }
})
