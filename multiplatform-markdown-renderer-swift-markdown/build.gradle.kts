import java.io.ByteArrayOutputStream
import org.gradle.process.ExecOperations
import org.jetbrains.kotlin.gradle.plugin.mpp.KotlinNativeTarget
import javax.inject.Inject

plugins {
    id("com.mikepenz.convention.kotlin-multiplatform")
    id("com.mikepenz.convention.compose")
    id("com.mikepenz.convention.publishing")
}

/** Compiles swift-markdown and the bridge to it into a static library. */
@CacheableTask
abstract class SwiftBuild : DefaultTask() {
    @get:Input
    abstract val triple: Property<String>

    @get:Input
    abstract val sdk: Property<String>

    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val sources: ConfigurableFileCollection

    @get:Internal
    abstract val packageDirectory: DirectoryProperty

    /** Outside of the build directory, as compiling everything again takes minutes. */
    @get:Internal
    abstract val scratchDirectory: DirectoryProperty

    @get:OutputDirectory
    abstract val outputDirectory: DirectoryProperty

    @get:Inject
    abstract val exec: ExecOperations

    @get:Inject
    abstract val files: FileSystemOperations

    private fun run(vararg command: String): String {
        val output = ByteArrayOutputStream()
        exec.exec {
            workingDir(packageDirectory)
            // Xcode sets this to the SDK of the app, but Package.swift is always compiled for macOS
            environment.remove("SDKROOT")
            commandLine(*command)
            standardOutput = output
        }
        return output.toString().trim()
    }

    @TaskAction
    fun build() {
        val command = arrayOf(
            "swift", "build", "-c", "release", "--triple", triple.get(),
            "--sdk", run("xcrun", "--sdk", sdk.get(), "--show-sdk-path"),
            "--scratch-path", scratchDirectory.get().asFile.path,
            "--only-use-versions-from-resolved-file",
            // The libraries for older systems are only in Xcode, and not needed for what the parser uses
            "-Xswiftc", "-runtime-compatibility-version", "-Xswiftc", "none",
        )
        logger.info(run(*command))
        val products = run(*command, "--show-bin-path")
        files.copy {
            from(products) { include("libSwiftMarkdownBridge.a") }
            into(outputDirectory)
        }
    }
}

// The published library contains the compiled parser, whose licenses require their texts to be included
tasks.withType<Zip>().configureEach {
    if (name.endsWith("Cinterop-SwiftMarkdownBridgeKlib")) from("swift/licenses") { into("licenses") }
}

kotlin {
    targets.withType<KotlinNativeTarget>().configureEach {
        // The oldest systems that Kotlin supports
        val (appleTriple, appleSdk) = when (name) {
            "iosArm64" -> "arm64-apple-ios15.0" to "iphoneos"
            "iosSimulatorArm64" -> "arm64-apple-ios15.0-simulator" to "iphonesimulator"
            "macosArm64" -> "arm64-apple-macosx12.0" to "macosx"
            else -> error("Add the triple of $name")
        }
        val targetName = name
        val swiftBuild = tasks.register<SwiftBuild>("swiftBuild${targetName.replaceFirstChar(Char::uppercase)}") {
            triple = appleTriple
            sdk = appleSdk
            sources.from("swift/Package.swift", "swift/Package.resolved", fileTree("swift/Sources"))
            packageDirectory = layout.projectDirectory.dir("swift")
            scratchDirectory = layout.projectDirectory.dir("swift/.build/$targetName")
            outputDirectory = layout.buildDirectory.dir("swift/$targetName")
        }
        compilations.getByName("main").cinterops.create("SwiftMarkdownBridge") {
            packageName = "com.mikepenz.markdown.swiftmarkdown.bridge"
            extraOpts("-libraryPath", swiftBuild.get().outputDirectory.get().asFile.path)
            tasks.named(interopProcessingTaskName) {
                dependsOn(swiftBuild)
                inputs.dir(swiftBuild.flatMap { it.outputDirectory }).withPathSensitivity(PathSensitivity.RELATIVE)
            }
        }
    }

    sourceSets {
        commonMain.dependencies {
            api(projects.multiplatformMarkdownRenderer)
            compileOnly(baseLibs.jetbrains.compose.runtime)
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
