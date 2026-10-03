plugins {
    id("kodeline.kmp.apple")
    alias(libs.plugins.kotlinSerialization)
}

kotlin {
    sourceSets {
        commonMain.dependencies {
            // `api`: use case signatures expose domain types.
            api(project(":domain"))
            implementation(project(":core:logging"))
            // Graph logic of the work network read model (BFS paths and reachability).
            implementation(libs.kotlin.graphs)
            // The server's metrics contract (application/cloud), sent as JSON.
            implementation(libs.kotlinx.serializationJson)
        }
        jvmTest.dependencies {
            implementation(project(":testing"))
            implementation(libs.kotlinx.coroutinesTest)
            // In-memory fakes are the default; MockK only to verify interactions.
            implementation(libs.mockk)
        }
    }
}
