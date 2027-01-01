package com.nousfercorp.triferNoter

import com.nousfercorp.triferNoter.ai.AiPrompts
import com.nousfercorp.triferNoter.importer.ImportEnginePlan
import com.nousfercorp.triferNoter.refine.RefineExtra
import com.nousfercorp.triferNoter.refine.RefineRange
import com.nousfercorp.triferNoter.refine.SpeedMeter
import com.nousfercorp.triferNoter.refine.ThreadTuner
import com.nousfercorp.triferNoter.refine.TinyRefinePlan
import com.nousfercorp.triferNoter.refine.TinySentenceMerger
import com.nousfercorp.triferNoter.settings.resolveLiveEngine
import com.nousfercorp.triferNoter.ui.detail.TranscriptSearch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Notula 0.2.14: pemilih jumlah utas Whisper, pengukur kecepatan, dan format Rapikan sebagian. */
class RefineTuningTest {
    /** Simulasi HP: tiap jumlah utas punya RTF tetap. */
    private fun runTuner(t: ThreadTuner, rtf: Map<Int, Double>, calls: Int): String? {
        var last: String? = null
        repeat(calls) {
            val n = t.next()
            t.report(n, 20_000, (20_000 * rtf.getValue(n)).toLong())?.let { last = it }
        }
        return last
    }

    @Test
    fun picksFastestThreadCount() {
        val t = ThreadTuner(4)
        assertEquals(listOf(4, 3, 2), t.candidates)
        // 3 utas paling cepat (mis. utas ke-4 jatuh ke inti lambat/SMT).
        val msg = runTuner(t, mapOf(4 to 4.0, 3 to 2.5, 2 to 3.2), 6)
        assertFalse(t.exploring)
        assertEquals(3, t.chosen)
        assertEquals(2.5, t.chosenRate, 1e-9)
        assertTrue(msg!!.startsWith("utas dipilih 3"))
    }

    @Test
    fun prefersFewerThreadsWhenNearlyEqual() {
        val t = ThreadTuner(4)
        runTuner(t, mapOf(4 to 1.00, 3 to 1.03, 2 to 1.5), 6)
        assertEquals(3, t.chosen)
    }

    @Test
    fun shortChunksAreIgnored() {
        val t = ThreadTuner(4)
        assertNull(t.report(t.next(), 1_000, 5_000))
        assertTrue(t.exploring)
        assertEquals(4, t.next())
    }

    @Test
    fun reexploresWhenSlowingDown() {
        val t = ThreadTuner(4, exploitChunks = 1000)
        runTuner(t, mapOf(4 to 1.0, 3 to 2.0, 2 to 3.0), 6)
        assertEquals(4, t.chosen)
        // Throttling: 4 utas jadi 2x lebih lambat.
        var msg: String? = null
        repeat(5) { msg = t.report(4, 20_000, 40_000) ?: msg }
        assertNotNull(msg)
        assertTrue(msg!!.contains("kecepatan turun"))
        assertTrue(t.exploring)
    }

    @Test
    fun singleCandidateNeverExplores() {
        val t = ThreadTuner(2)
        assertFalse(t.exploring)
        repeat(100) { assertNull(t.report(2, 20_000, 20_000)) }
        assertEquals(2, t.next())
    }

    @Test
    fun speedMeterEta() {
        val m = SpeedMeter()
        m.add(10_000, 30_000)
        assertNull(m.etaMs(60_000))
        m.add(10_000, 30_000)
        assertEquals(3.0, m.rtf, 1e-9)
        assertEquals(180_000L, m.etaMs(60_000))
    }

    @Test
    fun refineExtraRoundTrip() {
        val r = RefineRange(60_000, 300_000)
        val e = RefineExtra.encode("LIVE", r)
        assertEquals("LIVE", RefineExtra.mode(e))
        assertEquals(r, RefineExtra.range(e))
        assertEquals("NONE", RefineExtra.mode("NONE"))
        assertNull(RefineExtra.range("NONE"))
        assertNull(RefineExtra.mode(RefineExtra.encode(null, r)))
        assertEquals(r, RefineExtra.range(RefineExtra.encode(null, r)))
        assertTrue(r.overlaps(250_000, 400_000))
        assertFalse(r.overlaps(300_000, 400_000))
    }

