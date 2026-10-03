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
// -Pkodeline.version=X.Y.Z is the version of the installers and of BuildProfile.VERSION, which the
// auto-update compares with the server's latest release. The CI passes it from the v* tag.
val kodelineVersion = providers.gradleProperty("kodeline.version").orElse("1.0.0")
val buildProfileDir = layout.buildDirectory.dir("generated/buildProfile/kotlin")
val generateBuildProfile by tasks.registering {
    val production = kodelineProfile.map { it == "prod" }
    val output = buildProfileDir
    val version = kodelineVersion
    inputs.property("production", production)
    inputs.property("version", version)
    outputs.dir(output)
    doLast {
        output.get().file("io/kodeline/app/BuildProfile.kt").asFile.apply { parentFile.mkdirs() }.writeText(
            "package io.kodeline.app\n\n// Generated from -Pkodeline.profile and -Pkodeline.version (see app/build.gradle.kts).\n" +
                "internal object BuildProfile {\n    const val PRODUCTION: Boolean = ${production.get()}\n" +
                "    const val VERSION: String = \"${version.get()}\"\n}\n",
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
            implementation(project(":ui:presentation"))
            implementation(project(":app:shared"))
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
            // macOS has the native app (macos/build.sh); jpackage packages Windows and Linux.
            targetFormats(TargetFormat.Msi, TargetFormat.Deb)
            packageName = "Kodeline"
            packageVersion = kodelineVersion.get()
            description = "Kodeline: contribuições em código, tickets e velocidade por sprint"
            vendor = "kodeline"
            // jdk.crypto.ec holds the JDK 21 Ed25519 provider that checks update signatures; it is
            // looked up by name, so suggestRuntimeModules does not see it.
            modules("java.instrument", "java.management", "java.sql", "jdk.unsupported", "jdk.crypto.ec")
            // Icons drawn from the Kodeline logo by icons/generate.py (macos/build.sh uses the .icns).
            // Pinned so that each new installer replaces the installed app instead of sitting next to
            // it; per-user on Windows so the auto-update installs without an elevation prompt.
            // On macOS only :app:createDistributable remains (a 1.x-like JVM app, e.g. to test the
            // auto-update to the native app); it keeps the bundle id the native app took over.
            macOS {
                bundleID = "io.kodeline.app"
                iconFile.set(project.file("icons/kodeline.icns"))
            }
            // jpackage adds no menu entry by default: without these the installed app is nowhere to be
            // found on Windows and Linux.
            windows {
                upgradeUuid = "b8f63615-4b09-4fe8-ac58-76f15b8f8fa1"
                perUserInstall = true
                menu = true
                shortcut = true
                menuGroup = "Kodeline"
                iconFile.set(project.file("icons/kodeline.ico"))
            }
            linux {
                shortcut = true
                appCategory = "Development"
                iconFile.set(project.file("icons/kodeline.png"))
            }
        }
    }
}
