import java.util.Base64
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
    namespace = "id.tragulus.kerani"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        // ID aplikasi yang terpasang di HP. Tetap "notula" setelah berganti nama jadi
        // Kerani (0.3.7): bila diubah, Android menganggapnya aplikasi lain dan rekaman lama tidak ikut.
        // Nama paket kode (namespace) tetap, supaya JNI mesin transkripsi tidak berubah.
        applicationId = "id.tragulus.notula"
        minSdk = 29
        targetSdk = 36
        versionCode = 35
        versionName = "0.4.1"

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
        // Kunci debug BERSAMA (1 Jan 2027): tanpa ini tiap mesin/runner CI membuat kunci debug acak
        // sendiri, sehingga APK uji antar-build tidak bisa saling menimpa dan harus uninstall dulu
        // (data rekaman ikut terhapus). Keystore debug ini sengaja ikut repositori dalam base64
        // (debug-keystore.p12.base64, kata sandi baku "android"): ini BUKAN kunci rilis dan tidak
        // boleh dipakai menandatangani rilis — siapa pun bisa membuat APK bertanda tangan sama,
        // jadi APK debug tidak pernah boleh dipercaya sebagai rilis resmi.
        val debugKeystoreB64 = rootProject.file("debug-keystore.p12.base64")
        if (debugKeystoreB64.exists()) {
            val debugKeystore = rootProject.file(".gradle/debug-keystore.p12").apply {
                parentFile.mkdirs()
                writeBytes(Base64.getMimeDecoder().decode(debugKeystoreB64.readText()))
            }
            named("debug") {
                storeFile = debugKeystore
                storePassword = "android"
                keyAlias = "androiddebugkey"
                keyPassword = "android"
                storeType = "PKCS12"
                enableV1Signing = true
                enableV2Signing = true
            }
        }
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
        debug {
            // Penanda build uji di versionName (mis. 0.3.9-uji.123 dari nomor run CI) supaya build
            // yang terpasang bisa dibedakan di log/Tentang. versionCode TIDAK dinaikkan: tetap sama
            // dengan rilis, supaya APK uji berikutnya (dan rilis berikutnya) bisa menimpa.
            val runNumber = System.getenv("GITHUB_RUN_NUMBER")?.takeIf { it.isNotBlank() }
            versionNameSuffix = if (runNumber != null) "-uji.$runNumber" else "-uji"
        }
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
        // 0.4.0 langsung tertutup di pemasangan baru karena satu izin tidak dicantumkan. Build APK menjalankan lintDebug.
        checkOnly += "MissingPermission"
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

// Prototipe TinyASR: libtinyasr.a (arm64) dibangun dari sumber dkaraush/tinyasr
// commit terkunci bila belum ada di jniLibs, supaya workflow Build APK yang
// sudah ada bisa membangun APK prototipe tanpa workflow baru.
val tinyAsrLib = file("src/main/jniLibs/arm64-v8a/libtinyasr.a")
val tinySdkDir = System.getenv("ANDROID_SDK_ROOT") ?: System.getenv("ANDROID_HOME") ?: ""
val tinyNdkBin = "$tinySdkDir/ndk/28.2.13676358/toolchains/llvm/prebuilt/linux-x86_64/bin"
tasks.register<Exec>("buildTinyAsr") {
    onlyIf { !tinyAsrLib.exists() }
    environment("CARGO_TARGET_AARCH64_LINUX_ANDROID_LINKER", "$tinyNdkBin/aarch64-linux-android29-clang")
    environment("CC_aarch64_linux_android", "$tinyNdkBin/aarch64-linux-android29-clang")
    environment("AR_aarch64_linux_android", "$tinyNdkBin/llvm-ar")
    commandLine(
        "bash", "-e", "-c",
        """
        SRC="${'$'}{TMPDIR:-/tmp}/tinyasr-src"
        if [ ! -d "${'$'}SRC/.git" ]; then git clone https://github.com/dkaraush/tinyasr.git "${'$'}SRC"; fi
        cd "${'$'}SRC"
        git fetch --quiet origin c2e03f26442ab2e4b9e14c3919a85eede2f86d84 || true
        git checkout --quiet --force --detach c2e03f26442ab2e4b9e14c3919a85eede2f86d84
        for p in "${rootDir.absolutePath}"/third_party/tinyasr/patches/*.patch; do git apply --verbose "${'$'}p"; done
        rustup target add aarch64-linux-android
        cargo build --release --features c-api --target aarch64-linux-android
        mkdir -p "${tinyAsrLib.parentFile.absolutePath}"
        cp target/aarch64-linux-android/release/libtinyasr.a "${tinyAsrLib.absolutePath}"
        ls -lh "${tinyAsrLib.absolutePath}"
        """.trimIndent(),
    )
}
tasks.named("preBuild") { dependsOn("buildTinyAsr") }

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