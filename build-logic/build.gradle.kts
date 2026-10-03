plugins {
    `kotlin-dsl`
}

dependencies {
    implementation(libs.plugins.kotlinMultiplatform.asDependency())
    implementation(libs.plugins.kotest.asDependency())
    implementation(libs.plugins.ksp.asDependency())
    // Exposes the version catalog to precompiled script plugins as `the<LibrariesForLibs>()`.
    implementation(files(libs.javaClass.superclass.protectionDomain.codeSource.location))
}

fun Provider<PluginDependency>.asDependency() =
    map { "${it.pluginId}:${it.pluginId}.gradle.plugin:${it.version}" }
