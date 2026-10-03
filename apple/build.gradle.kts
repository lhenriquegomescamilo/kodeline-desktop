plugins {
    id("org.jetbrains.kotlin.multiplatform")
    alias(libs.plugins.skie)
}

// The native macOS app's composition root: KodelineKit.framework, which the SwiftUI app (macos/)
// links. macOS only; the JVM app keeps :app.
kotlin {
    macosArm64 {
        binaries.framework {
            baseName = "KodelineKit"
            export(project(":domain"))
            export(project(":application"))
        }
    }

    sourceSets {
        macosMain.dependencies {
            api(project(":domain"))
            api(project(":application"))
            implementation(project(":core:logging"))
        }
    }
}
