import org.gradle.accessors.dm.LibrariesForLibs

// One convention for every Kotlin module: KMP with a single `jvm` target (grow targets here,
// not per module), JDK 21 toolchain, Kotest BehaviorSpec on JUnit Platform.
plugins {
    id("org.jetbrains.kotlin.multiplatform")
}

val libs = the<LibrariesForLibs>()

kotlin {
    jvmToolchain(21)
    jvm()

    sourceSets {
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
