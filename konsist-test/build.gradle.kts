plugins {
    alias(libs.plugins.kotlinJvm)
}

// Architecture guard over the whole repository: dependency rule, domain purity, conventions.
// A new convention lands together with its rule here.
kotlin {
    jvmToolchain(21)
}

dependencies {
    testImplementation(libs.konsist)
    testImplementation(libs.kotest.runnerJunit5)
    testImplementation(libs.kotest.assertionsCore)
}

tasks.test {
    useJUnitPlatform()
    // Konsist reads every Kotlin source in the repository. Declaring them as inputs makes Gradle
    // re-run the rules when any module changes, instead of reporting an up-to-date success.
    inputs.files(
        fileTree(rootDir) {
            include("**/*.kt", "**/*.kts")
            exclude("**/build/**", "**/.gradle/**", "**/.kotlin/**", "**/.idea/**", "inspirations/**")
        },
    ).withPathSensitivity(PathSensitivity.RELATIVE)
}
