plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "app.linkcable.dual"
    compileSdk = 35

    defaultConfig {
        applicationId = "app.linkcable.dual"
        minSdk = 30
        targetSdk = 34
        versionCode = 1
        versionName = "0.1"
        // Seul arm64 : force le processus (et le renderer WebView) en 64 bits.
        // En 32 bits, le renderer manque d'espace d'adressage avec une ROM DS de 256 Mo et plante.
        ndk { abiFilters += "arm64-v8a" }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("debug")
        }
    }
    buildFeatures { buildConfig = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}

dependencies {
    implementation("androidx.webkit:webkit:1.12.1")
    implementation("androidx.appcompat:appcompat:1.6.1")
    implementation("androidx.core:core-ktx:1.15.0")
    // Apporte une petite lib native arm64 : sans lib native, Android lance l'app en 32 bits sur le Thor.
    implementation("androidx.graphics:graphics-path:1.0.1")
}
