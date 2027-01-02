package id.tragulus.notula.desktop.engine

import java.io.File
import java.io.RandomAccessFile
import java.net.HttpURLConnection
import java.net.URL

/**
 * Notula Mac 0.2.14: Cek Pembaruan, sama dengan HP 0.2.4+ (tanpa API, tanpa login).
 *
 * Notula 0.3.0: versi komputer terpisah dari versi Android. Rilis komputer bertag desktop-v<versi> dan hanya dibaca
 * Notula komputer; rilis Android bertag android-v<versi>. Daftar tag dibaca dari umpan releases.atom (cadangan: API
 * GitHub). Rilis lama bertag v<versi> (sampai jembatan 0.3.0) tetap dikenali. Berkas: kerani-mac-<versi>.dmg,
 * kerani-windows-<versi>.exe, kerani-linux-<versi>.AppImage atau kerani-linux-<versi>.deb; rilis lama berawalan notula-.
 */
object Update {
    private const val REPO = "https://github.com/tragulus/kerani"
    const val CHANNEL = "desktop-v"

    sealed interface Result {
        data class UpToDate(val latest: String) : Result
        data class Available(val version: String, val url: String, val name: String) : Result
        data class NoDmg(val version: String) : Result
        data class Failed(val message: String) : Result
    }

    /** Linux: berjalan sebagai AppImage (berkasnya bisa diganti langsung) atau dari paket .deb. */
    val appImage: File? get() = System.getenv("APPIMAGE")?.let(::File)?.takeIf { it.isFile }

    fun assetName(version: String, prefix: String = "kerani"): String = when {
        Platform.isWindows -> "$prefix-windows-$version.exe"
        Platform.isLinux -> if (appImage != null) "$prefix-linux-$version.AppImage" else "$prefix-linux-$version.deb"
        else -> "$prefix-mac-$version.dmg"
    }

    /** Tag milik kanal komputer: desktop-v<versi>, atau tag lama v<versi>. */
    fun isOwnTag(tag: String): Boolean = tag.startsWith(CHANNEL) || Regex("""v\d+(\.\d+)*""").matches(tag)

    fun versionOf(tag: String): String = tag.removePrefix(CHANNEL).removePrefix("v")

    /** Tag terbaru kanal ini dari daftar [tags]. */
    fun newestOwn(tags: List<String>): String? = tags.filter(::isOwnTag).maxWithOrNull { a, b -> compare(versionOf(a), versionOf(b)) }

    fun checkLatest(current: String = Paths.version): Result = runCatching {
        val tag = newestOwn(listTags()) ?: return Result.Failed("Belum ada rilis komputer")
        val version = versionOf(tag)
        if (compare(version, current) <= 0) return Result.UpToDate(version)
        for (name in listOf(assetName(version), assetName(version, "notula"))) {
            val url = "$REPO/releases/download/$tag/$name"
            val (code, conn) = follow(url) { it.setRequestProperty("Range", "bytes=0-0") }
            conn.disconnect()
            if (code == 200 || code == 206) return Result.Available(version, url, name)
        }
        Result.NoDmg(version)
    }.getOrElse { Result.Failed(it.message ?: it.javaClass.simpleName) }

    /** Tag rilis terbaru: umpan Atom (±10 rilis terakhir, tanpa batas API) lalu API bila kanal ini tidak ada di sana. */
    private fun listTags(): List<String> {
        val tagRe = Regex("""/releases/tag/([A-Za-z0-9._-]+)""")
        val atom = runCatching { read("$REPO/releases.atom") }.getOrNull()
        val fromAtom = atom?.let { a -> tagRe.findAll(a).map { it.groupValues[1] }.distinct().toList() }.orEmpty()
        if (fromAtom.any { it.startsWith(CHANNEL) }) return fromAtom
        val api = runCatching { read("https://api.github.com/repos/tragulus/kerani/releases?per_page=100") }.getOrNull()
        val fromApi = api?.let { a -> Regex(""""tag_name"\s*:\s*"([^"]+)"""").findAll(a).map { it.groupValues[1] }.toList() }.orEmpty()
        return (fromAtom + fromApi).distinct().ifEmpty { error("Daftar rilis tidak bisa dibaca") }
    }

    private fun read(url: String): String {
        val (code, conn) = follow(url) { }
        try {
            check(code == 200) { "HTTP $code" }
            return conn.inputStream.bufferedReader().readText()
        } finally { conn.disconnect() }
    }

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
        // 0.3.0 (Linux AppImage): berkas AppImage yang sedang dipakai diganti langsung; berlaku setelah Notula dibuka lagi.
        val img = appImage
        if (Platform.isLinux && img != null && a.name.endsWith(".AppImage")) {
            val tmp = File(img.parentFile, img.name + ".baru")
            target.copyTo(tmp, overwrite = true)
            tmp.setExecutable(true, false)
            if (!tmp.renameTo(img)) { tmp.delete(); error("AppImage tidak bisa diganti; jalankan ${target.name} dari folder Unduhan") }
            target.delete()
            return img
        }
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
            setRequestProperty("User-Agent", "Kerani/${Paths.version} (${Platform.label})")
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
