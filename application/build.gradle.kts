plugins {
    id("perf.kmp")
}

kotlin {
    sourceSets {
        commonMain.dependencies {
            // `api`: use case signatures expose domain types.
            api(project(":domain"))
            implementation(project(":core:logging"))
        }
        jvmTest.dependencies {
            implementation(project(":testing"))
            implementation(libs.kotlinx.coroutinesTest)
            // In-memory fakes are the default; MockK only to verify interactions.
            implementation(libs.mockk)
        }
    }
}
