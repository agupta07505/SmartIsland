/*
 * Smart Island (2026)
 * © Animesh Gupta — github.com/agupta07505
 * Licensed under the GNU GPL v3 License
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

buildscript {
    repositories {
        google()
        if (providers.environmentVariable("CI").orNull == "true") {
            maven {
                name = "GoogleMavenCentralMirror"
                url = uri("https://maven-central.storage-download.googleapis.com/maven2/")
            }
        }
        mavenCentral()
    }
    dependencies {
        classpath("com.android.tools.build:gradle:9.1.1")
        // Newer R8 than the one bundled with AGP (resolves from Google Maven; highest version wins)
        classpath("com.android.tools:r8:9.4.38")
        classpath("org.jetbrains.kotlin:kotlin-gradle-plugin:2.3.21")
        classpath("org.jetbrains.kotlin:compose-compiler-gradle-plugin:2.3.21")
        classpath("com.google.dagger:hilt-android-gradle-plugin:2.60.1")
        classpath("androidx.baselineprofile:androidx.baselineprofile.gradle.plugin:1.4.1")
    }
}
