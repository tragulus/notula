package com.nousfercorp.triferNoter

import com.nousfercorp.triferNoter.audio.AudioFileDecoder
import com.nousfercorp.triferNoter.audio.WavWriter
import com.nousfercorp.triferNoter.importer.ImportEnginePlan
import com.nousfercorp.triferNoter.importer.JobEta
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.File

/** Pipeline impor satu pass: ETA per tahap, sambungan dekode, dan WAV append. */
class ImportPipelineTest {

    @Test fun `ETA dari laju tahap berjalan, bukan persen total`() {
        // Tahap dekode mulai di 48%, 5 menit kemudian 58%: sisa 42% pada laju 10%/5mnt = 21 menit.
        assertEquals(21, JobEta.leftMinutes(300, 0.48f, 0.58f))
        // Persen sekarang persen audio terproses (tanpa bobot 5% dekode), jadi laju lambat
        // memang menghasilkan ETA panjang yang jujur, bukan artefak bobot tahap.
        assertEquals(258, JobEta.leftMinutes(316, 0f, 0.02f))
    }

    @Test fun `ETA disembunyikan bila data belum cukup`() {
        assertNull(JobEta.leftMinutes(30, 0f, 0.5f)) // tahap baru berjalan <1 menit
        assertNull(JobEta.leftMinutes(300, 0.5f, 0.505f)) // maju <1%
        assertNull(JobEta.leftMinutes(300, 0.5f, 1f)) // selesai
    }

    @Test fun `trim dekode membuang sampel sebelum titik lanjut`() {
        assertEquals(0, AudioFileDecoder.trimCount(outPos = 1000, produced = 500, startSample = 0))
        assertEquals(0, AudioFileDecoder.trimCount(outPos = 1000, produced = 500, startSample = 1000))
        assertEquals(200, AudioFileDecoder.trimCount(outPos = 1000, produced = 500, startSample = 1200))
        assertEquals(500, AudioFileDecoder.trimCount(outPos = 1000, produced = 500, startSample = 9999))
    }

    @Test fun `WAV append melanjutkan berkas parsial, bukan memotongnya`() {
        val f = File.createTempFile("impor", ".wav").apply { deleteOnExit() }
        WavWriter(f).use { it.write(ShortArray(16000) { 100 }, 16000) }
        assertEquals(44L + 32000L, f.length())
        // Proses mati di tengah tulis: byte ganjil menggantung dibuang.
        f.appendBytes(byteArrayOf(7))
        WavWriter(f, append = true).use { w ->
            assertEquals(1000L, w.durationMs)
            w.write(ShortArray(8000) { 200 }, 8000)
            assertEquals(1500L, w.durationMs)
        }
        assertEquals(44L + 48000L, f.length())
        assertEquals(1500L, WavWriter.repair(f))
    }

    @Test fun `mesin impor TinyASR bawaan, Sherpa hanya bila dipilih`() {
        // Belum pernah memilih / nilai asing: TinyASR, tanpa unduhan Sherpa.
        assertEquals("tinyasr", ImportEnginePlan.resolve(null, null))
        assertEquals("tinyasr", ImportEnginePlan.resolve("", "tinyasr"))
        assertEquals("tinyasr", ImportEnginePlan.resolve("asing", "asing"))
        // Sherpa eksplisit di Pengaturan: impor ikut Sherpa sebagai tambahan.
        assertEquals("sherpa", ImportEnginePlan.resolve(null, "sherpa"))
        assertEquals("sherpa", ImportEnginePlan.resolve("", "sherpa"))
    }

    @Test fun `mesin impor tersimpan menang saat resume`() {
        // Job yang diantrekan dengan satu mesin dilanjutkan mesin yang sama,
        // walau Pengaturan berubah di tengah jalan.
        assertEquals("tinyasr", ImportEnginePlan.resolve("tinyasr", "sherpa"))
        assertEquals("sherpa", ImportEnginePlan.resolve("sherpa", "tinyasr"))
    }

    @Test fun `WAV append pada berkas kosong mulai dari awal`() {
        val f = File.createTempFile("impor", ".wav").apply { deleteOnExit() }
        WavWriter(f, append = true).use { it.write(ShortArray(1600) { 1 }, 1600) }
        assertEquals(44L + 3200L, f.length())
    }
}
