// Top-level build file where you can add configuration options common to all sub-projects/modules.
// The Firebase AI libraries are compiled with Kotlin 2.4: raise the Kotlin version that
// the Android Gradle plugin uses for its built-in Kotlin support.
buildscript {
    dependencies {
        classpath(libs.kotlin.gradle.plugin)
    }
}

plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.google.services) apply false
}