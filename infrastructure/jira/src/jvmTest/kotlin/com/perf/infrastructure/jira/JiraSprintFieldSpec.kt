package com.perf.infrastructure.jira

import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.shouldBe
import kotlinx.serialization.json.jsonObject

class JiraSprintFieldSpec : BehaviorSpec({
    Given("issue fields with the Sprint custom field as an array of sprint objects") {
        val fields = jiraJson.parseToJsonElement(
            """{"summary":"x","customfield_10020":[{"id":10968,"name":"CUS Sprint 57","state":"closed","boardId":93},{"id":11305,"name":"CUS Sprint 58","state":"active","boardId":93}],"customfield_10039":3.0}""",
        ).jsonObject
        Then("the active sprint wins") { fields.sprintId() shouldBe "11305" }
        Then("story points read from the configured field") { fields.storyPoints("customfield_10039") shouldBe 3 }
    }
    Given("only closed sprints in the field") {
        val fields = jiraJson.parseToJsonElement("""{"customfield_10020":[{"id":100,"name":"S1","state":"closed"},{"id":120,"name":"S2","state":"closed"}]}""").jsonObject
        Then("the most recent one is used") { fields.sprintId() shouldBe "120" }
    }
    Given("the classic sprint object") {
        val fields = jiraJson.parseToJsonElement("""{"sprint":{"id":24,"name":"Sprint 24"}}""").jsonObject
        Then("it is still understood") { fields.sprintId() shouldBe "24" }
    }
    Given("no sprint at all") {
        Then("null") { jiraJson.parseToJsonElement("""{"labels":["a"],"components":[{"name":"x"}]}""").jsonObject.sprintId() shouldBe null }
    }
})
