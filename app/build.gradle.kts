plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.multipass.lockscreen"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.multipass.lockscreen"
        minSdk = 26
        targetSdk = 34
        versionCode = 1
        versionName = "1.0"
    }

    signingConfigs {
        create("release") {
            // Signed in CI when the RELEASE_KEYSTORE_BASE64 secret is provided;
            // otherwise falls back to an unsigned release (debug APK always works).
            val ksFile = file("multipass-release.jks")
            if (System.getenv("KEYSTORE_BASE64")?.isNotBlank() == true || ksFile.exists()) {
                storeFile = ksFile
                storePassword = System.getenv("KS_PASSWORD") ?: ""
                keyAlias = System.getenv("KS_ALIAS") ?: ""
                keyPassword = System.getenv("KS_KEY_PASSWORD") ?: ""
            }
        }
    }

    buildTypes {
        release {
            signingConfig = signingConfigs.getByName("release")
            // R8 full-mode minification was crashing the build (OOM during
            // minifyReleaseWithR8) and offered no real benefit for a Compose app.
            isMinifyEnabled = false
            isShrinkResources = false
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
    kotlinOptions {
        jvmTarget = "17"
    }
    lint {
        // lintVitalAnalyzeRelease runs a second heavy JVM in parallel and gets
        // the build OOM-killed on low-RAM machines; disable it (debug builds unaffected).
        checkReleaseBuilds = false
        abortOnError = false
    }
    buildFeatures {
        compose = true
    }
    composeOptions {
        kotlinCompilerExtensionVersion = "1.5.14"
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.06.00")
    implementation(composeBom)

    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.activity:activity-compose:1.9.1")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.4")
    implementation("androidx.navigation:navigation-compose:2.7.7")

    // Material 3 (Material You)
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.compose.ui:ui-tooling-preview")

    // Storage: EncryptedSharedPreferences (Keystore-backed)
    implementation("androidx.security:security-crypto:1.1.0-alpha06")

    // Biometrics (optional extra unlock method)
    implementation("androidx.biometric:biometric-ktx:1.2.0-alpha05")

    debugImplementation("androidx.compose.ui:ui-tooling")
}
