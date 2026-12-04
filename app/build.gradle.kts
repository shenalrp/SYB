// Build settings for the app itself.
// Web analogy: this is the app's package.json (name, version, dependencies).
plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.shenal.studyyoubitch"
    compileSdk {
        version = release(37) { minorApiLevel = 1 }   // Android 17.1 APIs (needed by Compose)
    }

    defaultConfig {
        applicationId = "com.shenal.studyyoubitch"
        minSdk = 33        // Android 13: needed for the automatic white (monochrome) logos
        targetSdk = 37     // Android 17, what Shenal's S25 Ultra runs
        versionCode = 1
        versionName = "0.1"
    }

    buildFeatures {
        compose = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2026.12.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("androidx.core:core-ktx:1.19.1")
}
