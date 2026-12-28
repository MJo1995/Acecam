plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "com.acecam.app"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.acecam.app"
        minSdk = 29
        targetSdk = 36
        versionCode = 20
        versionName = "1.5.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        ndk {
            // Universal Android phone support (64-bit modern + 32-bit older/budget devices)
            abiFilters += listOf("arm64-v8a", "armeabi-v7a")
        }
    }

    dependenciesInfo {
        includeInApk = false
        includeInBundle = false
    }

    signingConfigs {
        create("release") {
            val keystorePath = System.getenv("ACECAM_KEYSTORE_PATH")
            if (!keystorePath.isNullOrBlank() && file(keystorePath).exists()) {
                storeFile = file(keystorePath)
                storePassword = System.getenv("ACECAM_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("ACECAM_KEY_ALIAS")
                keyPassword = System.getenv("ACECAM_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            vcsInfo {
                include = false
            }
            val releaseConfig = signingConfigs.getByName("release")
            val allowDebugSign = System.getenv("ACECAM_ALLOW_DEBUG_RELEASE_SIGNING") == "true"
            signingConfig = when {
                releaseConfig.storeFile != null -> releaseConfig
                allowDebugSign -> signingConfigs.getByName("debug")
                else -> null
            }
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
        debug {
            isMinifyEnabled = false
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

    packaging {
        resources {
            excludes += setOf(
                "/META-INF/{AL2.0,LGPL2.1}",
                "/META-INF/LICENSE*",
                "/META-INF/NOTICE*",
                "DebugProbesKt.bin",
                "kotlin-tooling-metadata.json"
            )
        }
    }
}

// Hard guard: refuse to silently produce a debug-signed release APK when the release keystore is missing
gradle.taskGraph.whenReady {
    val buildingRelease = allTasks.any { task ->
        task.name.equals("assembleRelease", ignoreCase = true) ||
            task.name.equals("bundleRelease", ignoreCase = true)
    }
    if (buildingRelease) {
        val releaseConfig = android.signingConfigs.getByName("release")
        val allowDebugSign = System.getenv("ACECAM_ALLOW_DEBUG_RELEASE_SIGNING") == "true"
        if (releaseConfig.storeFile == null && !allowDebugSign) {
            throw GradleException(
                "ACECAM_KEYSTORE_PATH is missing or does not exist. " +
                    "Refusing to fall back to debug signing for a release build."
            )
        }
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.activity.compose)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)

    implementation(libs.androidx.datastore.preferences)
    implementation(libs.androidx.media3.exoplayer)
    implementation(libs.androidx.media3.ui)
    implementation(libs.kotlinx.coroutines.android)

    testImplementation(libs.junit)
}
