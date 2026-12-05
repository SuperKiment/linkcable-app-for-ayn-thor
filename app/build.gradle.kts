plugins {
    id("com.android.application")
}

android {
    namespace = "app.linkcable.dual"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }

    defaultConfig {
        applicationId = "app.linkcable.dual"
        minSdk = 30
        targetSdk = 34
        versionCode = 4
        versionName = "0.3.1"
        ndk { abiFilters += "arm64-v8a" }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("debug")
        }
    }
    buildFeatures { buildConfig = true }
    // Bibliothèques natives compressées dans l'APK : ~2× plus léger à télécharger.
    packaging { jniLibs { useLegacyPackaging = true } }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    // Moteur Firefox embarqué : la WebView système du Thor est figée en Chromium 109 32 bits,
    // qui plante au chargement d'une ROM DS de 256 Mo.
    implementation("org.mozilla.geckoview:geckoview-arm64-v8a:161.0.20261130185826")
    implementation("androidx.appcompat:appcompat:1.6.1")
    implementation("androidx.core:core-ktx:1.15.0")
}
