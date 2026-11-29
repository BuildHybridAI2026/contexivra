import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.google.services)
}

// Host of the local Firebase emulators, read from local.properties (git-ignored).
// Default: the Android emulator's alias for the development machine.
// Set "contexivra.emulatorHost=" (empty) to use the real Firebase project.
val localProperties = Properties().apply {
    val file = rootProject.file("local.properties")
    if (file.exists()) file.inputStream().use { load(it) }
}
// A phone connected by USB reaches them through "adb reverse": build with
// -Pcontexivra.emulatorHost=localhost, which takes precedence over local.properties.
val emulatorHost: String = ((findProperty("contexivra.emulatorHost") as String?)
    ?: localProperties.getProperty("contexivra.emulatorHost", "10.0.2.2")).trim()

// Release builds only: an App Check debug token registered in the Firebase console, so that
// an APK shared with judges can call the cloud model without the Play Store. Never committed.
val appCheckDebugToken: String = localProperties.getProperty("contexivra.appCheckDebugToken", "").trim()

android {
    namespace = "com.contexivra.citizen"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        applicationId = "com.contexivra.citizen"
        minSdk = 26
        targetSdk = 37
        versionCode = 1
        versionName = "1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        buildConfigField("String", "EMULATOR_HOST", "\"\"")
        buildConfigField("String", "APP_CHECK_DEBUG_TOKEN", "\"\"")
        buildConfigField("String", "CLOUD_MODEL", "\"gemini-3.5-flash-lite\"")
    }

    buildTypes {
        // Local environment: Auth and Firestore on the Firebase emulators.
        debug {
            buildConfigField("String", "EMULATOR_HOST", "\"$emulatorHost\"")
        }
        // Deployed environment: the real Firebase project.
        release {
            buildConfigField("String", "APP_CHECK_DEBUG_TOKEN", "\"$appCheckDebugToken\"")
            // Signed with the debug key so that the APK installs without a private keystore.
            // Not suitable for a store release.
            signingConfig = signingConfigs.getByName("debug")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
}

dependencies {
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kotlinx.coroutines.play.services)

    // Firebase. The on-device SDK is not in the BoM yet, so the AI libraries are pinned.
    implementation(platform(libs.firebase.bom))
    implementation(libs.firebase.firestore)
    implementation(libs.firebase.auth)
    implementation(libs.firebase.ai)
    implementation(libs.firebase.ai.ondevice)
    implementation(libs.firebase.appcheck.debug)

    testImplementation(libs.junit)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
    debugImplementation(libs.androidx.compose.ui.tooling)
}