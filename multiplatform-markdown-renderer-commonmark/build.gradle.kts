plugins {
    id("com.mikepenz.convention.kotlin-multiplatform")
    id("com.mikepenz.convention.compose")
    id("com.mikepenz.convention.publishing")
}

kotlin {
    android {
        namespace = "com.mikepenz.markdown.commonmark"
    }

    sourceSets {
        commonMain.dependencies {
            api(projects.multiplatformMarkdownRenderer)
            compileOnly(baseLibs.jetbrains.compose.runtime)

            implementation(libs.commonmark.core)
            implementation(libs.commonmark.alerts)
            implementation(libs.commonmark.autolink)
            implementation(libs.commonmark.latex)
            implementation(libs.commonmark.strikethrough)
            implementation(libs.commonmark.tables)
            implementation(libs.commonmark.tasks)
        }
        commonTest.dependencies {
            implementation(kotlin("test"))
            // compileOnly dependencies of commonMain are not on the test classpath of non-JVM targets
            implementation(baseLibs.jetbrains.compose.runtime)
            implementation(baseLibs.jetbrains.compose.ui)
            implementation(baseLibs.jetbrains.compose.foundation)
        }
    }
}
