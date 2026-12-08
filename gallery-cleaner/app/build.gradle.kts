plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// En GitHub Actions cada compilación tiene un número distinto: así el APK nuevo
// se instala encima del anterior sin desinstalar.
val buildNumber = (System.getenv("BUILD_NUMBER") ?: "1").toInt()

android {
    namespace = "com.guille.limpiagaleria"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.guille.limpiagaleria"
        minSdk = 30 // Android 11: necesario para la papelera del sistema
        targetSdk = 35
        versionCode = buildNumber
        versionName = "0.2.$buildNumber"
        // Solo móviles reales (ARM): APK más pequeño.
        ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a") }
    }

    signingConfigs {
        // Clave SOLO para pruebas, guardada en el repo para que todas las
        // compilaciones tengan la misma firma y puedas actualizar la app.
        create("pruebas") {
            storeFile = file("pruebas.keystore")
            storePassword = "limpiagaleria"
            keyAlias = "limpiagaleria"
            keyPassword = "limpiagaleria"
        }
    }

    buildTypes {
        // Se instala la versión "release" (no depurable), que Play Protect ve con menos recelo.
        release {
            isMinifyEnabled = false
            isDebuggable = false
            signingConfig = signingConfigs.getByName("pruebas")
        }
    }

    lint {
        checkReleaseBuilds = false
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
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.12.01")
    implementation(composeBom)
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.ui:ui-tooling-preview")
    debugImplementation("androidx.compose.ui:ui-tooling")

    // Modelos de ML Kit INCLUIDOS en la app: funcionan sin internet.
    implementation("com.google.mlkit:image-labeling:17.0.9")
    implementation("com.google.mlkit:text-recognition:16.0.1")
}
