plugins {
    id("com.mikepenz.convention.kotlin-multiplatform")
    id("com.mikepenz.convention.compose")
    id("com.mikepenz.convention.publishing")
}

kotlin {
    js {
        // The npm packages are ES modules
        useEsModules()
    }
    wasmJs {
        // The Wasm file of Compose can only be loaded in a browser
        nodejs { testTask { enabled = false } }
        browser { testTask { useKarma { useChromeHeadless() } } }
    }

    compilerOptions {
        optIn.add("kotlin.js.ExperimentalWasmJsInterop")
    }

    sourceSets {
        commonMain.dependencies {
            api(projects.multiplatformMarkdownRenderer)
            compileOnly(baseLibs.jetbrains.compose.runtime)
        }
        webMain.dependencies {
            npm("mdast-util-from-markdown", "2.1.0")
            npm("mdast-util-gfm", "3.1.0")
            npm("micromark-extension-gfm", "3.0.0")
        }
        webTest.dependencies {
            implementation(kotlin("test"))
            implementation(baseLibs.jetbrains.compose.runtime)
            implementation(baseLibs.jetbrains.compose.ui)
            implementation(baseLibs.jetbrains.compose.foundation)
        }
    }
}
