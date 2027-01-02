package id.tragulus.kerani.update

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import id.tragulus.kerani.asr.Downloader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/**
 * Pembaruan dari dalam aplikasi: memeriksa rilis terbaru repo publik
 * tragulus/kerani di GitHub (API publik, tanpa token/key), mengunduh aset
 * .apk-nya, lalu memicu installer Android.
 *
 * Sejak 0.3.0 rilis Android memakai tag "android-vX.Y.Z" dengan aset notula-X.Y.Z.apk;
 * tag lama "vX.Y.Z" tetap dikenali.
 */
object AppUpdate {

    private const val REPO = "tragulus/kerani"

    /** Notula 0.3.0: Android punya kanal rilis sendiri (tag android-vX.Y.Z), terpisah dari versi komputer. */
    private const val CHANNEL = "android-v"
    private const val FEED_URL = "https://github.com/$REPO/releases.atom"
    private const val API_URL = "https://api.github.com/repos/$REPO/releases?per_page=100"

    /** Rilis terbaru yang punya aset APK siap unduh. */
    class Release(
        val tag: String,
        val version: String,
        val apkUrl: String,
        val apkName: String,
        val apkSize: Long,
    )

    sealed interface CheckResult {
        /** Versi terpasang sudah yang terbaru. */
        class UpToDate(val latestVersion: String) : CheckResult

        /** Ada versi lebih baru dengan aset APK. */
        class Available(val release: Release) : CheckResult

        /** Belum ada rilis sama sekali di GitHub (HTTP 404). */
        object NoRelease : CheckResult

        /** Rilis terbaru ada, tetapi tidak menyertakan aset .apk. */
        class NoApk(val tag: String) : CheckResult

        /** Pemeriksaan gagal (jaringan/server); [message] untuk ditampilkan apa adanya. */
        class Failed(val message: String) : CheckResult
    }

    /**
     * Periksa rilis Android terbaru dan bandingkan dengan [currentVersion] (versionName aplikasi).
     *
     * Notula 0.3.0: hanya tag kanal Android (android-vX.Y.Z) dan tag lama gabungan (vX.Y.Z) yang dihitung,
     * sehingga rilis khusus komputer (desktop-v...) tidak memicu pembaruan di HP. Daftar tag dibaca dari feed
     * Atom github.com (tanpa batas API); API GitHub hanya cadangan. Alamat APK disusun dari nama aset yang
     * selalu dipakai rilis.yml: kerani-<versi>.apk (rilis lama: notula-<versi>.apk).
     */
    suspend fun check(currentVersion: String): CheckResult = withContext(Dispatchers.IO) {
        val tags = runCatching { tagsFromFeed(currentVersion) }.getOrNull()?.takeIf { it.isNotEmpty() }
            ?: runCatching { tagsFromApi(currentVersion) }.getOrElse { e ->
                return@withContext CheckResult.Failed(e.message ?: e.javaClass.simpleName)
            }
        val tag = newestOwn(tags) ?: return@withContext CheckResult.NoRelease
        val version = versionOf(tag)
        if (compareVersions(version, currentVersion) <= 0) return@withContext CheckResult.UpToDate(version)
        runCatching { probeApk(tag, version, currentVersion) }.getOrElse { e ->
            CheckResult.Failed(e.message ?: e.javaClass.simpleName)
        }
    }

    internal fun isOwnTag(tag: String): Boolean =
        tag.startsWith(CHANNEL) || Regex("^[vV]\\d+(\\.\\d+)*$").matches(tag)

    internal fun versionOf(tag: String): String =
        tag.removePrefix(CHANNEL).removePrefix("v").removePrefix("V")

    /** Tag kanal Android terbaru di antara [tags], atau null bila tidak ada. */
    internal fun newestOwn(tags: List<String>): String? =
        tags.filter { isOwnTag(it) }.maxWithOrNull { a, b -> compareVersions(versionOf(a), versionOf(b)) }

    private fun open(url: String, method: String, currentVersion: String): HttpURLConnection =
        (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            instanceFollowRedirects = false
            connectTimeout = 20_000
            readTimeout = 30_000
            setRequestProperty("User-Agent", "Kerani/$currentVersion (Android)")
        }

