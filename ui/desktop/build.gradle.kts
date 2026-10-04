plugins {
    id("kodeline.kmp.apple")
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.composeCompiler)
}

// Compose Multiplatform (Material 3): only composables, the same on every system: on the JVM for
// Windows and Linux, compiled natively (Kotlin/Native) for macOS. The ViewModels, texts, formats
// and the network's layouts are in :ui:presentation.
kotlin {
    sourceSets {
        commonMain.dependencies {
            api(project(":ui:presentation"))
            implementation(libs.compose.runtime)
            implementation(libs.compose.foundation)
            implementation(libs.compose.material3)
            implementation(libs.compose.ui)
            implementation(libs.compose.materialIconsExtended)
            implementation(libs.kotlinx.coroutinesCore)
        }
        jvmTest.dependencies {
            implementation(project(":testing"))
            implementation(libs.kotlinx.coroutinesTest)
        }
    }
}
