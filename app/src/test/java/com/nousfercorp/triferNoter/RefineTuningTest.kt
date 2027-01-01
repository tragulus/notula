package com.nousfercorp.triferNoter

import com.nousfercorp.triferNoter.refine.RefineExtra
import com.nousfercorp.triferNoter.refine.RefineRange
import com.nousfercorp.triferNoter.refine.SpeedMeter
import com.nousfercorp.triferNoter.refine.ThreadTuner
import com.nousfercorp.triferNoter.refine.TinyRefinePlan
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
}
