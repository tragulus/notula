package com.nousfercorp.triferNoter.asr

import com.nousfercorp.triferNoter.util.ProcessLog
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Notula 0.3.5: kunci model live ke bahasa Indonesia dan huruf Latin.
 *
 * Model ini mengenal delapan bahasa. Di awal ucapan ia kadang menebak bahasa yang salah lalu menulis kata Indonesia
 * dengan aksara lain ("профессор" untuk "profesor"). Dulu kata seperti itu dibuang [LiveText], jadi hilang dari
 * transkrip. Dua angka diubah di salinan model, tanpa mengubah ukuran berkasnya (docs/benchmark.md §10):
 *  - joiner: bias keluaran token non-Latin dibuat sangat kecil, sehingga ejaan Latin terbaik yang terpilih;
 *  - decoder: konteks awal (token kosong) diisi vektor tanda bahasa `<ID>`, seperti saat model dilatih.
 */
object IndonesianModel {
    private const val JOINER_FILE = "joiner-id-v1.onnx"
    private const val DECODER_FILE = "decoder-id-v1.onnx"
    private const val BIAS_NAME = "output_linear.bias"
    private const val EMBEDDING_NAME = "decoder.embedding.weight"
    private const val LANGUAGE_TOKEN = "<ID>"
    private const val BLOCKED = -1e4f
    private val ALLOWED = Regex("▁?[A-Z0-9'\\-]*")

    class Files(val decoder: File, val joiner: File)

    /** Berkas yang dipakai: salinan terkunci, atau yang asli bila susunan berkasnya tidak dikenal. */
    fun prepare(dir: File): Files {
        val tokens by lazy { File(dir, ModelStore.TOKENS).readLines() }
        return Files(
            decoder = copyOf(dir, ModelStore.DECODER, DECODER_FILE) { patchDecoder(it, tokens) },
            joiner = copyOf(dir, ModelStore.JOINER, JOINER_FILE) { patchJoiner(it, tokens) },
        )
    }

    private fun copyOf(dir: File, from: String, to: String, patch: (ByteArray) -> Boolean): File {
        val original = File(dir, from)
        val out = File(dir, to)
        if (out.exists() && out.length() == original.length()) return out
        return runCatching {
            val bytes = original.readBytes()
            check(patch(bytes)) { "susunan berkas tidak dikenal" }
            val tmp = File(dir, "$to.tmp")
            tmp.writeBytes(bytes)
            check(tmp.renameTo(out)) { "gagal menyimpan" }
            out
        }.getOrElse {
            ProcessLog.log("live", "$to tidak dibuat: ${it.message}")
            original
        }
    }

    /** Ubah joiner (isi berkas ONNX) langsung di tempat. False, tanpa perubahan, bila susunannya tidak dikenal. */
    fun patchJoiner(model: ByteArray, tokenLines: List<String>): Boolean {
        val raw = rawData(model, BIAS_NAME) ?: return false
        val bias = raw.asFloatBuffer()
        // 0 = kosong (tidak ada ucapan), harus tetap boleh. Token di luar ukuran model hanya ada di tokens.txt.
        val (allowed, blocked) = tokenIds(tokenLines).filter { it.second in 1 until bias.capacity() }
            .partition { ALLOWED.matches(it.first) }
        if (allowed.isEmpty()) return false
        for ((_, id) in blocked) bias.put(id, BLOCKED)
        return true
    }

    /** Ubah decoder langsung di tempat. False, tanpa perubahan, bila susunannya tidak dikenal. */
    fun patchDecoder(model: ByteArray, tokenLines: List<String>): Boolean {
        val raw = rawData(model, EMBEDDING_NAME) ?: return false
        val ids = tokenIds(tokenLines)
        val language = ids.firstOrNull { it.first == LANGUAGE_TOKEN }?.second ?: return false
        // tokens.txt memuat 16 simbol tambahan "#n" yang tidak punya baris di model.
        val vocab = ids.count { !it.first.matches(Regex("#\\d+")) }
        if (vocab == 0 || raw.capacity() % vocab != 0 || language >= vocab) return false
        val row = raw.capacity() / vocab
        for (i in 0 until row) raw.put(i, raw.get(language * row + i))
        return true
    }

    private fun tokenIds(lines: List<String>): List<Pair<String, Int>> = lines.mapNotNull { line ->
        val cut = line.lastIndexOf(' ')
        val id = line.substring(cut + 1).toIntOrNull()
        if (cut < 0 || id == null) null else line.substring(0, cut) to id
    }

    /** Isi tensor float bernama [name]. TensorProto: kolom 8 (nama) lalu kolom 9 (raw_data), masing-masing tag + panjang. */
    private fun rawData(model: ByteArray, name: String): ByteBuffer? {
        val n = name.toByteArray()
        val head = byteArrayOf(0x42, n.size.toByte()) + n + byteArrayOf(0x4A)
        var pos = indexOf(model, head)
        if (pos < 0) return null
        pos += head.size
        var size = 0
        var shift = 0
        while (true) {
            if (pos >= model.size || shift > 28) return null
            val b = model[pos++].toInt()
            size = size or ((b and 0x7F) shl shift)
            shift += 7
            if (b and 0x80 == 0) break
        }
        if (size <= 0 || size % 4 != 0 || size > model.size - pos) return null
        return ByteBuffer.wrap(model, pos, size).slice().order(ByteOrder.LITTLE_ENDIAN)
    }

    private fun indexOf(data: ByteArray, part: ByteArray): Int {
        outer@ for (i in 0..data.size - part.size) {
            for (j in part.indices) if (data[i + j] != part[j]) continue@outer
            return i
        }
        return -1
    }
}
