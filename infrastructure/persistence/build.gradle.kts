plugins {
    id("perf.kmp")
    alias(libs.plugins.sqldelight)
}

// SQLite through SQLDelight, local file in ~/.performance-tracker/. Implements the repository
// ports; the domain never sees SQL. See docs/adr/0001-persistencia-sqldelight.md.
sqldelight {
    databases {
        create("PerfDatabase") {
            packageName.set("com.perf.infrastructure.persistence.db")
        }
    }
}

kotlin {
    sourceSets {
        commonMain.dependencies {
            api(project(":domain"))
            implementation(project(":core:logging"))
            implementation(libs.sqldelight.runtime)
        }
        jvmMain.dependencies {
            implementation(libs.sqldelight.sqliteDriver)
        }
        jvmTest.dependencies {
            implementation(project(":testing"))
        }
    }
}
