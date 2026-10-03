plugins {
    id("kodeline.kmp.apple")
}

// What both composition roots share (AppGraph on the JVM in :app, AppleGraph on macOS in :apple):
// the Koin modules, the sync scheduler, the auto-update, the retries and the integration resolver.
kotlin {
    sourceSets {
        commonMain.dependencies {
            api(project(":ui:presentation"))
            api(project(":application"))
            api(project(":domain"))
            api(project(":core:process"))
            implementation(project(":core:logging"))
            api(project(":infrastructure:github"))
            api(project(":infrastructure:gitlab"))
            api(project(":infrastructure:jira"))
            api(project(":infrastructure:kodeline"))
            api(project(":infrastructure:persistence"))
            api(project(":infrastructure:system"))
            api(libs.koin.core)
            implementation(libs.arrow.resilience)
            api(libs.ktor.clientCore)
            implementation(libs.kotlinx.io)
        }
        commonTest.dependencies {
            implementation(project(":testing"))
            implementation(libs.kotlinx.coroutinesTest)
        }
    }
}
