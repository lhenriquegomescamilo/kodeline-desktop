package io.kodeline.konsist

import com.lemonappdev.konsist.api.Konsist
import com.lemonappdev.konsist.api.architecture.KoArchitectureCreator.assertArchitecture
import com.lemonappdev.konsist.api.architecture.Layer
import io.kotest.core.spec.style.BehaviorSpec

class DependencyRuleSpec : BehaviorSpec({
    Given("every Kotlin file in the repository") {
        val scope = Konsist.scopeFromProject()
        val present = Layers.present(scope)

        Then("dependencies point inwards: app (and apple) -> ui -> application -> domain, infrastructure -> domain, core <- all") {
            scope.assertArchitecture {
                fun Layer.mayDependOn(vararg allowed: Layer) {
                    if (this !in present) return
                    val existing = allowed.filterTo(LinkedHashSet()) { it in present }
                    if (existing.isEmpty()) dependsOnNothing() else dependsOn(existing)
                }

                Layers.core.mayDependOn()
                Layers.domain.mayDependOn()
                Layers.application.mayDependOn(Layers.domain, Layers.core)
                Layers.infrastructure.forEach { it.mayDependOn(Layers.domain, Layers.core) }
                Layers.ui.mayDependOn(Layers.application, Layers.domain, Layers.core)
                Layers.app.mayDependOn(
                    Layers.ui,
                    Layers.application,
                    Layers.domain,
                    Layers.core,
                    *Layers.infrastructure.toTypedArray(),
                )
                Layers.apple.mayDependOn(
                    Layers.app,
                    Layers.ui,
                    Layers.application,
                    Layers.domain,
                    Layers.core,
                    *Layers.infrastructure.toTypedArray(),
                )
            }
        }
    }
})
