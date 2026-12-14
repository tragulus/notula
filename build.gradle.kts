// Top-level build file where you can add configuration options common to all sub-projects/modules.
plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.ksp) apply false
    // Notula Mac M1: modul :core dan :desktop.
    alias(libs.plugins.kotlin.jvm) apply false
    alias(libs.plugins.compose.multiplatform) apply false
    // Screenshot UI Notula untuk dokumentasi/website (Roborazzi di :app).
    alias(libs.plugins.roborazzi) apply false
}
// DIAGNOSTIK SEMENTARA (branch screenshot): log CI tidak terbaca dari luar,
// jadi pesan kegagalan build ditulis sebagai komentar PR. Hapus sebelum merge.
gradle.buildFinished {
    val failure = this.failure
    if (failure != null) {
        runCatching {
            val msg = buildString {
                var e: Throwable? = failure
                var depth = 0
                while (e != null && depth < 6) {
                    appendLine("${e.javaClass.name}: ${e.message}")
                    e = e.cause
                    depth++
                }
                // Rincian uji yang gagal (Roborazzi) ada di laporan XML.
                fileTree("app/build/test-results") { include("**/*.xml") }.files.forEach { f ->
                    val text = f.readText()
                    if (text.contains("failure") || text.contains("error")) {
                        appendLine()
                        appendLine("== ${f.name}")
                        appendLine(text.take(6000))
                    }
                }
                // Galat kompilasi Kotlin: cari baris "e: " di berkas build.
                fileTree("app/build") { include("**/*.log", "**/*.txt", "**/problems-report.html", "**/*.json") }
                    .plus(fileTree(System.getProperty("user.home") + "/.kotlin") { include("**/*.log") })
                    .files.forEach { f ->
                        runCatching {
                            val lines = f.readLines()
                            lines.filter {
                                it.contains("e: ") || it.contains("error:") ||
                                    it.contains("ScreenshotNotulaTest") ||
                                    it.contains("Unresolved") || it.contains("unresolved")
                            }.take(30).forEach { appendLine(it) }
                            if (f.name.startsWith("problems-report")) {
                                appendLine("== ${f.path}")
                                val whole = f.readText()
                                var idx = whole.indexOf("ScreenshotNotulaTest")
                                var n = 0
                                while (idx >= 0 && n < 5) {
                                    appendLine(whole.substring(maxOf(0, idx - 200), minOf(whole.length, idx + 600)))
                                    idx = whole.indexOf("ScreenshotNotulaTest", idx + 1)
                                    n++
                                }
                            }
                        }
                    }
                fileTree("app/build/kotlin") { include("**/*") }.files.take(40)
                    .forEach { appendLine("KOTLINFILE ${it.path}") }
            }.take(30000)
            // Anotasi workflow command terbaca lewat API check-runs annotations.
            val joined = msg.lineSequence().filter { it.isNotBlank() }
                .joinToString("%0A") { it.replace("%", "%25").take(500) }
            println("::error::DIAG " + joined.take(12000))
        }
    }
}
