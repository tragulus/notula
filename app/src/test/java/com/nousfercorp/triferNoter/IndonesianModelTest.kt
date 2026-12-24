package com.nousfercorp.triferNoter

import com.nousfercorp.triferNoter.asr.IndonesianModel
import com.nousfercorp.triferNoter.asr.ModelStore
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

class IndonesianModelTest {
    private val tokens = listOf("<blk> 0", "▁ 1", "S 2", "▁ПРО 3", "▁YANG 4", "<ID> 5", "の 6", "#0 7")

    /** Potongan berkas ONNX: satu tensor bernama dengan isi float, diapit byte lain. */
    private fun model(name: String, values: FloatArray): ByteArray {
        val n = name.toByteArray()
        val raw = ByteBuffer.allocate(values.size * 4).order(ByteOrder.LITTLE_ENDIAN).apply { values.forEach { putFloat(it) } }.array()
        return byteArrayOf(1, 2, 3, 0x42, n.size.toByte()) + n + byteArrayOf(0x4A, raw.size.toByte()) + raw + byteArrayOf(9, 9)
    }

    private fun valuesOf(m: ByteArray, n: Int) = FloatArray(n).also {
        ByteBuffer.wrap(m, m.size - 2 - n * 4, n * 4).order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer().get(it)
    }

    @Test fun `token non-Latin dikunci dan sisanya utuh`() {
        val m = model("output_linear.bias", floatArrayOf(.1f, .2f, .3f, .4f, .5f, .6f, .7f))
        val size = m.size
        assertTrue(IndonesianModel.patchJoiner(m, tokens))
        assertEquals(size, m.size)
        assertArrayEquals(floatArrayOf(.1f, .2f, .3f, -1e4f, .5f, -1e4f, -1e4f), valuesOf(m, 7), 0f)
    }

    @Test fun `konteks awal memakai tanda bahasa Indonesia`() {
        val m = model("decoder.embedding.weight", FloatArray(14) { it.toFloat() })
        assertTrue(IndonesianModel.patchDecoder(m, tokens))
        val want = FloatArray(14) { it.toFloat() }.also { it[0] = 10f; it[1] = 11f }
        assertArrayEquals(want, valuesOf(m, 14), 0f)
    }

    @Test fun `berkas dengan susunan lain ditolak tanpa diubah`() {
        val m = ByteArray(100) { it.toByte() }
        assertFalse(IndonesianModel.patchJoiner(m, tokens))
        assertFalse(IndonesianModel.patchDecoder(m, tokens))
        assertArrayEquals(ByteArray(100) { it.toByte() }, m)
        val cut = model("output_linear.bias", floatArrayOf(.1f, .2f, .3f, .4f)).let { it.copyOf(it.size - 8) }
        val before = cut.copyOf()
        assertFalse(IndonesianModel.patchJoiner(cut, tokens))
        assertArrayEquals(before, cut)
    }

    /** Dengan model asli, bila tersedia (NOTULA_ASR_MODEL=folder model). Hasil disimpan untuk diuji di PC. */
    @Test fun `model asli`() {
        val dir = System.getenv("NOTULA_ASR_MODEL")?.let(::File)
        assumeTrue(dir != null)
        val lines = File(dir, ModelStore.TOKENS).readLines()
        val joiner = File(dir, ModelStore.JOINER).readBytes()
        assertTrue(IndonesianModel.patchJoiner(joiner, lines))
        File(dir, "uji-joiner.onnx").writeBytes(joiner)
        val decoder = File(dir, ModelStore.DECODER).readBytes()
        assertTrue(IndonesianModel.patchDecoder(decoder, lines))
        File(dir, "uji-decoder.onnx").writeBytes(decoder)
    }
}
