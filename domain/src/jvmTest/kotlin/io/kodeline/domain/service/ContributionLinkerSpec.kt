package io.kodeline.domain.service

import io.kodeline.domain.dsl.mergeRequest
import io.kodeline.domain.dsl.ticketKey
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe

class ContributionLinkerSpec : BehaviorSpec({
    Given("merge requests with the key in the title, in the branch, or nowhere") {
        val byTitle = mergeRequest { title = "PAY-1203 retry payments"; branch("feature/other") }
        val byBranch = mergeRequest { title = "Retry payments"; branch("feature/pay-1203-retry") }
        val none = mergeRequest { title = "Retry payments"; branch("feature/retry") }
        val lowerTitle = mergeRequest { title = "pay-1203 retry"; branch("feature/retry") }

        When("linked") {
            val linked = ContributionLinker.link(listOf(byTitle, byBranch, none, lowerTitle))
            Then("title wins, branch is case-insensitive, and the rest stay unlinked") {
                linked[0].linkedTicket shouldBe ticketKey("PAY-1203")
                linked[1].linkedTicket shouldBe ticketKey("PAY-1203")
                linked[2].linkedTicket.shouldBeNull()
                linked[3].linkedTicket.shouldBeNull()
            }
        }
    }

    Given("a title with two keys and a branch with another") {
        val mr = mergeRequest { title = "PAY-1 and PAY-2"; branch("feature/pay-3") }
        Then("the first occurrence in the title wins") {
            ContributionLinker.link(mr).linkedTicket shouldBe ticketKey("PAY-1")
        }
    }

    Given("a merge request already linked") {
        val mr = mergeRequest { title = "PAY-9 something"; linked("PAY-1") }
        Then("the existing link is kept") {
            ContributionLinker.link(mr).linkedTicket shouldBe ticketKey("PAY-1")
        }
    }
})
