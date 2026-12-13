package id.tragulus.notula.desktop.engine

import java.io.File
import java.io.RandomAccessFile
import java.net.HttpURLConnection
import java.net.URL

/**
 * Notula Mac 0.2.14: Cek Pembaruan, sama dengan HP 0.2.4+. Versi terbaru dibaca dari pengalihan
 * github.com/tragulus/notula/releases/latest (tanpa API, tanpa login), lalu notula-mac-<versi>.dmg diunduh ke
 * folder Unduhan dan dibuka. Tuan tinggal menyeret Notula ke Applications.
 */
object Update {
    private const val LATEST = "https://github.com/tragulus/notula/releases/latest"

    sealed interface Result {
        data class UpToDate(val latest: String) : Result
        data class Available(val version: String, val url: String, val name: String) : Result
        data class NoDmg(val version: String) : Result
        data class Failed(val message: String) : Result
    }

    fun checkLatest(current: String = Paths.version): Result = runCatching {
        val c = open(LATEST, "HEAD")
        val loc = c.getHeaderField("Location").also { c.disconnect() } ?: return Result.Failed("Belum ada rilis")
        val tag = loc.substringAfter("/releases/tag/", "").substringBefore('?').trim()
        if (tag.isEmpty()) return Result.Failed("Belum ada rilis")
        val version = tag.removePrefix("v")
        if (compare(version, current) <= 0) return Result.UpToDate(version)
        // Notula 0.2.19: Windows mengambil penginstal notula-windows-<versi>.exe dari rilis yang sama.
        val name = if (Platform.isWindows) "notula-windows-$version.exe" else "notula-mac-$version.dmg"
        val url = "https://github.com/tragulus/notula/releases/download/$tag/$name"
        val (code, conn) = follow(url) { it.setRequestProperty("Range", "bytes=0-0") }
        conn.disconnect()
        if (code == 200 || code == 206) Result.Available(version, url, name) else Result.NoDmg(version)
    }.getOrElse { Result.Failed(it.message ?: it.javaClass.simpleName) }

    /** Unduh (bisa dilanjutkan) ke ~/Downloads lalu buka DMG. [onProgress] mengembalikan false untuk batal. */
    fun downloadAndOpen(a: Result.Available, onProgress: (Long, Long) -> Boolean): File? {
        val dir = File(System.getProperty("user.home"), "Downloads").apply { mkdirs() }
        val target = File(dir, a.name)
        val part = File(dir, a.name + ".part")
        var have = if (part.exists()) part.length() else 0L
        val (code, conn) = follow(a.url) { if (have > 0) it.setRequestProperty("Range", "bytes=$have-") }
        check(code == 200 || code == 206) { "Unduhan gagal: HTTP $code" }
        if (code == 200) have = 0L
        val total = have + (conn.getHeaderField("Content-Length")?.toLongOrNull() ?: 0L)
        RandomAccessFile(part, "rw").use { raf ->
            raf.setLength(have); raf.seek(have)
            conn.inputStream.use { input ->
                val buf = ByteArray(1 shl 16)
                var last = 0L
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    raf.write(buf, 0, n)
                    have += n
                    if (have - last > (1 shl 20)) {
                        last = have
                        if (!onProgress(have, total)) { conn.disconnect(); return null }
                    }
                }
            }
        }
        target.delete()
        check(part.renameTo(target)) { "Gagal menyimpan ${a.name}" }
        Log.write("pembaruan", "${a.name} terunduh (${target.length() / 1_000_000} MB)")
        Platform.open(target)
        return target
    }

    fun compare(a: String, b: String): Int {
        fun parts(v: String) = v.trim().removePrefix("v").split('.', '-').map { it.toIntOrNull() ?: 0 }
        val x = parts(a); val y = parts(b)
        for (i in 0 until maxOf(x.size, y.size)) {
            val d = (x.getOrElse(i) { 0 }).compareTo(y.getOrElse(i) { 0 })
            if (d != 0) return d
        }
        return 0
    }

    private fun open(url: String, method: String = "GET"): HttpURLConnection =
        (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            instanceFollowRedirects = false
            connectTimeout = 15_000
            readTimeout = 60_000
            setRequestProperty("User-Agent", "Notula/${Paths.version} (${Platform.label})")
        }

    private fun follow(url: String, setup: (HttpURLConnection) -> Unit): Pair<Int, HttpURLConnection> {
        var current = url
        repeat(8) {
            val c = open(current).also(setup)
            val code = c.responseCode
            if (code in 300..399) {
                val loc = c.getHeaderField("Location") ?: return code to c
                c.disconnect()
                current = URL(URL(current), loc).toString()
            } else return code to c
        }
        error("Terlalu banyak pengalihan")
    }
}
