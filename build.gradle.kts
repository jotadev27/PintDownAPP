// Top-level build file. Module configuration lives in each module.
plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.kotlin.jvm) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.kotlin.serialization) apply false
    alias(libs.plugins.ksp) apply false
    alias(libs.plugins.hilt) apply false
}

// The project lives on an exFAT disk ("/Volumes/..."). macOS writes an AppleDouble "._name" file next to
// every file a build creates there, and AAPT / Hilt try to read those as real files and fail.
// Build outputs therefore go to the internal disk; sources stay where they are.
if (rootDir.absolutePath.startsWith("/Volumes/")) {
    val outRoot = File(System.getProperty("user.home"), ".gradle-builds/PintDown")
    allprojects {
        layout.buildDirectory.set(File(outRoot, if (this == rootProject) "root" else path.trim(':').replace(':', '-')))
    }
}

// On exFAT macOS also writes "._Foo.kt" next to every edited source file. Kotlin would read those as
// sources (and its incremental cache breaks), so they are deleted before anything compiles.
val cleanAppleDouble by tasks.registering {
    val root = rootDir
    doLast {
        val skip = setOf(".gradle", ".git", ".idea", ".kotlin", "build")
        root.walkTopDown()
            .onEnter { it.name !in skip }
            .filter { it.isFile && it.name.startsWith("._") }
            .forEach { it.delete() }
    }
}
if (rootDir.absolutePath.startsWith("/Volumes/")) {
    subprojects {
        tasks.configureEach {
            if (name == "preBuild" || name.startsWith("compile") || name.startsWith("ksp")) dependsOn(cleanAppleDouble)
        }
    }
}
