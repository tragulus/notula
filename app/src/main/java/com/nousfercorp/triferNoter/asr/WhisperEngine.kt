package com.nousfercorp.triferNoter.asr

import java.io.File

/** Satu segmen hasil Whisper. Waktu dalam milidetik relatif ke awal potongan audio yang diproses. */
data class WhisperSegment(val startMs: Long, val endMs: Long, val noSpeechProb: Float, val text: String)

/** Apakah CPU perangkat ini aman menjalankan build whisper.cpp kita (dikompilasi dengan -march=armv8.6-a+fp16). */
object WhisperSupport {
    private val REQUIRED = listOf("i8mm", "bf16", "asimddp", "asimdhp")

    val isSupported: Boolean by lazy {
        runCatching {
            val features = File("/proc/cpuinfo").useLines { lines ->
                lines.firstOrNull { it.startsWith("Features") }.orEmpty()
            }.split(' ', '\t', ':').filter { it.isNotEmpty() }.toSet()
            REQUIRED.all { it in features }
        }.getOrDefault(false)
    }
}

/**
 * Pembungkus whisper.cpp lewat JNI. Satu instance memuat model sekali dan dipakai untuk banyak potongan audio.
 * Tidak thread-safe; panggil dari satu thread.
 */
class WhisperEngine(modelPath: String, private val threads: Int = 4) : AutoCloseable {
    private var ptr: Long

    init {
        check(WhisperSupport.isSupported) { "CPU perangkat ini tidak mendukung Rapikan (butuh i8mm/bf16)" }
        System.loadLibrary("trifer_whisper")
        nativeAbort(false)
        ptr = nativeInit(modelPath)
        check(ptr != 0L) { "Gagal memuat model Whisper" }
    }

    /**
     * Transkripsi potongan audio PCM float 16 kHz (idealnya ≤ 30 dtk). [audioCtx] 0 = penuh; nilai lebih kecil
     * mempercepat potongan pendek tanpa menurunkan akurasi (lihat docs/benchmark.md). [language] = kode bahasa Whisper.
     */
    fun transcribe(
        samples: FloatArray, n: Int, audioCtx: Int = 0, prompt: String = "", threads: Int = this.threads,
        language: String = "id",
    ): List<WhisperSegment> {
        // Notula 0.2.14: jumlah utas boleh berbeda per panggilan (dipilih ThreadTuner).
        val lines = nativeTranscribe(ptr, samples, n, threads, audioCtx, prompt, language) ?: return emptyList()
        return lines.mapNotNull(::parse)
    }

    /** Peluang tiap bahasa di [ids] untuk ucapan di [samples] (≤ 30 dtk), urutannya sama; null bila gagal. */
    fun languageProbs(samples: FloatArray, n: Int, ids: List<String>): FloatArray? =
        nativeLanguageProbs(ptr, samples, n, threads, ids.toTypedArray())

    /** Minta pemrosesan berjalan dihentikan secepatnya. */
    fun abort() = nativeAbort(true)

    /** Notula 0.3.5: boleh dipakai lagi setelah [abort] yang hanya untuk jeda. */
    fun clearAbort() = nativeAbort(false)

    override fun close() {
        if (ptr != 0L) {
            nativeFree(ptr)
            ptr = 0
        }
    }

    private fun parse(line: String): WhisperSegment? {
        val parts = line.split('|', limit = 4)
        if (parts.size < 4) return null
        return WhisperSegment(
            startMs = parts[0].toLongOrNull() ?: return null,
            endMs = parts[1].toLongOrNull() ?: return null,
            noSpeechProb = parts[2].toFloatOrNull() ?: 0f,
            text = parts[3].trim(),
        )
    }

    private external fun nativeInit(modelPath: String): Long
    private external fun nativeFree(ptr: Long)
    private external fun nativeAbort(abort: Boolean)
    private external fun nativeTranscribe(
        ptr: Long, samples: FloatArray, nSamples: Int, threads: Int, audioCtx: Int, prompt: String, language: String,
    ): Array<String>?
    private external fun nativeLanguageProbs(
        ptr: Long, samples: FloatArray, nSamples: Int, threads: Int, ids: Array<String>,
    ): FloatArray?
}


/**
 * Notula 0.3.3: membuat ulang model Whisper di HP ini dengan kuantisasi lain (requant.cpp). Tidak perlu unduhan baru.
 * [progress] dipanggil 0..1 dari utas pemanggil; kembalikan false untuk membatalkan.
 */
class WhisperRequant(private val progress: (Float) -> Boolean) {
    /** Mengembalikan null bila berhasil, atau pesan galat (berkas tujuan sudah dihapus). */
    fun run(src: File, dst: File, ggmlType: Int, threads: Int): String? {
        check(WhisperSupport.isSupported) { "CPU perangkat ini tidak mendukung Rapikan" }
        System.loadLibrary("trifer_whisper")
        return nativeRequant(src.path, dst.path, ggmlType, threads)
    }

    /** Dipanggil dari JNI. */
    @Suppress("unused")
    private fun onProgress(p: Float): Boolean = progress(p)

    private external fun nativeRequant(src: String, dst: String, type: Int, threads: Int): String?

    companion object {
        /** GGML_TYPE_Q8_0 di ggml.h. */
        const val Q8_0 = 8
    }
}
