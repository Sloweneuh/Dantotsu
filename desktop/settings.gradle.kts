// The desktop app is its own Gradle build: AndroidCompat (the Android stand-in it runs extensions on)
// is compiled with a newer Kotlin than the Android app uses, and this keeps the two toolchains apart.
// It compiles the shared extension API and network code straight from ../core.
pluginManagement {
    repositories {
        gradlePluginPortal()
        mavenCentral()
        google()
    }
}
dependencyResolutionManagement {
    repositories {
        mavenCentral()
        google()
        maven("https://jitpack.io")
    }
}
rootProject.name = "dantotsu-desktop"
