plugins {
    id("kodeline.kmp.apple")
}

// Runs external commands (gh, glab, jira, which, security). Usable by every module; depends on
// nothing but Arrow.
kotlin {
    sourceSets {
        commonMain.dependencies {
            api(libs.arrow.core)
        }
        jvmMain.dependencies {
            implementation(libs.kotlinx.coroutinesCore)
        }
    }
}
