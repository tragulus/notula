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
    val token = System.getenv("GITHUB_TOKEN")
    val ref = System.getenv("GITHUB_REF") ?: ""
    val pr = Regex("refs/pull/(\\d+)/").find(ref)?.groupValues?.get(1)
    if (failure != null && token != null && pr != null) {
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
            }.take(30000)
            val esc = ("Diagnostik build screenshot:\n```\n$msg\n```")
                .replace("\\", "\\\\").replace("\"", "\\\"")
                .replace("\n", "\\n").replace("\r", "\\r").replace("\t", "\\t")
            val body = "{\"body\":\"$esc\"}"
            val conn = java.net.URL(
                "https://api.github.com/repos/tragulus/notula/issues/$pr/comments",
            ).openConnection() as java.net.HttpURLConnection
            conn.requestMethod = "POST"
            conn.setRequestProperty("Authorization", "Bearer $token")
            conn.setRequestProperty("Accept", "application/vnd.github+json")
            conn.doOutput = true
            conn.outputStream.use { it.write(body.toByteArray()) }
            println("Diagnostik PR: HTTP ${conn.responseCode}")
        }
    }
}
