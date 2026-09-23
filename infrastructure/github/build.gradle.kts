plugins {
    id("kodeline.kmp")
    alias(libs.plugins.kotlinSerialization)
}

// Adapters for one source: the API one over Ktor and the CLI one over :core:process. Both
// implement the same domain port and pass the same contract test with recorded fixtures.
kotlin {
    sourceSets {
        commonMain.dependencies {
            api(project(":domain"))
            implementation(project(":core:logging"))
            implementation(project(":core:process"))
            implementation(libs.ktor.clientCore)
            implementation(libs.ktor.clientContentNegotiation)
            implementation(libs.ktor.serializationKotlinxJson)
            implementation(libs.kotlinx.serializationJson)
        }
        jvmMain.dependencies {
            implementation(libs.ktor.clientCio)
            implementation(libs.kotlinx.coroutinesCore)
        }
        jvmTest.dependencies {
            implementation(project(":testing"))
            implementation(libs.ktor.clientMock)
            implementation(libs.kotlinx.coroutinesTest)
        }
    }
}
