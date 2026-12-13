/*
 * Smart Island (2026)
 * © Animesh Gupta — github.com/agupta07505
 * Licensed under the GNU GPL v3 License
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

import org.gradle.api.file.Directory
import org.gradle.api.file.FileCollection
import org.gradle.api.provider.Provider
import org.gradle.api.tasks.InputFiles
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.Sync
import org.gradle.api.tasks.testing.Test
import org.gradle.api.tasks.testing.logging.TestExceptionFormat
import org.gradle.process.CommandLineArgumentProvider

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.kapt")
    id("com.google.dagger.hilt.android")
    id("androidx.baselineprofile")
}

val signingStoreFile = providers.environmentVariable("SIGNING_STORE_FILE")
val signingStorePassword = providers.environmentVariable("SIGNING_STORE_PASSWORD")
val signingKeyAlias = providers.environmentVariable("SIGNING_KEY_ALIAS")
val signingKeyPassword = providers.environmentVariable("SIGNING_KEY_PASSWORD")
val hasReleaseSigning = signingStoreFile.isPresent &&
    signingStorePassword.isPresent &&
    signingKeyAlias.isPresent &&
    signingKeyPassword.isPresent

android {
    namespace = "com.agupta07505.smartisland"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.agupta07505.smartisland"
        minSdk = 26
        targetSdk = 36
        versionCode = 11
        versionName = "8.0.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildFeatures {
        compose = true
        buildConfig = true
        aidl = true
    }

    // The app ships five languages; libraries bring dozens more strings files that nobody can pick.
    // Add a language here when a values-<code> folder is added.
    androidResources {
        localeFilters += listOf("en", "es", "ja", "pt-rBR", "zh-rCN")
    }

    // No dependency list inside the APK
    dependenciesInfo {
        includeInApk = false
        includeInBundle = false
    }

    packaging {
        resources {
            excludes += setOf(
                "/META-INF/{AL2.0,LGPL2.1}",
                "/META-INF/*.version",
                "DebugProbesKt.bin",
                "kotlin-tooling-metadata.json"
            )
        }
    }

    signingConfigs {
        create("release") {
            if (hasReleaseSigning) {
                storeFile = file(signingStoreFile.get())
                storePassword = signingStorePassword.get()
                keyAlias = signingKeyAlias.get()
                keyPassword = signingKeyPassword.get()
            }
        }
    }

    buildTypes {
        release {
            if (hasReleaseSigning) {
                signingConfig = signingConfigs.getByName("release")
            }
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    lint {
        checkReleaseBuilds = false
        abortOnError = true
        warningsAsErrors = true
        checkDependencies = true
        disable += setOf(
            "AndroidGradlePluginVersion",
            "GradleDependency",
            "ObsoleteSdkInt",
            "InternalInsetResource",
            "DiscouragedApi",
            "OldTargetApi",
            "UnusedAttribute",
            "LocalContextResourcesRead",
            "LocalContextGetResourceValueCall",
            "PluralsCandidate",
            "TypographyEllipsis",
            "FrequentlyChangingValue",
            "UnusedResources",
            "IconLauncherShape",
            "MonochromeLauncherIcon",
            "UseKtx",
            "IconXmlAndPng",
            "BatteryLife",
            "ConfigurationScreenWidthHeight",
            "ModifierParameter",
            "MissingTranslation",
            "Typos"
        )
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    testOptions {
        unitTests {
            isReturnDefaultValues = true
            isIncludeAndroidResources = true
        }
    }

    kotlin {
        compilerOptions {
            jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
        }
    }
}

baselineProfile {
    // Generate from a phone or emulator that is already connected (the island needs the overlay and
    // accessibility permissions, which a managed device cannot hold). Run: ./gradlew :app:generateBaselineProfile
    // The result is written to app/src/main/generated/baselineProfiles/baseline-prof.txt and committed;
    // the release build packages it from there by itself (mergeIntoMain puts it under main, not under
    // the release variant, so any build type picks it up).
    saveInSrc = true
    mergeIntoMain = true
    automaticGenerationDuringBuild = false
}

// Resolve each Robolectric Android framework JAR in its own configuration so Gradle does not
// collapse multiple versions of org.robolectric:android-all-instrumented to the highest one,
// and unit tests run offline against Gradle's cache instead of Robolectric's HttpURLConnection fetcher.
val robolectricSdkDeps = listOf(
    // Keep in sync with Robolectric 4.14.1 PREINSTRUMENTED_VERSION (7):
    // SDK 34 for @Config(sdk = [34]) tests and SDK 35 (maxKnownSdk) for loadAppPackage.
    "org.robolectric:android-all-instrumented:14-robolectric-10818077-i7",
    "org.robolectric:android-all-instrumented:15-robolectric-12650502-i7"
)

val robolectricSdkConfigurations = robolectricSdkDeps.mapIndexed { index, notation ->
    configurations.create("robolectricSdk$index") {
        isCanBeConsumed = false
        isCanBeResolved = true
        isTransitive = false
    }.also { config ->
        dependencies.add(config.name, notation)
    }
}

val robolectricSdkFiles: FileCollection = files(robolectricSdkConfigurations)

val robolectricDepsDir = layout.buildDirectory.dir("robolectric-deps")
val syncRobolectricSdk by tasks.registering(Sync::class) {
    from(robolectricSdkFiles)
    into(robolectricDepsDir)
}

class RobolectricOfflineArgs(
    @get:Internal val sdkDir: Provider<Directory>,
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.NAME_ONLY)
    val sdkFiles: FileCollection
) : CommandLineArgumentProvider {
    override fun asArguments(): Iterable<String> = listOf(
        "-Drobolectric.offline=true",
        "-Drobolectric.dependency.dir=${sdkDir.get().asFile.absolutePath}"
    )
}

tasks.withType<Test>().configureEach {
    dependsOn(syncRobolectricSdk)
    jvmArgumentProviders.add(
        RobolectricOfflineArgs(
            sdkDir = robolectricDepsDir,
            sdkFiles = robolectricSdkFiles
        )
    )
    testLogging {
        events("failed")
        exceptionFormat = TestExceptionFormat.FULL
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2026.02.01")

    implementation(composeBom)
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("androidx.compose.animation:animation")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.core:core-ktx:1.18.0")
    implementation("androidx.datastore:datastore-preferences:1.2.1")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.10.0")
    implementation("androidx.lifecycle:lifecycle-service:2.10.0")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.10.0")
    implementation("androidx.profileinstaller:profileinstaller:1.4.1")
    "baselineProfile"(project(":baselineprofile"))
    implementation("com.google.dagger:hilt-android:2.60.1")
    kapt("com.google.dagger:hilt-compiler:2.60.1")

    // Rikka Shizuku API
    implementation("dev.rikka.shizuku:api:13.1.5")
    implementation("dev.rikka.shizuku:provider:13.1.5")

    // Hidden-API exemptions (used for the overlay's touch-through region); no root or LSPosed app needed.
    implementation("org.lsposed.hiddenapibypass:hiddenapibypass:6.1")

    debugImplementation(composeBom)
    debugImplementation("androidx.compose.ui:ui-tooling")

    testImplementation("junit:junit:4.13.2")
    testImplementation("io.mockk:mockk:1.13.10")
    testImplementation("org.robolectric:robolectric:4.14.1")
    testImplementation("androidx.test:core:1.6.1")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.8.0")
    testImplementation("app.cash.turbine:turbine:1.1.0")
    testImplementation("org.json:json:20240303")

    androidTestImplementation(composeBom)
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    androidTestImplementation("androidx.test.espresso:espresso-core:3.6.1")
}
