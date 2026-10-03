plugins {
    id("kodeline.kmp.apple")
    alias(libs.plugins.sqldelight)
}

// SQLite through SQLDelight, local file in ~/.kodeline/. Implements the repository
// ports; the domain never sees SQL. See docs/adr/0001-persistencia-sqldelight.md.
sqldelight {
    databases {
        create("KodelineDatabase") {
            packageName.set("io.kodeline.infrastructure.persistence.db")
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
        macosMain.dependencies {
            implementation(libs.sqldelight.nativeDriver)
        }
        commonTest.dependencies {
            implementation(project(":testing"))
        }
    }
}
