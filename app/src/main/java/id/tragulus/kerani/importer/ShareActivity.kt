package id.tragulus.kerani.importer

import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.core.content.IntentCompat
import androidx.lifecycle.lifecycleScope
import id.tragulus.kerani.KeraniApp
import id.tragulus.kerani.MainActivity
import id.tragulus.kerani.R
import id.tragulus.kerani.asr.ModelState
import id.tragulus.notula.core.NotulaFile
import id.tragulus.kerani.recording.RecordingLimits
import id.tragulus.kerani.util.ProcessLog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.util.UUID

/**
 * Pintu masuk "Bagikan" dan "Buka dengan" dari aplikasi lain. Tanpa tampilan sendiri: berkas dibuka di sini selagi izin
 * baca dari pengirim masih berlaku, disalin ke penyimpanan Kerani, lalu diimpor seperti biasa di layar utama.
 */
class ShareActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val app = application as KeraniApp
        val uris = sharedUris(intent)
        if (savedInstanceState != null || uris.isEmpty()) {
            if (uris.isEmpty()) toast(this, getString(R.string.share_unsupported))
            finish()
            return
        }
        lifecycleScope.launch {
            val files = withContext(Dispatchers.IO) { uris.map { SharedImport.open(applicationContext, it) } }
            app.container.appScope.launch(Dispatchers.IO) { files.forEach { SharedImport.take(app, it) } }
            // Di tumpukan Kerani sendiri, bukan di dalam aplikasi pengirim.
            startActivity(
                Intent(this@ShareActivity, MainActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            )
            finish()
        }
    }

    private fun sharedUris(i: Intent): List<Uri> = when (i.action) {
        Intent.ACTION_SEND -> listOfNotNull(IntentCompat.getParcelableExtra(i, Intent.EXTRA_STREAM, Uri::class.java))
        Intent.ACTION_SEND_MULTIPLE -> IntentCompat.getParcelableArrayListExtra(i, Intent.EXTRA_STREAM, Uri::class.java).orEmpty()
        Intent.ACTION_VIEW -> listOfNotNull(i.data)
        else -> emptyList()
        // Hanya content://: jalur berkas mentah bisa menunjuk ke data Kerani sendiri.
    }.filter { it.scheme == ContentResolver.SCHEME_CONTENT && it.authority?.startsWith(packageName) != true }
}

private fun toast(context: Context, text: String) = Toast.makeText(context, text, Toast.LENGTH_LONG).show()

object SharedImport {
    private val AUDIO = setOf(
        "mp3", "m4a", "aac", "wav", "ogg", "oga", "opus", "flac", "amr", "3gp", "3ga", "mp4", "m4b", "mkv", "webm", "mov", "wma", "mpeg", "mpga",
    )

    class Incoming(val name: String, val size: Long, val mime: String?, val stream: InputStream?)

    /** Berkas .notula, audio, atau video. Pengirim sering menyebut jenisnya "octet-stream", jadi namanya ikut dilihat. */
    fun accepts(name: String, mime: String?): Boolean {
        val ext = name.substringAfterLast('.', "").lowercase()
        return ext == NotulaFile.EXTENSION || ext in AUDIO || mime?.startsWith("audio/") == true ||
            mime?.startsWith("video/") == true || mime == "application/ogg"
    }

    /** Nama dari aplikasi lain tidak dipercaya sebagai jalur. */
    fun safeName(name: String?): String =
        name.orEmpty().substringAfterLast('/').substringAfterLast('\\').filterNot { it.isISOControl() }.trim().trimStart('.').takeLast(120)

    private fun dir(context: Context) = File(context.noBackupFilesDir, "kiriman")

    fun open(context: Context, uri: Uri): Incoming {
        val r = context.contentResolver
        var name: String? = null
        var size = -1L
        runCatching {
            r.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    name = c.getString(0)
                    if (!c.isNull(1)) size = c.getLong(1)
                }
            }
        }
        val mime = runCatching { r.getType(uri) }.getOrNull()
        val clean = safeName(name).ifEmpty { context.getString(R.string.import_default_title) }
        val stream = if (accepts(clean, mime)) runCatching { r.openInputStream(uri) }.getOrNull() else null
        return Incoming(clean, size, mime, stream)
    }

    suspend fun take(app: KeraniApp, f: Incoming) {
        val c = app.container
        suspend fun say(text: String) = withContext(Dispatchers.Main) { toast(app, text) }
        if (!accepts(f.name, f.mime)) return say(app.getString(R.string.share_unsupported))
        // Berkas diletakkan di foldernya sendiri supaya namanya, yang jadi judul rekaman, tetap utuh.
        val file = File(File(dir(app), UUID.randomUUID().toString()).apply { mkdirs() }, f.name)
        try {
            val input = f.stream ?: throw IOException(app.getString(R.string.share_unreadable))
            input.use {
                if (app.filesDir.usableSpace < f.size.coerceAtLeast(0) + RecordingLimits.MIN_FREE_BYTES) {
                    throw IOException(app.getString(R.string.import_error_storage))
                }
                file.outputStream().use { out -> it.copyTo(out) }
            }
            val uri = Uri.fromFile(file)
            ProcessLog.log("impor", "diterima dari aplikasi lain: ${file.length()} byte, jenis=${f.mime}")
            if (f.name.endsWith(".${NotulaFile.EXTENSION}", ignoreCase = true)) {
                NotulaImport.import(app, c.database, uri)
                file.parentFile?.deleteRecursively()
                return say(app.getString(R.string.import_notula_done))
            }
            if (c.settings.liveEngine.value == "sherpa" && c.modelStore.state.value !is ModelState.Ready) {
                file.parentFile?.deleteRecursively()
                return say(app.getString(R.string.import_need_model))
            }
            ImportService.enqueue(app, uri)
            say(app.getString(R.string.import_started))
        } catch (e: Exception) {
            file.parentFile?.deleteRecursively()
            ProcessLog.log("impor", "kiriman gagal: ${e.message}")
            say(app.getString(R.string.share_failed, e.message ?: e.javaClass.simpleName))
        }
    }

    /** Hapus salinan bila [uri] memang salinan kiriman; berkas milik pengguna tidak pernah disentuh. */
    fun forget(context: Context, uri: String) {
        val folder = Uri.parse(uri).takeIf { it.scheme == "file" }?.path?.let { File(it).parentFile } ?: return
        if (folder.parentFile == dir(context)) folder.deleteRecursively()
    }

    /** Buang salinan yang impornya sudah tidak ada (rekamannya dihapus). Yang baru dibiarkan: bisa sedang disalin. */
    fun sweep(context: Context, neededUris: Collection<String>, now: Long = System.currentTimeMillis()) {
        val needed = neededUris.mapNotNull { Uri.parse(it).path?.let { p -> File(p).parentFile?.name } }.toSet()
        dir(context).listFiles().orEmpty()
            .filter { it.name !in needed && now - it.lastModified() > 24 * 3_600_000L }
            .forEach { it.deleteRecursively() }
    }
}