    @Test
    fun refineExtraEngineRoundTrip() {
        val r = RefineRange(60_000, 300_000)
        // Mesin ikut tersimpan supaya resume tidak berganti mesin di tengah jalan.
        assertEquals("tinyasr", RefineExtra.engine(RefineExtra.encode(null, null, "tinyasr")))
        assertEquals("tinyasr", RefineExtra.engine(RefineExtra.encode(null, r, "tinyasr")))
        assertEquals(r, RefineExtra.range(RefineExtra.encode(null, r, "tinyasr")))
        assertEquals("medium", RefineExtra.engine(RefineExtra.encode("OWN", r, "medium")))
        assertEquals("OWN", RefineExtra.mode(RefineExtra.encode("OWN", r, "medium")))
        // Format lama tanpa mesin tetap terbaca: mesin kosong = ikuti Pengaturan.
        assertNull(RefineExtra.engine(RefineExtra.encode(null, r)))
        assertNull(RefineExtra.engine("NONE"))
        assertNull(RefineExtra.range(RefineExtra.encode(null, null, "tinyasr")))
    }

    @Test
    fun tinyRefineResumePlan() {
        // Resume mengumpankan ulang dari akhir segmen terakhir tersimpan.
        assertEquals(0L, TinyRefinePlan.resumeFromMs(emptyList(), 0L))
        assertEquals(60_000L, TinyRefinePlan.resumeFromMs(emptyList(), 60_000L))
        assertEquals(125_000L, TinyRefinePlan.resumeFromMs(listOf(10_000L, 125_000L, 90_000L), 0L))
        // Potongan umpan ulang yang sudah terwakili segmen tersimpan = duplikat.
        assertTrue(TinyRefinePlan.isDuplicate(120_000, 125_000, 125_000))
        assertTrue(TinyRefinePlan.isDuplicate(100_000, 130_000, 125_000))
        // Kalimat baru sesudah titik resume diterima, termasuk yang mulai tepat di titik itu.
        assertFalse(TinyRefinePlan.isDuplicate(125_000, 130_000, 125_000))
        assertFalse(TinyRefinePlan.isDuplicate(124_800, 130_000, 125_000))
        // Kunci titik simpan TinyASR tidak tertukar dengan kunci Whisper lama.
        assertEquals("tinyasr|semua", TinyRefinePlan.checkpointKey("tinyasr", null))
        assertEquals("tinyasr|60000|300000", TinyRefinePlan.checkpointKey("tinyasr", RefineRange(60_000, 300_000)))
    }

    @Test
    fun tinyPiecesMergeIntoSentences() {
        // Bentuk nyata file pass: satu kata per potongan (789 potongan / 11 menit).
        val m = TinySentenceMerger()
        val done = ArrayList<com.nousfercorp.triferNoter.refine.TinySentence>()
        done += m.add("People", 3_000, 3_300)
        done += m.add("are", 3_300, 3_500)
        done += m.add("wandering,", 3_500, 4_000)
        done += m.add("could", 4_000, 4_300)
        done += m.add("this", 4_300, 4_500)
        done += m.add("work?", 4_500, 4_900)
        assertEquals(1, done.size)
        assertEquals("People are wandering, could this work?", done[0].text)
        assertEquals(3_000L, done[0].startMs)
        assertEquals(4_900L, done[0].endMs)
        assertFalse(m.pending)
    }

    @Test
    fun tinySentenceSplitsOnLongPauseAndKeepsAbbreviations() {
        val m = TinySentenceMerger()
        val done = ArrayList<com.nousfercorp.triferNoter.refine.TinySentence>()
        done += m.add("Menurut", 0, 400)
        done += m.add("Dr.", 400, 700)
        done += m.add("Sari", 700, 1_100)
        done += m.add("bagus", 1_100, 1_500)
        // Jeda hening 3 detik: kalimat sebelumnya selesai walau tanpa titik.
        done += m.add("Setuju.", 4_500, 5_000)
        assertEquals(listOf("Menurut Dr. Sari bagus", "Setuju."), done.map { it.text })
        assertEquals(1_500L, done[0].endMs)
        assertEquals(4_500L, done[1].startMs)
    }

    @Test
    fun tinySentenceCapsLongMonologueAndFlushesTail() {
        val m = TinySentenceMerger()
        val done = ArrayList<com.nousfercorp.triferNoter.refine.TinySentence>()
        // Monolog 40 detik tanpa tanda akhir: terpotong di batas 30 detik.
        for (i in 0 until 40) done += m.add("kata$i", i * 1_000L, i * 1_000L + 800)
        assertEquals(1, done.size)
        assertTrue(done[0].endMs - done[0].startMs <= TinySentenceMerger.MAX_MS)
        val tail = m.flush()
        assertNotNull(tail)
        assertTrue(tail!!.text.startsWith("kata30"))
        assertNull(m.flush())
    }

