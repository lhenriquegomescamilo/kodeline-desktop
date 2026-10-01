import org.jetbrains.compose.desktop.application.dsl.TargetFormat

plugins {
    id("kodeline.kmp")
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.composeCompiler)
}

// -Pkodeline.profile=prod compiles the production Kodeline server in: the app always talks to it
// and Ajustes has no server field. Any other profile (dev by default, for local runs) lets Ajustes
// point at another Kodeline server. The CI builds its installers with prod.
val kodelineProfile = providers.gradleProperty("kodeline.profile").orElse("dev")
val buildProfileDir = layout.buildDirectory.dir("generated/buildProfile/kotlin")
val generateBuildProfile by tasks.registering {
    val production = kodelineProfile.map { it == "prod" }
    val output = buildProfileDir
    inputs.property("production", production)
    outputs.dir(output)
    doLast {
        output.get().file("io/kodeline/app/BuildProfile.kt").asFile.apply { parentFile.mkdirs() }.writeText(
            "package io.kodeline.app\n\n// Generated from -Pkodeline.profile (see app/build.gradle.kts).\n" +
                "internal object BuildProfile {\n    const val PRODUCTION: Boolean = ${production.get()}\n}\n",
        )
    }
}

// Composition root: the only module that sees infrastructure adapters (AppGraph + main()).
kotlin {
    sourceSets {
        jvmMain {
            kotlin.srcDir(generateBuildProfile.map { buildProfileDir.get() })
        }
        jvmMain.dependencies {
            implementation(project(":ui:desktop"))
            implementation(project(":application"))
            implementation(project(":domain"))
            implementation(project(":core:logging"))
            implementation(project(":core:process"))
            implementation(project(":infrastructure:github"))
            implementation(project(":infrastructure:gitlab"))
            implementation(project(":infrastructure:jira"))
            implementation(project(":infrastructure:kodeline"))
            implementation(project(":infrastructure:persistence"))
            implementation(project(":infrastructure:system"))
            implementation(libs.koin.core)
            implementation(libs.arrow.resilience)
            implementation(libs.ktor.clientCore)
            implementation(libs.ktor.clientCio)
            implementation(libs.ktor.clientContentNegotiation)
            implementation(libs.ktor.serializationKotlinxJson)
            implementation(compose.desktop.currentOs)
            implementation(libs.kotlinx.coroutinesCore)
            implementation(libs.kotlinx.coroutinesSwing)
            // Libraries log through SLF4J; the application logs through core/logging.
            runtimeOnly(libs.slf4j.nop)
        }
        jvmTest.dependencies {
            implementation(project(":testing"))
            implementation(libs.kotlinx.coroutinesTest)
            // KodelineContractSpec: the client's requests against a copy of the server's SDL.
            implementation(libs.ktor.clientMock)
            implementation(libs.kotlinx.serializationJson)
            implementation(libs.graphql.java)
        }
    }
}

// Headless configuration of a source (same use case as the Ajustes screen):
//   ./gradlew :app:configure --args="--source github --method cli --organisation my-org"
tasks.register<JavaExec>("configure") {
    group = "application"
    description = "Configura uma fonte sem abrir a janela (ver Setup.kt)."
    val jvmMain = kotlin.jvm().compilations.getByName("main")
    classpath = files(jvmMain.output.allOutputs, jvmMain.runtimeDependencyFiles)
    mainClass.set("io.kodeline.app.SetupKt")
}

compose.desktop {
    application {
        mainClass = "io.kodeline.app.MainKt"

        // jpackage bundles a jlinked runtime: these are the JDK modules the libraries need
        // (`./gradlew :app:suggestRuntimeModules` recomputes the list after a dependency change).
        nativeDistributions {
            targetFormats(TargetFormat.Dmg, TargetFormat.Msi, TargetFormat.Deb)
            packageName = "Kodeline"
            packageVersion = "1.0.0"
            description = "Kodeline: contribuições em código, tickets e velocidade por sprint"
            vendor = "kodeline"
            modules("java.instrument", "java.management", "java.sql", "jdk.unsupported")
            // Drawn from the Kodeline logo by icons/generate.py.
            macOS { iconFile.set(project.file("icons/kodeline.icns")) }
            windows { iconFile.set(project.file("icons/kodeline.ico")) }
            linux { iconFile.set(project.file("icons/kodeline.png")) }
        }
    }
}
