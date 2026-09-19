package com.kodeline.performancetracker.domain.model

import com.kodeline.performancetracker.domain.error.DomainError
import io.kotest.assertions.arrow.core.shouldBeLeft
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.shouldBe
import kotlinx.collections.immutable.*

// Compiling `Session.measurements.modify` proves the optics plugin generated the lens.
class SessionSpec : BehaviorSpec({
    Given("an empty session") {
        val session = Session(SessionId("s1"))

        When("a measurement is added through the lens") {
            val updated = Session.measurements.modify(session) { it + Measurement("fps", 60.0) }
            Then("the update is a new value, not a mutation") {
                updated.measurements.size shouldBe 1
                session.measurements.size shouldBe 0
            }
        }

        When("a non-finite measurement is recorded") {
            val result = session.record(Measurement("fps", Double.NaN))
            Then("the aggregate refuses with a Left, not an exception") {
                result.shouldBeLeft() shouldBe DomainError.InvalidMeasurement("fps")
            }
        }
    }
})
