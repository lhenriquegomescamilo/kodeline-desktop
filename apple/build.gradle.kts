plugins {
    id("org.jetbrains.kotlin.multiplatform")
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.composeCompiler)
    alias(libs.plugins.skie)
    alias(libs.plugins.ksp)
    alias(libs.plugins.kotest)
}

// The native macOS app: KodelineKit.framework, with the composition root (AppleGraph) and the window,
// which draws the same Compose UI (Material 3, :ui:desktop) as Windows and Linux, natively. The
// Swift host (macos/) only adds the menu, CryptoKit's Ed25519 and --check-updates. macOS only, and
// only on a Mac (settings.gradle.kts); the JVM app keeps :app.
kotlin {
    macosArm64 {
        binaries.framework { baseName = "KodelineKit" }
        // The system's SQLite, which SQLDelight's native driver calls (its plugin links it only in
        // the module that declares the database).
        binaries.all { linkerOpts("-lsqlite3") }
    }

    sourceSets.matching { it.name.startsWith("macos") }.configureEach {
        languageSettings.optIn("kotlinx.cinterop.ExperimentalForeignApi")
    }

    sourceSets {
        macosMain {
            dependencies {
                implementation(project(":ui:desktop"))
                implementation(project(":app:shared"))
                implementation(project(":core:logging"))
                implementation(libs.compose.runtime)
                implementation(libs.compose.foundation)
                implementation(libs.compose.ui)
                implementation(libs.compose.material3)
                implementation(libs.ktor.clientDarwin)
                implementation(libs.ktor.clientContentNegotiation)
                implementation(libs.ktor.serializationKotlinxJson)
            }
        }
        macosTest.dependencies {
            implementation(libs.kotest.frameworkEngine)
            implementation(libs.kotest.assertionsCore)
        }
    }
}
