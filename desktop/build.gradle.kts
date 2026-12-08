import org.jetbrains.compose.desktop.application.dsl.TargetFormat

// Kotlin's plugins come from the root buildscript classpath, at the Android app's Kotlin version.
plugins {
    kotlin("jvm")
    kotlin("plugin.serialization")
    kotlin("plugin.compose")
    id("org.jetbrains.compose") version "1.13.0"
}

kotlin {
    jvmToolchain(21)
    compilerOptions.freeCompilerArgs.add("-Xcontext-parameters")
}

// Shared with the Android app: extension API, sources, network stack. :core is an Android library,
// so its sources are compiled here against AndroidCompat's stand-ins instead of the Android SDK.
sourceSets.main { kotlin.srcDir("../core/src/main/java") }

// Suwayomi's AndroidCompat and its runtime classpath (Android stand-ins, dex2jar, apk-parser, koin,
// JCEF…). Not published anywhere: build it with compat/build-compat.sh (see compat/README.md).
val compatLibs = fileTree("compat/libs") {
    include("*.jar")
    // AndroidCompat brings okio 3.9, older than the one OkHttp 5 needs (NoSuchMethodError otherwise).
    exclude("okio-jvm-*.jar")
}

val okhttp = "5.4.0"
dependencies {
    implementation(compatLibs)
    implementation(compose.desktop.currentOs)
    implementation(compose.material3)
    implementation("org.jetbrains.compose.material:material-icons-extended:1.7.3")
    implementation("com.squareup.okhttp3:okhttp:$okhttp")
    implementation("com.squareup.okhttp3:okhttp-brotli:$okhttp")
    implementation("com.squareup.okhttp3:okhttp-dnsoverhttps:$okhttp")
    implementation("com.squareup.okhttp3:logging-interceptor:$okhttp")
    implementation("uy.kohesive.injekt:injekt-core:1.16.1")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-swing:1.11.0")
    implementation("org.ow2.asm:asm:9.11.1")
    implementation("org.nanohttpd:nanohttpd:2.3.1")
    implementation("com.github.gpanther:java-nat-sort:natural-comparator-1.1")
}

// Windowed JCEF (the Cloudflare check window) reaches into AWT internals.
val awtOpens = listOf(
    "--add-exports=java.desktop/sun.awt=ALL-UNNAMED",
    "--add-exports=java.desktop/sun.awt.windows=ALL-UNNAMED",
    "--add-exports=java.desktop/sun.java2d=ALL-UNNAMED",
    "--add-opens=java.desktop/sun.awt=ALL-UNNAMED",
    "--add-opens=java.desktop/java.awt=ALL-UNNAMED",
)

compose.desktop {
    application {
        mainClass = "ani.dantotsu.desktop.MainKt"
        jvmArgs += awtOpens
        // Where JCEF's native files are; set DANTOTSU_CEF_DIR (or -Ddantotsu.cef.dir) for development.
        System.getenv("DANTOTSU_CEF_DIR")?.let { jvmArgs += "-Ddantotsu.cef.dir=$it" }
        System.getenv("DANTOTSU_DATA_DIR")?.let { jvmArgs += "-Ddantotsu.data.dir=$it" }
        nativeDistributions {
            targetFormats(TargetFormat.Msi, TargetFormat.Exe)
            packageName = "Dantotsu"
            packageVersion = "1.0.0"
        }
    }
}
