plugins {
    id("kodeline.kmp")
}

// Pure Kotlin: only kotlin.*, kotlinx.*, arrow.* and its own package (guarded by :konsist-test).
kotlin {
    sourceSets {
        commonMain.dependencies {
            // `api`: these types appear in the signatures of the model, ports and events.
            api(libs.arrow.core)
            api(libs.kotlinx.datetime)
            api(libs.kotlinx.coroutinesCore)
        }
        jvmTest.dependencies {
            implementation(libs.kotest.property)
        }
    }
}
