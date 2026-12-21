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
        versionCode = 3
        versionName = "1.2"
    }

    // Release signing is optional. When no keystore is present (local dev or
    // CI without secrets), release builds are still produced but unsigned /
    // debug-signed so assembleRelease does not fail.
    val releaseKsCandidates = listOf(
        rootProject.file("multipass-release.jks"),
        file("multipass-release.jks"),
    )
    val releaseKsFile = releaseKsCandidates.firstOrNull { it.exists() }
    val hasReleaseKeystore = releaseKsFile != null &&
        (System.getenv("KS_PASSWORD")?.isNotBlank() == true ||
            System.getenv("KEYSTORE_BASE64")?.isNotBlank() == true ||
            project.hasProperty("RELEASE_STORE_PASSWORD"))

    signingConfigs {
        create("release") {
            if (hasReleaseKeystore && releaseKsFile != null) {
                storeFile = releaseKsFile
                storePassword = System.getenv("KS_PASSWORD")
                    ?: (project.findProperty("RELEASE_STORE_PASSWORD") as String? ?: "")
                keyAlias = System.getenv("KS_ALIAS")
                    ?: (project.findProperty("RELEASE_KEY_ALIAS") as String? ?: "multipass")
                keyPassword = System.getenv("KS_KEY_PASSWORD")
                    ?: (project.findProperty("RELEASE_STORE_PASSWORD") as String? ?: storePassword)
            }
        }
    }

    buildTypes {
        release {
            // Prefer a real release keystore when available.
            // Otherwise sign with the debug key so the APK is installable on devices
            // (unsigned APKs are rejected with "package appears to be invalid").
            if (hasReleaseKeystore) {
                signingConfig = signingConfigs.getByName("release")
            } else {
                signingConfig = signingConfigs.getByName("debug")
            }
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
    implementation("androidx.work:work-runtime-ktx:2.9.0")

    // Material 3 (Material You)
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.compose.ui:ui-tooling-preview")

    // Storage: EncryptedSharedPreferences (Keystore-backed)
    implementation("androidx.security:security-crypto:1.1.0-alpha06")

    // Biometrics (optional extra unlock method)
    implementation("androidx.biometric:biometric-ktx:1.2.0-alpha05")
    implementation("androidx.fragment:fragment-ktx:1.8.2")

    debugImplementation("androidx.compose.ui:ui-tooling")

    // Pure JVM tests: PolicyEngine and the time-window helpers have no
    // Android dependencies, so they run on the CI runner without an emulator.
    testImplementation("junit:junit:4.13.2")
}
