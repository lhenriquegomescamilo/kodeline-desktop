plugins {
    id("kodeline.kmp")
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.composeCompiler)
}

// Compose Multiplatform (Material 3): only composables. The ViewModels, texts and formats are in
// :ui:presentation, shared with the macOS app.
kotlin {
    sourceSets {
        commonMain.dependencies {
            api(project(":ui:presentation"))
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
