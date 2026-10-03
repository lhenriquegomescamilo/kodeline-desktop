plugins {
    id("kodeline.kmp.apple")
    alias(libs.plugins.kotlinSerialization)
}

// The Kodeline server (kodeline-api) over its GraphQL API: account, session and the metrics push.
// The documents and variables are checked against the server's SDL in :app (KodelineContractSpec),
// the one test source that can build real captures with the application's use cases.
kotlin {
    sourceSets {
        commonMain.dependencies {
            api(project(":domain"))
            implementation(project(":core:logging"))
            implementation(libs.ktor.clientCore)
            implementation(libs.kotlinx.serializationJson)
            implementation(libs.kotlinx.io)
        }
        jvmMain.dependencies {
            implementation(libs.ktor.clientCio)
        }
        macosMain.dependencies {
            implementation(libs.ktor.clientDarwin)
        }
        commonTest.dependencies {
            implementation(project(":testing"))
            implementation(libs.ktor.clientMock)
            implementation(libs.kotlinx.coroutinesTest)
        }
    }
}
