import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
}

// Load release-signing config from keystore.properties (kept out of git). When the
// file is absent (CI, fresh clone), the release build stays unsigned instead of failing.
val keystorePropsFile = rootProject.file("keystore.properties")
val keystoreProps = Properties().apply {
    if (keystorePropsFile.exists()) keystorePropsFile.inputStream().use { load(it) }
}
val hasReleaseSigning = keystoreProps.getProperty("storeFile") != null

android {
    namespace = "com.mremotedroid.app"
    compileSdk = 36
    // same NDK as :freeRDPCore, so release packaging can strip the JNI library
    ndkVersion = "27.2.12479018"

    defaultConfig {
        applicationId = "com.mremotedroid.app"
        minSdk = 26
        targetSdk = 36
        versionCode = 27
        versionName = "1.10.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        if (hasReleaseSigning) {
            create("release") {
                storeFile = rootProject.file(keystoreProps.getProperty("storeFile"))
                storePassword = keystoreProps.getProperty("storePassword")
                keyAlias = keystoreProps.getProperty("keyAlias")
                keyPassword = keystoreProps.getProperty("keyPassword")
                // minSdk 26: v1 (JAR) signing is unnecessary; v2 + v3 (key rotation)
                enableV1Signing = false
                enableV2Signing = true
                enableV3Signing = true
            }
        }
    }

    buildTypes {
        debug {
            // installs next to the release build, so testing never touches real data
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
        }
        release {
            // R8: shrink/optimize code and drop unused resources (icons etc.)
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            if (hasReleaseSigning) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    // Split the APK per ABI so each download only carries one architecture's
    // native FreeRDP libs (the universal APK bundles both and is ~2x larger).
    androidResources {
        // UI languages: English (default), Russian, German, Spanish, French, Italian,
        // Chinese. Drops other locales pulled in by libraries so the UI is never
        // half-translated; Android 13+ also lists these in the per-app language setting.
        localeFilters += listOf("en", "ru", "de", "es", "fr", "it", "zh")
        generateLocaleConfig = true
    }

    packaging {
        jniLibs {
            // FreeRDP is built for 64-bit only. A library's 32-bit .so (androidx graphics-path)
            // made Google Play offer the app to 32-bit phones, where RDP then crashed.
            excludes += listOf("lib/armeabi-v7a/**", "lib/x86/**")
        }
    }

    splits {
        abi {
            // Per-ABI APKs for direct installs. An app bundle (Google Play) splits by
            // ABI itself and refuses multi-APK output, so turn this off for bundle builds.
            isEnable = gradle.startParameter.taskNames.none { it.contains("bundle", ignoreCase = true) }
            reset()
            include("arm64-v8a", "x86_64")
            isUniversalApk = true
        }
    }

    buildFeatures {
        compose = true
    }
    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
            // multi-release jars (JSch, Bouncy Castle): Android uses the base classes
            excludes += "/META-INF/versions/**"
        }
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

dependencies {
    implementation(project(":freeRDPCore"))
    implementation(project(":terminal"))
    implementation(libs.jsch)
    implementation(libs.bouncycastle)
    implementation(libs.play.review)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.ui)
    implementation(libs.androidx.ui.graphics)
    implementation(libs.androidx.ui.tooling.preview)
    implementation(libs.androidx.material3)
    implementation(libs.androidx.material.icons.extended)
    implementation(libs.androidx.navigation.compose)

    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)

    implementation(libs.androidx.biometric)
    implementation(libs.androidx.fragment)
    implementation(libs.kotlinx.coroutines.android)

    debugImplementation(libs.androidx.ui.tooling)

    testImplementation(libs.junit)
    // the real classes behind android.jar's stubs
    testImplementation(libs.org.json)
    testImplementation(libs.kxml)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(platform(libs.androidx.compose.bom))
}
