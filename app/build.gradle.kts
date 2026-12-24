import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
}

// Kunci penandatangan release dibaca dari keystore.properties (tidak ikut repositori). Tanpa berkas itu,
// build release tetap berjalan tetapi tidak ditandatangani.
val keystoreProps = Properties().apply {
    val f = rootProject.file("keystore.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}

android {
    namespace = "com.nousfercorp.triferNoter"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        // ID aplikasi sendiri agar terpasang terpisah dari Trifer Noter. Tetap "notula" setelah berganti nama jadi
        // Kerani (0.3.7): bila diubah, Android menganggapnya aplikasi lain dan rekaman lama tidak ikut.
        // Nama paket kode (namespace) tetap, supaya JNI mesin transkripsi tidak berubah.
        applicationId = "id.tragulus.notula"
        minSdk = 29
        targetSdk = 36
        versionCode = 32
        versionName = "0.3.8"

        // Pustaka native sherpa-onnx hanya disediakan untuk arm64 (PRD: ABI arm64-v8a).
        ndk {
            abiFilters += "arm64-v8a"
        }

        // whisper.cpp (fitur Rapikan). -march=armv8.6-a mengaktifkan kernel int8 (i8mm) yang 2-3x lebih cepat; +fp16
        // mempercepat attention (float 16-bit). fp16fml dimatikan karena tidak dicek saat runtime. CPU tanpa i8mm/fp16
        // tidak boleh memuat pustaka ini (dicek saat runtime, lihat WhisperSupport).
        externalNativeBuild {
            cmake {
                arguments += listOf(
                    "-DANDROID_STL=c++_static",
                    "-DCMAKE_C_FLAGS=-march=armv8.6-a+fp16+nofp16fml",
                    "-DCMAKE_CXX_FLAGS=-march=armv8.6-a+fp16+nofp16fml",
                )
            }
        }

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        if (keystoreProps.isNotEmpty()) {
            create("release") {
                storeFile = rootProject.file(keystoreProps.getProperty("storeFile"))
                storePassword = keystoreProps.getProperty("storePassword")
                keyAlias = keystoreProps.getProperty("keyAlias")
                keyPassword = keystoreProps.getProperty("keyPassword")
                // Notula 0.2.3: tanda tangan v1 (JAR) ikut dipasang, agar installer bawaan sebagian merek HP
                // (mis. ColorOS) tetap menemukan sertifikat. v2/v3 tetap aktif.
                enableV1Signing = true
                enableV2Signing = true
            }
        }
    }

    buildTypes {
        release {
            if (keystoreProps.isNotEmpty()) signingConfig = signingConfigs.getByName("release")
            // Simbol pustaka native untuk laporan crash di Play Console.
            ndk { debugSymbolLevel = "SYMBOL_TABLE" }
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }
    // Notula: APK rilis dibangun di GitHub Actions; pemeriksaan lint tidak boleh menggagalkan rilis.
    lint {
        checkReleaseBuilds = false
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    buildFeatures {
        compose = true
    }
    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
            version = "3.22.1"
        }
    }
}

ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}

dependencies {
    // Notula 0.2.15: pembaca berkas .notula (dibuat di Mac) dipakai bersama dari :core.
    implementation(project(":core"))
    // Notula 0.3.0: pindai kode QR pasangan komputer (tanpa Google Play Services).
    implementation("com.journeyapps:zxing-android-embedded:4.3.0")
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)
    testImplementation(libs.junit)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    debugImplementation(libs.androidx.compose.ui.tooling)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
}