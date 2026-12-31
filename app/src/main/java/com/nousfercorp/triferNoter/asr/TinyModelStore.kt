package com.nousfercorp.triferNoter.asr

import android.content.Context
import java.io.File
import java.util.zip.GZIPInputStream

/**
 * Bahasa TinyASR yang bisa dipilih manual di Pengaturan (bukan deteksi otomatis).
 * Tiap bahasa satu paket model; paket Inggris memakai en-ru-uk karena itulah
 * paket yang di-benchmark pembuatnya untuk Inggris (WER FLEURS 7,8), dan sesi
 * dikunci ke bahasa terpilih ("id"/"en") supaya aksara bahasa lain dalam paket
 * tidak ikut keluar.
 */
enum class TinyLanguage(
    val id: String,
    val label: String,
    val modelFile: String,
    val dirName: String,
    val modelBytes: Long,
) {
    INDONESIA("id", "Indonesia", "id-ms.tzf", "tinyasr-id", 31_307_736L),
    INGGRIS("en", "Inggris", "en-ru-uk.tzf", "tinyasr-en", 33_400_935L),
    ;

    /** Total unduhan pertama: model + Silero VAD + tinypar. */
    val approxDownloadBytes: Long get() = modelBytes + 1_936_861L + 714_826L
    val approxDownloadMb: Long get() = (approxDownloadBytes + 500_000L) / 1_000_000L

    companion object {
        fun fromId(id: String?) = entries.firstOrNull { it.id == id } ?: INDONESIA
    }
}

/**
 * Model TinyASR satu bahasa + Silero VAD + tinypar (Indonesia ±34 MB, Inggris
 * ±36 MB unduhan; bandingkan model live sherpa-onnx ±340 MB). Berkas .gz
 * diunduh sekali dari Hugging Face saat bahasa itu pertama dipakai, lalu dibuka.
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
        dir.mkdirs()
        for ((name, _) in files) {
            val target = File(dir, name)
            if (target.exists() && target.length() > 0) continue
            val gz = File(dir, "$name.gz.part")
            Downloader.download(BASE_URL + name + ".gz", gz, "$name.gz", onBytes)
            val tmp = File(dir, "$name.part")
            GZIPInputStream(gz.inputStream().buffered()).use { input ->
                tmp.outputStream().buffered().use { input.copyTo(it) }
            }
            check(tmp.renameTo(target)) { "Gagal menyimpan $name" }
            gz.delete()
        }
    }

    companion object {
        const val VAD = "silero_vad.onnx"
        const val PARA = "tinypar.tpar"
        const val BASE_URL = "https://huggingface.co/TelegramMessenger/TinyASR/resolve/main/models/"
    }
}
