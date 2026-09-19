package com.kodeline.performancetracker.infrastructure.persistence

import com.kodeline.performancetracker.domain.error.DomainError
import com.kodeline.performancetracker.domain.model.Measurement
import com.kodeline.performancetracker.domain.model.Session
import com.kodeline.performancetracker.domain.model.SessionId
import io.kotest.assertions.arrow.core.shouldBeLeft
import io.kotest.assertions.arrow.core.shouldBeRight
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.shouldBe
import kotlin.io.path.createTempFile
import kotlin.io.path.deleteIfExists
import kotlinx.collections.immutable.persistentListOf

class ExposedSessionRepositorySpec : BehaviorSpec({
    val dbFile = createTempFile(suffix = ".db")
    afterSpec { dbFile.deleteIfExists() }

    Given("a repository over a fresh SQLite file") {
        val repository = ExposedSessionRepository(openDatabase("jdbc:sqlite:$dbFile").shouldBeRight())
        val session = Session(SessionId("s1"), persistentListOf(Measurement("fps", 60.0)))

        When("a session is saved and loaded back") {
            repository.save(session).shouldBeRight()
            val loaded = repository.find(session.id)
            Then("it round-trips unchanged") {
                loaded.shouldBeRight() shouldBe session
            }
        }

        When("an unknown id is looked up") {
            val result = repository.find(SessionId("nope"))
            Then("it is reported as not found, not thrown") {
                result.shouldBeLeft() shouldBe DomainError.SessionNotFound(SessionId("nope"))
            }
        }
    }
})
