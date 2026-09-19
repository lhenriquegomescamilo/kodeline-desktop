plugins {
    id("perf.kmp")
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.composeCompiler)
}

// Compose Multiplatform (Material 3). Knows use cases and read models only; never an adapter.
kotlin {
    sourceSets {
        commonMain.dependencies {
            implementation(project(":application"))
            implementation(libs.compose.runtime)
            implementation(libs.compose.foundation)
            implementation(libs.compose.material3)
            implementation(libs.compose.ui)
            implementation(libs.compose.components.resources)
            implementation(libs.lifecycle.viewmodelCompose)
            implementation(libs.lifecycle.runtimeCompose)
        }
    }
}
