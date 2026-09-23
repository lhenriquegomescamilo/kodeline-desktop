package io.kodeline.domain.service

import io.kodeline.domain.dsl.commit
import io.kodeline.domain.dsl.review
import io.kodeline.domain.model.DeveloperId
import io.kodeline.domain.model.SourceIdentity
import io.kodeline.domain.model.SourceSystem
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import io.kodeline.domain.model.Contribution

class ContributionAttributionSpec : BehaviorSpec({
    val me = DeveloperId("me")
    val identity = SourceIdentity(SourceSystem.GitHub, "77", "lcamilo")

    Given("contributions identified by source logins") {
        val mine = commit { author = "lcamilo" }
        val byId = commit { sha = "bbbbbbb"; author = "77" }
        val theirs = commit { sha = "ccccccc"; author = "alice" }
        val reviewOfMine = review { reviewer = "alice"; author = "lcamilo" }
        val myReview = review { reviewer = "lcamilo"; author = "bob" }

        When("attributed") {
            val result = ContributionAttribution.attribute(listOf(mine, byId, theirs, reviewOfMine, myReview), identity, me)
            Then("my login and external id become the canonical id, others are untouched") {
                result[0].developerId shouldBe me
                result[1].developerId shouldBe me
                result[2].developerId shouldBe DeveloperId("alice")
                result[3].shouldBeInstanceOf<Contribution.Review>().authorOfMergeRequest shouldBe me
                result[3].developerId shouldBe DeveloperId("alice")
                result[4].developerId shouldBe me
                result[4].shouldBeInstanceOf<Contribution.Review>().authorOfMergeRequest shouldBe DeveloperId("bob")
            }
        }
    }
})
