plugins {
    alias(libs.plugins.kotlinMultiplatform)
}

// Deliberately does NOT depend on :application. Adapters must not reach back into
// orchestration; only :domain, whose ports these adapters implement.
kotlin {
    // JVM-only for now: the only adapter is Exposed over SQLite JDBC, and only :desktopApp
    // consumes this module. Add a target here together with an adapter for it.
    jvm()

    sourceSets {
        commonMain.dependencies {
            api(project(":domain"))
            // `api`: infrastructureModule() returns a Koin Module.
            api(libs.koin.core)
        }
        jvmMain.dependencies {
            // Persistence stays inside this source set: repositories are domain ports and the
            // domain never sees SQL.
            implementation(libs.exposed.core)
            implementation(libs.exposed.jdbc)
            implementation(libs.sqlite.jdbc)
            // Adapters move blocking JDBC work onto Dispatchers.IO: the ports are suspend, so
            // callers assume they yield.
            implementation(libs.kotlinx.coroutinesCore)
        }
        jvmTest.dependencies {
            implementation(libs.kotest.runnerJunit5)
            implementation(libs.kotest.assertionsCore)
            implementation(libs.kotest.assertionsArrow)
        }
    }
}

tasks.withType<Test>().configureEach {
    useJUnitPlatform()
}
