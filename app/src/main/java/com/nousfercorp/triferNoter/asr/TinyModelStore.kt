package com.nousfercorp.triferNoter.asr

import android.content.Context
import java.io.File
import java.util.zip.GZIPInputStream

/**
 * Model TinyASR Bahasa Indonesia (id-ms) + Silero VAD + tinypar, total unduhan ±32 MB
 * (bandingkan model live sherpa-onnx ±340 MB). Berkas .gz diunduh sekali dari
 * Hugging Face lalu dibuka; yang dipakai mesin adalah hasil bukanya (±38 MB di disk).
 */
class TinyModelStore(context: Context) {
    val dir = File(context.filesDir, "models/tinyasr-id")

    fun isInstalled(): Boolean = FILES.all { File(dir, it.first).let { f -> f.exists() && f.length() > 0 } }

    /** Unduh + buka semua berkas yang belum ada. Panggil dari Dispatchers.IO. */
    fun download(onBytes: (Long) -> Unit = {}) {
        dir.mkdirs()
        for ((name, approx) in FILES) {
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
        const val MODEL = "id-ms.tzf"
        const val VAD = "silero_vad.onnx"
        const val PARA = "tinypar.tpar"
        const val BASE_URL = "https://huggingface.co/TelegramMessenger/TinyASR/resolve/main/models/"
        /** Nama berkas -> ukuran unduhan .gz perkiraan (byte). */
        private val FILES = listOf(
            MODEL to 31_400_000L,
            VAD to 2_000_000L,
            PARA to 720_000L,
        )
        val APPROX_DOWNLOAD_BYTES: Long = FILES.sumOf { it.second }
    }
}
