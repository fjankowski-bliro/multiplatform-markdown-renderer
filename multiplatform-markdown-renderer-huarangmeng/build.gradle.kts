plugins {
    id("com.mikepenz.convention.kotlin-multiplatform")
    id("com.mikepenz.convention.compose")
    id("com.mikepenz.convention.publishing")
}

kotlin {
    android {
        namespace = "com.mikepenz.markdown.huarangmeng"
    }

    sourceSets {
        commonMain.dependencies {
            api(projects.multiplatformMarkdownRenderer)
            compileOnly(baseLibs.jetbrains.compose.runtime)

            implementation(libs.huarangmeng.parser)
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
