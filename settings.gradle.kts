rootProject.name = "multiplatform-markdown-renderer-root"

enableFeaturePreview("TYPESAFE_PROJECT_ACCESSORS")

pluginManagement {
    repositories {
        google()
        gradlePluginPortal()
        mavenCentral()
        mavenLocal()
    }
}

plugins {
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}

dependencyResolutionManagement {
    repositories {
        google()
        mavenCentral()
        mavenLocal()
    }

    versionCatalogs {
        create("baseLibs") {
            from("com.mikepenz:version-catalog:0.25.1")
        }
    }
}

include(":multiplatform-markdown-renderer")
include(":multiplatform-markdown-renderer-m2")
include(":multiplatform-markdown-renderer-m3")
include(":multiplatform-markdown-renderer-coil2")
include(":multiplatform-markdown-renderer-coil3")
include(":multiplatform-markdown-renderer-code")
include(":multiplatform-markdown-renderer-commonmark-java")
include(":multiplatform-markdown-renderer-huarangmeng")
include(":multiplatform-markdown-renderer-micromark")
include(":multiplatform-markdown-renderer-swift-markdown")

// Needs a login for GitHub Packages, see "Configure the parser" in the README
if (providers.gradleProperty("gpr.key").isPresent) {
    include(":multiplatform-markdown-renderer-commonmark")
}

include(":sample:shared")
include(":sample:android")
include(":sample:desktop")
include(":sample:web")
