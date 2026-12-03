plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.dorry.multimuse"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.dorry.multimuse"
        minSdk = 28
        targetSdk = 35
        versionCode = 7
        versionName = "0.4.1-phase3-fix"
    }

    buildTypes {
        release {
            isMinifyEnabled = false
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlin {
        compilerOptions {
            jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
        }
    }
}

dependencies {
    implementation("androidx.webkit:webkit:1.12.1")
    implementation("androidx.recyclerview:recyclerview:1.3.2")
    // Fase 2: FileProvider + ContextCompat (izin runtime kamera/mik/lokasi).
    implementation("androidx.core:core-ktx:1.13.1")
}

