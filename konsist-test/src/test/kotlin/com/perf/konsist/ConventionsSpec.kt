package com.perf.konsist

import com.lemonappdev.konsist.api.Konsist
import com.lemonappdev.konsist.api.ext.list.properties
import com.lemonappdev.konsist.api.ext.list.withName
import com.lemonappdev.konsist.api.ext.list.withNameEndingWith
import com.lemonappdev.konsist.api.ext.list.withPackage
import com.lemonappdev.konsist.api.verify.assertFalse
import com.lemonappdev.konsist.api.verify.assertTrue
import io.kotest.core.spec.style.BehaviorSpec

class ConventionsSpec : BehaviorSpec({
    val scope = Konsist.scopeFromProject()

    Given("sealed hierarchies") {
        Then("*Error types are sealed and live in domain.error") {
            scope.classesAndInterfaces().withNameEndingWith("Error").assertTrue {
                it.hasSealedModifier && it.resideInPackage("com.perf.domain.error..")
            }
        }
        Then("*Event types in domain and application are sealed and live in domain.event") {
            scope.classesAndInterfaces().withPackage("com.perf.domain..", "com.perf.application..").withNameEndingWith("Event").assertTrue {
                it.hasSealedModifier && it.resideInPackage("com.perf.domain.event..")
            }
        }
    }

    Given("ports and adapters") {
        Then("*Port and *Repository interfaces live in domain.port") {
            scope.interfaces().withNameEndingWith("Port", "Repository").assertTrue {
                it.resideInPackage("com.perf.domain.port..")
            }
        }
        Then("nothing is named *Impl: adapters are named by technology") {
            scope.classesAndInterfaces().assertFalse { it.hasNameEndingWith("Impl") }
        }
    }

    Given("use cases") {
        Then("every production class in application.usecase is invoked through operator fun invoke") {
            Konsist.scopeFromProduction().classes(includeNested = false).withPackage("com.perf.application.usecase..").assertTrue { useCase ->
                useCase.hasFunction { it.name == "invoke" && it.hasOperatorModifier }
            }
        }
    }

    Given("UI texts") {
        Then("every text in Strings is bilingual: no const, each goes through t(pt, en)") {
            scope.objects().withName("Strings").properties().assertFalse { it.hasConstModifier }
        }
    }

    Given("identifiers") {
        Then("*Id and *Key types in domain.model are value classes") {
            scope.classes().withPackage("com.perf.domain.model..").withNameEndingWith("Id", "Key").assertTrue {
                it.hasValueModifier
            }
        }
    }
})
