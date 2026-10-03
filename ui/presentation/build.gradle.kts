plugins {
    id("kodeline.kmp.apple")
}

// The presentation both UIs share: ViewModels, texts (pt/en), formats and reducers. Compose
// (:ui:desktop, Windows and Linux) and SwiftUI (macos/, through :apple) only draw what it holds.
// Knows use cases and read models only; never an adapter.
kotlin {
    sourceSets {
        commonMain.dependencies {
            api(project(":application"))
            implementation(project(":core:logging"))
            api(libs.kotlinx.coroutinesCore)
        }
        commonTest.dependencies {
            implementation(project(":testing"))
            implementation(libs.kotlinx.coroutinesTest)
        }
    }
}
