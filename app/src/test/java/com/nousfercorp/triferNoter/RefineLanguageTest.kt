package com.nousfercorp.triferNoter

import com.nousfercorp.triferNoter.asr.ChunkRange
import com.nousfercorp.triferNoter.asr.HallucinationFilter
import com.nousfercorp.triferNoter.refine.RefineLanguage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RefineLanguageTest {
    private val chunks = List(50) { ChunkRange(it * 100, (it + 1) * 100) }

    @Test fun `potongan tersebar di seluruh rekaman dan dipilih yang paling banyak ucapannya`() {
        val mask = BooleanArray(5_000) { it % 100 < 40 }
        for (c in listOf(3, 17, 22, 38, 49)) for (f in c * 100 until (c + 1) * 100) mask[f] = true
        val picked = RefineLanguage.probes(chunks, mask, 20).map { it.startFrame / 100 }
        assertEquals(listOf(3, 22, 49, 17, 38), picked)
    }

    @Test fun `bagian senyap dilewati dan rekaman pendek tetap jalan`() {
        val mask = BooleanArray(5_000) { it >= 2_500 }
        assertTrue(RefineLanguage.probes(chunks, mask, 20).all { it.startFrame >= 2_500 })
        assertEquals(1, RefineLanguage.probes(chunks.take(1), BooleanArray(100) { true }, 20).size)
        assertTrue(RefineLanguage.probes(chunks, BooleanArray(5_000), 20).isEmpty())
        assertTrue(RefineLanguage.probes(emptyList(), BooleanArray(0), 20).isEmpty())
    }

    @Test fun `ucapan Indonesia yang dikira Melayu tetap Indonesia`() {
        val share = RefineLanguage.englishShare(floatArrayOf(0.1f, 0.6f, 0.2f))!!
        assertEquals("id", RefineLanguage.decide(listOf(share), "en"))
    }

    @Test fun `salam pembuka tidak menentukan bahasa seluruh rapat`() {
        assertEquals("en", RefineLanguage.decide(listOf(0.05f, 0.97f, 0.9f, 0.95f, 0.8f), "id"))
        assertEquals("id", RefineLanguage.decide(listOf(0.9f, 0.1f, 0.05f, 0.2f, 0.1f), "en"))
    }

    @Test fun `berhenti lebih awal hanya bila sepakat dan yakin`() {
        assertFalse(RefineLanguage.settled(listOf(0.99f, 0.99f)))
        assertTrue(RefineLanguage.settled(listOf(0.99f, 0.95f, 0.92f)))
        assertTrue(RefineLanguage.settled(listOf(0.01f, 0.05f, 0.02f)))
        assertFalse(RefineLanguage.settled(listOf(0.99f, 0.05f, 0.99f)))
    }

    @Test fun `hasil yang tidak terbaca memakai cadangan`() {
        assertNull(RefineLanguage.englishShare(null))
        assertNull(RefineLanguage.englishShare(floatArrayOf(0f, 0f, 0f)))
        assertNull(RefineLanguage.englishShare(floatArrayOf(Float.NaN, 0f, 1f)))
        assertEquals("en", RefineLanguage.decide(emptyList(), "en"))
    }

    @Test fun `titik simpan lama hanya dipakai untuk Indonesia`() {
        assertEquals("", RefineLanguage.checkpointKey("", "id"))
        assertNotEquals("", RefineLanguage.checkpointKey("", "en"))
        assertNotEquals(RefineLanguage.checkpointKey("|0|9", "en"), RefineLanguage.checkpointKey("|0|9", "ms"))
    }

    @Test fun `halusinasi penutup video berbahasa Inggris dibuang, ucapan rapat tidak`() {
        assertEquals("", HallucinationFilter.clean("Thank you so much for watching!"))
        assertEquals("", HallucinationFilter.clean("Thanks for watching."))
        assertEquals("Thank you for your report.", HallucinationFilter.clean("Thank you for your report."))
    }
}