    /** Ikuti pengalihan sendiri (maks. 5 langkah) dan kembalikan kode akhir serta alamat terakhir. */
    private fun resolve(
        url: String,
        method: String,
        currentVersion: String,
        prepare: (HttpURLConnection) -> Unit = {},
    ): Pair<Int, HttpURLConnection> {
        var current = url
        repeat(6) {
            val conn = open(current, method, currentVersion).also(prepare)
            val code = conn.responseCode
            if (code in 300..399) {
                val location = conn.getHeaderField("Location") ?: return code to conn
                conn.disconnect()
                current = URL(URL(current), location).toString()
            } else {
                return code to conn
            }
        }
        error("Terlalu banyak pengalihan dari GitHub")
    }

    private fun readText(url: String, currentVersion: String, accept: String? = null): String {
        val (code, conn) = resolve(url, "GET", currentVersion) { c -> accept?.let { c.setRequestProperty("Accept", it) } }
        try {
            when (code) {
                HttpURLConnection.HTTP_OK -> Unit
                HttpURLConnection.HTTP_FORBIDDEN, 429 ->
                    error("GitHub sedang membatasi pemeriksaan (HTTP $code). Coba lagi nanti.")
                else -> error("GitHub menjawab HTTP $code")
            }
            return conn.inputStream.bufferedReader().use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }

    private fun tagsFromFeed(currentVersion: String): List<String> =
        Regex("/releases/tag/([^\"<?#/]+)").findAll(readText(FEED_URL, currentVersion))
            .map { Uri.decode(it.groupValues[1]) }
            .distinct()
            .toList()

    private fun tagsFromApi(currentVersion: String): List<String> {
        val arr = org.json.JSONArray(readText(API_URL, currentVersion, "application/vnd.github+json"))
        return (0 until arr.length()).mapNotNull { i ->
            arr.optJSONObject(i)?.takeIf { !it.optBoolean("draft") && !it.optBoolean("prerelease") }
                ?.optString("tag_name")?.trim()?.takeIf { it.isNotEmpty() }
        }
    }

    private fun probeApk(tag: String, version: String, currentVersion: String): CheckResult {
        val found = probeApk(tag, version, currentVersion, "kerani-$version.apk")
        return if (found is CheckResult.NoApk) probeApk(tag, version, currentVersion, "notula-$version.apk") else found
    }

    private fun probeApk(tag: String, version: String, currentVersion: String, name: String): CheckResult {
        val url = "https://github.com/$REPO/releases/download/$tag/$name"
        // Ukuran dibaca dari Content-Range permintaan 1 byte; HEAD ke penyimpanan aset GitHub ditolak (401).
        val (code, apkConn) = resolve(url, "GET", currentVersion) { it.setRequestProperty("Range", "bytes=0-0") }
        val size = try {
            apkConn.getHeaderField("Content-Range")?.substringAfterLast('/')?.trim()?.toLongOrNull()
                ?: apkConn.getHeaderField("Content-Length")?.toLongOrNull()?.takeIf { code == HttpURLConnection.HTTP_OK }
                ?: 0L
        } finally {
            apkConn.disconnect()
        }
        return when (code) {
            HttpURLConnection.HTTP_OK, HttpURLConnection.HTTP_PARTIAL ->
                CheckResult.Available(Release(tag, version, url, name, size))
            HttpURLConnection.HTTP_NOT_FOUND -> CheckResult.NoApk(tag)
            else -> error("GitHub menjawab HTTP $code")
        }
    }

    /**
     * Unduh APK rilis ke cache aplikasi. [onProgress] menerima pecahan 0..1,
     * atau null bila ukuran berkas tidak diketahui. Mengembalikan berkas APK.
     */
    suspend fun download(
        context: Context,
        release: Release,
        onProgress: (Float?) -> Unit,
    ): File = withContext(Dispatchers.IO) {
        val dir = File(context.cacheDir, "updates").apply { mkdirs() }
        val safeName = release.apkName.substringAfterLast('/').ifBlank { "kerani-${release.version}.apk" }
        val target = File(dir, safeName)
        val part = File(dir, "$safeName.part")
        // Notula 0.2.3: selalu unduh dari awal (sisa .part lama bisa membuat APK rusak), lalu periksa
        // ukuran dan tanda tangan sebelum installer dibuka. APK rusak memicu galat
        // "The parser did not find any certificates" di installer.
        if (target.exists() && !isValidApk(context, target)) target.delete()
        if (target.exists()) {
            onProgress(1f)
            return@withContext target
        }
        // Kerani 0.3.8: unduhan yang terputus dilanjutkan. Nama berkas memuat versi, dan ukuran serta tanda tangan
        // tetap diperiksa di bawah, jadi sisa yang rusak tidak pernah sampai ke installer.
        fetch(release.apkUrl, release.apkSize, part, "pembaruan Kerani ${release.version}", onProgress)
        if (target.exists()) target.delete()
        check(part.renameTo(target)) { "Berkas unduhan tidak bisa disiapkan untuk dipasang" }
        if (!isValidApk(context, target)) {
            target.delete()
            error("Berkas APK tidak valid. Coba unduh lagi.")
        }
        target
    }

    /** Unduh [url] ke [part], melanjutkan sisa yang ada; koneksi yang putus dicoba lagi sampai [tries] kali. */
    internal suspend fun fetch(
        url: String,
        size: Long,
        part: File,
        label: String,
        onProgress: (Float?) -> Unit,
        tries: Int = 4,
        waitMs: Long = 2_000,
    ) {
        if (size <= 0 || part.length() > size) part.delete()
        var attempt = 1
        while (size <= 0 || part.length() != size) {
            try {
                Downloader.download(url, part, label) {
                    onProgress(if (size > 0) (part.length().toFloat() / size).coerceIn(0f, 1f) else null)
                }
                break
            } catch (e: Exception) {
                // Sambungan yang putus bisa muncul sebagai galat jaringan atau sebagai "tidak lengkap" dari Downloader.
                val partial = size > 0 && part.length() in 1 until size
                if ((e !is IOException && !partial) || attempt++ >= tries) throw e
                delay(waitMs)
            }
        }
        if (size > 0 && part.length() != size) {
            val got = part.length()
            part.delete()
            error("Unduhan tidak lengkap ($got dari $size byte). Coba lagi.")
        }
    }

    /** APK utuh, bertanda tangan, dan untuk aplikasi ini. */
    fun isValidApk(context: Context, apk: File): Boolean = runCatching {
        val pm = context.packageManager
        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) PackageManager.GET_SIGNING_CERTIFICATES else 0
        val info = pm.getPackageArchiveInfo(apk.path, flags) ?: return@runCatching false
        if (info.packageName != context.packageName) return@runCatching false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val signers = info.signingInfo?.let { si ->
                if (si.hasMultipleSigners()) si.apkContentsSigners else si.signingCertificateHistory
            }
            !signers.isNullOrEmpty()
        } else {
            true
        }
    }.getOrDefault(false)

    /** True bila aplikasi sudah boleh memasang APK (izin "pasang aplikasi tidak dikenal"). */
    fun canInstall(context: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.O ||
            context.packageManager.canRequestPackageInstalls()

    /** Buka pengaturan Android agar pengguna mengizinkan pemasangan dari Notula. */
    fun openInstallPermissionSettings(context: Context) {
        val intent = Intent(
            Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
            Uri.parse("package:${context.packageName}"),
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
    }

    /**
     * Picu installer Android untuk [apk]. Mengembalikan false bila izin pasang
     * belum diberikan (pengguna diarahkan ke pengaturan izin terlebih dahulu).
     */
    fun install(context: Context, apk: File): Boolean {
        if (!canInstall(context)) {
            openInstallPermissionSettings(context)
            return false
        }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", apk)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
        return true
    }

    /** Bandingkan versi "0.1.2" secara numerik per bagian; akhiran non-angka diabaikan. */
    internal fun compareVersions(a: String, b: String): Int {
        fun parts(v: String): List<Int> = v.trim().removePrefix("v").removePrefix("V")
            .split('.')
            .map { part -> part.takeWhile { it.isDigit() }.toIntOrNull() ?: 0 }
        val pa = parts(a)
        val pb = parts(b)
        for (i in 0 until maxOf(pa.size, pb.size)) {
            val diff = pa.getOrElse(i) { 0 }.compareTo(pb.getOrElse(i) { 0 })
            if (diff != 0) return diff
        }
        return 0
    }
}
