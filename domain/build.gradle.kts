plugins {
    alias(libs.plugins.kotlinMultiplatform)
    // Arrow's optics codegen: turns `@optics` into generated lenses/prisms, in-compiler.
    // NOT KSP, deliberately: Arrow 2.2.x's arrowOptics*() Gradle helpers depend on a
    // `kspCommonMainKotlinMetadata` task modern KSP no longer creates, and its processor
    // emitted into the `jvm` source set, invisible to commonMain where the annotated types
    // live. Applying the plugin is the entire setup; no configuration block.
    alias(libs.plugins.arrowOptics)
}

kotlin {
    // Targets mirror :shared, which consumes this module from commonMain.
    // :domain stays pure common code; nothing here may need a platform import.
    jvm()
    iosArm64()
    iosSimulatorArm64()

    sourceSets {
        commonMain.dependencies {
            // All `api`: these types appear in the public signatures of the model and its ports.
            api(libs.arrow.core)
            api(libs.arrow.optics)
            api(libs.kotlinx.collectionsImmutable)
        }
        // Specs live in jvmTest, not commonTest: a commonTest spec also compiles into the iOS
        // test binary, which cannot execute Kotest specs without Kotest's multiplatform Gradle
        // plugin, and Gradle fails a test task that discovers nothing. Move them to commonTest
        // together with that plugin.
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
