// Notula Mac M1: aplikasi desktop Compose Multiplatform (target macOS Apple Silicon).
import org.jetbrains.compose.desktop.application.dsl.TargetFormat

// Versi Mac mengikuti versi Android agar format berkas cocok (rencana Mac). Dibaca juga oleh build-mac.yml.
val notulaVersion = "0.2.14"

plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.compose.multiplatform)
}

kotlin {
    jvmToolchain(17)
}

// Notula Mac 0.2.14: logika pemrosesan yang sudah teruji di Android (pemotong audio, saringan halusinasi, gerbang
// segmen, label pembicara, titik simpan, API Kotlin sherpa-onnx) dipakai apa adanya. Berkasnya disalin dari :app saat
// build, bukan diduplikasi di repo. Satu-satunya ubahan: System.loadLibrary diganti pemuat pustaka bundel Mac.
val appSrc = rootProject.file("app/src/main/java")
val sharedFiles = listOf(
    "com/nousfercorp/triferNoter/asr/ChunkPlanner.kt",
    "com/nousfercorp/triferNoter/asr/HallucinationFilter.kt",
    "com/nousfercorp/triferNoter/refine/SegmentGate.kt",
    "com/nousfercorp/triferNoter/speakers/SpeakerLabeler.kt",
    "com/nousfercorp/triferNoter/speakers/Embeddings.kt",
    "com/nousfercorp/triferNoter/importer/Checkpoints.kt",
    "com/k2fsa/sherpa/onnx/OfflineSpeakerDiarization.kt",
    "com/k2fsa/sherpa/onnx/SpeakerEmbeddingExtractor.kt",
    "com/k2fsa/sherpa/onnx/OnlineStream.kt",
)
val sharedOut = layout.buildDirectory.dir("generated/shared-from-app")
val copyShared by tasks.registering(Copy::class) {
    from(appSrc) { sharedFiles.forEach { include(it) } }
    into(sharedOut)
    filter { line ->
        line.replace(
            "System.loadLibrary(\"sherpa-onnx-jni\")",
            "id.tragulus.notula.desktop.engine.NativeLibs.load(\"sherpa-onnx-jni\")",
        )
    }
}
sourceSets["main"].kotlin.srcDir(copyShared)

dependencies {
    implementation(project(":core"))
    implementation(compose.desktop.currentOs)
    implementation(compose.material3)
    implementation(compose.ui)
    implementation(compose.foundation)
}

compose.desktop {
    application {
        mainClass = "id.tragulus.notula.desktop.MainKt"
        // Versi untuk layar Tentang dan Cek Pembaruan.
        jvmArgs += listOf("-Dnotula.version=$notulaVersion", "-Xmx2g")
        nativeDistributions {
            targetFormats(TargetFormat.Dmg)
            packageName = "Notula"
            // macOS menolak versi bundel dengan MAJOR 0, jadi 0.x.y ditulis 1.x.y di Info.plist.
            // Nama DMG dan judul tetap memakai notulaVersion.
            packageVersion = "1." + notulaVersion.substringAfter('.')
            // Pustaka native (whisper.cpp Metal, sherpa-onnx) dibangun/diunduh CI ke resources/macos-arm64.
            appResourcesRootDir.set(project.layout.projectDirectory.dir("resources"))
            // java.net.http dan java.prefs dipakai (unduh model, Cek Pembaruan, pengaturan).
            modules("java.net.http", "java.prefs", "java.desktop", "jdk.unsupported")
            macOS {
                bundleID = "id.tragulus.notula"
                // Tanpa akun Apple Developer: tanda tangan ad-hoc dilakukan di CI
                // (codesign --sign -) agar app bisa jalan di Apple Silicon.
            }
        }
    }
}
