import java.util.Properties

pluginManagement {
    repositories {
        gradlePluginPortal()
        mavenCentral()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        mavenCentral()
        // Only contacted when :app's dependencies are resolved.
        google {
            content {
                includeGroupByRegex("com\\.android.*")
                includeGroupByRegex("com\\.google.*")
                includeGroupByRegex("androidx.*")
            }
        }
    }
}

rootProject.name = "huginn"

// :app needs the Android SDK. Include it only when one is detected so that
// `./gradlew :core:test` works on machines without the SDK (CI has ANDROID_HOME set).
fun androidSdkPresent(): Boolean {
    listOf("ANDROID_HOME", "ANDROID_SDK_ROOT").forEach { name ->
        val value = System.getenv(name)
        if (!value.isNullOrBlank() && file(value).isDirectory) return true
    }
    val local = file("local.properties")
    if (local.isFile) {
        val dir = Properties().also { p -> local.inputStream().use { p.load(it) } }.getProperty("sdk.dir")
        if (!dir.isNullOrBlank() && file(dir).isDirectory) return true
    }
    return false
}

include(":core")
val withAndroid = androidSdkPresent()
gradle.extra["huginn.withAndroid"] = withAndroid
if (withAndroid) {
    include(":app")
} else {
    logger.lifecycle("Android SDK not found: skipping :app (only :core is configured).")
}
