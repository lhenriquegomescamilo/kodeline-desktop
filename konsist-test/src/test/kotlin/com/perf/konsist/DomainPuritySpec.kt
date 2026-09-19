package com.perf.konsist

import com.lemonappdev.konsist.api.Konsist
import com.lemonappdev.konsist.api.verify.assertTrue
import io.kotest.core.spec.style.BehaviorSpec

class DomainPuritySpec : BehaviorSpec({
    val allowedImports = listOf("kotlin.", "kotlinx.", "arrow.", "com.perf.domain.")

    Given("the production sources of :domain") {
        val files = Konsist.scopeFromProduction("domain").files

        Then("they live under com.perf.domain") {
            files.assertTrue { it.hasPackage("com.perf.domain..") }
        }

        Then("they import only kotlin.*, kotlinx.*, arrow.* and their own package") {
            files.assertTrue { file ->
                file.imports.all { import -> allowedImports.any { import.name.startsWith(it) } }
            }
        }
    }
})
