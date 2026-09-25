plugins {
    id("kodeline.kmp")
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
        }
        jvmMain.dependencies {
            implementation(libs.ktor.clientCio)
        }
        jvmTest.dependencies {
            implementation(project(":testing"))
            implementation(libs.ktor.clientMock)
            implementation(libs.kotlinx.coroutinesTest)
        }
    }
}
