plugins {
    id("com.android.application")
}

// Release signing is optional: without these properties the release APK is unsigned.
// Never put them in this repository. See "Release builds" in README.md.
val releaseKeystore = providers.gradleProperty("ankiDriveKeystore").orNull

android {
    namespace = "com.ankidrive.app"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.ankidrive.app"
        minSdk = 26
        targetSdk = 36
        versionCode = 10
        versionName = "1.0.10"
    }

    signingConfigs {
        if (releaseKeystore != null) {
            create("release") {
                storeFile = file(releaseKeystore)
                storePassword = providers.gradleProperty("ankiDriveKeystorePassword").get()
                keyAlias = providers.gradleProperty("ankiDriveKeyAlias").get()
                keyPassword = providers.gradleProperty("ankiDriveKeystorePassword").get()
            }
        }
    }

    buildTypes {
        release {
            signingConfig = signingConfigs.findByName("release")
            // Keep this off: the app was only tested without code shrinking.
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    testOptions {
        unitTests.isIncludeAndroidResources = true
    }

    buildFeatures {
        viewBinding = true
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("com.google.android.material:material:1.12.0")
    implementation("androidx.media:media:1.7.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    // Draws LaTeX equations offline (MIT licence).
    implementation("io.github.erweixin:ratex-android:0.1.16")

    testImplementation("junit:junit:4.13.2")
    // Runs the session service without a phone.
    testImplementation("org.robolectric:robolectric:4.14.1")
}
