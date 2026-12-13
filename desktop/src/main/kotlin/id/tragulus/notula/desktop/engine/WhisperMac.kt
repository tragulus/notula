package id.tragulus.notula.desktop.engine

/** Satu segmen Whisper, waktu dalam ms relatif ke awal potongan. */
data class WSeg(val startMs: Long, val endMs: Long, val noSpeechProb: Float, val text: String)

/** Notula Mac 0.2.14: whisper.cpp + Metal lewat JNI. Tidak thread-safe; panggil dari satu thread. 0.2.17: batal per model. */
class WhisperMac(modelPath: String, gpu: Boolean = true) : AutoCloseable {
    private var ptr: Long

    init {
        NativeLibs.loadWhisper()
        ptr = nativeInit(modelPath, gpu)
        check(ptr != 0L) { "Gagal memuat model Whisper" }
        if (gpuName == null) {
            gpuName = runCatching { nativeGpuName() }.getOrDefault("")
            Log.write("native", "whisper ${NativeLibs.whisperVariant}; GPU: ${gpuName?.ifBlank { "tidak ada, memakai CPU" }}")
        }
    }

    companion object {
        /** Notula 0.2.20: GPU yang dipakai Whisper (null = belum pernah dimuat, "" = hanya CPU). */
        @Volatile var gpuName: String? = null
    }

    val systemInfo: String get() = runCatching { nativeSystemInfo() }.getOrDefault("")

    /** [language]: "id", "en", atau "auto" (0.2.16: tebak Indonesia/Inggris per potongan). */
    fun transcribe(samples: FloatArray, n: Int, threads: Int, audioCtx: Int = 0, prompt: String = "", language: String = "id"): List<WSeg>? {
        val lines = nativeTranscribe(ptr, samples, n, threads, audioCtx, prompt, language) ?: return null
        return lines.mapNotNull { line ->
            val p = line.split('|', limit = 4)
            if (p.size < 4) null else WSeg(p[0].toLongOrNull() ?: 0, p[1].toLongOrNull() ?: 0, p[2].toFloatOrNull() ?: 0f, p[3].trim())
        }
    }

    /** Bahasa potongan terakhir yang ditranskrip ("id" atau "en"). */
    val lastLanguage: String get() = runCatching { nativeLastLanguage() }.getOrDefault("id")

    fun abort() { if (ptr != 0L) nativeAbort(ptr, true) }

    override fun close() {
        if (ptr != 0L) {
            nativeFree(ptr)
            ptr = 0
        }
    }

    private external fun nativeInit(modelPath: String, gpu: Boolean): Long
    private external fun nativeFree(ptr: Long)
    private external fun nativeAbort(ptr: Long, abort: Boolean)
    private external fun nativeSystemInfo(): String
    private external fun nativeGpuName(): String
    private external fun nativeTranscribe(
        ptr: Long, samples: FloatArray, nSamples: Int, threads: Int, audioCtx: Int, prompt: String, language: String,
    ): Array<String>?
    private external fun nativeLastLanguage(): String
}
