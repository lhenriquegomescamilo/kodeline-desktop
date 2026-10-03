import org.gradle.accessors.dm.LibrariesForLibs

// The modules the native macOS app shares (through :apple's framework): the same JVM target as every
// module, plus macosArm64. Opt-in, so :ui:desktop and :app (Compose, Swing, jpackage) stay JVM only.
// Specs in commonTest run on both; on native Kotest finds them through KSP (no reflection there).
plugins {
    id("kodeline.kmp")
    id("com.google.devtools.ksp")
    id("io.kotest")
}

val libs = the<LibrariesForLibs>()

kotlin {
    macosArm64()

    // The macOS source sets talk to C and Objective-C (posix, Foundation, Security) all the time.
    sourceSets.matching { it.name.startsWith("macos") }.configureEach {
        languageSettings.optIn("kotlinx.cinterop.ExperimentalForeignApi")
    }

    sourceSets {
        commonTest.dependencies {
            implementation(libs.kotest.frameworkEngine)
            implementation(libs.kotest.assertionsCore)
            implementation(libs.kotest.assertionsArrow)
        }
    }
}
