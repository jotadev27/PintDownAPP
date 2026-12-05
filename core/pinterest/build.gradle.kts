// Pure Kotlin module: everything about Pinterest (link parsing, page extraction, original resolving,
// safe HTTP) and the byte-level image checks. No Android APIs, so it is unit-tested on the JVM.
plugins {
    alias(libs.plugins.kotlin.jvm)
}

kotlin {
    jvmToolchain(17)
    compilerOptions {
        // Android 10 (the app's minSdk 29) ships the Java 8 class library, and Lint does not check
        // plain JVM modules. Compiling against exactly that API turns a newer call, such as
        // URLDecoder.decode(String, Charset) (Android 13+), into a build error instead of a crash.
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_1_8)
        freeCompilerArgs.add("-Xjdk-release=1.8")
    }
}

java {
    sourceCompatibility = JavaVersion.VERSION_1_8
    targetCompatibility = JavaVersion.VERSION_1_8
}

dependencies {
    api(libs.okhttp)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kotlinx.coroutines.core)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
}

tasks.test {
    // Live tests against pinterest.com run only when asked: ./gradlew :core:pinterest:test -Plive
    systemProperty("pintdown.live", project.hasProperty("live").toString())
    systemProperty("pintdown.share", project.findProperty("liveShare")?.toString().orEmpty())
    testLogging { events("passed", "skipped", "failed"); showStandardStreams = true }
}
