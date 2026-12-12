// Notula Mac M1: aplikasi desktop Compose Multiplatform (target macOS Apple Silicon).
import org.jetbrains.compose.desktop.application.dsl.TargetFormat

// Versi Mac mengikuti versi Android agar format berkas cocok (rencana Mac). Dibaca juga oleh build-mac.yml.
val notulaVersion = "0.2.13"

plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.compose.multiplatform)
}

kotlin {
    jvmToolchain(17)
}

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
        nativeDistributions {
            targetFormats(TargetFormat.Dmg)
            packageName = "Notula"
            // macOS menolak versi bundel dengan MAJOR 0, jadi 0.x.y ditulis 1.x.y di Info.plist.
            // Nama DMG dan judul tetap memakai notulaVersion.
            packageVersion = "1." + notulaVersion.substringAfter('.')
            macOS {
                bundleID = "id.tragulus.notula"
                // Tanpa akun Apple Developer: tanda tangan ad-hoc dilakukan di CI
                // (codesign --sign -) agar app bisa jalan di Apple Silicon.
            }
        }
    }
}
