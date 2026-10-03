plugins {
    id("kodeline.kmp.apple")
}

// Operating-system adapters: CLI location on the PATH, the secret store (Keychain on macOS,
// an encrypted file elsewhere) and the auto-update's installer, scheduler and notifications. JVM
// only; platform work behind suspend ports.
kotlin {
    sourceSets {
        commonMain.dependencies {
            api(project(":domain"))
            implementation(project(":core:logging"))
            implementation(project(":core:process"))
            implementation(libs.kotlinx.io)
        }
        jvmMain.dependencies {
            implementation(libs.kotlinx.coroutinesCore)
        }
        commonTest.dependencies {
            implementation(project(":testing"))
        }
    }
}
