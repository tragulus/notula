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
) {
    MEDIUM("medium", "whisper-medium", "ggml-medium-q8_0.bin", 823_400_000L, 800_000_000L),
    TURBO("turbo", "whisper-turbo", "ggml-large-v3-turbo-q5_0.bin", 574_041_195L, 550_000_000L);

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
    val modelFile = File(dir, fileName)

    private val _state = MutableStateFlow<ModelState>(if (isInstalled()) ModelState.Ready else ModelState.Missing)
    val state: StateFlow<ModelState> = _state.asStateFlow()
    private val mutex = Mutex()

    fun isInstalled(): Boolean = modelFile.exists() && modelFile.length() >= variant.minValidBytes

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

}
