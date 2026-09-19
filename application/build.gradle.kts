plugins {
    alias(libs.plugins.kotlinMultiplatform)
}

kotlin {
    jvm()
    iosArm64()
    iosSimulatorArm64()

    sourceSets {
        commonMain.dependencies {
            // `api`: use case signatures expose domain types (DomainError, Either, aggregates).
            api(project(":domain"))
        }
        jvmTest.dependencies {
            implementation(libs.kotest.runnerJunit5)
            implementation(libs.kotest.assertionsCore)
            implementation(libs.kotest.assertionsArrow)
            // MockK is JVM-only: mock the domain ports so specs pin orchestration, not real IO.
            implementation(libs.mockk)
        }
    }
}

tasks.withType<Test>().configureEach {
    useJUnitPlatform()
}
