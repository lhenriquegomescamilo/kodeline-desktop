plugins {
    id("org.jetbrains.kotlin.multiplatform")
    alias(libs.plugins.skie)
    alias(libs.plugins.ksp)
    alias(libs.plugins.kotest)
}

// The native macOS app's composition root (AppleGraph): KodelineKit.framework, which the SwiftUI app
// (macos/) links. macOS only, and only on a Mac (settings.gradle.kts); the JVM app keeps :app.
kotlin {
    macosArm64 {
        binaries.framework {
            baseName = "KodelineKit"
            export(project(":ui:presentation"))
            export(project(":application"))
            export(project(":domain"))
        }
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
                api(project(":ui:presentation"))
                api(project(":application"))
                api(project(":domain"))
                implementation(project(":app:shared"))
                implementation(project(":core:logging"))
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
