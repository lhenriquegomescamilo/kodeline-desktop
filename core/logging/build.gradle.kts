plugins {
    id("kodeline.kmp.apple")
}

// Usable by every module; depends on nothing.
kotlin {
    sourceSets {
        commonMain.dependencies {
            implementation(libs.kotlinx.datetime)
        }
    }
}
