plugins {
    id("kodeline.kmp")
}

// Operating-system adapters: CLI location on the PATH and the secret store (Keychain on macOS,
// an encrypted file elsewhere). JVM only; platform work behind suspend ports.
kotlin {
    sourceSets {
        commonMain.dependencies {
            api(project(":domain"))
            implementation(project(":core:logging"))
            implementation(project(":core:process"))
        }
        jvmMain.dependencies {
            implementation(libs.kotlinx.coroutinesCore)
        }
        jvmTest.dependencies {
            implementation(project(":testing"))
        }
    }
}