    /** Impor: TinyASR bawaan, Sherpa hanya bila dipilih; mesin tersimpan menang saat resume. */
    @Test
    fun importEngineDefaultIsTinyAsr() {
        assertEquals("tinyasr", ImportEnginePlan.resolve(null, null))
        assertEquals("tinyasr", ImportEnginePlan.resolve("", "tinyasr"))
        assertEquals("tinyasr", ImportEnginePlan.resolve("asing", "asing"))
        assertEquals("sherpa", ImportEnginePlan.resolve(null, "sherpa"))
        assertEquals("sherpa", ImportEnginePlan.resolve("", "sherpa"))
        assertEquals("tinyasr", ImportEnginePlan.resolve("tinyasr", "sherpa"))
        assertEquals("sherpa", ImportEnginePlan.resolve("sherpa", "tinyasr"))
    }

    /** TinyASR bawaan: belum memilih -> tinyasr; pilihan eksplisit dipertahankan. */
    @Test
    fun liveEngineDefaultIsTinyAsr() {
        assertEquals("tinyasr", resolveLiveEngine(null))
        assertEquals("tinyasr", resolveLiveEngine("tinyasr"))
        assertEquals("sherpa", resolveLiveEngine("sherpa"))
        assertEquals("tinyasr", resolveLiveEngine("asing"))
    }

    /** Pencarian dalam rekaman: tidak peka huruf/diakritik, rentang menunjuk teks asli. */
    @Test
    fun transcriptSearchCaseAndDiacriticInsensitive() {
        val texts = listOf("Babirusa di Togean", "café dan BABIRUSA lagi", "tidak ada")
        val hits = TranscriptSearch.find(texts, "babirusa")
        assertEquals(2, hits.size)
        assertEquals(0, hits[0].segmentIndex)
        assertEquals("Babirusa", texts[0].substring(hits[0].start, hits[0].end))
        assertEquals("BABIRUSA", texts[1].substring(hits[1].start, hits[1].end))
        val cafe = TranscriptSearch.find(texts, "cafe")
        assertEquals(1, cafe.size)
        assertEquals("café", texts[1].substring(cafe[0].start, cafe[0].end))
    }

    /** Frasa multi-kata dicocokkan sebagai frasa, spasi longgar; kueri kosong tanpa hasil. */
    @Test
    fun transcriptSearchPhraseAndEmpty() {
        val texts = listOf("populasi  kebun\nbinatang tercampur", "kebun saja binatang")
        val hits = TranscriptSearch.find(texts, "kebun binatang")
        assertEquals(1, hits.size)
        assertEquals(0, hits[0].segmentIndex)
        assertTrue(TranscriptSearch.find(texts, "  ").isEmpty())
        assertTrue(TranscriptSearch.find(texts, "anoa").isEmpty())
    }

    /** Banyak kemunculan dalam satu segmen, urut dan tidak tumpang tindih, skala 1.000 segmen. */
    @Test
    fun transcriptSearchManyOccurrences() {
        val texts = List(1000) { if (it % 100 == 0) "anoa anoa anoa" else "isi rapat biasa" }
        val hits = TranscriptSearch.find(texts, "anoa")
        assertEquals(30, hits.size)
        assertEquals(listOf(0, 5, 10), hits.take(3).map { it.start })
        assertEquals(900, hits.last().segmentIndex)
    }

    /** Prompt Paket AI: glosarium dari kamus + nama peserta, aturan pembicara dan kejujuran selalu ada. */
    @Test
    fun aiPackageGuidanceWithGlossary() {
        val g = AiPrompts.guidance(
            listOf("babirusa (salah dengar: Baby Rosa)", "anoa", "SRAK"),
            listOf("Marcel", "James"),
        )
        assertTrue(g.contains("Istilah dan nama yang benar"))
        assertTrue(g.contains("- babirusa (salah dengar: Baby Rosa)"))
        assertTrue(g.contains("- Nama peserta: Marcel, James"))
        assertTrue(g.contains("[koreksi: bunyi asli]"))
        assertTrue(g.contains("menggabungkan beberapa orang dalam satu label"))
        assertTrue(g.contains("tingkat keyakinan (tinggi/sedang/rendah)"))
        assertTrue(g.contains("\"tidak teridentifikasi\""))
        assertTrue(g.contains("\"tidak jelas\""))
        assertTrue(g.contains("\"tidak disebut\""))
    }

    /** Kamus dan nama kosong: bagian glosarium hilang, aturan pembicara/kejujuran tetap. */
    @Test
    fun aiPackageGuidanceWithoutGlossary() {
        val g = AiPrompts.guidance(emptyList(), listOf("  "))
        assertFalse(g.contains("Istilah dan nama yang benar"))
        assertTrue(g.contains("Identifikasi pembicara dari bukti"))
        assertTrue(g.contains("Kejujuran transkrip"))
    }
}
