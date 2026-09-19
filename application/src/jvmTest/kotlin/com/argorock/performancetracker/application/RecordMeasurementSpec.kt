package com.kodeline.performancetracker.application

import arrow.core.left
import arrow.core.right
import com.kodeline.performancetracker.domain.error.DomainError
import com.kodeline.performancetracker.domain.model.Measurement
import com.kodeline.performancetracker.domain.model.Session
import com.kodeline.performancetracker.domain.model.SessionId
import com.kodeline.performancetracker.domain.repository.SessionRepository
import io.kotest.assertions.arrow.core.shouldBeLeft
import io.kotest.assertions.arrow.core.shouldBeRight
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.shouldBe
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.collections.immutable.persistentListOf

class RecordMeasurementSpec : BehaviorSpec({
    val fps = Measurement("fps", 60.0)

    Given("a session in the repository") {
        val id = SessionId("s1")
        val sessions = mockk<SessionRepository>()
        coEvery { sessions.find(id) } returns Session(id).right()
        coEvery { sessions.save(any()) } returns Unit.right()

        When("a measurement is recorded") {
            val result = RecordMeasurement(sessions)(id, fps)
            Then("the updated session is saved and returned") {
                result.shouldBeRight().measurements shouldBe persistentListOf(fps)
                coVerify(exactly = 1) { sessions.save(match { it.measurements == persistentListOf(fps) }) }
            }
        }
    }

    Given("no such session") {
        val id = SessionId("missing")
        val sessions = mockk<SessionRepository>()
        coEvery { sessions.find(id) } returns DomainError.SessionNotFound(id).left()

        When("a measurement is recorded") {
            val result = RecordMeasurement(sessions)(id, fps)
            Then("the error surfaces as a Left and nothing is saved") {
                result.shouldBeLeft() shouldBe DomainError.SessionNotFound(id)
                coVerify(exactly = 0) { sessions.save(any()) }
            }
        }
    }
})
