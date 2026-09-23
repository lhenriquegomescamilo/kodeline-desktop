plugins {
    id("kodeline.kmp")
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.composeCompiler)
}

// Compose Multiplatform (Material 3). Knows use cases and read models only; never an adapter.
// ViewModels are plain classes over an injected CoroutineScope, built by the composition root.
kotlin {
    sourceSets {
        commonMain.dependencies {
            implementation(project(":application"))
            implementation(libs.compose.runtime)
            implementation(libs.compose.foundation)
            implementation(libs.compose.material3)
            implementation(libs.compose.ui)
            implementation(libs.compose.materialIconsExtended)
            // Work network rendering: layout, pan & zoom, node selection.
            implementation(libs.kuiver)
            implementation(libs.kotlinx.coroutinesCore)
        }
        jvmTest.dependencies {
            implementation(project(":testing"))
            implementation(libs.kotlinx.coroutinesTest)
        }
    }
}
