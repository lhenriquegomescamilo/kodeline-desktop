rootProject.name = "Kodeline"

pluginManagement {
    includeBuild("build-logic")
    repositories {
        google {
            mavenContent {
                includeGroupAndSubgroups("androidx")
                includeGroupAndSubgroups("com.android")
                includeGroupAndSubgroups("com.google")
            }
        }
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositories {
        google {
            mavenContent {
                includeGroupAndSubgroups("androidx")
                includeGroupAndSubgroups("com.android")
                includeGroupAndSubgroups("com.google")
            }
        }
        mavenCentral()
    }
}

plugins {
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}

// Dependency rule (also enforced by :konsist-test):
//   app -> ui -> application -> domain;  infrastructure/* -> domain;  core/* <- everyone.
//   Nothing depends on infrastructure/* except app.
include(":core:logging")
include(":core:process")
include(":domain")
include(":application")
include(":infrastructure:github")
include(":infrastructure:gitlab")
include(":infrastructure:jira")
include(":infrastructure:kodeline")
include(":infrastructure:persistence")
include(":infrastructure:system")
include(":ui:presentation")
include(":ui:desktop")
include(":app")
include(":app:shared")
include(":testing")
include(":konsist-test")
// KodelineKit.framework for the macOS app: only a Mac links it.
if (System.getProperty("os.name").startsWith("Mac")) include(":apple")
