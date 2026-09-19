plugins {
    id("perf.kmp")
}

// Adapters for one technology, implementing ports declared in :domain. Never depends on
// :application or on a sibling infrastructure module.
kotlin {
    sourceSets {
        commonMain.dependencies {
            api(project(":domain"))
            implementation(project(":core:logging"))
        }
    }
}
