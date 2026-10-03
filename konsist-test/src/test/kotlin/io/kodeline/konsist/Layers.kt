package io.kodeline.konsist

import com.lemonappdev.konsist.api.architecture.Layer
import com.lemonappdev.konsist.api.container.KoScope

// Package roots per module (docs/ARCHITECTURE.md). Layers are matched by package, so a file in
// the wrong package is caught by ConventionsSpec, not silently ignored here.
object Layers {
    private val packages = LinkedHashMap<Layer, String>()
    private fun layer(name: String, pkg: String) = Layer(name, pkg).also { packages[it] = pkg }

    val core = layer("Core", "io.kodeline.core..")
    val domain = layer("Domain", "io.kodeline.domain..")
    val application = layer("Application", "io.kodeline.application..")
    val ui = layer("UI", "io.kodeline.ui..")
    val app = layer("App", "io.kodeline.app..")
    // The macOS app's composition root (AppleGraph): the same place in the rule as :app.
    val apple = layer("Apple", "io.kodeline.apple..")
    val infrastructure = listOf("github", "gitlab", "jira", "kodeline", "persistence", "system")
        .map { layer("Infrastructure:$it", "io.kodeline.infrastructure.$it..") }

    // Konsist refuses a layer that has no files, and modules fill in phase by phase, so the
    // rules only name layers that already have code. Once every module has code it is the
    // full rule.
    fun present(scope: KoScope): Set<Layer> =
        packages.filterValues { pkg -> scope.files.any { it.hasPackage(pkg) } }.keys
}
