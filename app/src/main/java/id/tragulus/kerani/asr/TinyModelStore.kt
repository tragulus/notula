package id.tragulus.kerani.asr

import android.content.Context
import java.io.EOFException
import java.io.File
import java.io.IOException
import java.util.zip.GZIPInputStream
import java.util.zip.ZipException

/**
 * Katalog bahasa TinyASR yang bisa dipilih pengguna di Pengaturan.
 *
 * Tiap entri = satu bahasa yang bisa dipilih; beberapa bahasa boleh berbagi
 * satu paket model (Indonesia dan Melayu sama-sama paket id-ms, folder sama,
 * jadi memilih Melayu sesudah Indonesia tidak mengunduh apa pun lagi).
 * Indonesia dan Inggris ditawarkan pada pemasangan baru ([StarterModels]). Selain itu unduhan jalan saat bahasa
 * itu dipilih/dipakai pertama kali, sesudahnya offline.
 *
 * Menambah bahasa baru = tambah satu entri di sini (kode bahasa sesuai nama
 * di berkas paketnya, nama tampil Bahasa Indonesia, nama berkas paket .tzf
 * di server, folder simpan, ukuran berkas terbuka). Sesi selalu dikunci ke
 * bahasa terpilih ("id"/"ms"/"en") supaya aksara bahasa lain dalam paket
 * yang sama tidak ikut keluar; paket Inggris memakai en-ru-uk karena itulah
 * paket yang di-benchmark pembuatnya untuk Inggris (WER FLEURS 7,8).
 */
enum class TinyLanguage(
    val id: String,
    val label: String,
    val modelFile: String,
    val dirName: String,
    val modelBytes: Long,
) {
    INDONESIA("id", "Indonesia", "id-ms.tzf", "tinyasr-id", 31_307_736L),
    MELAYU("ms", "Melayu", "id-ms.tzf", "tinyasr-id", 31_307_736L),
    INGGRIS("en", "Inggris", "en-ru-uk.tzf", "tinyasr-en", 33_400_935L),
    ;

    /** Total unduhan pertama paket ini: model + Silero VAD + tinypar. */
    val approxDownloadBytes: Long get() = modelBytes + 1_936_861L + 714_826L
    val approxDownloadMb: Long get() = (approxDownloadBytes + 500_000L) / 1_000_000L

    companion object {
        fun fromId(id: String?) = entries.firstOrNull { it.id == id } ?: INDONESIA
    }
}

/** Pilihan bahasa di Pengaturan: "auto" (deteksi tinylid) atau kode [TinyLanguage]. */
object TinyCatalog {
    const val AUTO_ID = "auto"

    /** Bahasa yang bisa dipilih manual, urutan tampil di Pengaturan. */
    val languages: List<TinyLanguage> = TinyLanguage.entries

    /**
     * Kandidat deteksi mode Otomatis. Melayu sengaja belum ikut: id/ms sangat
     * mirip bunyinya sehingga deteksi di antara keduanya rawan tertukar, dan
     * paketnya sama — pengguna Melayu memilih manual. Tambah bahasa ke sini
     * bila paketnya sudah ada di katalog dan deteksinya teruji.
     */
    val autoCandidates: List<TinyLanguage> = listOf(TinyLanguage.INDONESIA, TinyLanguage.INGGRIS)

    /** Daftar kandidat untuk tinylid_detect, mis. "id,en". */
    val autoCandidateIds: String get() = autoCandidates.joinToString(",") { it.id }

    fun isAuto(selectionId: String?) = selectionId == AUTO_ID
}

private val downloadLock = Any()

/**
 * Unduh berkas .gz dari server model lalu buka ke [target]; lewati bila sudah ada. Bergiliran: Pengaturan, rekaman,
 * dan impor bisa meminta model yang sama bersamaan dan akan saling merusak berkas sementaranya.
 */
internal fun downloadGz(url: String, target: File, onBytes: (Long) -> Unit = {}): Unit = synchronized(downloadLock) {
    if (target.exists() && target.length() > 0) return@synchronized
    target.parentFile?.mkdirs()
    val gz = File(target.parentFile, target.name + ".gz.part")
    Downloader.download(url, gz, target.name + ".gz", onBytes)
    val tmp = File(target.parentFile, target.name + ".part")
    try {
        GZIPInputStream(gz.inputStream().buffered()).use { input ->
            tmp.outputStream().buffered().use { input.copyTo(it) }
        }
    } catch (e: IOException) {
        tmp.delete()
        // Isi .gz rusak: buang supaya percobaan berikutnya mengunduh ulang. Galat lain (mis. ruang penuh) tetap
        // menyimpan unduhan yang sudah lengkap.
        if (e is ZipException || e is EOFException) gz.delete()
        throw e
    }
    check(tmp.renameTo(target)) { "Gagal menyimpan ${target.name}" }
    gz.delete()
}

/**
 * Model TinyASR satu bahasa + Silero VAD + tinypar (Indonesia/Melayu ±34 MB,
 * Inggris ±36 MB unduhan; bandingkan model live sherpa-onnx ±340 MB). Berkas
 * .gz diunduh sekali dari Hugging Face saat bahasa itu pertama dipilih/dipakai,
 * lalu dibuka.
 */
class TinyModelStore(context: Context, val language: TinyLanguage = TinyLanguage.INDONESIA) {
    val dir = File(context.filesDir, "models/${language.dirName}")

    private val files = listOf(
        language.modelFile to language.modelBytes,
        VAD to 1_936_861L,
        PARA to 714_826L,
    )

    fun isInstalled(): Boolean = files.all { File(dir, it.first).let { f -> f.exists() && f.length() > 0 } }

    /** Unduh + buka semua berkas yang belum ada. Panggil dari Dispatchers.IO. */
    fun download(onBytes: (Long) -> Unit = {}) {
        for ((name, _) in files) downloadGz(BASE_URL + name + ".gz", File(dir, name), onBytes)
    }

    companion object {
        const val VAD = "silero_vad.onnx"
        const val PARA = "tinypar.tpar"
        const val BASE_URL = "https://huggingface.co/TelegramMessenger/TinyASR/resolve/main/models/"
    }
}

/**
 * Model pendeteksi bahasa tinylid (±3,9 MB unduhan) untuk mode Otomatis,
 * disimpan di folder bersama (bukan per bahasa) dan diunduh sekali saat
 * mode Otomatis pertama dipilih/dipakai. VAD-nya memakai silero_vad.onnx
 * yang sudah ada di folder paket bahasa mana pun.
 */
class TinyLidStore(context: Context) {
    val dir = File(context.filesDir, "models/tinylid")
    val modelFile = File(dir, MODEL)

    fun isInstalled(): Boolean = modelFile.exists() && modelFile.length() > 0

    /** Unduh + buka model tinylid bila belum ada. Panggil dari Dispatchers.IO. */
    fun download(onBytes: (Long) -> Unit = {}) {
        downloadGz(TinyModelStore.BASE_URL + MODEL + ".gz", modelFile, onBytes)
    }

    companion object {
        const val MODEL = "tinylid.bin"
        /** Ukuran .gz di server (dicek 1 Jan 2027); untuk keterangan unduhan saja. */
        const val GZ_BYTES = 3_877_996L
    }
}
