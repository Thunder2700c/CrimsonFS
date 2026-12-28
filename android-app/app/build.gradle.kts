plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "dev.crimsonfs"
    compileSdk = 36
    ndkVersion = "28.0.13004108"

    val propVersionCode = (project.findProperty("versionCode") as String?)?.toIntOrNull()
    val propVersionName = (project.findProperty("versionName") as String?)?.takeIf { it.isNotBlank() }

    defaultConfig {
        // Frozen permanently so every future APK installs as an in-place Update.
        applicationId = "dev.crimsonfs"
        minSdk = 26
        targetSdk = 36
        versionCode = propVersionCode ?: 1
        versionName = propVersionName ?: "0.1.0"

        ndk {
            abiFilters += listOf("arm64-v8a")
        }

        externalNativeBuild {
            cmake {
                arguments += listOf("-DANDROID_STL=c++_shared")
            }
        }
    }

    val ksPath = System.getenv("KEYSTORE_FILE")?.takeIf { it.isNotBlank() }
    if (ksPath != null) {
        val ksPass = System.getenv("KEYSTORE_PASSWORD")
        val kAlias = System.getenv("KEY_ALIAS")
        val kPass = System.getenv("KEY_PASSWORD")
        val missing = buildList {
            if (ksPass.isNullOrBlank()) add("KEYSTORE_PASSWORD")
            if (kAlias.isNullOrBlank()) add("KEY_ALIAS")
            if (kPass.isNullOrBlank()) add("KEY_PASSWORD")
        }
        if (missing.isNotEmpty()) {
            throw GradleException("KEYSTORE_FILE is set but missing required env vars: ${missing.joinToString(", ")}")
        }
        val ksFile = file(ksPath)
        if (!ksFile.isFile) {
            throw GradleException("KEYSTORE_FILE does not exist: ${ksFile.absolutePath}")
        }
        val detectedType = System.getenv("KEYSTORE_TYPE")?.takeIf { it.isNotBlank() } ?: when {
            ksPath.endsWith(".p12", ignoreCase = true) || ksPath.endsWith(".pfx", ignoreCase = true) -> "PKCS12"
            ksPath.endsWith(".jks", ignoreCase = true) -> "JKS"
            else -> "PKCS12"
        }
        signingConfigs {
            create("release") {
                storeFile = ksFile
                storeType = detectedType
                storePassword = ksPass
                keyAlias = kAlias
                keyPassword = kPass
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            isDebuggable = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
            // Never silently fall back to an ephemeral debug keystore.
            signingConfig = if (ksPath != null) signingConfigs.getByName("release") else null
        }
        debug {
            // Keep applicationId identical to release (no .debug suffix).
            isDebuggable = true
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }

    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
            version = "3.22.1"
        }
    }

    packaging {
        jniLibs {
            useLegacyPackaging = false
        }
        resources {
            excludes += setOf("/META-INF/{AL2.0,LGPL2.1}")
        }
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.core.splashscreen)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.ui)
    implementation(libs.androidx.ui.graphics)
    implementation(libs.androidx.ui.tooling.preview)
    implementation(libs.androidx.material3)
    implementation(libs.androidx.material.icons.extended)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.androidx.documentfile)
    implementation(libs.androidx.profileinstaller)
    implementation(libs.kotlinx.coroutines.android)
    // Optional privileged backend for /Android/data and /Android/obb (100% FOSS).
    implementation(libs.shizuku.api)
    implementation(libs.shizuku.provider)
    // AES-256 encrypted ZIP, split ZIP, and atomic in-place ZIP/MCPACK editing (Apache-2.0).
    implementation(libs.zip4j)
    // Audio tag editor (LGPL-2.1+, documented in THIRD_PARTY_LICENSES.md & About screen).
    implementation(libs.jaudiotagger)
    // Device biometric / PIN lock inside CrimsonFS (Apache-2.0).
    implementation(libs.androidx.biometric)
    implementation(libs.androidx.biometric.compose)
    testImplementation(libs.junit)
}
