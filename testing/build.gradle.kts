plugins {
    id("kodeline.kmp.apple")
}

// Contract specs shared by every module that implements a port (in-memory here, SQLDelight,
// REST and CLI adapters in their own modules). Test-only consumers; never a production dependency.
kotlin {
    sourceSets {
        commonMain.dependencies {
            api(project(":domain"))
            api(project(":core:process"))
            api(libs.kotest.frameworkEngine)
            api(libs.kotest.assertionsCore)
            api(libs.kotest.assertionsArrow)
        }
    }
}
