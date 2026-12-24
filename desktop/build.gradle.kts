// Notula Mac M1: aplikasi desktop Compose Multiplatform (target macOS Apple Silicon). 0.2.19: juga Windows x64.
import org.jetbrains.compose.desktop.application.dsl.TargetFormat

// Versi komputer (Mac, Windows, Linux). Sejak 0.3.0 terpisah dari versi Android: rilis komputer bertag desktop-v<versi>
// dan hanya terbit bila nilai ini berubah. Dibaca juga oleh build-mac.yml, build-windows.yml, build-linux.yml, rilis.yml.
val notulaVersion = "0.3.7"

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
    // Notula Mac 0.2.15: tema HP (warna, huruf, bentuk) dipakai apa adanya agar tampilan Mac sama dengan HP.
    "com/nousfercorp/triferNoter/ui/theme/Color.kt",
    "com/nousfercorp/triferNoter/ui/theme/Type.kt",
    "com/nousfercorp/triferNoter/ui/theme/Theme.kt",
    // Notula Mac 0.2.15: Ekspor memakai susunan dokumen, penulis DOCX, format waktu, dan prompt Paket AI dari HP.
    "com/nousfercorp/triferNoter/export/Blocks.kt",
    "com/nousfercorp/triferNoter/export/DocxWriter.kt",
    "com/nousfercorp/triferNoter/util/TimeFormat.kt",
    "com/nousfercorp/triferNoter/ai/AiPrompts.kt",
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

// Notula Mac 0.2.15: ikon dan logo dari drawable HP (vektor Android), dibaca app Mac sebagai sumber daya icons/.
val appIcons = listOf(
    "ic_launcher_foreground", "ic_impor", "ic_putar", "ic_jeda", "ic_hapus", "ic_ekspor",
    "ic_catatan", "ic_pengaturan", "ic_edit", "ic_salin",
)
val copyIcons by tasks.registering(Copy::class) {
    from(rootProject.file("app/src/main/res/drawable")) {
        appIcons.forEach { include("$it.xml") }
        into("icons")
    }
    into(layout.buildDirectory.dir("generated/icons-from-app"))
}
sourceSets["main"].resources.srcDir(copyIcons)

dependencies {
    implementation(project(":core"))
    implementation(compose.desktop.currentOs)
    implementation(compose.material3)
    implementation(compose.ui)
    implementation(compose.foundation)
    // Notula Mac 0.2.15: PDF ekspor (PDF HP memakai grafik Android).
    implementation("org.apache.pdfbox:pdfbox:3.0.3")
    // Notula 0.3.0: kode QR untuk memasangkan HP (sinkron Wi-Fi).
    implementation("com.google.zxing:core:3.5.3")
    testImplementation(libs.junit)
}

tasks.test {
    useJUnit()
}

compose.desktop {
    application {
        mainClass = "id.tragulus.notula.desktop.MainKt"
        // Versi untuk layar Tentang dan Cek Pembaruan.
        jvmArgs += listOf("-Dnotula.version=$notulaVersion", "-Xmx2g")
        nativeDistributions {
            // Notula 0.2.19: penginstal Windows (.exe) dari kode yang sama.
            // Notula 0.3.0: paket Linux (.deb); AppImage disusun build-linux.yml dari createDistributable.
            targetFormats(TargetFormat.Dmg, TargetFormat.Exe, TargetFormat.Deb)
            packageName = "Kerani"
            // macOS menolak versi bundel dengan MAJOR 0, jadi 0.x.y ditulis 1.x.y di Info.plist.
            // Nama DMG dan judul tetap memakai notulaVersion.
            packageVersion = "1." + notulaVersion.substringAfter('.')
            // Pustaka native (whisper.cpp Metal, sherpa-onnx) dibangun/diunduh CI ke resources/macos-arm64.
            appResourcesRootDir.set(project.layout.projectDirectory.dir("resources"))
            // java.net.http dan java.prefs dipakai (unduh model, Cek Pembaruan, pengaturan).
            modules("java.net.http", "java.prefs", "java.desktop", "jdk.unsupported", "java.logging", "java.xml")
            macOS {
                // ID bundel tetap sejak masih bernama Notula.
                bundleID = "id.tragulus.notula"
                // Notula Mac 0.2.15: ikon app = logo HP "Titik dan baris" (desktop/icons/make_icon.py).
                iconFile.set(project.layout.projectDirectory.file("icons/notula.icns"))
                // 0.2.16: rekam rapat dari mikrofon Mac; macOS menanyakan izin sekali dengan teks ini.
                infoPlist {
                    extraKeysRawXml = """
                        <key>NSMicrophoneUsageDescription</key>
                        <string>Kerani merekam rapat dari mikrofon Mac. Audio disimpan dan diproses di Mac ini. / Kerani records meetings from the Mac microphone. Audio stays on this Mac.</string>
                        <key>NSLocalNetworkUsageDescription</key>
                        <string>Kerani menyinkronkan rekaman dengan HP Tuan lewat Wi-Fi yang sama, tanpa internet. / Kerani syncs recordings with your phone over the same Wi-Fi, without the internet.</string>
                    """.trimIndent()
                }
                // Tanpa akun Apple Developer: tanda tangan ad-hoc dilakukan di CI
                // (codesign --sign -) agar app bisa jalan di Apple Silicon.
            }
            // Notula 0.2.19: Windows 10/11 x64. Dipasang per pengguna (tanpa hak admin) di %LOCALAPPDATA%, dengan
            // pintasan Start dan desktop. upgradeUuid tetap supaya penginstal baru menimpa versi lama.
            // Kerani 0.3.7: upgradeUuid sengaja baru (sekali ini saja). Dengan yang lama, penginstal mencopot Notula dan
            // ikut menghapus %LOCALAPPDATA%\\Notula beserta rekaman di dalamnya, sebelum Kerani sempat memindahkannya.
            windows {
                packageVersion = notulaVersion
                exePackageVersion = notulaVersion
                iconFile.set(project.layout.projectDirectory.file("icons/notula.ico"))
                menuGroup = "Kerani"
                shortcut = true
                menu = true
                perUserInstall = true
                dirChooser = false
                upgradeUuid = "59FB1770-0801-4907-AEDA-C921CA027383"
            }
            // Notula 0.3.0: Linux x64 (.deb untuk Ubuntu/Debian; AppImage untuk distro lain).
            // Nama paket tetap "notula" supaya .deb baru menimpa yang lama.
            linux {
                packageName = "notula"
                packageVersion = notulaVersion
                debPackageVersion = notulaVersion
                debMaintainer = "Kerani <noreply@github.com>"
                iconFile.set(project.layout.projectDirectory.file("icons/notula-1024.png"))
                menuGroup = "AudioVideo"
                appCategory = "AudioVideo"
                shortcut = true
            }
        }
    }
}
