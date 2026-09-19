plugins {
    id("perf.kmp")
}

// Usable by every module; depends on nothing.
kotlin {
    sourceSets {
        commonMain.dependencies {
            implementation(libs.kotlinx.datetime)
        }
    }
}
