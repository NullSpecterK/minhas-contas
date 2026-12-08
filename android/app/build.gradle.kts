plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

val releaseKeyPath = System.getenv("MC_RELEASE_KEYSTORE") ?: ""
val emulatorStartUrl = providers.gradleProperty("minhasContasStartUrl").orElse("").get()
val quotedEmulatorStartUrl = "\"" + emulatorStartUrl.replace("\\", "\\\\").replace("\"", "\\\"") + "\""

android {
    buildFeatures {
        buildConfig = true
    }

    namespace = "br.com.nullspecterk.minhascontas"
    compileSdk = 35

    defaultConfig {
        applicationId = "br.com.nullspecterk.minhascontas"
        minSdk = 23
        targetSdk = 35
        versionCode = 6
        versionName = "0.1.5"
        buildConfigField("String", "MINHAS_CONTAS_START_URL", quotedEmulatorStartUrl)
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

    kotlinOptions {
        jvmTarget = "1.8"
    }
}
