// AGP is added to the build classpath only when :app is part of the build (Android SDK present),
// so `./gradlew :core:test` never touches Google's Maven on machines without the SDK.
buildscript {
    val androidPresent = gradle.extra["huginn.withAndroid"] == true
    repositories {
        mavenCentral()
        google()
    }
    dependencies {
        if (androidPresent) {
            classpath("com.android.tools.build:gradle:${property("agpVersion")}")
        }
    }
}

plugins {
    alias(libs.plugins.kotlin.jvm) apply false
    alias(libs.plugins.kotlin.android) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.kotlin.serialization) apply false
}
