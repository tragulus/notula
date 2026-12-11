package com.nousfercorp.triferNoter.update

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import com.nousfercorp.triferNoter.asr.Downloader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * Pembaruan dari dalam aplikasi: memeriksa rilis terbaru repo publik
 * tragulus/notula di GitHub (API publik, tanpa token/key), mengunduh aset
 * .apk-nya, lalu memicu installer Android.
 *
 * Agar bekerja, setiap rilis GitHub Notula harus menyertakan berkas .apk
 * sebagai aset rilis, dengan tag versi seperti "v0.1.2".
 */
object AppUpdate {

    private const val LATEST_RELEASE_URL =
        "https://api.github.com/repos/tragulus/notula/releases/latest"
    private const val RELEASE_PAGE_URL = "https://github.com/tragulus/notula/releases/latest"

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
     * Periksa rilis terbaru dan bandingkan dengan [currentVersion] (versionName aplikasi).
     *
     * Notula 0.2.4: API GitHub tanpa token dibatasi 60 permintaan per jam per alamat IP, dan pelanggan
     * seluler sering berbagi satu IP, sehingga API bisa menjawab HTTP 403. Karena itu tag terbaru dibaca dari
     * pengalihan halaman github.com/.../releases/latest (tanpa batas API), dan alamat APK disusun dari nama aset
     * yang selalu dipakai rilis.yml: notula-<versi>.apk. API hanya cadangan.
     */
    suspend fun check(currentVersion: String): CheckResult = withContext(Dispatchers.IO) {
        val viaPage = runCatching { checkViaReleasePage(currentVersion) }
        viaPage.getOrNull()?.let { return@withContext it }
        val viaApi = runCatching { checkViaApi(currentVersion) }.getOrElse { e ->
            CheckResult.Failed(e.message ?: e.javaClass.simpleName)
        }
        if (viaApi is CheckResult.Failed) {
            val pageError = viaPage.exceptionOrNull()?.message
            CheckResult.Failed(pageError ?: viaApi.message)
        } else {
            viaApi
        }
    }

    private fun open(url: String, method: String, currentVersion: String): HttpURLConnection =
        (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            instanceFollowRedirects = false
            connectTimeout = 20_000
            readTimeout = 30_000
            setRequestProperty("User-Agent", "Notula/$currentVersion (Android)")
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

    private fun checkViaReleasePage(currentVersion: String): CheckResult {
        val conn = open(RELEASE_PAGE_URL, "HEAD", currentVersion)
        val tag = try {
            when (val code = conn.responseCode) {
                in 300..399 -> conn.getHeaderField("Location").orEmpty()
                    .substringAfter("/releases/tag/", "")
                    .substringBefore('?')
                    .substringBefore('#')
                    .trim()
                HttpURLConnection.HTTP_NOT_FOUND -> return CheckResult.NoRelease
                else -> error("GitHub menjawab HTTP $code")
            }
        } finally {
            conn.disconnect()
        }
        if (tag.isEmpty()) return CheckResult.NoRelease
        val version = tag.removePrefix("v").removePrefix("V")
        if (compareVersions(version, currentVersion) <= 0) return CheckResult.UpToDate(version)

        val name = "notula-$version.apk"
        val url = "https://github.com/tragulus/notula/releases/download/$tag/$name"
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

    private fun checkViaApi(currentVersion: String): CheckResult {
        val conn = open(LATEST_RELEASE_URL, "GET", currentVersion).apply {
            instanceFollowRedirects = true
            setRequestProperty("Accept", "application/vnd.github+json")
        }
        try {
            when (val code = conn.responseCode) {
                HttpURLConnection.HTTP_NOT_FOUND -> return CheckResult.NoRelease
                HttpURLConnection.HTTP_OK -> Unit
                HttpURLConnection.HTTP_FORBIDDEN, 429 ->
                    return CheckResult.Failed("GitHub sedang membatasi pemeriksaan (HTTP $code). Coba lagi nanti.")
                else -> return CheckResult.Failed("GitHub menjawab HTTP $code")
            }
            val body = conn.inputStream.bufferedReader().use { it.readText() }
            val json = JSONObject(body)
            val tag = json.optString("tag_name").trim()
            if (tag.isEmpty()) return CheckResult.Failed("Rilis terbaru tidak punya tag versi")
            val version = tag.removePrefix("v").removePrefix("V")
            if (compareVersions(version, currentVersion) <= 0) return CheckResult.UpToDate(version)
            val assets = json.optJSONArray("assets")
            if (assets != null) {
                for (i in 0 until assets.length()) {
                    val asset = assets.optJSONObject(i) ?: continue
                    val name = asset.optString("name")
                    val url = asset.optString("browser_download_url")
                    if (name.endsWith(".apk", ignoreCase = true) && url.isNotEmpty()) {
                        return CheckResult.Available(Release(tag, version, url, name, asset.optLong("size", 0L)))
                    }
                }
            }
            return CheckResult.NoApk(tag)
        } finally {
            conn.disconnect()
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
        val safeName = release.apkName.substringAfterLast('/').ifBlank { "notula-${release.version}.apk" }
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
        part.delete()
        var received = 0L
        Downloader.download(release.apkUrl, part, "pembaruan Notula ${release.version}") { delta ->
            received += delta
            onProgress(if (release.apkSize > 0) (received.toFloat() / release.apkSize).coerceIn(0f, 1f) else null)
        }
        if (release.apkSize > 0 && part.length() != release.apkSize) {
            part.delete()
            error("Unduhan tidak lengkap (${part.length()} dari ${release.apkSize} byte). Coba lagi.")
        }
        if (target.exists()) target.delete()
        check(part.renameTo(target)) { "Berkas unduhan tidak bisa disiapkan untuk dipasang" }
        if (!isValidApk(context, target)) {
            target.delete()
            error("Berkas APK tidak valid. Unduh langsung dari halaman rilis.")
        }
        target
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

    /** Buka halaman rilis terbaru di peramban, sebagai jalan cadangan bila pemasangan dari aplikasi gagal. */
    fun openReleasePage(context: Context) {
        runCatching {
            context.startActivity(
                Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/tragulus/notula/releases/latest"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }
    }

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
