plugins {
    id("kodeline.kmp.apple")
}

// Runs external commands (gh, glab, jira, which, security). Usable by every module; depends on
// nothing but Arrow.
kotlin {
    sourceSets {
        commonMain.dependencies {
            api(libs.arrow.core)
            implementation(libs.kotlinx.coroutinesCore)
        }
    }

    // posix_spawn for PosixCommandRunner (macOS): spawn.h is not in the platform libraries.
    // Only on a Mac: elsewhere the macOS target is skipped, and a cinterop breaks the task graph.
    if (System.getProperty("os.name").startsWith("Mac")) {
        macosArm64 {
            compilations.getByName("main").cinterops.create("spawn") {
                definitionFile.set(project.file("src/nativeInterop/cinterop/spawn.def"))
            }
        }
    }
}
