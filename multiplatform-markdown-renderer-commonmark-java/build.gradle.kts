plugins {
    id("com.mikepenz.convention.kotlin-multiplatform")
    id("com.mikepenz.convention.compose")
    id("com.mikepenz.convention.publishing")
}

kotlin {
    android {
        namespace = "com.mikepenz.markdown.commonmarkjava"
    }

    sourceSets {
        commonMain.dependencies {
            api(projects.multiplatformMarkdownRenderer)
            compileOnly(baseLibs.jetbrains.compose.runtime)

            implementation(libs.commonmark.java.core)
            implementation(libs.commonmark.java.alerts)
            implementation(libs.commonmark.java.autolink)
            implementation(libs.commonmark.java.strikethrough)
            implementation(libs.commonmark.java.tables)
            implementation(libs.commonmark.java.tasks)
        }
        jvmTest.dependencies {
            implementation(kotlin("test"))
            implementation(baseLibs.jetbrains.compose.runtime)
            implementation(baseLibs.jetbrains.compose.ui)
            implementation(baseLibs.jetbrains.compose.foundation)
        }
    }
}
