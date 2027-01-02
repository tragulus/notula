package id.tragulus.kerani.speakers

import android.content.Context
import id.tragulus.kerani.asr.Downloader
import id.tragulus.kerani.asr.ModelState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Notula: model pengenal pembicara (diunduh sekali, ±35 MB): segmentasi pyannote 3.0 dan sidik suara WeSpeaker
 * CAM++, keduanya dalam format sherpa-onnx.
 */
class SpeakerModelStore(context: Context) {
    val dir = File(context.filesDir, "models/speakers")
    val segmentationFile get() = File(dir, SEGMENTATION)
    val embeddingFile get() = File(dir, EMBEDDING)

    private val _state = MutableStateFlow<ModelState>(if (isInstalled()) ModelState.Ready else ModelState.Missing)
    val state: StateFlow<ModelState> = _state.asStateFlow()
    private val mutex = Mutex()

    fun isInstalled(): Boolean = ITEMS.all { File(dir, it.name).let { f -> f.exists() && f.length() > 0 } }

    fun refresh() {
        if (_state.value !is ModelState.Downloading) {
            _state.value = if (isInstalled()) ModelState.Ready else ModelState.Missing
        }
    }

    suspend fun download(onBytes: (Long) -> Unit = {}) = withContext(Dispatchers.IO) {
        if (!mutex.tryLock()) return@withContext
        try {
            dir.mkdirs()
            val total = ITEMS.sumOf { it.approxBytes }
            var done = ITEMS.filter { File(dir, it.name).exists() }.sumOf { it.approxBytes }
            _state.value = ModelState.Downloading(done, total)
            for (item in ITEMS) {
                val target = File(dir, item.name)
                if (target.exists() && target.length() > 0) continue
                val part = File(dir, item.name + ".part")
                Downloader.download(item.url, part, item.name) { delta ->
                    done += delta
                    onBytes(delta)
                    _state.value = ModelState.Downloading(done.coerceAtMost(total), total)
                }
                if (!part.renameTo(target)) error("Gagal menyimpan ${item.name}")
            }
            File(dir, OLD_EMBEDDING).delete()
            _state.value = ModelState.Ready
        } catch (e: Exception) {
            _state.value = ModelState.Failed(e.message ?: e.javaClass.simpleName)
        } finally {
            mutex.unlock()
        }
    }

    private data class Item(val name: String, val url: String, val approxBytes: Long)

    companion object {
        const val APPROX_BYTES = 35_200_000L
        const val SEGMENTATION = "pyannote-segmentation-3-0.onnx"
        const val EMBEDDING = "wespeaker-campplus-lm.onnx"
        /** Model lama, dihapus setelah penggantinya terpasang. */
        private const val OLD_EMBEDDING = "3dspeaker-eres2net-base.onnx"

        private val ITEMS = listOf(
            Item(
                SEGMENTATION,
                "https://huggingface.co/csukuangfj/sherpa-onnx-pyannote-segmentation-3-0/resolve/main/model.onnx",
                5_900_000L,
            ),
            Item(
                EMBEDDING,
                "https://huggingface.co/csukuangfj/speaker-embedding-models/resolve/main/" +
                    "wespeaker_en_voxceleb_CAM++_LM.onnx",
                29_300_000L,
            ),
        )
    }
}
