package com.nousfercorp.triferNoter.asr

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Notula 0.2.1: pilihan model Rapikan. MEDIUM = bawaan Trifer Noter; TURBO = large-v3-turbo q5_0,
 * lebih akurat dan lebih kecil. Berkas tiap model di foldernya sendiri, jadi keduanya bisa terpasang bersamaan.
 */
enum class WhisperVariant(
    val id: String,
    val dirName: String,
    val fileName: String,
    val approxBytes: Long,
    val minValidBytes: Long,
    /** Notula 0.3.3: nama berkas hasil buat ulang q8_0 di HP; null bila unduhannya sudah q8_0. */
    val fastFileName: String? = null,
    val fastBytes: Long = 0L,
    /**
     * Notula 0.3.3: selalu pakai jendela encoder penuh (30 dtk). Turbo mengulang dan mengarang kalimat bila jendelanya
     * dipendekkan (WER 11,7–17,9% vs 6,8% dengan jendela penuh, docs/benchmark.md §9); Medium tidak.
     */
    val fullWindow: Boolean = false,
) {
    MEDIUM("medium", "whisper-medium", "ggml-medium-q8_0.bin", 823_400_000L, 800_000_000L),
    TURBO("turbo", "whisper-turbo", "ggml-large-v3-turbo-q5_0.bin", 574_041_195L, 550_000_000L,
        fastFileName = "ggml-large-v3-turbo-q8_0-notula.bin", fastBytes = 874_188_075L, fullWindow = true);

    val url: String get() = "https://huggingface.co/ggerganov/whisper.cpp/resolve/main/$fileName"

    companion object {
        fun fromId(id: String?) = entries.firstOrNull { it.id == id } ?: MEDIUM
    }
}

/**
 * Model Whisper medium terkuantisasi q8_0 (MIT, whisper.cpp) untuk fitur Rapikan. q8_0 dipilih karena
 * 3x lebih cepat daripada q5 di CPU ini (docs/benchmark.md §3). Diunduh sekali, dapat dilanjutkan.
 */
class WhisperModelStore(context: Context, val variant: WhisperVariant = WhisperVariant.MEDIUM) {
    private val dir = File(context.filesDir, "models/${variant.dirName}")
    private val fileName = variant.fileName
    private val approxBytes = variant.approxBytes
    /** Berkas yang diunduh. */
    val modelFile = File(dir, fileName)
    private val fastFile = variant.fastFileName?.let { File(dir, it) }

    private val _state = MutableStateFlow<ModelState>(if (isInstalled()) ModelState.Ready else ModelState.Missing)
    val state: StateFlow<ModelState> = _state.asStateFlow()
    private val mutex = Mutex()

    fun isInstalled(): Boolean = hasFast() || hasDownload()

    private fun hasDownload() = modelFile.exists() && modelFile.length() >= variant.minValidBytes
    private fun hasFast() = fastFile != null && fastFile.exists() && fastFile.length() >= variant.fastBytes * 95 / 100

    /** Berkas yang dimuat mesin: hasil buat ulang bila ada, selain itu unduhan asli. */
    val runFile: File get() = if (fastFile != null && hasFast()) fastFile else modelFile

    /** Model terpasang masih q5_0 dan bisa dibuat ulang menjadi q8_0. */
    fun needsFastBuild(): Boolean = fastFile != null && !hasFast() && hasDownload()

    /**
     * Notula 0.3.3: buat ulang unduhan q5_0 menjadi q8_0 di HP. CPU ARM punya kernel int8 khusus q8_0, jadi encoder
     * ±3x lebih cepat (docs/benchmark.md §9), sedangkan bobotnya praktis sama karena q8_0 lebih halus daripada q5_0.
     * Mengembalikan null bila berhasil. Bila gagal, unduhan asli tetap utuh dan tetap bisa dipakai.
     */
    fun buildFast(threads: Int, progress: (Float) -> Boolean): String? {
        val out = fastFile ?: return null
        val part = File(dir, "${out.name}.part")
        part.delete()
        if (dir.usableSpace < variant.fastBytes + SPACE_MARGIN) return "ruang simpan kurang"
        WhisperRequant(progress).run(modelFile, part, WhisperRequant.Q8_0, threads)?.let { return it }
        if (!part.renameTo(out)) {
            part.delete()
            return "gagal menyimpan ${out.name}"
        }
        return null
    }

    /** Hapus unduhan asli setelah hasil buat ulang terbukti bisa dimuat, supaya tidak memakan ruang dua kali. */
    fun dropDownloadAfterFast() {
        if (hasFast()) modelFile.delete()
    }

    /** Hasil buat ulang ternyata tidak bisa dimuat: buang dan kembali ke unduhan asli. */
    fun dropFast() {
        fastFile?.delete()
        refresh()
    }

    fun refresh() {
        if (_state.value !is ModelState.Downloading) {
            _state.value = if (isInstalled()) ModelState.Ready else ModelState.Missing
        }
    }

    suspend fun download() = withContext(Dispatchers.IO) {
        if (!mutex.tryLock()) return@withContext
        try {
            dir.mkdirs()
            val part = File(dir, "$fileName.part")
            var done = if (part.exists()) part.length() else 0L
            _state.value = ModelState.Downloading(done, approxBytes)
            Downloader.download(variant.url, part, fileName) { delta ->
                done += delta
                _state.value = ModelState.Downloading(done.coerceAtMost(approxBytes), approxBytes)
            }
            if (!part.renameTo(modelFile)) error("Gagal menyimpan $fileName")
            _state.value = ModelState.Ready
        } catch (e: Exception) {
            _state.value = ModelState.Failed(e.message ?: e.javaClass.simpleName)
        } finally {
            mutex.unlock()
        }
    }

    private companion object {
        const val SPACE_MARGIN = 300_000_000L
    }
}
