package com.perf.konsist

import com.lemonappdev.konsist.api.architecture.Layer
import com.lemonappdev.konsist.api.container.KoScope

// Package roots per module (docs/ARCHITECTURE.md). Layers are matched by package, so a file in
// the wrong package is caught by ConventionsSpec, not silently ignored here.
object Layers {
    private val packages = LinkedHashMap<Layer, String>()
    private fun layer(name: String, pkg: String) = Layer(name, pkg).also { packages[it] = pkg }

    val core = layer("Core", "com.perf.core..")
    val domain = layer("Domain", "com.perf.domain..")
    val application = layer("Application", "com.perf.application..")
    val ui = layer("UI", "com.perf.ui..")
    val app = layer("App", "com.perf.app..")
    val infrastructure = listOf("github", "gitlab", "jira", "persistence", "system")
        .map { layer("Infrastructure:$it", "com.perf.infrastructure.$it..") }

    // Konsist refuses a layer that has no files, and modules fill in phase by phase, so the
    // rules only name layers that already have code. Once every module has code it is the
    // full rule.
    fun present(scope: KoScope): Set<Layer> =
        packages.filterValues { pkg -> scope.files.any { it.hasPackage(pkg) } }.keys
}
