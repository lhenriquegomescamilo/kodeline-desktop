package io.kodeline.domain.service

import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.doubles.plusOrMinus
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe

class StatisticsSpec : BehaviorSpec({
    Given("a list of counts") {
        Then("the median is the middle value, the mean of the two middle ones, or null when empty") {
            listOf(5, 1, 3).median() shouldBe 3.0
            listOf(4, 1, 3, 2).median() shouldBe 2.5
            emptyList<Int>().median().shouldBeNull()
        }
    }

    Given("two series") {
        Then("Pearson's r is 1 when they move together, −1 when opposed, and in between otherwise") {
            correlation(listOf(1.0, 2.0, 3.0), listOf(2.0, 4.0, 6.0)).shouldNotBeNull() shouldBe (1.0 plusOrMinus 1e-9)
            correlation(listOf(1.0, 2.0, 3.0), listOf(3.0, 2.0, 1.0)).shouldNotBeNull() shouldBe (-1.0 plusOrMinus 1e-9)
            correlation(listOf(1.0, 2.0, 3.0, 4.0), listOf(2.0, 1.0, 4.0, 3.0)).shouldNotBeNull() shouldBe (0.6 plusOrMinus 1e-9)
        }
        Then("it is undefined with fewer than three pairs or without variation") {
            correlation(listOf(1.0, 2.0), listOf(1.0, 2.0)).shouldBeNull()
            correlation(listOf(1.0, 1.0, 1.0), listOf(1.0, 2.0, 3.0)).shouldBeNull()
        }
    }
})
