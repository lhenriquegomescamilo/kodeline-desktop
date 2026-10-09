package io.kodeline.infrastructure.persistence

import io.kodeline.domain.model.TranslucencySettings
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.shouldBe

// The glass and its two levels share the `translucency` column that 2.2.0 added for the switch alone.
class TranslucencyColumnSpec : BehaviorSpec({
    Given("the values 2.2.0 writes") {
        Then("0 and 1 read as off and on, with the default levels") {
            0L.toTranslucency() shouldBe TranslucencySettings(enabled = false)
            1L.toTranslucency() shouldBe TranslucencySettings(enabled = true)
        }
    }
    Given("every switch and level") {
        Then("each reads back as written, above the two values 2.2.0 uses") {
            listOf(true, false).forEach { enabled ->
                (0..100).forEach { transparency ->
                    (0..100).forEach { blur ->
                        val glass = TranslucencySettings(enabled, transparency, blur)
                        val stored = glass.toDb()
                        (stored >= 2) shouldBe true
                        stored.toTranslucency() shouldBe glass
                    }
                }
            }
        }
    }
})
