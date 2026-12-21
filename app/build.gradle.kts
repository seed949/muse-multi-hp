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
        versionCode = 33
        versionName = "0.16.8-rapi"
    }

    buildTypes {
        release {
            isMinifyEnabled = false
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
        // Library WireGuard memakai fitur Java 8+; desugaring wajib
        // menurut README resminya.
        isCoreLibraryDesugaringEnabled = true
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
    // v2: kunci PIN / biometrik — BiometricPrompt (butuh FragmentActivity
    // untuk LockActivity; fragment-ktx menyediakannya tanpa AppCompat).
    implementation("androidx.biometric:biometric:1.1.0")
    implementation("androidx.fragment:fragment-ktx:1.8.5")
    // v0.16.6: VPN WireGuard di dalam aplikasi (library resmi, Apache-2.0).
    implementation("com.wireguard.android:tunnel:1.0.20260102")
    coreLibraryDesugaring("com.android.tools:desugar_jdk_libs:2.1.5")
    testImplementation("junit:junit:4.13.2")
}

