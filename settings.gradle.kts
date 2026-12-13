/*
 * Smart Island (2026)
 * © Animesh Gupta — github.com/agupta07505
 * Licensed under the GNU GPL v3 License
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

pluginManagement {
    repositories {
        google()
        if (providers.environmentVariable("CI").orNull == "true") {
            maven {
                name = "GoogleMavenCentralMirror"
                url = uri("https://maven-central.storage-download.googleapis.com/maven2/")
            }
        }
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        // Use Google's Maven Central mirror to avoid HTTP 429 rate-limiting on GitHub Actions
        // (especially for large Robolectric android-all-instrumented framework JARs).
        maven {
            name = "GoogleMavenCentralMirror"
            url = uri("https://maven-central.storage-download.googleapis.com/maven2/")
            if (providers.environmentVariable("CI").orNull != "true") {
                content {
                    includeGroup("org.robolectric")
                }
            }
        }
        mavenCentral()
    }
}

rootProject.name = "Smart Island"
include(":app")
include(":baselineprofile")
