package com.kodeline.performancetracker

import com.kodeline.performancetracker.application.RecordMeasurement
import com.kodeline.performancetracker.infrastructure.infrastructureModule
import io.kotest.assertions.arrow.core.shouldBeRight
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.nulls.shouldNotBeNull
import kotlin.io.path.createTempFile
import kotlin.io.path.deleteIfExists
import org.koin.dsl.koinApplication

// The graph the desktop app boots with must resolve every use case it binds.
class AppModulesSpec : BehaviorSpec({
    val dbFile = createTempFile(suffix = ".db")
    afterSpec { dbFile.deleteIfExists() }

    Given("the desktop Koin graph") {
        val infrastructure = infrastructureModule("jdbc:sqlite:$dbFile").shouldBeRight()
        val koin = koinApplication { modules(appModules(infrastructure)) }.koin

        When("a use case is resolved") {
            Then("every port it needs is bound") {
                koin.get<RecordMeasurement>().shouldNotBeNull()
            }
        }
    }
})
