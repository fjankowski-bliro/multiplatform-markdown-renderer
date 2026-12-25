plugins {
    alias(baseLibs.plugins.conventionPlugin)

    // this is necessary to avoid the plugins to be loaded multiple times in each subproject's classloader
    alias(baseLibs.plugins.androidApplication) apply false
    alias(baseLibs.plugins.androidLibrary) apply false
    alias(baseLibs.plugins.composeMultiplatform) apply false
    alias(baseLibs.plugins.composeCompiler) apply false
    alias(baseLibs.plugins.composeHotreload) apply false
    alias(baseLibs.plugins.kotlinMultiplatform) apply false
    alias(baseLibs.plugins.dokka)
    alias(baseLibs.plugins.aboutLibraries) apply false
    alias(baseLibs.plugins.mavenPublish) apply false
    alias(baseLibs.plugins.versionCatalogUpdate) apply false
    alias(baseLibs.plugins.tapmoc) apply false
    alias(baseLibs.plugins.paparazzi) apply false
}

allprojects {
    group = ext.get("GROUP")!!
    version = ext.get("VERSION_NAME")!!

    repositories {
        mavenLocal()
        mavenCentral()
        google()
        // Requires a login even for public packages
        maven("https://maven.pkg.github.com/fjankowski-bliro/commonmark-kotlin") {
            content { includeGroup("io.github.fjankowski-bliro") }
            credentials {
                username = providers.gradleProperty("gpr.user").orNull
                password = providers.gradleProperty("gpr.key").orNull
            }
        }
    }
}
