plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

val releaseKeyPath = System.getenv("MC_RELEASE_KEYSTORE") ?: ""

android {
    namespace = "br.com.nullspecterk.minhascontas"
    compileSdk = 35

    defaultConfig {
        applicationId = "br.com.nullspecterk.minhascontas"
        minSdk = 23
        targetSdk = 35
        versionCode = 10
        versionName = "0.1.9"
    }

    signingConfigs {
        create("release") {
            if (releaseKeyPath.isNotBlank()) {
                storeFile = file(releaseKeyPath)
                storePassword = System.getenv("MC_RELEASE_STORE_PASSWORD") ?: ""
                keyAlias = System.getenv("MC_RELEASE_KEY_ALIAS") ?: ""
                keyPassword = System.getenv("MC_RELEASE_KEY_PASSWORD") ?: ""
            }
        }
    }

    buildTypes {
        getByName("debug")
        getByName("release") {
            isMinifyEnabled = false
            if (releaseKeyPath.isNotBlank()) signingConfig = signingConfigs.getByName("release")
        }
    }

    lint {
        checkReleaseBuilds = false
        abortOnError = false
    }

    kotlinOptions {
        jvmTarget = "1.8"
    }
}

dependencies { implementation("androidx.webkit:webkit:1.12.1") }
