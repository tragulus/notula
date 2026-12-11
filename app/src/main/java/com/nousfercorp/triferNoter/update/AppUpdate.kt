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

    /** Periksa rilis terbaru dan bandingkan dengan [currentVersion] (versionName aplikasi). */
    suspend fun check(currentVersion: String): CheckResult = withContext(Dispatchers.IO) {
        val conn = (URL(LATEST_RELEASE_URL).openConnection() as HttpURLConnection).apply {
            connectTimeout = 20_000
            readTimeout = 30_000
            setRequestProperty("Accept", "application/vnd.github+json")
            setRequestProperty("User-Agent", "Notula/$currentVersion")
        }
        try {
            when (val code = conn.responseCode) {
                HttpURLConnection.HTTP_NOT_FOUND -> return@withContext CheckResult.NoRelease
                HttpURLConnection.HTTP_OK -> Unit
                else -> return@withContext CheckResult.Failed("GitHub menjawab HTTP $code")
            }
            val body = conn.inputStream.bufferedReader().use { it.readText() }
            val json = JSONObject(body)
            val tag = json.optString("tag_name").trim()
            if (tag.isEmpty()) return@withContext CheckResult.Failed("Rilis terbaru tidak punya tag versi")
            val version = tag.removePrefix("v").removePrefix("V")
            if (compareVersions(version, currentVersion) <= 0) {
                return@withContext CheckResult.UpToDate(version)
            }
            val assets = json.optJSONArray("assets")
            var apk: Release? = null
            if (assets != null) {
                for (i in 0 until assets.length()) {
                    val asset = assets.optJSONObject(i) ?: continue
                    val name = asset.optString("name")
                    val url = asset.optString("browser_download_url")
                    if (name.endsWith(".apk", ignoreCase = true) && url.isNotEmpty()) {
                        apk = Release(tag, version, url, name, asset.optLong("size", 0L))
                        break
                    }
                }
            }
            if (apk == null) CheckResult.NoApk(tag) else CheckResult.Available(apk)
        } catch (e: Exception) {
            CheckResult.Failed(e.message ?: e.javaClass.simpleName)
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
