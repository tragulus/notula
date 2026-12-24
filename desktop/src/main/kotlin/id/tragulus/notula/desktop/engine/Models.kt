package id.tragulus.notula.desktop.engine

import java.io.File
import java.io.RandomAccessFile
import java.net.HttpURLConnection
import java.net.URL

/**
 * Notula Mac 0.2.14: model yang diunduh saat pertama dipakai (sama dengan HP). Unduhan bisa dilanjutkan.
 * - Cepat: Whisper medium q8_0 (±823 MB), untuk Transkrip dan Rapikan cepat.
 * - Paling teliti: Whisper large-v3-turbo q5_0 (±574 MB), bawaan Rapikan di Mac (GPU membuatnya cepat).
 * - Pembicara: segmentasi pyannote 3.0 + sidik suara 3D-Speaker ERes2Net (±44 MB).
 * Notula Mac 0.2.15: model bahasa kecil untuk Buat catatan rapat (llama.cpp + Metal), Q4_K_M ±2,5 GB:
 * - Qwen3 4B Instruct 2507 (bawaan cadangan; kuat untuk bahasa Indonesia dan mengikuti format).
 * - Gemma 3 4B Instruct (pilihan lain).
 */
enum class MacModel(val id: String, val label: String, val files: List<Pair<String, String>>, val approxBytes: Long, val minBytes: Long) {
    FAST(
        "medium", "Cepat (Whisper medium)",
        listOf("ggml-medium-q8_0.bin" to "https://huggingface.co/ggerganov/whisper.cpp/resolve/main/ggml-medium-q8_0.bin"),
        823_400_000L, 800_000_000L,
    ),
    ACCURATE(
        "turbo", "Paling teliti (Whisper large-v3-turbo)",
        listOf("ggml-large-v3-turbo-q5_0.bin" to "https://huggingface.co/ggerganov/whisper.cpp/resolve/main/ggml-large-v3-turbo-q5_0.bin"),
        574_041_195L, 550_000_000L,
    ),
    SPEAKERS(
        "speakers", "Pembicara (pyannote + 3D-Speaker)",
        listOf(
            "pyannote-segmentation-3-0.onnx" to "https://huggingface.co/csukuangfj/sherpa-onnx-pyannote-segmentation-3-0/resolve/main/model.onnx",
            "3dspeaker-eres2net-base.onnx" to "https://huggingface.co/csukuangfj/speaker-embedding-models/resolve/main/3dspeaker_speech_eres2net_base_sv_zh-cn_3dspeaker_16k.onnx",
        ),
        44_000_000L, 40_000_000L,
    ),
    QWEN(
        "qwen3-4b", "Catatan rapat (Qwen3 4B)",
        listOf("Qwen3-4B-Instruct-2507-Q4_K_M.gguf" to "https://huggingface.co/unsloth/Qwen3-4B-Instruct-2507-GGUF/resolve/main/Qwen3-4B-Instruct-2507-Q4_K_M.gguf"),
        2_500_000_000L, 2_000_000_000L,
    ),
    GEMMA(
        "gemma3-4b", "Catatan rapat (Gemma 3 4B)",
        listOf("google_gemma-3-4b-it-Q4_K_M.gguf" to "https://huggingface.co/bartowski/google_gemma-3-4b-it-GGUF/resolve/main/google_gemma-3-4b-it-Q4_K_M.gguf"),
        2_490_000_000L, 2_000_000_000L,
    );

    val dir: File get() = File(Paths.models, id)
    fun file(i: Int = 0): File = File(dir, files[i].first)
    val installed: Boolean get() = files.indices.all { file(it).exists() } && files.indices.sumOf { file(it).length() } >= minBytes
    val sizeOnDisk: Long get() = if (dir.exists()) Paths.sizeOf(dir) else 0L

    fun delete() { dir.deleteRecursively() }

    /** Unduh semua berkas model. [onProgress] menerima (byte selesai, perkiraan total); kembalikan false untuk batal. */
    fun download(onProgress: (Long, Long) -> Boolean) {
        dir.mkdirs()
        var doneBefore = 0L
        for ((name, url) in files) {
            val target = File(dir, name)
            if (target.exists()) { doneBefore += target.length(); continue }
            val part = File(dir, "$name.part")
            var have = if (part.exists()) part.length() else 0L
            val conn = openFollowing(url, have)
            val code = conn.responseCode
            if (code == 416) { // sudah lengkap
                conn.disconnect()
            } else {
                check(code == 200 || code == 206) { "Unduhan $name gagal: HTTP $code" }
                if (code == 200) have = 0L
                RandomAccessFile(part, "rw").use { raf ->
                    raf.setLength(have)
                    raf.seek(have)
                    conn.inputStream.use { input ->
                        val buf = ByteArray(1 shl 16)
                        var lastReport = 0L
                        while (true) {
                            val n = input.read(buf)
                            if (n < 0) break
                            raf.write(buf, 0, n)
                            have += n
                            if (have - lastReport > (1 shl 20)) {
                                lastReport = have
                                if (!onProgress(doneBefore + have, approxBytes)) { conn.disconnect(); return }
                            }
                        }
                    }
                }
            }
            check(part.renameTo(target)) { "Gagal menyimpan $name" }
            doneBefore += target.length()
            Log.write("model", "$name terunduh (${target.length() / 1_000_000} MB)")
        }
        onProgress(approxBytes, approxBytes)
    }

    companion object {
        fun forRefine(id: String) = if (id == FAST.id) FAST else ACCURATE

        private fun openFollowing(url: String, from: Long): HttpURLConnection {
            var current = url
            repeat(8) {
                val c = (URL(current).openConnection() as HttpURLConnection).apply {
                    instanceFollowRedirects = false
                    connectTimeout = 20_000
                    readTimeout = 60_000
                    setRequestProperty("User-Agent", "Kerani/${Paths.version} (${Platform.label})")
                    if (from > 0) setRequestProperty("Range", "bytes=$from-")
                }
                if (c.responseCode in 300..399) {
                    val loc = c.getHeaderField("Location") ?: return c
                    c.disconnect()
                    current = URL(URL(current), loc).toString()
                } else return c
            }
            error("Terlalu banyak pengalihan")
        }
    }
}
