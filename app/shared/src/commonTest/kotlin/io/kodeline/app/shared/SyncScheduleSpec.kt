package io.kodeline.app.shared

import io.kodeline.domain.dsl.FixtureTime
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import kotlin.time.Duration.Companion.minutes

class SyncScheduleSpec : BehaviorSpec({
    Given("the last cycle ended at t0") {
        val t0 = FixtureTime.instant
        Then("the next cycle is due one frequency later, or never when syncing is manual only") {
            SyncCoordinator.nextSyncAt(t0, 30) shouldBe t0 + 30.minutes
            SyncCoordinator.nextSyncAt(t0, 0).shouldBeNull()
        }
    }
})
