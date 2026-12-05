import java.util.Base64

plugins {
    id("com.android.application") // AGP is on the classpath via the root buildscript (see root build.gradle.kts)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

val keystoreBase64 = providers.environmentVariable("HUGINN_KEYSTORE_BASE64").orNull
val signingStorePassword = providers.environmentVariable("HUGINN_KEYSTORE_PASSWORD").orNull
val signingKeyAlias = providers.environmentVariable("HUGINN_KEY_ALIAS").orNull
val signingKeyPassword = providers.environmentVariable("HUGINN_KEY_PASSWORD").orNull
val signingSecrets = mapOf(
    "HUGINN_KEYSTORE_BASE64" to keystoreBase64,
    "HUGINN_KEYSTORE_PASSWORD" to signingStorePassword,
    "HUGINN_KEY_ALIAS" to signingKeyAlias,
    "HUGINN_KEY_PASSWORD" to signingKeyPassword,
)
val missingSigningSecrets = signingSecrets.filterValues { it.isNullOrBlank() }.keys
val hasReleaseSigning = missingSigningSecrets.isEmpty()
// Some but not all set is a typo or a missing secret: fail rather than silently debug-sign. Names only, never values.
if (missingSigningSecrets.isNotEmpty() && missingSigningSecrets.size < signingSecrets.size) {
    error("partial release signing secrets: missing ${missingSigningSecrets.joinToString()} (set all four or none)")
}

android {
    namespace = "com.wolfberserkr.huginn"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.wolfberserkr.huginn"
        minSdk = 28
        targetSdk = 36
        versionCode = 1
        versionName = "0.1.0"

        // Public by design (anon key); empty if the property is removed so the build still works.
        // The default lives in the repo-root gradle.properties; override with -Phuginn.supabaseAnonKey=... or ~/.gradle/gradle.properties.
        // Never put a service-role key here.
        val anonKey = providers.gradleProperty("huginn.supabaseAnonKey").orElse("").get()
        buildConfigField("String", "SUPABASE_URL", "\"https://npqpzzarohlvexqpqurg.supabase.co\"")
        buildConfigField("String", "SUPABASE_ANON_KEY", "\"$anonKey\"")
    }

    signingConfigs {
        if (hasReleaseSigning) {
            create("release") {
                val keystoreFile = layout.buildDirectory.file("huginn-release.jks").get().asFile
                keystoreFile.parentFile.mkdirs()
                keystoreFile.writeBytes(Base64.getMimeDecoder().decode(keystoreBase64!!))
                storeFile = keystoreFile
                storePassword = signingStorePassword
                keyAlias = signingKeyAlias
                keyPassword = signingKeyPassword
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            // Debug-signed when all four secrets are absent (local builds, branches). That key differs per CI runner,
            // so CI on main refuses to publish such an APK; see README "Release signing".
            signingConfig = signingConfigs.getByName(if (hasReleaseSigning) "release" else "debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }
}

kotlin {
    jvmToolchain(21)
}

dependencies {
    implementation(project(":core"))
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.text)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.glance.appwidget)
    implementation(libs.androidx.health.connect.client)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(platform(libs.supabase.bom))
    implementation(libs.supabase.auth)
    implementation(libs.supabase.postgrest)
    implementation(libs.supabase.functions)
    implementation(libs.ktor.client.okhttp)
}
